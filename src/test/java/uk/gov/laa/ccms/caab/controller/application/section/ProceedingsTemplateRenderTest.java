package uk.gov.laa.ccms.caab.controller.application.section;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFlowFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataMatterTypeDetails;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.model.BooleanDisplayValue;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.data.model.MatterTypeLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.springboot.dialect.GovUkDialect;

@DisplayName("Proceedings template render tests")
class ProceedingsTemplateRenderTest {

  private static SpringTemplateEngine engine;

  @BeforeAll
  static void setUpEngine() {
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
    engine.addDialect(new GovUkDialect());
  }

  @Test
  @DisplayName("Proceedings confirm renders read-only delegated function checkboxes for SUBDP")
  void proceedingsConfirmRendersReadonlyDelegatedFunctionCheckboxesForSubdp() {
    final String html =
        render(
            "application/proceedings-confirm",
            Map.of(
                "caseContext",
                CaseContext.APPLICATION,
                "proceedingFlow",
                proceedingFlow(),
                "scopeLimitations",
                List.of(
                    scopeLimitation(1, "Emergency scope", "Emergency wording", true),
                    scopeLimitation(2, "Standard scope", "Standard wording", false)),
                "isSubstantiveDevolvedPowersApp",
                true));

    assertThat(html).contains("Delegated functions apply");
    assertThat(inputTag(html, "delegated-functions-0"))
        .contains("checked=\"checked\"")
        .contains("disabled=\"disabled\"");
    assertThat(inputTag(html, "delegated-functions-1"))
        .doesNotContain("checked=\"checked\"")
        .contains("disabled=\"disabled\"");
  }

  @Test
  @DisplayName("Proceedings confirm hides delegated functions column for non-SUBDP")
  void proceedingsConfirmHidesDelegatedFunctionsColumnForNonSubdp() {
    final String html =
        render(
            "application/proceedings-confirm",
            Map.of(
                "caseContext",
                CaseContext.APPLICATION,
                "proceedingFlow",
                proceedingFlow(),
                "scopeLimitations",
                List.of(scopeLimitation(1, "Standard scope", "Standard wording", false)),
                "isSubstantiveDevolvedPowersApp",
                false));

    assertThat(html).doesNotContain("Delegated functions apply");
    assertThat(html).doesNotContain("delegated-functions-0");
  }

  @Test
  @DisplayName("Proceedings confirm hides remove action when only one scope limitation exists")
  void proceedingsConfirmHidesRemoveActionWhenOnlyOneScopeLimitationExists() {
    final String html =
        render(
            "application/proceedings-confirm",
            Map.of(
                "caseContext",
                CaseContext.APPLICATION,
                "proceedingFlow",
                proceedingFlow(),
                "scopeLimitations",
                List.of(scopeLimitation(1, "Only scope", "Only wording", true)),
                "isSubstantiveDevolvedPowersApp",
                true));

    assertThat(html).doesNotContain("/application/proceedings/scope-limitations/0/remove");
  }

  @Test
  @DisplayName("Proceedings summary hides edit actions when updates are not allowed")
  void proceedingsSummaryHidesEditActionsWhenUpdatesAreNotAllowed() {
    final String html =
        render(
            "application/proceedings-summary",
            Map.of(
                "caseContext", CaseContext.APPLICATION,
                "proceeding", proceeding(),
                "updateProceedingAllowed", false,
                "isOriginalProceeding", false,
                "isSubstantiveDevolvedPowersApp", true));

    assertThat(html).doesNotContain("edit-proceeding-matter-type-link");
    assertThat(html).doesNotContain("edit-scope-limitations-link");
    assertThat(inputTag(html, "delegated-functions-1"))
        .contains("checked=\"checked\"")
        .contains("disabled=\"disabled\"");
    assertThat(inputTag(html, "delegated-functions-2"))
        .doesNotContain("checked=\"checked\"")
        .contains("disabled=\"disabled\"");
  }

  @Test
  @DisplayName("Matter type page renders the selector and Next when options are available")
  void matterTypePageRendersAvailableOptions() throws Exception {
    final String html = renderMatterTypePage(true, false, false);

    assertThat(html)
        .contains("id=\"matterType\"")
        .contains("Next")
        .contains("Cancel and return to proceedings and costs")
        .doesNotContain(">Back</a>")
        .doesNotContain("There are no available proceedings for this application.");
  }

