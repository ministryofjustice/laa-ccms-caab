package uk.gov.laa.ccms.caab.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpSession;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.util.WebUtils;
import uk.gov.laa.ccms.caab.constants.SessionConstants;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.UserDetail;

class ProviderContextFilterTest {

  private final ProviderContextFilter filter = new ProviderContextFilter();

  @AfterEach
  void tearDown() {
    ProviderContext.clear();
  }

  @Test
  void unauthenticatedRequestDoesNotCreateSessionAndCleansUpOnFailure() {
    final MockHttpServletRequest request = new MockHttpServletRequest();

    assertThrows(
        ServletException.class,
        () ->
            filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> {
                  assertNull(ProviderContext.getProviderId());
                  assertNull(request.getSession(false));
                  ProviderContext.setProviderId("55555");
                  throw new ServletException("synthetic failure");
                }));

    assertNull(ProviderContext.getProviderId());
    assertNull(request.getSession(false));
  }

  @Test
  void seedsProviderContextFromSessionUserAndRestoresOuterContext() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        SessionConstants.USER_DETAILS, new UserDetail().provider(new BaseProvider().id(12345)));
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);

    ProviderContext.setProviderId("99999");
    final String[] seen = new String[1];

    filter.doFilter(
        request,
        new MockHttpServletResponse(),
        (req, res) -> seen[0] = ProviderContext.getProviderId());

    assertEquals("12345", seen[0]);
    assertEquals("99999", ProviderContext.getProviderId());
  }

  @Test
  void holdsSessionMutexUntilTheFilterChainCompletes() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        SessionConstants.USER_DETAILS, new UserDetail().provider(new BaseProvider().id(12345)));
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);
    CountDownLatch filterChainStarted = new CountDownLatch(1);
    CountDownLatch releaseFilterChain = new CountDownLatch(1);
    CountDownLatch providerSwitchAttempted = new CountDownLatch(1);
    CountDownLatch providerSwitchFinished = new CountDownLatch(1);
    AtomicReference<Throwable> filterFailure = new AtomicReference<>();

    Thread requestThread =
        new Thread(
            () -> {
              try {
                filter.doFilter(
                    request,
                    new MockHttpServletResponse(),
                    (req, res) -> {
                      filterChainStarted.countDown();
                      try {
                        assertTrue(releaseFilterChain.await(5, TimeUnit.SECONDS));
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new ServletException(e);
                      }
                    });
              } catch (Throwable e) {
                filterFailure.set(e);
              }
            });
    Thread providerSwitch =
        new Thread(
            () -> {
              providerSwitchAttempted.countDown();
              synchronized (WebUtils.getSessionMutex(session)) {
                session.setAttribute(
                    SessionConstants.USER_DETAILS,
                    new UserDetail().provider(new BaseProvider().id(67890)));
                providerSwitchFinished.countDown();
              }
            });

    requestThread.start();
    assertTrue(filterChainStarted.await(5, TimeUnit.SECONDS));
    providerSwitch.start();
    assertTrue(providerSwitchAttempted.await(5, TimeUnit.SECONDS));
    assertFalse(providerSwitchFinished.await(100, TimeUnit.MILLISECONDS));
    releaseFilterChain.countDown();
    requestThread.join(5_000);
    providerSwitch.join(5_000);

    assertFalse(requestThread.isAlive());
    assertFalse(providerSwitch.isAlive());
    assertNull(filterFailure.get());
    assertEquals(
        67890,
        ((UserDetail) session.getAttribute(SessionConstants.USER_DETAILS)).getProvider().getId());
  }

  @Test
  void staticAssetRequestDoesNotWaitForSessionMutex() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        SessionConstants.USER_DETAILS, new UserDetail().provider(new BaseProvider().id(12345)));
    CountDownLatch mutexHeld = new CountDownLatch(1);
    CountDownLatch releaseMutex = new CountDownLatch(1);
    AtomicInteger filterChainCalls = new AtomicInteger();

    Thread holder =
        new Thread(
            () -> {
              synchronized (WebUtils.getSessionMutex(session)) {
                mutexHeld.countDown();
                try {
                  releaseMutex.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
              }
            });

    holder.start();
    assertTrue(mutexHeld.await(5, TimeUnit.SECONDS));
    for (String path :
        new String[] {
          "/assets/application.css", "/ccms/widget.js", "/govuk-dialect/theme.css", "/favicon.ico"
        }) {
      final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
      request.setSession(session);
      filter.doFilter(
          request, new MockHttpServletResponse(), (req, res) -> filterChainCalls.incrementAndGet());
    }
    releaseMutex.countDown();
    holder.join(5_000);

    assertEquals(4, filterChainCalls.get());
    assertFalse(holder.isAlive());
  }

  @Test
  void rejectsAnAsyncDispatchFromAnEarlierProviderGeneration() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        SessionConstants.USER_DETAILS, new UserDetail().provider(new BaseProvider().id(12345)));
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);

    filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {});
    ProviderSessionGeneration.advance(session);

    AtomicBoolean resumed = new AtomicBoolean();
    request.setDispatcherType(DispatcherType.ASYNC);
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> resumed.set(true));

    assertEquals(403, response.getStatus());
    assertFalse(resumed.get());
  }

  @Test
  void queuedRequestRedirectsWhenTheSessionWasInvalidatedWhileWaiting() throws Exception {
    final HttpSession session = mock(HttpSession.class);
    final Object sessionMutex = new Object();
    AtomicBoolean invalidated = new AtomicBoolean();
    AtomicInteger mutexReads = new AtomicInteger();
    CountDownLatch firstRequestStarted = new CountDownLatch(1);
    CountDownLatch invalidateSession = new CountDownLatch(1);
    CountDownLatch queuedRequestCapturedMutex = new CountDownLatch(1);
    AtomicInteger filterChainCalls = new AtomicInteger();
    AtomicReference<Throwable> requestFailure = new AtomicReference<>();
    when(session.getAttribute(anyString()))
        .thenAnswer(
            invocation -> {
              String attribute = invocation.getArgument(0);
              if (WebUtils.SESSION_MUTEX_ATTRIBUTE.equals(attribute)) {
                if (mutexReads.incrementAndGet() == 2) {
                  queuedRequestCapturedMutex.countDown();
                }
                return sessionMutex;
              }
              if (invalidated.get()) {
                throw new IllegalStateException("invalidated");
              }
              return SessionConstants.USER_DETAILS.equals(attribute)
                  ? new UserDetail().provider(new BaseProvider().id(12345))
                  : null;
            });
    doAnswer(
            invocation -> {
              invalidated.set(true);
              return null;
            })
        .when(session)
        .invalidate();

    MockHttpServletRequest firstRequest = new MockHttpServletRequest();
    firstRequest.setSession(session);
    MockHttpServletRequest queuedRequest = new MockHttpServletRequest();
    queuedRequest.setSession(session);
    MockHttpServletResponse queuedResponse = new MockHttpServletResponse();
    Thread first =
        new Thread(
            () -> {
              try {
                filter.doFilter(
                    firstRequest,
                    new MockHttpServletResponse(),
                    (req, res) -> {
                      filterChainCalls.incrementAndGet();
                      firstRequestStarted.countDown();
                      try {
                        invalidateSession.await();
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new ServletException(e);
                      }
                      session.invalidate();
                    });
              } catch (Throwable e) {
                requestFailure.set(e);
              }
            });
    Thread queued =
        new Thread(
            () -> {
              try {
                filter.doFilter(
                    queuedRequest,
                    queuedResponse,
                    (req, res) -> filterChainCalls.incrementAndGet());
              } catch (Throwable e) {
                requestFailure.compareAndSet(null, e);
              }
            });

    first.start();
    assertTrue(firstRequestStarted.await(5, TimeUnit.SECONDS));
    queued.start();
    assertTrue(queuedRequestCapturedMutex.await(5, TimeUnit.SECONDS));
    invalidateSession.countDown();
    first.join(5_000);
    queued.join(5_000);

    assertFalse(first.isAlive());
    assertFalse(queued.isAlive());
    assertNull(requestFailure.get());
    assertEquals(1, filterChainCalls.get());
    assertEquals("/home", queuedResponse.getRedirectedUrl());
  }

  @Test
  void clearsPreExistingContextWhenSessionHasNoUserDetail() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(SessionConstants.USER_DETAILS, "not-a-user-detail");
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);

    ProviderContext.setProviderId("99999");
    final String[] seen = new String[1];

    filter.doFilter(
        request,
        new MockHttpServletResponse(),
        (req, res) -> seen[0] = ProviderContext.getProviderId());

    assertNull(seen[0]);
    assertEquals("99999", ProviderContext.getProviderId());
  }

  @Test
  void filtersAsyncAndErrorDispatchesAndCleansEachScope() throws Exception {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        SessionConstants.USER_DETAILS, new UserDetail().provider(new BaseProvider().id(24680)));
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);
    final MockHttpServletResponse response = new MockHttpServletResponse();

    final String[] seen = new String[2];
    request.setDispatcherType(DispatcherType.ASYNC);
    filter.doFilter(request, response, (req, res) -> seen[0] = ProviderContext.getProviderId());
    assertNull(ProviderContext.getProviderId());

    request.setDispatcherType(DispatcherType.ERROR);
    filter.doFilter(request, response, (req, res) -> seen[1] = ProviderContext.getProviderId());
    assertNull(ProviderContext.getProviderId());

    assertEquals("24680", seen[0]);
    assertEquals("24680", seen[1]);
  }

  @Test
  void invalidatedSessionDoesNotAbortRequestOrCreateReplacementSession() throws Exception {
    final HttpSession session = mock(HttpSession.class);
    when(session.getAttribute(anyString())).thenThrow(new IllegalStateException("invalidated"));

    final MockHttpServletRequest request = spy(new MockHttpServletRequest());
    request.setSession(session);
    final String[] seen = new String[1];

    filter.doFilter(
        request,
        new MockHttpServletResponse(),
        (req, res) -> seen[0] = ProviderContext.getProviderId());

    assertNull(seen[0]);
    assertNull(ProviderContext.getProviderId());
    verify(request, never()).getSession();
    verify(request, never()).getSession(true);
  }
}
