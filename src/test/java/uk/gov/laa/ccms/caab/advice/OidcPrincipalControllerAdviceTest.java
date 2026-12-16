package uk.gov.laa.ccms.caab.advice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.controller.HomeController;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.security.CcmsOidcUser;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.ProviderSessionGeneration;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = {OidcPrincipalControllerAdvice.class})
class OidcPrincipalControllerAdviceTest {

  @MockitoBean private UserService userService;
  @MockitoBean private SecurityEventLogger securityEventLogger;

  @MockitoBean private HttpSession session;

  @MockitoBean private Model model;

  @MockitoBean private HttpServletRequest request;

  @Autowired private OidcPrincipalControllerAdvice advice;

  @MockitoBean private Authentication authentication;

  @MockitoBean private OidcUser oidcUser;

  private UserDetail userDetails;

  private final Map<String, Object> claims = Map.of("groups", List.of("attribute1", "attribute2"));

  @BeforeEach
  public void setUp() {
    userDetails = new UserDetail();
    userDetails.setLoginId("test");
    when(authentication.getPrincipal()).thenReturn(oidcUser);
    when(oidcUser.getClaims()).thenReturn(claims);
    when(userService.getUser(any())).thenReturn(Mono.just(userDetails));
    when(userService.getUserByLoginId(any())).thenReturn(Mono.just(userDetails));
    when(authentication.getName()).thenReturn("test");
    ProviderContext.clear();
  }

  @AfterEach
  public void tearDown() {
    ProviderContext.clear();
  }

  @Test
  void userDetailsCannotBeOverwrittenByRequestBinding() {
    UserDetail user = new UserDetail().provider(new BaseProvider().id(12345));
    WebDataBinder binder = new WebDataBinder(user, "user");

    advice.disallowUserDetailsBinding(binder);
    binder.bind(new MutablePropertyValues(Map.of("provider.id", "999999")));

    assertThat(user.getProvider().getId()).isEqualTo(12345);
  }

  @Nested
  class AddOidcPrincipalToModelTests {

    @Test
    @DisplayName("A stale advice request cannot write provider A back after provider B")
    void staleAdviceCannotRestorePreviousUser() throws Exception {
      UserDetail providerA =
          new UserDetail().loginId("test").provider(new BaseProvider().id(1)).functions(List.of());
      UserDetail providerB =
          new UserDetail().loginId("test").provider(new BaseProvider().id(2)).functions(List.of());
      MockHttpSession realSession = new MockHttpSession();
      realSession.setAttribute(USER_DETAILS, providerA);
      CountDownLatch loadStarted = new CountDownLatch(1);
      CountDownLatch releaseLoad = new CountDownLatch(1);
      CountDownLatch switchAttempted = new CountDownLatch(1);
      when(userService.getUserByLoginId("test"))
          .thenAnswer(
              invocation -> {
                loadStarted.countDown();
                releaseLoad.await();
                return Mono.just(providerA);
              });
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      Thread advice =
          new Thread(
              () ->
                  OidcPrincipalControllerAdviceTest.this.advice.addOidcPrincipalToModel(
                      authentication, model, realSession, request));
      Thread providerSwitch =
          new Thread(
              () -> {
                switchAttempted.countDown();
                synchronized (org.springframework.web.util.WebUtils.getSessionMutex(realSession)) {
                  realSession.setAttribute(USER_DETAILS, providerB);
                }
              });

      advice.start();
      assertThat(loadStarted.await(5, TimeUnit.SECONDS)).isTrue();
      providerSwitch.start();
      assertThat(switchAttempted.await(5, TimeUnit.SECONDS)).isTrue();
      Thread.sleep(100);
      assertThat(providerSwitch.isAlive()).isTrue();
      releaseLoad.countDown();
      advice.join();
      providerSwitch.join();

      assertThat(realSession.getAttribute(USER_DETAILS)).isSameAs(providerB);
    }

    @ParameterizedTest
    @ValueSource(strings = {"test", "TEST", "Test"})
    @DisplayName("User details are added to model from session when matching user in session")
    public void whenPrincipalNotNullAndSessionContainsUser(String sessionLoginId) {
      userDetails.setLoginId(sessionLoginId);
      when(session.getAttribute("user")).thenReturn(userDetails);

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verifyNoInteractions(userService);
      verify(model).addAttribute("user", userDetails);
      verify(model).addAttribute("userAttributes", claims);
      verify(session).setAttribute("user", userDetails);
      verifyNoMoreInteractions(model);
    }

