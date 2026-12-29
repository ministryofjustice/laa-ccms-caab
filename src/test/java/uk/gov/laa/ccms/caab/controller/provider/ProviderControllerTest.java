package uk.gov.laa.ccms.caab.controller.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_SEARCH_RESULTS;

import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Errors;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;
import org.springframework.web.util.WebUtils;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalBinderAdvice;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.provider.ProviderFirmFormData;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.provider.ProviderFirmValidator;
import uk.gov.laa.ccms.caab.logging.LogCapture;
import uk.gov.laa.ccms.caab.logging.UserIdentifier;
import uk.gov.laa.ccms.caab.security.CcmsOidcUser;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.NotificationSearchOptionsCache;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.caab.util.SentApplications;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

@ExtendWith(MockitoExtension.class)
@ContextConfiguration
@WebAppConfiguration
public class ProviderControllerTest {

  @Mock ProviderFirmValidator validator;

  @Mock UserService userService;

  @Mock NotificationSearchOptionsCache notificationSearchOptionsCache;

  @Mock SecurityEventLogger securityEventLogger;

  @InjectMocks ProviderController providerController;

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext webApplicationContext;

  @BeforeEach
  public void setup() {
    ProviderContext.clear();
    mockMvc =
        standaloneSetup(providerController)
            .setControllerAdvice(new GlobalBinderAdvice(new BaselineTextValidator()))
            .build();
  }

  @AfterEach
  public void tearDown() {
    ProviderContext.clear();
  }

  @Test
  void malformedProviderIdentifierHasSafeBindingMessage() throws Exception {
    final BaseProvider provider = new BaseProvider().id(12345).name("Provider").isPrimary(true);
    final UserDetail user = new UserDetail().provider(provider).firms(List.of(provider));
    final var result =
        mockMvc
            .perform(
                post("/provider-switch")
                    .sessionAttr("user", user)
                    .param("providerFirmId", "AUDIT_DIAGNOSTIC"))
            .andExpect(status().isOk())
            .andExpect(view().name("provider/provider-switch"))
            .andReturn();
    final BindingResult errors =
        (BindingResult)
            result
                .getModelAndView()
                .getModel()
                .get(BindingResult.MODEL_KEY_PREFIX + "providerFirmFormData");
    assertThat(errors.getFieldError("providerFirmId").getDefaultMessage())
        .isEqualTo("Enter a valid value.");
  }

