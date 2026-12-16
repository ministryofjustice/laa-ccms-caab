package uk.gov.laa.ccms.caab.config;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AllAuthoritiesAuthorizationManager;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.session.SimpleRedirectInvalidSessionStrategy;
import uk.gov.laa.ccms.caab.logging.UserContextFilter;
import uk.gov.laa.ccms.caab.security.AbsoluteSessionTimeoutFilter;
import uk.gov.laa.ccms.caab.security.CcmsOidcUser;
import uk.gov.laa.ccms.caab.security.CcmsUserIdentityResolver;
import uk.gov.laa.ccms.caab.security.CcmsUserResolutionException;
import uk.gov.laa.ccms.caab.security.CspNonceFilter;
import uk.gov.laa.ccms.caab.security.CsrfLoggingAccessDeniedHandler;
import uk.gov.laa.ccms.caab.security.IdentityProviderLogoutHandler;
import uk.gov.laa.ccms.caab.security.NotAuthorisedAccessDeniedHandler;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.security.SessionStartRecordingSuccessHandler;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Configuration class for customizing Spring Security settings. */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class SecurityConfiguration {

  /** Where a user is sent when EntraID authenticates them but CCMS will not admit them. */
  static final String AUTHENTICATION_ERROR_PATH = "/authentication-error";

  @Value("${portal.logoutUrl}")
  private String logoutUrl;

  @Value("${laa.ccms.session.absolute-timeout:12h}")
  private Duration absoluteSessionTimeout;

  @Value("${csp.report-enabled:true}")
  private boolean cspReportEnabled;

  @Value("${csp.report-only:false}")
  private boolean cspReportOnly;

  @Value("${csp.upgrade-insecure-requests:true}")
  private boolean cspUpgradeInsecureRequests;

  @Value("${laa.ccms.oracle-web-determination-server.url:}")
  private String owdUrl;

  private final UserService userService;

  private final CcmsUserIdentityResolver ccmsUserIdentityResolver;
  private final SecurityEventLogger securityEventLogger;

  /**
   * Configures Spring Security filters and settings, along with endpoint restrictions based on
   * granted user authorities (actions).
   *
   * @param http The HttpSecurity instance to be configured.
   * @return A SecurityFilterChain instance with configured security settings.
   * @throws Exception If an error occurs during configuration.
   */
  @Bean
  SecurityFilterChain configure(HttpSecurity http) throws Exception {

    return http.authorizeHttpRequests(
            authorize -> {
              authorize
                  .requestMatchers(
                      "/assets/**",
                      "/ccms/**",
                      "/govuk-dialect/**",
                      "/favicon.ico",
                      AUTHENTICATION_ERROR_PATH)
                  .permitAll()
                  .requestMatchers(HttpMethod.GET, "/actuator/prometheus", "/actuator/health/**")
                  .permitAll() // Ensure Actuator endpoints are excluded
                  .requestMatchers(HttpMethod.POST, "/csp/report")
                  .permitAll();
              authorizeUserFunctions(authorize);
              authorize.anyRequest().authenticated();
            })
        .csrf(csrf -> csrf.ignoringRequestMatchers("/csp/report"))
        .exceptionHandling(
            exceptions ->
                exceptions.accessDeniedHandler(
                    new NotAuthorisedAccessDeniedHandler(
                        new CsrfLoggingAccessDeniedHandler(securityEventLogger))))
        .headers(
            headers ->
                headers
                    .frameOptions(frameOptions -> frameOptions.sameOrigin())
                    .httpStrictTransportSecurity(
                        hsts -> hsts.maxAgeInSeconds(31536000).includeSubDomains(true))
                    .referrerPolicy(
                        referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                    .permissionsPolicyHeader(
                        permissions ->
                            permissions.policy(
                                "camera=(), microphone=(), geolocation=(), payment=(), usb=()")))
        .addFilterBefore(
            new CspNonceFilter(cspReportEnabled, cspReportOnly, cspUpgradeInsecureRequests, owdUrl),
            BasicAuthenticationFilter.class)
        .addFilterBefore(
            new AbsoluteSessionTimeoutFilter(absoluteSessionTimeout, "/home"),
            AuthorizationFilter.class)
        .addFilterAfter(new UserContextFilter(), SecurityContextHolderFilter.class)
        .sessionManagement(
            sessionManagement ->
                sessionManagement.invalidSessionStrategy(
                    new SimpleRedirectInvalidSessionStrategy("/home")))
        .logout(
            logout ->
                logout.addLogoutHandler(
                    new IdentityProviderLogoutHandler(logoutUrl, securityEventLogger)))
        .oauth2Login(
            oauth2 ->
                oauth2
                    .userInfoEndpoint(userInfo -> userInfo.oidcUserService(oidcUserService()))
                    .successHandler(new SessionStartRecordingSuccessHandler())
                    .failureHandler(authenticationFailureHandler()))
        .build();
  }

  /**
   * Restricts each action to the users who hold its function, matching the actions the legacy PUI
   * checks. The first matching rule applies, so specific paths come before the prefixes they sit
   * under.
   *
   * @param authorize the request authorisation registry to add the rules to.
   */
  static void authorizeUserFunctions(
      AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry
          authorize) {
    authorize
        .requestMatchers(
            "/general-provider-requests/**",
            "/application/submit-general-provider-request/confirmed")
        .hasAuthority(UserRole.CREATE_GENERAL_REQUEST.getCode())
        // A case query is raised from an open case.
        .requestMatchers(
            "/case-provider-requests/**", "/application/submit-case-provider-request/confirmed")
        .access(caseAction(UserRole.SUBMIT_CASE_QUERY))
        // Registering a client is a step in creating an application.
        .requestMatchers(HttpMethod.POST, "/application/client/details/summary")
        .access(allFunctions(UserRole.CREATE_APPLICATION, UserRole.SUBMIT_REGISTER_CLIENT))
        .requestMatchers(
            "/application/new",
            "/application/office",
            "/application/category-of-law",
            "/application/application-type",
            "/application/delegated-functions",
            "/application/copy-case/**",
            "/application/client/**",
            "/application/client-create/**",
            "/application/agreement/**")
        .hasAuthority(UserRole.CREATE_APPLICATION.getCode())
        .requestMatchers("/application/search", "/application/search/**")
        .hasAuthority(UserRole.VIEW_CASES_AND_APPLICATIONS.getCode())
        .requestMatchers("/application/proceedings/add/**")
        .hasAuthority(UserRole.ADD_PROCEEDING.getCode())
        .requestMatchers("/application/proceedings/*/remove")
        .hasAuthority(UserRole.DELETE_PROCEEDING.getCode())
        .requestMatchers("/application/proceedings/*/summary", "/application/proceedings/edit/**")
        .hasAuthority(UserRole.VIEW_PROCEEDING.getCode())
        // Scope limitations are edited inside both the add and the edit proceeding flows, which
        // share these URLs.
        .requestMatchers("/application/proceedings/scope-limitations/**")
        .access(anyFunction(UserRole.ADD_PROCEEDING, UserRole.VIEW_PROCEEDING))
        .requestMatchers(HttpMethod.POST, "/application/sections/client/details/summary")
        .hasAuthority(UserRole.SUBMIT_UPDATE_CLIENT.getCode())
        .requestMatchers(HttpMethod.POST, "/application/sections")
        .hasAuthority(UserRole.SUBMIT_APPLICATION.getCode())
        .requestMatchers(
            "/application/validate", "/application/submit/summary", "/application/declaration")
        .hasAuthority(UserRole.SUBMIT_APPLICATION.getCode())
        // An amendment is made to an open case, so every amendment route needs VC. The pages
        // reached from the amendment summary are the Amend Case flow, so they also need AC; the
        // quick edits and submission pages under /amendments are opened by other actions.
        .requestMatchers("/amendments/proceedings/add/**")
        .access(caseAction(UserRole.AMEND_CASE, UserRole.ADD_PROCEEDING))
        .requestMatchers("/amendments/proceedings/*/remove")
        .access(caseAction(UserRole.AMEND_CASE, UserRole.DELETE_PROCEEDING))
        .requestMatchers("/amendments/proceedings/*/summary", "/amendments/proceedings/edit/**")
        .access(caseAction(UserRole.AMEND_CASE, UserRole.VIEW_PROCEEDING))
        .requestMatchers("/amendments/proceedings/scope-limitations/**")
        .access(
            AuthorizationManagers.allOf(
                caseAction(UserRole.AMEND_CASE),
                anyFunction(UserRole.ADD_PROCEEDING, UserRole.VIEW_PROCEEDING)))
        .requestMatchers(
            "/amendments/proceedings/**",
            "/amendments/proceedings-and-costs",
            "/amendments/case-costs",
            "/amendments/prior-authorities/**",
            "/amendments/sections/opponents/**",
            "/amendments/sections/linked-cases/**",
            "/amendments/sections/evidence",
            "/amendments/evidence/**",
            "/amendments/assessments/*/remove")
        .access(caseAction(UserRole.AMEND_CASE))
        // Submitting an amended client is the end of the amend client flow, which needs CD.
        .requestMatchers(HttpMethod.POST, "/amendments/sections/client/details/summary")
        .access(caseAction(UserRole.VIEW_CLIENT_DETAILS, UserRole.SUBMIT_UPDATE_CLIENT))
        .requestMatchers(HttpMethod.POST, "/amendments/summary")
        .access(caseAction(UserRole.SUBMIT_AMENDMENT))
        .requestMatchers("/amendments/validate", "/amendments/submit/summary")
        .access(caseAction(UserRole.SUBMIT_AMENDMENT))
        .requestMatchers(
            "/amendments/new",
            "/amendments/application-type",
            "/amendments/delegated-functions",
            "/amendments/create",
            "/amendments/edit-delegated-functions",
            "/amendments/summary")
        .access(caseAction(UserRole.AMEND_CASE))
        .requestMatchers("/amendments/sections/client/details/**", "/amendments/client-update/**")
        .access(caseAction(UserRole.VIEW_CLIENT_DETAILS))
        // An outcome submission's progress, confirmation and failure pages are its final steps.
        .requestMatchers("/application/submit-case/outcome", "/application/submit-case/outcome/**")
        .denyAll()
        .requestMatchers("/amendments/submit-case/outcome", "/amendments/submit-case/outcome/**")
        .access(outcomeAction(UserRole.SUBMIT_CASE_OUTCOME))
        // The cost limit and means reassessment quick edits are also made to an open case.
        .requestMatchers(
            "/amendments/**",
            "/allocate-cost-limit",
            "/allocate-cost-limit/**",
            "/means-reassessment",
            "/means-reassessment/**")
        .access(caseAction())
        // Every notification page is reached by opening the notification, which needs NOT.
        .requestMatchers(
            "/notifications/*/attachments/*/retrieve",
            "/notifications/*/attachments/*/retrieveCoverSheet",
            "/notifications/*/attachments/*/download")
        .access(notificationAction(UserRole.VIEW_NOTIFICATION_ATTACHMENT))
        // Submitting documents is the end of the provide documents flow, which needs EVID.
        .requestMatchers(HttpMethod.POST, "/notifications/*/provide-documents-or-evidence")
        .access(notificationAction(UserRole.UPLOAD_EVIDENCE, UserRole.SUBMIT_DOCUMENT_UPLOAD))
        .requestMatchers(
            "/notifications/*/provide-documents-or-evidence",
            "/notifications/*/attachments/**",
            "/application/notification-attachments/confirmed")
        .access(notificationAction(UserRole.UPLOAD_EVIDENCE))
        // Searching a case's notifications is an action on the open case.
        .requestMatchers("/notifications/case-search")
        .access(notificationAction(UserRole.VIEW_CASE_DETAILS))
        .requestMatchers(HttpMethod.POST, "/notifications/search")
        .access(notificationAction())
        .requestMatchers(HttpMethod.POST, "/notifications/*")
        .access(notificationAction(UserRole.SUBMIT_NOTIFICATION))
        .requestMatchers("/notifications", "/notifications/**")
        .access(notificationAction())
        // Opening a case puts it in the session: a draft goes to its sections, a submitted case
        // to the case overview. Users reach it from case search or a notification's case link.
        .requestMatchers("/application/*/view")
        .access(anyFunction(UserRole.VIEW_CASES_AND_APPLICATIONS, UserRole.VIEW_CASE_DETAILS))
        // Every case page is reached by opening the case, which the legacy PUI checks, so each
        // case action needs VC as well as its own function.
        .requestMatchers("/case/details/proceeding/*")
        .access(caseAction(UserRole.VIEW_PROCEEDING))
        // Billing actions are reached from the case's billing page, which needs CB, and a
        // payment on account or bill is submitted from inside the flow that creates it.
        .requestMatchers(
            "/case/billing/poa/submit",
            "/case/billing/poa/declaration",
            "/case/billing/poa/confirmation")
        .access(
            caseAction(
                UserRole.VIEW_CASE_BILL,
                UserRole.CREATE_PAYMENT_ON_ACCOUNT,
                UserRole.SUBMIT_PAYMENT_ON_ACCOUNT))
        // Creating and deleting a payment on account both need the POA function, as
        // they do in the legacy PUI.
        .requestMatchers("/case/billing/poa", "/case/billing/poa/**")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.CREATE_PAYMENT_ON_ACCOUNT))
        // Submitting and deleting a bill are separate permissions from creating one in
        // the legacy PUI, which gates them on the subbill and delete-bill functions.
        // The bill rules are exact paths, not a prefix, so every route that submits
        // a bill has to be listed - "/case/billing/bill" alone does not cover them.
        .requestMatchers(
            "/case/billing/bill/submit",
            "/case/billing/bill/declaration",
            "/case/billing/bill/confirmation")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.CREATE_BILL, UserRole.SUBMIT_BILL))
        .requestMatchers("/case/billing/bill/remove")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.DELETE_BILL))
        // Copying creates a bill, and the summary reports on the one being created, so
        // both take the create permission.
        .requestMatchers("/case/billing/bill/copy", "/case/billing/bill/summary")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.CREATE_BILL))
        .requestMatchers("/case/billing/bill")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.CREATE_BILL))
        .requestMatchers("/case/billing/undertaking")
        .access(caseAction(UserRole.VIEW_CASE_BILL, UserRole.ENTER_UNDERTAKING))
        .requestMatchers("/case/billing")
        .access(caseAction(UserRole.VIEW_CASE_BILL))
        // Submitting an outcome needs SUBOUT; its discharge page also needs POD, as in the legacy
        // PUI.
        .requestMatchers("/case/outcome-and-awards/discharge")
        .access(outcomeAction(UserRole.SUBMIT_CASE_OUTCOME, UserRole.REQUEST_CASE_DISCHARGE))
        // The summary, declaration and submission progress pages all lead to sending the outcome
        // to EBS, so each needs SUBOUT.
        .requestMatchers(
            "/case/outcome-and-awards/submit",
            "/case/outcome-and-awards/summary",
            "/case/outcome-and-awards/summary/**",
            "/case/outcome-and-awards/declaration")
        .access(outcomeAction(UserRole.SUBMIT_CASE_OUTCOME))
        .requestMatchers("/case/outcome-and-awards/proceeding/*/outcome/clear")
        .access(outcomeAction(UserRole.CLEAR_OUTCOME))
        .requestMatchers("/case/outcome-and-awards/proceeding/*/outcome/**")
        .access(outcomeAction(UserRole.UPDATE_PROCEEDING_OUTCOME))
        .requestMatchers("/case/outcome-and-awards", "/case/outcome-and-awards/**")
        .access(outcomeAction())
        // Viewing a case's submitted outcome is the separate VO function, not recording one.
        .requestMatchers("/case/view-outcome")
        .access(caseAction(UserRole.VIEW_OUTCOME))
        // Abandoning an amendment, and editing its general details, are part of Amend Case.
        .requestMatchers("/case/amendment/**")
        .access(caseAction(UserRole.AMEND_CASE))
        .requestMatchers("/case/**")
        .access(caseAction());
  }

  /** Requires every one of the given functions. */
  private static AuthorizationManager<RequestAuthorizationContext> allFunctions(UserRole... roles) {
    return AllAuthoritiesAuthorizationManager.hasAllAuthorities(
        Arrays.stream(roles).map(UserRole::getCode).toList());
  }

  /** Requires at least one of the given functions. */
  private static AuthorizationManager<RequestAuthorizationContext> anyFunction(UserRole... roles) {
    return AuthorityAuthorizationManager.hasAnyAuthority(
        Arrays.stream(roles).map(UserRole::getCode).toArray(String[]::new));
  }

  /** Requires VC, to be in a case, and every one of the given functions. */
  private static AuthorizationManager<RequestAuthorizationContext> caseAction(UserRole... roles) {
    return allFunctions(withFunction(UserRole.VIEW_CASE_DETAILS, roles));
  }

  /** Requires NOT, to be in a notification, and every one of the given functions. */
  private static AuthorizationManager<RequestAuthorizationContext> notificationAction(
      UserRole... roles) {
    return allFunctions(withFunction(UserRole.VIEW_NOTIFICATIONS, roles));
  }

  /**
   * Requires a case action that is part of recording an outcome, which the legacy PUI allows with
   * either outcome function.
   */
  private static AuthorizationManager<RequestAuthorizationContext> outcomeAction(
      UserRole... roles) {
    return AuthorizationManagers.allOf(
        caseAction(roles), anyFunction(UserRole.RECORD_OUTCOME, UserRole.REQUEST_CASE_DISCHARGE));
  }

  private static UserRole[] withFunction(UserRole first, UserRole... rest) {
    return Stream.concat(Stream.of(first), Arrays.stream(rest)).toArray(UserRole[]::new);
  }

  /**
   * Creates a custom {@link OAuth2UserService} for processing the OIDC ID token / userinfo response
   * returned by EntraID.
   *
   * <p>EntraID authenticates a user as an email address, which is not a CCMS username, so the
   * identity it returns is first resolved to the CCMS user behind it. Everything the application
   * does afterwards - the functions that gate each route, the user details on the model and
   * session, every EBS and SOA call made on the user's behalf - is done as that CCMS user.
   *
   * @return An OAuth2UserService for loading an authenticated OidcUser.
   */
  @Bean
  OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService() {
    OidcUserService delegate = new OidcUserService();
    return userRequest -> {
      OidcUser oidcUser = delegate.loadUser(userRequest);

      String ccmsLoginId = ccmsUserIdentityResolver.resolveCcmsLoginId(oidcUser);

      List<String> groups = oidcUser.getClaimAsStringList("groups");
      Set<GrantedAuthority> authorities = new HashSet<>();
      if (groups != null) {
        groups.stream().map(SimpleGrantedAuthority::new).forEach(authorities::add);
      } else {
        authorities.addAll(oidcUser.getAuthorities());
      }

      Collection<? extends GrantedAuthority> userFunctions = getUserFunctions(ccmsLoginId);
      authorities.addAll(userFunctions);
      securityEventLogger.permissionsLoaded(
          ccmsLoginId, userFunctions.stream().map(GrantedAuthority::getAuthority).toList());

      return new CcmsOidcUser(oidcUser, ccmsLoginId, authorities);
    };
  }

  /**
   * Sends a user EntraID authenticated but CCMS would not admit to the authentication error page,
   * leaving them unauthenticated.
   *
   * @return An AuthenticationFailureHandler that reports the failure and denies access.
   */
  @Bean
  AuthenticationFailureHandler authenticationFailureHandler() {
    return (request, response, exception) -> {
      log.error("EntraID authentication failed: {}", exception.getClass().getSimpleName());
      securityEventLogger.authenticationFailed(exception);
      response.sendRedirect(request.getContextPath() + AUTHENTICATION_ERROR_PATH);
    };
  }

  /**
   * The functions the CCMS user holds, which gate what they can reach in the application.
   *
   * @param loginId the CCMS username the EntraID identity resolved to.
   * @return the user's functions as granted authorities.
   */
  private Collection<? extends GrantedAuthority> getUserFunctions(String loginId) {
    final Optional<UserDetail> user;
    try {
      user = userService.getUserByLoginId(loginId).blockOptional();
    } catch (RuntimeException e) {
      // Spring's login filter only acts on an AuthenticationException.
      throw new CcmsUserResolutionException(
          "Unable to reach EBS to retrieve CCMS user [%s] - access denied".formatted(loginId), e);
    }

    List<String> functions =
        user.map(details -> Optional.ofNullable(details.getFunctions()).orElseGet(List::of))
            .orElseThrow(
                () ->
                    new CcmsUserResolutionException(
                        "Unable to retrieve CCMS user [%s] from EBS - access denied"
                            .formatted(loginId)));

    return functions.stream().map(SimpleGrantedAuthority::new).toList();
  }
}
