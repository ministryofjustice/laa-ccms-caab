package uk.gov.laa.ccms.caab.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.convert.ConversionService;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import uk.gov.laa.ccms.caab.bean.metric.PuiMetricService;
import uk.gov.laa.ccms.caab.security.CcmsUserIdentityResolver;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.UserService;

@SpringJUnitWebConfig(SecurityEventsEndToEndTest.Config.class)
@TestPropertySource(properties = "portal.logoutUrl=https://idp.example.test/logout")
class SecurityEventsEndToEndTest {

  @Autowired private WebApplicationContext context;
  @MockitoBean private UserService userService;
  @MockitoBean private PuiMetricService puiMetricService;
  @MockitoBean private CcmsUserIdentityResolver ccmsUserIdentityResolver;

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private final Logger eventLogger = (Logger) LoggerFactory.getLogger(SecurityEventLogger.class);
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    uk.gov.laa.ccms.caab.logging.RequestRoute.registerKnownSegments(
        java.util.Set.of("case", "overview"));
    appender.start();
    eventLogger.addAppender(appender);
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @AfterEach
  void tearDown() {
    uk.gov.laa.ccms.caab.logging.RequestRoute.clearKnownSegments();
    eventLogger.detachAppender(appender);
  }

  @Test
  void securityHeadersDependOnTransport() throws Exception {
    var secure =
        mockMvc
            .perform(get("/home").secure(true).with(user("jane").authorities()))
            .andReturn()
            .getResponse();
    assertThat(secure.getHeader("Strict-Transport-Security"))
        .isEqualTo("max-age=31536000 ; includeSubDomains");
    assertThat(secure.getHeader("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
    assertThat(secure.getHeader("Permissions-Policy"))
        .isEqualTo("camera=(), microphone=(), geolocation=(), payment=(), usb=()");
    assertThat(secure.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
    var insecure =
        mockMvc.perform(get("/home").with(user("jane").authorities())).andReturn().getResponse();
    assertThat(insecure.getHeader("Strict-Transport-Security")).isNull();
  }

  @Test
  void aRouteTheUserLacksTheFunctionForIsRefusedAndLoggedAsADenial() throws Exception {
    // A refused page load is returned to a page the user may see, as the legacy PUI does, so the
    // refusal shows as a redirect rather than a 403.
    MvcResult refused =
        mockMvc.perform(get("/case/overview").with(user("jane").authorities())).andReturn();

    assertThat(refused.getResponse().getStatus()).isEqualTo(302);
    assertThat(refused.getResponse().getRedirectedUrl()).isEqualTo("/home");
    assertThat(eventTypes()).contains("AUTHORIZATION_DENIED");
    assertThat(keyValue("AUTHORIZATION_DENIED", "event_detail")).isEqualTo("GET /case/overview");
    assertThat(keyValue("AUTHORIZATION_DENIED", "missing_functions")).isEqualTo("[VC]");
    org.mockito.Mockito.verify(puiMetricService)
        .incrementSecurityEvents("AUTHORIZATION_DENIED", "DENIED");
  }

  @Test
  void aRequestNotSignedInIsSentToSignInWithoutADenial() throws Exception {
    MvcResult result = mockMvc.perform(get("/home")).andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(302);
    assertThat(eventTypes()).doesNotContain("AUTHORIZATION_DENIED");
    org.mockito.Mockito.verify(puiMetricService, org.mockito.Mockito.never())
        .incrementSecurityEvents("AUTHORIZATION_DENIED", "DENIED");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"submit", "discharge"})
  void outcomeSubmissionRoutesRequireSubmitOutcomeAndCsrf(String destination) throws Exception {
    final String path = "/case/outcome-and-awards/" + destination;
    final var csrf =
        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
            .csrf();
    // An outcome is submitted from an open case, so VC is held alongside SUBOUT and POD.
    final var submitter =
        user("jane")
            .authorities(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("VC"),
                new org.springframework.security.core.authority.SimpleGrantedAuthority("SUBOUT"),
                new org.springframework.security.core.authority.SimpleGrantedAuthority("POD"));
    // A refused page load is returned to a page the user may see, so it redirects.
    mockMvc
        .perform(post(path).with(user("jane").authorities()).with(csrf))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl(
                "/home"));
    mockMvc
        .perform(
            post(path)
                .with(submitter)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.csrf()
                        .useInvalidToken()))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                .isForbidden());
    // This harness has no controller: reaching 404 proves the security chain allowed the request.
    mockMvc
        .perform(post(path).with(submitter).with(csrf))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                .isNotFound());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "submit, SUBOUT, 302",
    "submit, SUBOUT PO, 404",
    "submit, POD, 302",
    "submit, VO, 302",
    "submit, SUBOUT POD, 404",
    "discharge, SUBOUT, 302",
    "discharge, SUBOUT PO, 302",
    "discharge, POD, 302",
    "discharge, VO, 302",
    "discharge, SUBOUT POD, 404"
  })
  void outcomeJourneyEnforcesLegacyPermissionsForGetAndPost(
      String destination, String functions, int expectedStatus) throws Exception {
    // Outcome pages are reached from an open case, so every user here holds VC; the outcome flow
    // also needs PO or POD. A refused page load redirects (302) rather than returning a 403.
    final var authorities =
        java.util.stream.Stream.concat(
                java.util.stream.Stream.of("VC"), java.util.Arrays.stream(functions.split(" ")))
            .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new)
            .toList();
    final String path = "/case/outcome-and-awards/" + destination;
    final var csrf =
        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
            .csrf();
    mockMvc
        .perform(get(path).with(user("jane").authorities(authorities)).with(csrf))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                .is("submit".equals(destination) ? 302 : expectedStatus));
    mockMvc
        .perform(post(path).with(user("jane").authorities(authorities)).with(csrf))
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                .is(expectedStatus));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "/notifications/234/attachments/567/download,ATT,false",
    "/notifications/234/attachments/567/download,UPLOAD_EVIDENCE,true",
    "/notifications/234/attachments/567/download,,true",
    "/notifications/234/attachments/31/downloadDraft,UPLOAD_EVIDENCE,false",
    "/notifications/234/attachments/31/downloadDraft,ATT,true",
    "/notifications/234/attachments/31/downloadDraft,,true"
  })
  void theNotificationDownloadRoutesNeedTheirOwnFunction(
      String path, String function, boolean refused) throws Exception {
    // Every notification page also needs NOT, which opens the notification.
    var authorities = new java.util.ArrayList<org.springframework.security.core.GrantedAuthority>();
    authorities.add(
        new org.springframework.security.core.authority.SimpleGrantedAuthority(
            uk.gov.laa.ccms.caab.config.UserRole.VIEW_NOTIFICATIONS.getCode()));
    if (function != null) {
      authorities.add(
          new org.springframework.security.core.authority.SimpleGrantedAuthority(
              uk.gov.laa.ccms.caab.config.UserRole.valueOf(
                      "ATT".equals(function) ? "VIEW_NOTIFICATION_ATTACHMENT" : function)
                  .getCode()));
    }

    MvcResult result =
        mockMvc.perform(get(path).with(user("jane").authorities(authorities))).andReturn();

    // A refused page load is returned to a page the user may see rather than given a 403.
    if (refused) {
      assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/home");
    } else {
      assertThat(result.getResponse().getRedirectedUrl()).isNotEqualTo("/home");
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {
        "/notifications/234/attachments/567/download",
        "/notifications/234/attachments/31/downloadDraft"
      })
  void aHeadRequestToTheDownloadRoutesIsRefusedLikeAGetWithoutTheFunction(String path)
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head(path)
                    .with(user("jane").authorities()))
            .andReturn();

    assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/home");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "GET,valid",
    "HEAD,valid",
    "POST,missing",
    "POST,invalid"
  })
  void attachmentRemovalRefusesReadMethodsAndInvalidCsrf(String method, String token)
      throws Exception {
    var request =
        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(
                org.springframework.http.HttpMethod.valueOf(method),
                "/notifications/234/attachments/567/remove")
            .header("Sec-Fetch-Mode", "cors")
            .with(
                user("user")
                    .authorities(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                            "NOT"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority(
                            "EVID")));
    if ("valid".equals(token)) {
      request.with(
          org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
              .csrf());
    } else if ("invalid".equals(token)) {
      request.with(
          org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
              .csrf()
              .useInvalidToken());
    }
    assertThat(mockMvc.perform(request).andReturn().getResponse().getStatus()).isEqualTo(403);
    assertThat(eventTypes())
        .contains("POST".equals(method) ? "CSRF_REJECTED" : "AUTHORIZATION_DENIED");
  }

  @Test
  void aCallbackWithoutAnAuthorizationRequestIsLoggedAsAFailedSignIn() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/login/oauth2/code/silas-identity")
                    .param("code", "an-opaque-authorization-code")
                    .param("state", "a-state-value"))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(302);
    assertThat(result.getResponse().getRedirectedUrl()).endsWith("/authentication-error");
    assertThat(eventTypes()).contains("AUTHENTICATION_FAILURE");
    assertOnlyAnErrorCodeWasLogged("an-opaque-authorization-code");
    org.mockito.Mockito.verify(puiMetricService)
        .incrementSecurityEvents("AUTHENTICATION_FAILURE", "FAILURE");
  }

  private void assertOnlyAnErrorCodeWasLogged(String payloadFragment) {
    ILoggingEvent event =
        appender.list.stream()
            .filter(
                e ->
                    e.getKeyValuePairs().stream()
                        .anyMatch(kv -> kv.value.equals("AUTHENTICATION_FAILURE")))
            .findFirst()
            .orElseThrow();
    String detail =
        event.getKeyValuePairs().stream()
            .filter(kv -> kv.key.equals("event_detail"))
            .map(kv -> String.valueOf(kv.value))
            .findFirst()
            .orElseThrow();
    assertThat(detail).matches("[a-z_]+");
    assertThat(event.getFormattedMessage()).doesNotContain(payloadFragment);
    assertThat(detail).doesNotContain(payloadFragment);
  }

  @Test
  void aCsrfRejectionOfASignedInUserIsLoggedWithThatUser() throws Exception {
    int status =
        mockMvc
            .perform(
                post("/case/overview")
                    .with(user("jane").authorities())
                    .with(
                        org.springframework.security.test.web.servlet.request
                            .SecurityMockMvcRequestPostProcessors.csrf()
                            .useInvalidToken()))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(status).isEqualTo(403);
    ILoggingEvent event =
        appender.list.stream()
            .filter(
                e -> e.getKeyValuePairs().stream().anyMatch(kv -> kv.value.equals("CSRF_REJECTED")))
            .findFirst()
            .orElseThrow();
    assertThat(event.getMDCPropertyMap().get("user_id"))
        .isEqualTo(uk.gov.laa.ccms.caab.logging.UserIdentifier.pseudonymise("jane"));
  }

  @Test
  void unlistedRoutesAreDeniedByDefaultAndErrorAndLogoutRemainFunctional() throws Exception {
    var allFunctions =
        java.util.Arrays.stream(UserRole.values())
            .map(
                role ->
                    new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        role.getCode()))
            .toList();
    final var csrf =
        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
            .csrf();

    // Even with every user function, an unmapped path or unmapped method is denied and logged.
    MvcResult unlistedGet =
        mockMvc
            .perform(get("/unlisted-future-endpoint").with(user("jane").authorities(allFunctions)))
            .andReturn();
    assertThat(unlistedGet.getResponse().getStatus()).isEqualTo(302);
    assertThat(unlistedGet.getResponse().getRedirectedUrl()).isEqualTo("/home");
    assertThat(eventTypes()).contains("AUTHORIZATION_DENIED");

    MvcResult unlistedPost =
        mockMvc
            .perform(
                post("/unlisted-future-endpoint")
                    .header("Sec-Fetch-Mode", "cors")
                    .with(user("jane").authorities(allFunctions))
                    .with(csrf))
            .andReturn();
    assertThat(unlistedPost.getResponse().getStatus()).isEqualTo(403);

    // Unauthenticated probes redirect to sign-in without distinguishing existing vs unlisted paths.
    assertThat(
            mockMvc.perform(get("/unlisted-future-endpoint")).andReturn().getResponse().getStatus())
        .isEqualTo(302);

    // Direct external GET /error is denied, while internal servlet ERROR dispatches are permitted.
    assertThat(
            mockMvc
                .perform(
                    get("/error")
                        .header("Sec-Fetch-Mode", "cors")
                        .with(user("jane").authorities(allFunctions)))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(403);
    assertThat(
            mockMvc
                .perform(
                    get("/error")
                        .with(
                            req -> {
                              req.setDispatcherType(jakarta.servlet.DispatcherType.ERROR);
                              return req;
                            })
                        .with(user("jane").authorities()))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(404);

    // Sign-out confirmation (GET /logout), sign-out submission (POST /logout), and bare context
    // root (GET /civil) remain reachable, while POST /civil is denied.
    assertThat(
            mockMvc
                .perform(get("/civil").contextPath("/civil").with(user("jane").authorities()))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(404);
    assertThat(
            mockMvc
                .perform(
                    post("/civil")
                        .contextPath("/civil")
                        .header("Sec-Fetch-Mode", "cors")
                        .with(user("jane").authorities(allFunctions))
                        .with(csrf))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(403);
    assertThat(
            mockMvc
                .perform(get("/logout").with(user("jane").authorities()))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(200);
    MvcResult logoutPost =
        mockMvc.perform(post("/logout").with(user("jane").authorities()).with(csrf)).andReturn();
    assertThat(logoutPost.getResponse().getStatus()).isEqualTo(302);
  }

  private String keyValue(String eventType, String key) {
    return appender.list.stream()
        .filter(
            e ->
                e.getKeyValuePairs().stream()
                    .anyMatch(kv -> kv.key.equals("event_type") && kv.value.equals(eventType)))
        .flatMap(e -> e.getKeyValuePairs().stream())
        .filter(kv -> kv.key.equals(key))
        .map(kv -> String.valueOf(kv.value))
        .findFirst()
        .orElse(null);
  }

  private List<String> eventTypes() {
    return appender.list.stream()
        .flatMap(e -> e.getKeyValuePairs().stream())
        .filter(kv -> kv.key.equals("event_type"))
        .map(kv -> String.valueOf(kv.value))
        .collect(Collectors.toList());
  }

  @Configuration
  @EnableWebMvc
  @EnableWebSecurity
  @Import({
    SecurityConfiguration.class,
    AuthorizationEventsConfiguration.class,
    AuthenticationEventsConfiguration.class,
    SecurityEventLogger.class
  })
  static class Config {

    /** Boot registers this at runtime; the slim test context needs it for Duration binding. */
    @Bean
    static ConversionService conversionService() {
      return ApplicationConversionService.getSharedInstance();
    }

    @Bean
    ClientRegistrationRepository clientRegistrationRepository() {
      return new InMemoryClientRegistrationRepository(
          ClientRegistration.withRegistrationId("silas-identity")
              .clientId("caab")
              .clientSecret("secret")
              .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
              .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
              .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
              .scope("openid")
              .authorizationUri("https://idp.example.test/authorize")
              .tokenUri("https://idp.example.test/token")
              .jwkSetUri("https://idp.example.test/keys")
              .issuerUri("https://idp.example.test")
              .userNameAttributeName("sub")
              .build());
    }
  }
}