  @Test
  @DisplayName("Matter type page retains validation errors when options are available")
  void matterTypePageRendersValidationErrorsWithOptions() throws Exception {
    final String html = renderMatterTypePage(true, false, true);

    assertThat(html)
        .contains("id=\"matterType\"")
        .contains("Next")
        .contains("Matter type is required")
        .contains("govuk-error-summary");
  }

  @Test
  @DisplayName("Matter type page explains an empty lookup and suppresses hidden-field errors")
  void matterTypePageRendersEmptyOptionsState() throws Exception {
    final String html = renderMatterTypePage(false, false, true);

    assertThat(html)
        .contains("There are no available proceedings for this application.")
        .contains("Cancel and return to proceedings and costs")
        .doesNotContain(">Back</a>")
        .doesNotContain("id=\"matterType\"")
        .doesNotContain("Next")
        .doesNotContain("Matter type is required")
        .doesNotContain("govuk-error-summary");
  }

  @Test
  @DisplayName("Matter type page explains when required application context is missing")
  void matterTypePageRendersMissingContextState() throws Exception {
    final String html = renderMatterTypePage(false, true, false);

    assertThat(html)
        .contains("information about this application is missing")
        .contains("contact support")
        .contains("Cancel and return to proceedings and costs")
        .doesNotContain(">Back</a>")
        .doesNotContain("id=\"matterType\"")
        .doesNotContain("Next")
        .doesNotContain("There are no available proceedings for this application.");
  }

  @Test
  @DisplayName("Proceedings confirm Back returns to the summary when editing scope limitations")
  void proceedingsConfirmBackReturnsToSummaryWhenEditingScopeLimitations() {
    final ProceedingFlowFormData proceedingFlow = proceedingFlow("edit");
    proceedingFlow.setEditingScopeLimitations(true);

    final String html = renderConfirm(proceedingFlow);

    assertThat(backLinkHref(html)).isEqualTo("/amendments/proceedings/7/summary");
  }

  @Test
  @DisplayName("Proceedings confirm Back returns to further details within the edit journey")
  void proceedingsConfirmBackReturnsToFurtherDetailsWithinEditJourney() {
    final String html = renderConfirm(proceedingFlow("edit"));

    assertThat(backLinkHref(html)).isEqualTo("/amendments/proceedings/edit/further-details");
  }

  @Test
  @DisplayName("Further details Back returns to the summary for an original proceeding")
  void furtherDetailsBackReturnsToSummaryForOriginalProceeding() throws Exception {
    final String html = renderFurtherDetailsPage("edit", true);

    assertThat(backLinkHref(html)).isEqualTo("/amendments/proceedings/7/summary");
  }

  @Test
  @DisplayName("Further details Back returns to proceeding type for a new proceeding")
  void furtherDetailsBackReturnsToProceedingTypeForNewProceeding() throws Exception {
    assertThat(backLinkHref(renderFurtherDetailsPage("edit", false)))
        .isEqualTo("/amendments/proceedings/edit/proceeding-type");
    assertThat(backLinkHref(renderFurtherDetailsPage("add", true)))
        .isEqualTo("/amendments/proceedings/add/proceeding-type");
  }

  private String renderConfirm(final ProceedingFlowFormData proceedingFlow) {
    final ProceedingDetail proceeding = proceeding();
    proceeding.setId(7);
    return render(
        "application/proceedings-confirm",
        Map.of(
            "caseContext",
            CaseContext.AMENDMENTS,
            "proceedingFlow",
            proceedingFlow,
            "proceeding",
            proceeding,
            "scopeLimitations",
            proceeding.getScopeLimitations(),
            "isSubstantiveDevolvedPowersApp",
            false));
  }