  @Test
  public void testGetProviderSwitchScreen() throws Exception {

    BaseProvider providerFirm = new BaseProvider().id(12345).name("providerFirm");

    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId("testLoginId")
            .firms(List.of(providerFirm))
            .provider(providerFirm);

    this.mockMvc
        .perform(
            get("/provider-switch").flashAttr("user", userDetails).sessionAttr("user", userDetails))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("provider/provider-switch"))
        .andExpect(model().attribute("providerFirms", List.of(providerFirm)));
  }

  @Test
  public void testUpdateProviderOptions() throws Exception {

    String loginId = "testLoginId";
    String userType = "testUserType";

    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");

    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType(userType)
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1);

    ProviderFirmFormData providerFirmFormData = new ProviderFirmFormData();
    providerFirmFormData.setProviderFirmId(67890);

    ProviderContext.setProviderId("12345");
    AtomicReference<String> providerDuringUpdateCall = new AtomicReference<>();
    when(userService.updateUserOptions(67890, loginId, userType))
        .thenAnswer(
            invocation -> {
              providerDuringUpdateCall.set(ProviderContext.getProviderId());
              return Mono.just(new ClientTransactionResponse());
            });
    when(userService.getUserByLoginId(loginId))
        .thenReturn(
            Mono.just(
                new UserDetail()
                    .loginId(loginId)
                    .provider(providerFirm2)
                    .functions(List.of("CA", "VC"))));

    HttpSession session =
        this.mockMvc
            .perform(
                post("/provider-switch")
                    .sessionAttr("user", userDetails)
                    .sessionAttr("activeCase", ActiveCase.builder().applicationId(5).build())
                    .sessionAttr("applicationId", "5")
                    .flashAttr("providerFirmFormData", providerFirmFormData))
            .andDo(print())
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/home"))
            .andReturn()
            .getRequest()
            .getSession();

    // Check session and ProviderContext have been updated after SOA call ran under old provider
    assertEquals("12345", providerDuringUpdateCall.get());
    assertEquals("67890", ProviderContext.getProviderId());
    assertEquals(providerFirm2, ((UserDetail) session.getAttribute("user")).getProvider());
    assertEquals(List.of("CA", "VC"), ((UserDetail) session.getAttribute("user")).getFunctions());
    assertThat(session.getAttribute("user")).isNotSameAs(userDetails);
    assertThat(userDetails.getProvider()).isSameAs(providerFirm1);
    assertThat(userDetails.getFunctions()).isEmpty();
    verify(notificationSearchOptionsCache).clear();
    // The previous provider's application is not carried over to the new one.
    assertNull(session.getAttribute("activeCase"));
    assertNull(session.getAttribute("applicationId"));
  }

  @Test
  public void switchingProviderReloadsFunctionsInTheLoggedInAuthentication() throws Exception {
    String loginId = "testLoginId";
    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1)
            .functions(List.of("CA", "NOT"));
    ProviderFirmFormData providerFirmFormData = new ProviderFirmFormData();
    providerFirmFormData.setProviderFirmId(67890);
    CcmsOidcUser principal =
        new CcmsOidcUser(
            mock(OidcUser.class),
            loginId,
            List.of(
                new SimpleGrantedAuthority("group1"),
                new SimpleGrantedAuthority("CA"),
                new SimpleGrantedAuthority("NOT")));
    OAuth2AuthenticationToken authentication =
        new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "silas-identity");

    when(userService.updateUserOptions(67890, loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId))
        .thenReturn(
            Mono.just(
                new UserDetail()
                    .loginId(loginId)
                    .provider(providerFirm2)
                    .functions(List.of("NOT", "VC"))));

    try {
      this.mockMvc
          .perform(
              post("/provider-switch")
                  .principal(authentication)
                  .sessionAttr("user", userDetails)
                  .flashAttr("providerFirmFormData", providerFirmFormData))
          .andExpect(redirectedUrl("/home"));

      assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
          .extracting(GrantedAuthority::getAuthority)
          .containsExactlyInAnyOrder("group1", "NOT", "VC");
      verify(securityEventLogger).privilegesReloaded(List.of("CA", "NOT"), List.of("NOT", "VC"));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void providerAndAuthoritiesBecomeVisibleAtomically() throws Exception {
    String loginId = "testLoginId";
    BaseProvider providerA = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerB = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail oldUser =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerA, providerB))
            .provider(providerA)
            .functions(List.of("CA", "NOT"));
    UserDetail reloaded =
        new UserDetail().loginId(loginId).provider(providerB).functions(List.of("NOT", "VC"));
    ProviderFirmFormData form = new ProviderFirmFormData();
    form.setProviderFirmId(providerB.getId());
    CcmsOidcUser principal =
        new CcmsOidcUser(
            mock(OidcUser.class),
            loginId,
            List.of(
                new SimpleGrantedAuthority("group1"),
                new SimpleGrantedAuthority("CA"),
                new SimpleGrantedAuthority("NOT")));
    OAuth2AuthenticationToken authentication =
        new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "silas-identity");
    MockHttpSession session = new MockHttpSession();
    session.setAttribute("user", oldUser);
    AtomicReference<List<String>> observedAuthorities = new AtomicReference<>();
    AtomicReference<Integer> observedProvider = new AtomicReference<>();
    CountDownLatch readerStarted = new CountDownLatch(1);
    CountDownLatch readerFinished = new CountDownLatch(1);

    when(userService.updateUserOptions(providerB.getId(), loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId)).thenReturn(Mono.just(reloaded));
    doAnswer(
            invocation -> {
              Thread reader =
                  new Thread(
                      () -> {
                        readerStarted.countDown();
                        synchronized (WebUtils.getSessionMutex(session)) {
                          UserDetail current = (UserDetail) session.getAttribute("user");
                          SecurityContext context =
                              (SecurityContext)
                                  session.getAttribute(
                                      HttpSessionSecurityContextRepository
                                          .SPRING_SECURITY_CONTEXT_KEY);
                          observedProvider.set(current.getProvider().getId());
                          observedAuthorities.set(
                              context.getAuthentication().getAuthorities().stream()
                                  .map(GrantedAuthority::getAuthority)
                                  .sorted()
                                  .toList());
                        }
                        readerFinished.countDown();
                      });
              reader.start();
              assertThat(readerStarted.await(5, TimeUnit.SECONDS)).isTrue();
              return null;
            })
        .when(notificationSearchOptionsCache)
        .clear();

    providerController.switchProvider(
        oldUser, form, mock(BindingResult.class), mock(Model.class), session, authentication);
    assertThat(readerFinished.await(5, TimeUnit.SECONDS)).isTrue();

    assertThat(observedProvider.get()).isEqualTo(providerB.getId());
    assertThat(observedAuthorities.get()).containsExactlyInAnyOrder("group1", "NOT", "VC");
  }

  @Test
  public void switchingProviderClearsStaleProviderSessionStateWhileKeepingSessionInfrastructure()
      throws Exception {
    String loginId = "testLoginId";
    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1);

    when(userService.updateUserOptions(67890, loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId))
        .thenReturn(
            Mono.just(
                new UserDetail()
                    .loginId(loginId)
                    .provider(providerFirm2)
                    .functions(List.of("VC"))));

    MockHttpSession session = new MockHttpSession();
    session.setAttribute("user", userDetails);
    session.setAttribute("SPRING_SECURITY_CONTEXT", "security-context");
    session.setAttribute("org.springframework.security.web.csrf.CSRF_TOKEN", "csrf-token");
    session.setAttribute(
        uk.gov.laa.ccms.caab.security.AbsoluteSessionTimeoutFilter.AUTHENTICATED_AT,
        java.time.Instant.EPOCH);
    session.setAttribute(
        uk.gov.laa.ccms.caab.logging.SessionCorrelationFilter.class.getName() + ".sessionID",
        "corr-id");
    session.setAttribute("activeCase", "stale-active-case");
    session.setAttribute("case", "stale-case");
    session.setAttribute("applicationId", 999);
    session.setAttribute("notification", "stale-notification");
    session.setAttribute("notificationSearchCriteria", "stale-criteria");
    Object sessionMutex = new Object();
    session.setAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE, sessionMutex);
    session.setAttribute(CASE_SEARCH_RESULTS, List.of("previous-provider-search-results"));
    FlashMap previousProviderFlashMap = new FlashMap();
    previousProviderFlashMap.put(CASE_SEARCH_RESULTS, List.of("previous-provider-flash-results"));
    session.setAttribute(
        SessionFlashMapManager.class.getName() + ".FLASH_MAPS",
        new ArrayList<>(List.of(previousProviderFlashMap)));
    SentApplications.record(session, 42, "pending-transaction");

    this.mockMvc
        .perform(post("/provider-switch").session(session).param("providerFirmId", "67890"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/home"));

    assertThat(session.getAttribute("activeCase")).isNull();
    assertThat(session.getAttribute("case")).isNull();
    assertThat(session.getAttribute("applicationId")).isNull();
    assertThat(session.getAttribute("notification")).isNull();
    assertThat(session.getAttribute("notificationSearchCriteria")).isNull();
    assertThat(session.getAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE)).isSameAs(sessionMutex);
    assertThat(session.getAttribute(CASE_SEARCH_RESULTS)).isNull();
    assertThat(session.getAttribute(SessionFlashMapManager.class.getName() + ".FLASH_MAPS"))
        .isNull();
    assertThat(SentApplications.transactionFor(session, 42)).contains("pending-transaction");
    assertThat(((UserDetail) session.getAttribute("user")).getProvider()).isEqualTo(providerFirm2);
    assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isEqualTo("security-context");
    assertThat(session.getAttribute("org.springframework.security.web.csrf.CSRF_TOKEN"))
        .isEqualTo("csrf-token");
    assertThat(
            session.getAttribute(
                uk.gov.laa.ccms.caab.security.AbsoluteSessionTimeoutFilter.AUTHENTICATED_AT))
        .isEqualTo(java.time.Instant.EPOCH);
    assertThat(
            session.getAttribute(
                uk.gov.laa.ccms.caab.logging.SessionCorrelationFilter.class.getName()
                    + ".sessionID"))
        .isEqualTo("corr-id");
  }

  @Test
  public void testUpdateProviderOptions_returnsToSwitchProviderScreen_whenValidationFails()
      throws Exception {

    String loginId = "testLoginId";
    String userType = "testUserType";

    BaseProvider providerFirm = new BaseProvider().id(12345).name("providerFirm");

    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType(userType)
            .loginId(loginId)
            .firms(List.of(providerFirm))
            .provider(providerFirm);

    doAnswer(
            invocation -> {
              Errors errors = (Errors) invocation.getArguments()[1];
              errors.rejectValue(
                  "providerFirmId", "required.providerFirmId", "Please complete 'Provider firm'.");
              return null;
            })
        .when(validator)
        .validate(any(), any());

    this.mockMvc
        .perform(
            post("/provider-switch")
                .sessionAttr("user", userDetails)
                .flashAttr("providerFirmFormData", new ProviderFirmFormData()))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("provider/provider-switch"))
        .andExpect(model().attribute("providerFirms", List.of(providerFirm)));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"missing", "oldProvider", "missingProvider"})
  public void switchingProviderEndsTheSessionWhenTheUserCannotBeReloaded(String response)
      throws Exception {
    String loginId = "testLoginId";
    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1)
            .functions(List.of("CA"));
    ProviderFirmFormData providerFirmFormData = new ProviderFirmFormData();
    providerFirmFormData.setProviderFirmId(67890);

    when(userService.updateUserOptions(67890, loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId))
        .thenReturn(
            switch (response) {
              case "oldProvider" ->
                  Mono.just(new UserDetail().provider(providerFirm1).functions(List.of("CA")));
              case "missingProvider" -> Mono.just(new UserDetail().functions(List.of("CA")));
              default -> Mono.empty();
            });

    MockHttpSession session = new MockHttpSession();
    session.setAttribute("user", userDetails);

    this.mockMvc
        .perform(
            post("/provider-switch")
                .session(session)
                .flashAttr("providerFirmFormData", providerFirmFormData))
        .andExpect(redirectedUrl("/home"));

    assertTrue(session.isInvalid());
    assertEquals(providerFirm1, userDetails.getProvider());
  }

  @Test
  public void switchingProviderEndsTheSessionWhenTheUserReloadFails() throws Exception {
    String loginId = "testLoginId";
    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1)
            .functions(List.of("CA"));
    ProviderFirmFormData providerFirmFormData = new ProviderFirmFormData();
    providerFirmFormData.setProviderFirmId(67890);

    when(userService.updateUserOptions(67890, loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId))
        .thenReturn(Mono.error(new RuntimeException("User service unavailable")));

    MockHttpSession session = new MockHttpSession();
    session.setAttribute("user", userDetails);

    this.mockMvc
        .perform(
            post("/provider-switch")
                .session(session)
                .flashAttr("providerFirmFormData", providerFirmFormData))
        .andExpect(redirectedUrl("/home"));

    assertTrue(session.isInvalid());
    assertEquals(providerFirm1, userDetails.getProvider());
  }

  @Test
  void aFailedUserReloadAfterSwitchingProviderDoesNotLogTheLoginId() throws Exception {
    String loginId = "jane.doe@example.com";
    BaseProvider providerFirm1 = new BaseProvider().id(12345).name("providerFirm1");
    BaseProvider providerFirm2 = new BaseProvider().id(67890).name("providerFirm2");
    UserDetail userDetails =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId(loginId)
            .firms(List.of(providerFirm1, providerFirm2))
            .provider(providerFirm1)
            .functions(List.of("CA", "NOT"));
    ProviderFirmFormData providerFirmFormData = new ProviderFirmFormData();
    providerFirmFormData.setProviderFirmId(67890);
    when(userService.updateUserOptions(67890, loginId, "testUserType"))
        .thenReturn(Mono.just(new ClientTransactionResponse()));
    when(userService.getUserByLoginId(loginId))
        .thenReturn(Mono.error(new RuntimeException("User service unavailable")));

    try (var logs = new LogCapture(ProviderController.class)) {
      try {
        this.mockMvc.perform(
            post("/provider-switch")
                .sessionAttr("user", userDetails)
                .flashAttr("providerFirmFormData", providerFirmFormData));
      } catch (Exception expected) {
        // the switch is refused; only what was logged matters here
      }

      assertThat(logs.text())
          .contains(UserIdentifier.pseudonymise(loginId))
          .doesNotContain("jane.doe");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }
}
