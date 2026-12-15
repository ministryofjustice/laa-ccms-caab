package uk.gov.laa.ccms.caab.config;

import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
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
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfFilter;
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
  SecurityFilterChain configure(HttpSecurity http, RoutePolicyRegistry routePolicyRegistry)
      throws Exception {

    return http.authorizeHttpRequests(
            routeRules -> {
              authorisePublicRoutes(routeRules);
              routeRules.requestMatchers(routePolicyRegistry::contains).access(routePolicyRegistry);
              routeRules.anyRequest().denyAll();
            })
        .csrf(
            csrf ->
                csrf.ignoringRequestMatchers("/csp/report")
                    .withObjectPostProcessor(
                        new ObjectPostProcessor<CsrfFilter>() {
                          @Override
                          public <O extends CsrfFilter> O postProcess(O filter) {
                            filter.setAccessDeniedHandler(
                                new CsrfLoggingAccessDeniedHandler(securityEventLogger));
                            return filter;
                          }
                        }))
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

  @Bean
  static RoutePolicyRegistry routePolicyRegistry() {
    return RoutePolicyRegistry.load();
  }

  /** Permits static assets, probes, container error dispatches and deliberate public endpoints. */
  static void authorisePublicRoutes(
      AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry
          routeRules) {
    routeRules
        .dispatcherTypeMatchers(DispatcherType.ERROR)
        .permitAll()
        .requestMatchers(
            "/assets/**",
            "/ccms/**",
            "/govuk-dialect/**",
            "/favicon.ico",
            AUTHENTICATION_ERROR_PATH)
        .permitAll()
        .requestMatchers(
            HttpMethod.GET, "/actuator/prometheus", "/actuator/health", "/actuator/health/**")
        .permitAll() // Ensure Actuator endpoints are excluded
        .requestMatchers(HttpMethod.POST, "/csp/report")
        .permitAll();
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