  private String renderFurtherDetailsPage(final String action, final boolean isOriginalProceeding)
      throws Exception {
    final ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(engine);
    viewResolver.setCharacterEncoding("UTF-8");
    viewResolver.setCache(false);
    final MockMvc mockMvc =
        MockMvcBuilders.standaloneSetup(
                new FurtherDetailsPageHarnessController(action, isOriginalProceeding))
            .setViewResolvers(viewResolver)
            .build();
    return mockMvc
        .perform(get("/test/proceedings-further-details"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static String backLinkHref(final String html) {
    final int backIndex = html.indexOf(">Back</a>");
    assertThat(backIndex).isGreaterThanOrEqualTo(0);
    assertThat(html.indexOf(">Back</a>", backIndex + 1)).isNegative();
    final int anchorStart = html.lastIndexOf("<a ", backIndex);
    final int hrefStart = html.indexOf("href=\"", anchorStart) + "href=\"".length();
    return html.substring(hrefStart, html.indexOf('"', hrefStart));
  }

  @Test
  @DisplayName("Matter type has only the cancel link when adding a proceeding")
  void matterTypeHasOnlyCancelLinkWhenAdding() throws Exception {
    assertThat(renderMatterTypePage(true, false, false))
        .contains("Cancel and return to proceedings and costs")
        .doesNotContain(">Back</a>");
  }

  @Test
  @DisplayName("Matter type Back returns to the summary when editing a proceeding")
  void matterTypeBackReturnsToSummaryWhenEditing() throws Exception {
    assertThat(backLinkHref(renderMatterTypePage("edit", true, false, false)))
        .isEqualTo("/application/proceedings/7/summary");
  }

  private String renderMatterTypePage(
      final boolean optionsAvailable, final boolean contextMissing, final boolean validationError)
      throws Exception {
    return renderMatterTypePage("add", optionsAvailable, contextMissing, validationError);
  }

  private String renderMatterTypePage(
      final String action,
      final boolean optionsAvailable,
      final boolean contextMissing,
      final boolean validationError)
      throws Exception {
    final ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(engine);
    viewResolver.setCharacterEncoding("UTF-8");
    viewResolver.setCache(false);
    final MockMvc mockMvc =
        MockMvcBuilders.standaloneSetup(
                new MatterTypePageHarnessController(
                    action, optionsAvailable, contextMissing, validationError))
            .setViewResolvers(viewResolver)
            .build();
    return mockMvc
        .perform(get("/test/proceedings-matter-type"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private String render(final String template, final Map<String, Object> model) {
    final MockServletContext servletContext = new MockServletContext();
    final JakartaServletWebApplication application =
        JakartaServletWebApplication.buildApplication(servletContext);
    final Map<String, Object> variables = new HashMap<>(model);
    variables.put("cspNonce", "test-nonce");
    variables.put("researchPanelLink", "/research");
    variables.put("user", new UserDetail().functions(List.of()));
    final MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
    variables.forEach(request::setAttribute);
    final IWebExchange exchange = application.buildExchange(request, new MockHttpServletResponse());

    return engine.process(template, new WebContext(exchange, Locale.UK, variables));
  }

  private static ProceedingFlowFormData proceedingFlow() {
    return proceedingFlow("add");
  }

  private static ProceedingFlowFormData proceedingFlow(final String action) {
    final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
    proceedingFlow.getMatterTypeDetails().setMatterTypeDisplayValue("Matter type");
    proceedingFlow.getProceedingDetails().setProceedingTypeDisplayValue("Proceeding type");
    proceedingFlow.getProceedingDetails().setProceedingDescription("Proceeding description");
    proceedingFlow.getFurtherDetails().setClientInvolvementTypeDisplayValue("Client involvement");
    proceedingFlow.getFurtherDetails().setLevelOfServiceDisplayValue("Full representation");
    return proceedingFlow;
  }

  private static ProceedingDetail proceeding() {
    final ProceedingDetail proceeding = new ProceedingDetail();
    proceeding.setMatterType(new StringDisplayValue().displayValue("Matter type"));
    proceeding.setProceedingType(new StringDisplayValue().displayValue("Proceeding type"));
    proceeding.setDescription("Proceeding description");
    proceeding.setClientInvolvement(new StringDisplayValue().displayValue("Client involvement"));
    proceeding.setLevelOfService(new StringDisplayValue().displayValue("Full representation"));
    proceeding.setTypeOfOrder(new StringDisplayValue());
    proceeding.setScopeLimitations(
        List.of(
            scopeLimitation(1, "Emergency scope", "Emergency wording", true),
            scopeLimitation(2, "Standard scope", "Standard wording", false)));
    return proceeding;
  }

  private static ScopeLimitationDetail scopeLimitation(
      final int id,
      final String code,
      final String wording,
      final boolean delegatedFunctionsApply) {
    return new ScopeLimitationDetail()
        .id(id)
        .scopeLimitation(new StringDisplayValue().id(code).displayValue(code))
        .scopeLimitationWording(wording)
        .delegatedFuncApplyInd(new BooleanDisplayValue().flag(delegatedFunctionsApply));
  }

  private static String inputTag(final String html, final String id) {
    final String marker = "id=\"" + id + "\"";
    final int idIndex = html.indexOf(marker);
    assertThat(idIndex).isGreaterThanOrEqualTo(0);
    final int start = html.lastIndexOf("<input", idIndex);
    final int end = html.indexOf('>', idIndex);
    return html.substring(start, end + 1);
  }

  @Controller
  private static class FurtherDetailsPageHarnessController {

    private final String action;
    private final boolean isOriginalProceeding;

    private FurtherDetailsPageHarnessController(
        final String action, final boolean isOriginalProceeding) {
      this.action = action;
      this.isOriginalProceeding = isOriginalProceeding;
    }

    @GetMapping("/test/proceedings-further-details")
    private String renderPage(final Model model) {
      final ProceedingFlowFormData proceedingFlow = proceedingFlow(action);
      final ProceedingDetail proceeding = proceeding();
      proceeding.setId(7);
      model.addAttribute("caseContext", CaseContext.AMENDMENTS);
      model.addAttribute("proceedingFlow", proceedingFlow);
      model.addAttribute("furtherDetails", proceedingFlow.getFurtherDetails());
      model.addAttribute("proceeding", proceeding);
      model.addAttribute("isOriginalProceeding", isOriginalProceeding);
      model.addAttribute("clientInvolvementTypes", List.of());
      model.addAttribute("levelOfServiceTypes", List.of());
      model.addAttribute("cspNonce", "test-nonce");
      model.addAttribute("researchPanelLink", "/research");
      model.addAttribute("user", new UserDetail().functions(List.of()));
      return "application/proceedings-further-details";
    }
  }

  @Controller
  private static class MatterTypePageHarnessController {

    private final String action;
    private final boolean optionsAvailable;
    private final boolean contextMissing;
    private final boolean validationError;

    private MatterTypePageHarnessController(
        final String action,
        final boolean optionsAvailable,
        final boolean contextMissing,
        final boolean validationError) {
      this.action = action;
      this.optionsAvailable = optionsAvailable;
      this.contextMissing = contextMissing;
      this.validationError = validationError;
    }

    @GetMapping("/test/proceedings-matter-type")
    private String renderPage(final Model model) {
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final ProceedingFormDataMatterTypeDetails matterTypeDetails =
          proceedingFlow.getMatterTypeDetails();
      final ProceedingDetail proceeding = proceeding();
      proceeding.setId(7);
      model.addAttribute("caseContext", CaseContext.APPLICATION);
      model.addAttribute("proceeding", proceeding);
      model.addAttribute("proceedingFlow", proceedingFlow);
      model.addAttribute("matterTypeDetails", matterTypeDetails);
      model.addAttribute(
          "matterTypes",
          optionsAvailable
              ? List.of(
                  new MatterTypeLookupValueDetail()
                      .matterType("availableMatterType")
                      .description("Available matter type"))
              : List.of());
      model.addAttribute("matterTypeOptionsAvailable", optionsAvailable);
      model.addAttribute("matterTypeContextMissing", contextMissing);
      model.addAttribute("cspNonce", "test-nonce");
      model.addAttribute("researchPanelLink", "/research");
      model.addAttribute("user", new UserDetail().functions(List.of()));
      if (validationError) {
        final BeanPropertyBindingResult errors =
            new BeanPropertyBindingResult(matterTypeDetails, "matterTypeDetails");
        errors.rejectValue("matterType", "required", "Matter type is required");
        model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "matterTypeDetails", errors);
      }
      return "application/proceedings-matter-type";
    }
  }
}