    @Test
    @DisplayName(
        "User details are retrieved from database and added to model when session contains "
            + "mismatched user")
    public void whenPrincipalNotNullAndSessionContainsUserWithDifferentLoginId() {
      UserDetail sessionUser = new UserDetail();
      sessionUser.setLoginId("different");
      when(session.getAttribute("user")).thenReturn(sessionUser);
      when(session.getAttributeNames())
          .thenReturn(Collections.enumeration(List.of("user", ACTIVE_CASE)));

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verify(userService).getUserByLoginId("test");
      verify(userService, never()).getUser(any());
      verify(session).removeAttribute(ACTIVE_CASE);
      verify(model).asMap();
      verify(model).addAttribute("user", userDetails);
      verify(model).addAttribute("userAttributes", claims);
      verify(session).setAttribute("user", userDetails);
      verifyNoMoreInteractions(model);
    }

    @Test
    void changedPrincipalReplacesProfileFunctionsAndAllPreviousUserJourneysEvenAtTheSameFirm() {
      UserDetail previous =
          new UserDetail()
              .userId(91)
              .loginId("old-user")
              .provider(new BaseProvider().id(10))
              .functions(List.of("CA"));
      userDetails.userId(92).provider(new BaseProvider().id(10)).functions(List.of("NOT"));
      MockHttpSession realSession = new MockHttpSession();
      realSession.setAttribute("user", previous);
      realSession.setAttribute(ACTIVE_CASE, new Object());
      realSession.setAttribute("assessmentLaunch.MEANS.case-1", "old-launch");
      realSession.setAttribute("uk.gov.laa.ccms.caab.retainedUploads", new Object());
      MockHttpServletRequest staleRequest = new MockHttpServletRequest();
      long previousGeneration = ProviderSessionGeneration.capture(staleRequest, realSession);
      CcmsOidcUser principal =
          new CcmsOidcUser(
              oidcUser,
              "test",
              List.of(new SimpleGrantedAuthority("group1"), new SimpleGrantedAuthority("CA")));
      OAuth2AuthenticationToken token =
          new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "silas-identity");
      ProviderContext.setProviderId(10);
      AtomicReference<String> providerDuringLookup = new AtomicReference<>("unexpected");
      when(userService.getUserByLoginId("test"))
          .thenAnswer(
              invocation -> {
                providerDuringLookup.set(ProviderContext.getProviderId());
                return Mono.just(userDetails);
              });

