package uk.gov.laa.ccms.caab.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.expression.AbstractSecurityExpressionHandler;
import org.springframework.security.access.expression.SecurityExpressionOperations;
import org.springframework.security.access.expression.SecurityExpressionRoot;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterInvocation;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.servlet.support.csrf.CsrfRequestDataValueProcessor;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.support.RequestContext;
import org.thymeleaf.TemplateSpec;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.config.UserRoleProvider;
import uk.gov.laa.ccms.caab.model.BaseNotificationAttachmentDetail;
import uk.gov.laa.ccms.caab.util.UserRoleUtil;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.Notification;
import uk.gov.laa.ccms.data.model.UserDetail;

/**
 * Renders a page through a real Thymeleaf engine with the Spring Security dialect, so the {@code
 * sec:authorize} checks against {@code @roles} and the layout's missing-roles message are exercised
 * against the user's granted authorities.
 */
@DisplayName("Privilege-restricted template rendering")
class PrivilegeTemplateRenderTest {

  private static SpringTemplateEngine engine;
  private static MockServletContext servletContext;
  private static GenericWebApplicationContext applicationContext;

  @BeforeAll
  static void setUp() {
    servletContext = new MockServletContext();
    applicationContext = new GenericWebApplicationContext(servletContext);
    applicationContext.registerBean("roles", UserRoleProvider.class);
    applicationContext.registerBean(FilterInvocationExpressionHandler.class);
    applicationContext.registerBean(
        "requestDataValueProcessor", CsrfRequestDataValueProcessor.class);
    applicationContext.refresh();
    servletContext.setAttribute(
        WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);

    final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
    resolver.setPrefix("templates/");
    resolver.setSuffix(".html");
    resolver.setTemplateMode(TemplateMode.HTML);
    resolver.setCharacterEncoding("UTF-8");

    final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    messageSource.setBasename("messages");
    messageSource.setDefaultEncoding("UTF-8");

    engine = new SpringTemplateEngine();
    engine.setTemplateResolver(resolver);
    engine.setTemplateEngineMessageSource(messageSource);
    engine.addDialect(new SpringSecurityDialect());
  }

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  private String renderHome(final String... authorities) {
    return renderHome(Map.of(), authorities);
  }

  private String renderHome(final Map<String, Object> extraVariables, final String... authorities) {
    return render(new TemplateSpec("home", TemplateMode.HTML), extraVariables, authorities);
  }

