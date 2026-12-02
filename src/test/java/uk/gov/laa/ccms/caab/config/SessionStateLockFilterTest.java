package uk.gov.laa.ccms.caab.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

class SessionStateLockFilterTest {

  private final SessionStateLockFilter filter = new SessionStateLockFilter();

  @Test
  void statelessRequestsDoNotCreateASession() throws Exception {
    var request = request(null);
    filter.doFilter(request, new MockHttpServletResponse(), (req, response) -> {});
    assertNull(request.getSession(false));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/application/client/search",
        "/application/client/results",
        "/application/agreement",
        "/application/client/details/basic",
        "/application/client/details/contact",
        "/application/client/details/address",
        "/application/client/details/address/search",
        "/application/client/details/address/search-again",
        "/application/client/details/address/manual",
        "/application/client/details/equal-opportunities-monitoring",
        "/application/client/details/summary",
        "/application/client/details/cancel"
      })
  void registrationPathsAreFilteredForBothReadsAndWrites(String path) {
    var request = request(new MockHttpSession(), path);
    for (String method : List.of("GET", "POST")) {
      request.setMethod(method);
      assertFalse(filter.shouldNotFilter(request), method + " " + path);
    }
  }

  @Test
  void servletPathMatchingIgnoresContextPathAndQueryParameters() {
    var request = request(new MockHttpSession(), "/application/client/results");
    request.setContextPath("/caab");
    request.setRequestURI("/caab/application/client/results");
    request.setQueryString("registrationId=current");
    assertFalse(filter.shouldNotFilter(request));

    request.setContextPath("/application/client/details");
    request.setRequestURI("/application/client/details/application/assessments");
    request.setServletPath("/application/assessments");
    request.setQueryString("returnTo=/application/client/details/basic");
    assertTrue(filter.shouldNotFilter(request));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "/assets/test.css",
        "/ccms/ccms.css",
        "/govuk-dialect/accessible-autocomplete.css",
        "/favicon.ico",
        "/application/evidence/add",
        "/application/submit/summary",
        "/application/assessments",
        "/application/sections/client/details/summary",
        "/case/sections/client/details/address",
        "/amendment/sections/client/details/basic",
        "/application/client/123/confirm",
        "/application/client/confirmed",
        "/application/agreement/print",
        "/application/client/search-other",
        "/application/client/search/extra",
        "/application/client/results-other",
        "/application/client/results/extra",
        "/application/agreement-other",
        "/application/client/details-other/basic"
      })
  void excludedRequestsAndRegistrationDoNotBlockEachOther(String path) throws Exception {
    assertTrue(filter.shouldNotFilter(request(new MockHttpSession(), path)));
    String registrationPath = "/application/client/details/address";
    assertRequestsDoNotBlock(registrationPath, path);
    assertRequestsDoNotBlock(path, registrationPath);
  }

  private void assertRequestsDoNotBlock(String holdingPath, String concurrentPath)
      throws Exception {
    var session = new MockHttpSession();
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var concurrentServed = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var holdingRequest =
          executor.submit(
              () -> {
                filter.doFilter(
                    request(session, holdingPath),
                    new MockHttpServletResponse(),
                    (req, response) -> {
                      entered.countDown();
                      await(release);
                    });
                return null;
              });
      try {
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        var response = new MockHttpServletResponse();
        var concurrentRequest =
            executor.submit(
                () -> {
                  filter.doFilter(
                      request(session, concurrentPath),
                      response,
                      (req, res) -> concurrentServed.countDown());
                  return null;
                });
        assertTrue(concurrentServed.await(1, TimeUnit.SECONDS));
        concurrentRequest.get(5, TimeUnit.SECONDS);
        assertEquals(200, response.getStatus());
      } finally {
        release.countDown();
      }
      holdingRequest.get(5, TimeUnit.SECONDS);
    }
  }

  @Test
  void failingRequestsReleaseTheirPermit() throws Exception {
    var session = new MockHttpSession();
    assertThrows(
        ServletException.class,
        () ->
            filter.doFilter(
                request(session),
                new MockHttpServletResponse(),
                (req, response) -> {
                  throw new ServletException("failed");
                }));
    try (var executor = Executors.newSingleThreadExecutor()) {
      var next =
          executor.submit(
              () -> {
                filter.doFilter(
                    request(session),
                    new MockHttpServletResponse(),
                    (req, response) -> session.setAttribute("next", "completed"));
                return session.getAttribute("next");
              });
      assertEquals("completed", next.get(5, TimeUnit.SECONDS));
    }
  }

  @Test
  void resetsWaitForWriteBackButOtherSessionsAreIndependent() throws Exception {
    var firstSession = new MockHttpSession();
    var secondSession = new MockHttpSession();
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var resetStarted = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(3)) {
      var writeBack =
          executor.submit(
              () -> {
                filter.doFilter(
                    request(firstSession),
                    new MockHttpServletResponse(),
                    (req, response) -> {
                      entered.countDown();
                      await(release);
                      // Simulates MVC write-back after the handler returns, still inside the filter
                      // chain.
                      firstSession.setAttribute("registration", "old");
                    });
                return null;
              });
      try {
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        var reset =
            executor.submit(
                () -> {
                  resetStarted.countDown();
                  var resetRequest = request(firstSession, "/application/client/results");
                  resetRequest.setMethod("POST");
                  filter.doFilter(
                      resetRequest,
                      new MockHttpServletResponse(),
                      (req, response) -> firstSession.setAttribute("registration", "new"));
                  return null;
                });
        assertTrue(resetStarted.await(5, TimeUnit.SECONDS));
        assertThrows(TimeoutException.class, () -> reset.get(100, TimeUnit.MILLISECONDS));
        var independent =
            executor.submit(
                () -> {
                  filter.doFilter(
                      request(secondSession),
                      new MockHttpServletResponse(),
                      (req, response) -> secondSession.setAttribute("registration", "independent"));
                  return secondSession.getAttribute("registration");
                });
        assertEquals("independent", independent.get(5, TimeUnit.SECONDS));
        release.countDown();
        writeBack.get(5, TimeUnit.SECONDS);
        reset.get(5, TimeUnit.SECONDS);
      } finally {
        release.countDown();
      }
    }
    assertEquals("new", firstSession.getAttribute("registration"));
  }

  @Test
  void asynchronousRequestsHoldTheirPermitUntilCompletion() throws Exception {
    var session = new MockHttpSession();
    var asyncRequest = request(session);
    asyncRequest.setAsyncSupported(true);
    var response = new MockHttpServletResponse();
    filter.doFilter(asyncRequest, response, (req, res) -> asyncRequest.startAsync(req, res));
    try (var executor = Executors.newSingleThreadExecutor()) {
      var next =
          executor.submit(
              () -> {
                filter.doFilter(
                    request(session),
                    new MockHttpServletResponse(),
                    (req, res) -> session.setAttribute("next", "completed"));
                return session.getAttribute("next");
              });
      try {
        assertThrows(TimeoutException.class, () -> next.get(100, TimeUnit.MILLISECONDS));
      } finally {
        asyncRequest.getAsyncContext().complete();
      }
      assertEquals("completed", next.get(5, TimeUnit.SECONDS));
    }
  }

  private MockHttpServletRequest request(MockHttpSession session) {
    return request(session, "/application/client/details/address");
  }

  private MockHttpServletRequest request(MockHttpSession session, String path) {
    var request = new MockHttpServletRequest();
    request.setMethod("GET");
    if (path != null) {
      request.setRequestURI(path);
    }
    request.setServletPath(path);
    request.setSession(session);
    return request;
  }

  private static void await(CountDownLatch latch) throws ServletException {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new ServletException("Test request timed out");
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new ServletException(interrupted);
    }
  }
}