      try {
        advice.addOidcPrincipalToModel(token, model, realSession, request);

        assertThat(providerDuringLookup.get()).isNull();
        assertThat(realSession.getAttribute("user")).isSameAs(userDetails);
        assertThat(realSession.getAttribute(ACTIVE_CASE)).isNull();
        assertThat(realSession.getAttribute("assessmentLaunch.MEANS.case-1")).isNull();
        assertThat(realSession.getAttribute("uk.gov.laa.ccms.caab.retainedUploads")).isNull();
        assertThat(ProviderContext.getProviderId()).isEqualTo("10");
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName())
            .isEqualTo("test");
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
            .extracting(GrantedAuthority::getAuthority)
            .containsExactlyInAnyOrder("group1", "NOT");
        assertThrows(
            AccessDeniedException.class,
            () ->
                ProviderSessionGeneration.runIfCurrent(
                    realSession,
                    previousGeneration,
                    () -> realSession.setAttribute(ACTIVE_CASE, "stale-case")));
        assertThat(realSession.getAttribute(ACTIVE_CASE)).isNull();
        verify(userService).getUserByLoginId("test");
        verify(userService, never()).getUser(any());
        verify(securityEventLogger).privilegesReloaded(List.of("CA"), List.of("NOT"));
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @ParameterizedTest
    @CsvSource({"empty", "error", "wrong-login", "missing-login"})
    void changedPrincipalFailsClosedWhenItsProfileCannotBeResolved(String failure) {
      UserDetail previous = new UserDetail().userId(91).loginId("old-user");
      when(session.getAttribute("user")).thenReturn(previous);
      when(session.getAttributeNames())
          .thenReturn(Collections.enumeration(List.of("user", ACTIVE_CASE)));
      Mono<UserDetail> lookup =
          switch (failure) {
            case "empty" -> Mono.empty();
            case "error" -> Mono.error(new IllegalStateException("Profile lookup failed"));
            case "wrong-login" -> Mono.just(previous);
            case "missing-login" -> Mono.just(new UserDetail());
            default -> throw new IllegalArgumentException(failure);
          };
      when(userService.getUserByLoginId("test")).thenReturn(lookup);
      ProviderContext.setProviderId(10);
      SecurityContextHolder.getContext().setAuthentication(authentication);

      try {
        assertThrows(
            CaabApplicationException.class,
            () -> advice.addOidcPrincipalToModel(authentication, model, session, request));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(ProviderContext.getProviderId()).isNull();
        verify(session).invalidate();
        verify(userService, never()).getUser(any());
        verify(model).asMap();
        verifyNoMoreInteractions(model);
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @ParameterizedTest
    @ValueSource(strings = {"test", "TEST", "Test"})
    @DisplayName(
        "User details are retrieved from database and added to model when session missing user")
    public void userDetailsRetrievedAndAddedWhenPrincipalNotNullAndSessionDoesNotContainUser(
        String loadedLoginId) {
      userDetails.setLoginId(loadedLoginId);
      when(session.getAttribute("user")).thenReturn(null);

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verify(userService).getUserByLoginId(any());
      verify(model).addAttribute("user", userDetails);
      verify(model).addAttribute("userAttributes", claims);
      verify(session).setAttribute("user", userDetails);
      verifyNoMoreInteractions(model);
    }

    @Test
    @DisplayName("User details are not retrieved or added to model when authentication is missing")
    public void userDetailsNotRetrievedOrAddedWhenPrincipalIsNull() {
      advice.addOidcPrincipalToModel(null, model, session, request);

      verifyNoInteractions(userService);
      verifyNoInteractions(model);
      verifyNoInteractions(session);
    }

    @Test
    @DisplayName(
        "User details are not retrieved or added to model when principal is not an OidcUser")
    public void userDetailsNotRetrievedOrAddedWhenPrincipalIsNotOidcUser() {
      when(authentication.getPrincipal()).thenReturn("not-an-oidc-user");

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verifyNoInteractions(userService);
      verifyNoInteractions(model);
      verifyNoInteractions(session);
    }

    @ParameterizedTest
    @CsvSource({"test, test", "TEST, test", "test, TEST", "Test, TEST"})
    @DisplayName(
        "User details are always retrieved from database when home page is requested, "
            + "even with matching user in session")
    public void userDetailsRetrievedWhenHomePageRequested(
        String sessionLoginId, String loadedLoginId) {
      userDetails.setLoginId(loadedLoginId);
      when(session.getAttribute("user")).thenReturn(new UserDetail().loginId(sessionLoginId));

      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verify(userService).getUserByLoginId(any());
      verify(model).addAttribute("user", userDetails);
      verify(model).addAttribute("userAttributes", claims);
      verify(session).setAttribute("user", userDetails);
      verifyNoMoreInteractions(model);
    }

    @Test
    @DisplayName(
        "Reloading the user on the home page replaces their functions in the logged-in "
            + "authentication and keeps their other authorities")
    public void homePageReloadRefreshesUserFunctions() {
      UserDetail previousUser = new UserDetail().loginId("test").functions(List.of("CA", "NOT"));
      UserDetail reloadedUser = new UserDetail().loginId("test").functions(List.of("NOT", "VC"));
      when(session.getAttribute("user")).thenReturn(previousUser);
      when(userService.getUserByLoginId(any())).thenReturn(Mono.just(reloadedUser));
      CcmsOidcUser principal =
          new CcmsOidcUser(
              oidcUser,
              "test",
              List.of(
                  new SimpleGrantedAuthority("group1"),
                  new SimpleGrantedAuthority("CA"),
                  new SimpleGrantedAuthority("NOT")));
      OAuth2AuthenticationToken token =
          new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "silas-identity");

      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      try {
        advice.addOidcPrincipalToModel(token, model, session, request);

        SecurityContext context = SecurityContextHolder.getContext();
        assertThat(context.getAuthentication().getAuthorities())
            .extracting(GrantedAuthority::getAuthority)
            .containsExactlyInAnyOrder("group1", "NOT", "VC");
        verify(session)
            .setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @Test
    @DisplayName("Functions are compared with the session copy when the home page reloads the user")
    public void privilegesComparedWhenHomePageReloadsTheUser() {
      UserDetail sessionUser = new UserDetail();
      sessionUser.setLoginId("test");
      sessionUser.setFunctions(List.of("VIEW"));
      userDetails.setFunctions(List.of("VIEW", "DELETE"));
      when(session.getAttribute("user")).thenReturn(sessionUser);
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      try {
        advice.addOidcPrincipalToModel(authentication, model, session, request);

        verify(securityEventLogger).privilegesReloaded(List.of("VIEW"), List.of("VIEW", "DELETE"));
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @ParameterizedTest
    @CsvSource({"1, 2, true", "1, 1, false"})
    @DisplayName("A provider changed elsewhere drops the open case when Home reloads the user")
    public void providerChangedElsewhereDropsTheOpenCase(
        int sessionProvider, int reloadedProvider, boolean cleared) {
      UserDetail sessionUser = new UserDetail();
      sessionUser.setLoginId("test");
      sessionUser.setProvider(new BaseProvider().id(sessionProvider));
      userDetails.setProvider(new BaseProvider().id(reloadedProvider));
      when(session.getAttribute("user")).thenReturn(sessionUser);
      when(session.getAttributeNames())
          .thenReturn(
              Collections.enumeration(
                  List.of(
                      ACTIVE_CASE,
                      APPLICATION_ID,
                      "notificationSearchCriteria",
                      "org.springframework.web.servlet.FlashMapManager.FLASH_MAPS",
                      USER_DETAILS)));
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      try {
        advice.addOidcPrincipalToModel(authentication, model, session, request);

        verify(session, times(cleared ? 1 : 0)).removeAttribute(ACTIVE_CASE);
        verify(session, times(cleared ? 1 : 0)).removeAttribute(APPLICATION_ID);
        verify(session, times(cleared ? 1 : 0)).removeAttribute("notificationSearchCriteria");
        verify(session, times(cleared ? 1 : 0))
            .removeAttribute("org.springframework.web.servlet.FlashMapManager.FLASH_MAPS");
        verify(session, never()).removeAttribute("user");
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @Test
    @DisplayName("Functions are not compared when the user is taken from the session")
    public void privilegesNotComparedWhenUserComesFromTheSession() {
      when(session.getAttribute("user")).thenReturn(userDetails);

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verifyNoInteractions(securityEventLogger);
    }

    @Test
    @DisplayName("A first load of the user leaves the login authentication alone")
    public void firstLoadDoesNotReplaceAuthentication() {
      when(session.getAttribute("user")).thenReturn(null);

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verify(session, never())
          .setAttribute(
              eq(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY), any());
    }

    @Test
    @DisplayName("Functions are not compared on the first load, when the session has no user")
    public void privilegesNotComparedOnTheFirstLoad() {
      when(session.getAttribute("user")).thenReturn(null);

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      verifyNoInteractions(securityEventLogger);
    }

    @Test
    @DisplayName("Seeds ProviderContext after loading user on first post-login request")
    public void seedsProviderContextOnFirstPostLoginLoad() {
      userDetails.setProvider(new BaseProvider().id(12345).name("Firm A"));
      when(session.getAttribute("user")).thenReturn(null);
      AtomicReference<String> providerDuringLookup = new AtomicReference<>("unexpected");
      when(userService.getUserByLoginId("test"))
          .thenAnswer(
              invocation -> {
                providerDuringLookup.set(ProviderContext.getProviderId());
                return Mono.just(userDetails);
              });

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      assertThat(providerDuringLookup.get()).isNull();
      assertThat(ProviderContext.getProviderId()).isEqualTo("12345");
    }

    @Test
    @DisplayName("Refreshes ProviderContext when home page reloads user with updated provider")
    public void refreshesProviderContextWhenHomePageReloadsUser() {
      UserDetail sessionUser =
          new UserDetail().loginId("test").provider(new BaseProvider().id(11111).name("Old Firm"));
      userDetails.setProvider(new BaseProvider().id(22222).name("New Firm"));
      ProviderContext.setProviderId("11111");
      when(session.getAttribute("user")).thenReturn(sessionUser);
      when(session.getAttributeNames())
          .thenReturn(Collections.enumeration(List.of(ACTIVE_CASE, "user")));
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();

      advice.addOidcPrincipalToModel(authentication, model, session, request);

      assertThat(ProviderContext.getProviderId()).isEqualTo("22222");
      verify(session).removeAttribute(ACTIVE_CASE);
    }

    @Test
    @DisplayName("An empty user reload drops the logged-in authentication and fails")
    public void emptyReloadEndsTheLogin() {
      when(session.getAttribute("user")).thenReturn(userDetails);
      when(userService.getUserByLoginId(any())).thenReturn(Mono.empty());
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();
      SecurityContextHolder.getContext().setAuthentication(authentication);

      try {
        assertThrows(
            CaabApplicationException.class,
            () -> advice.addOidcPrincipalToModel(authentication, model, session, request));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(session).invalidate();
      } finally {
        SecurityContextHolder.clearContext();
      }
    }

    @Test
    @DisplayName("A failed user reload drops the logged-in authentication and fails")
    public void failedReloadEndsTheLogin() {
      when(session.getAttribute("user")).thenReturn(userDetails);
      when(userService.getUserByLoginId(any()))
          .thenReturn(Mono.error(new RuntimeException("User service unavailable")));
      HandlerMethod handler = mock(HandlerMethod.class);
      when(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE))
          .thenReturn(handler);
      doReturn(HomeController.class).when(handler).getBeanType();
      SecurityContextHolder.getContext().setAuthentication(authentication);

      try {
        assertThrows(
            CaabApplicationException.class,
            () -> advice.addOidcPrincipalToModel(authentication, model, session, request));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(session).invalidate();
      } finally {
        SecurityContextHolder.clearContext();
      }
    }
  }
}