  private String render(
      TemplateSpec template, Map<String, Object> extraVariables, String... authorities) {
    SecurityContextHolder.getContext()
        .setAuthentication(new TestingAuthenticationToken("user", null, authorities));

    final JakartaServletWebApplication application =
        JakartaServletWebApplication.buildApplication(servletContext);
    MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
    request.setAttribute(
        CsrfToken.class.getName(), new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-csrf"));
    final IWebExchange exchange = application.buildExchange(request, new MockHttpServletResponse());

    final Map<String, Object> variables = new HashMap<>();
    variables.put(
        ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
        new ThymeleafEvaluationContext(applicationContext, new DefaultConversionService()));
    variables.put("cspNonce", "test-nonce");
    variables.put("userRoleUtil", new UserRoleUtil());
    variables.put(
        "user",
        new UserDetail()
            .functions(Arrays.asList(authorities))
            .provider(new BaseProvider().name("Test Provider"))
            .firms(List.of()));
    variables.put("showNotifications", true);
    variables.put("actionsMsg", "3 Outstanding Actions (none overdue)");
    variables.put("notificationsMsg", "View Notifications (2 outstanding)");

    variables.putAll(extraVariables);
    variables.put(
        "thymeleafRequestContext",
        new SpringWebMvcThymeleafRequestContext(new RequestContext(request, variables), request));

    return engine.process(template, new WebContext(exchange, Locale.UK, variables));
  }

  @ParameterizedTest
  @CsvSource({"EVID,true", "NOT,false"})
  void attachmentRemovalFormsAreAuthorisedPostsWithCsrf(String function, boolean permitted) {
    String html =
        render(
            new TemplateSpec(
                "notifications/provide-documents-or-evidence",
                Set.of("form[th:each]"),
                TemplateMode.HTML,
                null),
            Map.of(
                "notification",
                new Notification().notificationId("234"),
                "notificationAttachments",
                List.of(new BaseNotificationAttachmentDetail().id(31).status("Ready to Submit"))),
            function);
    if (permitted) {
      assertThat(html)
          .contains(
              "id=\"remove-attachment-31\"",
              "method=\"post\"",
              "action=\"/notifications/234/attachments/31/remove\"",
              "name=\"_csrf\"",
              "value=\"test-csrf\"");
    } else {
      assertThat(html).doesNotContain("<form");
    }
  }

  @Test
  @DisplayName("Actions render as links and buttons when the user holds their roles")
  void rendersActionsWhenAuthorised() {
    final String html = renderHome("YCA", "NOT", "CA", "PRNC");

    assertThat(html)
        .contains("id=\"new-application-link\"")
        .contains("href=\"/application/new\"")
        .contains("id=\"create-general-request-link\"")
        .contains("href=\"/notifications/search?notification_type=A\"")
        .contains("href=\"/notifications/search?notification_type=N\"")
        .doesNotContain("You cannot perform the following actions");
  }

  @Test
  @DisplayName("Missing roles hide buttons, reduce links to text and are listed in the layout")
  void restrictsActionsWhenUnauthorised() {
    final String html = renderHome("YCA");

    assertThat(html)
        .doesNotContain("new-application-link")
        .doesNotContain("create-general-request-link")
        .doesNotContain("notification_type=")
        .contains("<span>3 Outstanding Actions (none overdue)</span>")
        .contains("You cannot perform the following actions")
        .contains("view notifications, ")
        .contains("create applications, ")
        .contains("create general requests.");
  }

  @Test
  @DisplayName("Each restricted action is checked against its own role")
  void checksEachRoleIndependently() {
    final String html = renderHome("YCA", "NOT", "CA");

    assertThat(html)
        .contains("new-application-link")
        .contains("notification_type=A")
        .doesNotContain("create-general-request-link")
        .contains("create general requests.");
  }

  @Test
  @DisplayName("Header navigation items follow the user's granted authorities")
  void headerNavigationFollowsAuthorities() {
    assertThat(renderHome("YCA", "NOT"))
        .contains("href=\"/application/search?reset=true\"")
        .contains("href=\"/notifications/search?notification_type=all\"");
    assertThat(renderHome("CA"))
        .doesNotContain("/application/search")
        .doesNotContain("notification_type=all");
  }

  @Test
  void headerShowsAccountDetailsBesideSignOutAndServiceNameBeforeNavigation() {
    final String html = renderHome("YCA", "NOT");

    assertThat(html)
        .contains(
            ">Legal Aid Agency</a>",
            "aria-label=\"Service information\"",
            "aria-label=\"Menu\"",
            ">Menu</button>",
            ">Cases and applications</strong>",
            ">Actions and notifications</a>",
            ">Help</a>")
        .containsPattern(
            "(?s)<nav [^>]*aria-label=\"Account navigation\"[^>]*>.*?"
                + "Logged in as:</span>\\s*<span>user</span>\\s*</li>.*?"
                + "href=\"/logout\">Sign out</a>\\s*</li>\\s*</ul>\\s*</nav>")
        .containsPattern(
            "(?s)class=\"govuk-service-navigation__service-name\">\\s*"
                + "<a [^>]*href=\"/home\"\\s+aria-current=\"page\">"
                + "Client and Cost Management System</a>\\s*</span>\\s*<nav")
        .doesNotContainPattern("(?s)<a\\b[^>]*>\\s*Home\\s*</a>")
        .doesNotContain("switch-provider-link", "ccms-phase-banner-active");
  }

  @Test
  void headerStripShowsTheProviderWithoutAChangeLinkForUsersWithOneFirm() {
    assertThat(renderHome("YCA"))
        .containsOnlyOnce(">Test Provider</span>")
        .containsPattern(
            "(?s)ccms-header-strip__provider\".*?>Acting on behalf of:</span>.*?>Test Provider<")
        .doesNotContain("switch-provider-link", "ccms-phase-banner-active");
  }

  @Test
  void headerStripLinksToTheProviderSwitchOnHomeForUsersWithMultipleFirms() {
    assertThat(renderHome(Map.of("user", userWithTwoFirms()), "YCA"))
        .containsOnlyOnce("id=\"switch-provider-link\"")
        .containsPattern(
            "(?s)>Test Provider</span>\\s*<a id=\"switch-provider-link\"[^>]*"
                + "href=\"/provider-switch\">Change<span\\s+"
                + "class=\"govuk-visually-hidden\"> provider</span></a>");
  }

  @Test
  void headerStripShowsTheCaseAndProviderWithoutAChangeLinkAwayFromHome() {
    final var activeCase =
        ActiveCase.builder().client("Jane Example").caseReferenceNumber("300001234567").build();

    assertThat(renderHeader(Map.of("user", userWithTwoFirms(), "activeCase", activeCase)))
        .containsOnlyOnce("ccms-phase-banner-active")
        .containsSubsequence("Jane Example", "300001234567", "Test Provider")
        .doesNotContain("switch-provider-link");
  }

  @Test
  void headerStripIsHiddenWithoutAProviderOrActiveCase() {
    assertThat(renderHeader(Map.of("user", new UserDetail())))
        .contains("Sign out")
        .doesNotContain("ccms-header-strip");
  }

  private String renderHeader(final Map<String, Object> extraVariables) {
    return render(
        new TemplateSpec("partials/header", Set.of("header"), TemplateMode.HTML, null),
        extraVariables,
        "YCA");
  }

  private static UserDetail userWithTwoFirms() {
    final var provider = new BaseProvider().name("Test Provider");
    return new UserDetail()
        .functions(List.of("YCA"))
        .provider(provider)
        .firms(List.of(provider, new BaseProvider().name("Other Provider")));
  }

  @Test
  @DisplayName("A refused action shows the not-authorised error on the returned-to page")
  void showsNotAuthorisedError() {
    assertThat(renderHome(Map.of("notAuthorised", true), "YCA"))
        .contains("id=\"not-authorised-error\"")
        .contains("You are not authorised to perform this function.");
    assertThat(renderHome("YCA")).doesNotContain("not-authorised-error");
  }

  /** Stands in for the handler Spring Security's web configuration registers at runtime. */
  static class FilterInvocationExpressionHandler
      extends AbstractSecurityExpressionHandler<FilterInvocation> {

    @Override
    protected SecurityExpressionOperations createSecurityExpressionRoot(
        final Authentication authentication, final FilterInvocation invocation) {
      return new SecurityExpressionRoot<>(() -> authentication, invocation) {};
    }
  }
}
