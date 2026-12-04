package uk.gov.laa.ccms.caab.controller.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.ActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.ClientDetail;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Row;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Section;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.CaseOutcomeService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.caab.service.OutcomeSummaryService;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.DeclarationLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
class OutcomeSummaryControllerTest {
  private static final String SUMMARY = "/case/outcome-and-awards/summary";
  private static final String VIEW_OUTCOME = "/case/view-outcome";
  @Mock private CaseOutcomeService outcomes;
  @Mock private OutcomeSummaryService summaries;

  @Mock(answer = Answers.CALLS_REAL_METHODS)
  private OutcomeSubmissionService submission;

  @Mock private LookupService lookup;
  @Mock private ApplicationService applications;
  private OutcomeSummaryController controller;
  private MockMvc mvc;
  private MockHttpSession session;
  private ApplicationDetail currentCase;
  private UserDetail user;
  private int providerId;

  @BeforeEach
  void setup() {
    controller =
        new OutcomeSummaryController(outcomes, summaries, submission, lookup, applications);
    mvc = MockMvcBuilders.standaloneSetup(controller).build();
    user = ApplicationTestUtils.buildUser();
    user.setFunctions(List.of("SUBOUT"));
    providerId = user.getProvider().getId().intValue();
    currentCase =
        new ApplicationDetail().caseReferenceNumber("case").availableFunctions(List.of("PO"));
    session = new MockHttpSession();
    session.setAttribute(CASE, currentCase);
    session.setAttribute(USER_DETAILS, user);
  }

  @AfterEach
  void summaryNavigationNeverRepreparesValidatesOrSavesOutcome() {
    verify(submission, never()).prepareSubmission(any(), any());
    verify(submission, never()).awardErrors(any());
    verify(submission, never()).hasChanges(any(), any());
    verify(submission, never()).clearDischarge(any(), any());
    verify(submission, never()).saveDischarge(any(), any(), any());
  }

  @Test
  void submissionSummaryLoadsProviderScopedDraftAndStoresDisplayedSnapshot() throws Exception {
    final var draft = new CaseOutcomeDetail().id(42);
    currentCase.setCaseOutcome(new CaseOutcomeDetail().id(99));
    final var snapshot = snapshot();
    when(outcomes.requireCaseOutcome("case", providerId)).thenReturn(draft);
    when(summaries.buildSummary(currentCase, draft, providerId)).thenReturn(snapshot);
    mvc.perform(get(SUMMARY).session(session))
        .andExpect(view().name("application/outcome-and-awards-summary"))
        .andExpect(model().attribute("outcomeSummary", snapshot));
    assertThat(session.getAttribute(OUTCOME_SUMMARY)).isSameAs(snapshot);
    verifyNoInteractions(lookup);
  }

  @Test
  void submittedModeIsNotSupportedByTheSubmissionSummary() throws Exception {
    mvc.perform(get(SUMMARY).param("mode", "SUBMITTED").session(session))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(outcomes, summaries, lookup);
  }

  @Test
  void printAndMainPageReturnUseExactSnapshotWithoutReloadingOrWriting() throws Exception {
    final var snapshot = snapshot();
    session.setAttribute(OUTCOME_SUMMARY, snapshot);
    mvc.perform(get(SUMMARY + "/print").session(session))
        .andExpect(view().name("application/outcome-and-awards-summary-printable"))
        .andExpect(model().attribute("outcomeSummary", snapshot));
    mvc.perform(get(SUMMARY).param("mode", "RETURN").session(session))
        .andExpect(view().name("application/outcome-and-awards-summary"))
        .andExpect(model().attribute("outcomeSummary", snapshot));
    verifyNoInteractions(outcomes, summaries, lookup);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void nextLooksUpOutcomeDeclarationsAndBothBranchesLeadToDeclaration(boolean configured)
      throws Exception {
    session.setAttribute(OUTCOME_SUMMARY, snapshot());
    when(lookup.getDeclarations("OUTCOME"))
        .thenReturn(
            Mono.just(
                new DeclarationLookupDetail()
                    .content(
                        configured
                            ? List.of(new DeclarationLookupValueDetail().text("Confirm"))
                            : List.of())));
    mvc.perform(post(SUMMARY).session(session))
        .andExpect(redirectedUrl("/case/outcome-and-awards/declaration"));
    verify(lookup).getDeclarations("OUTCOME");
    verifyNoInteractions(outcomes, summaries);
  }

  @Test
  void failedDeclarationRetrievalDoesNotAdvanceAsThoughNoDeclarationWasConfigured() {
    session.setAttribute(OUTCOME_SUMMARY, snapshot());
    when(lookup.getDeclarations("OUTCOME")).thenReturn(Mono.empty());
    assertThatThrownBy(() -> mvc.perform(post(SUMMARY).session(session)))
        .hasRootCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  void missingOrDifferentCaseOrProviderSnapshotsCannotPrintOrAdvance() throws Exception {
    for (final var request :
        List.of(get(SUMMARY + "/print"), get(SUMMARY).param("mode", "RETURN"), post(SUMMARY))) {
      mvc.perform(request.session(session)).andExpect(status().isConflict());
    }
    session.setAttribute(
        OUTCOME_SUMMARY, new OutcomeSummaryDisplay("different", providerId, List.of(), null));
    mvc.perform(post(SUMMARY).session(session)).andExpect(status().isConflict());
    session.setAttribute(
        OUTCOME_SUMMARY, new OutcomeSummaryDisplay("case", providerId + 1, List.of(), null));
    mvc.perform(get(SUMMARY + "/print").session(session)).andExpect(status().isConflict());
    verifyNoInteractions(outcomes, summaries, lookup);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void submissionPermissionIsRecheckedForEveryRequest(boolean userPermitted) throws Exception {
    session.setAttribute(OUTCOME_SUMMARY, snapshot());
    if (userPermitted) {
      currentCase.setAvailableFunctions(List.of());
    } else {
      user.setFunctions(List.of());
    }
    for (final var request :
        List.of(
            get(SUMMARY),
            get(SUMMARY + "/print"),
            get(SUMMARY).param("mode", "RETURN"),
            post(SUMMARY))) {
      mvc.perform(request.session(session)).andExpect(status().isForbidden());
    }
    verifyNoInteractions(lookup, outcomes, summaries);
  }

  @ParameterizedTest
  @ValueSource(strings = {"DRAFT", "RETURN"})
  void rendersCaseBannerControlsDirectBackLinksDischargeAndEscapedMultilineData(String mode)
      throws Exception {
    renderTemplates();
    currentCase.setClient(new ClientDetail().firstName("Test").surname("Client"));
    currentCase.setProviderDetails(
        new ApplicationProviderDetails().providerCaseReference("Provider reference"));
    final var snapshot = snapshot();
    session.setAttribute(OUTCOME_SUMMARY, snapshot);
    if ("DRAFT".equals(mode)) {
      final var draft = new CaseOutcomeDetail().id(42);
      when(outcomes.requireCaseOutcome("case", providerId)).thenReturn(draft);
      when(summaries.buildSummary(currentCase, draft, providerId)).thenReturn(snapshot);
    }
    final String html =
        mvc.perform(get(SUMMARY).param("mode", mode).session(session))
            .andExpect(status().isOk())
            .andExpect(model().attributeExists(ACTIVE_CASE))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains(
            "Test Client",
            "Provider reference",
            "Outcome Summary",
            "printOutcomeTop",
            "printOutcomeBottom",
            "nextOutcomeSummary",
            "backOutcomeSummary",
            "Request Case Discharge",
            "Discharge details",
            "href=\"/case/outcome-and-awards\"",
            "action=\"" + SUMMARY + "\"",
            "method=\"post\"",
            "&lt;script&gt;unsafe&lt;/script&gt;",
            "Line 1\nLine 2")
        .containsOnlyOnce("ccms-phase-banner-active")
        .containsOnlyOnce(">case<")
        .doesNotContain("<script>unsafe</script>", "??", SUMMARY + "/back");
  }

  @Test
  void printableViewShowsCaseBannerAndPrintControlsWithoutDischargeOrDuplicateCaseNumber()
      throws Exception {
    renderTemplates();
    currentCase.setClient(new ClientDetail().firstName("Test").surname("Client"));
    currentCase.setProviderDetails(
        new ApplicationProviderDetails().providerCaseReference("Provider reference"));
    session.setAttribute(OUTCOME_SUMMARY, snapshot());
    final String html =
        mvc.perform(get(SUMMARY + "/print").session(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains(
            "moj-header",
            "govuk-footer",
            "Crown copyright",
            ".govuk-footer { display: block; }",
            ".govuk-footer__crown,",
            ".govuk-footer__meta-item--grow { display: none; }",
            "Test Client",
            "Provider reference",
            "View and Print Outcome",
            "Print date:",
            "Cost Award",
            "window.print()",
            "button.hidden = false;",
            "[data-print-outcome][hidden] { display: none; }",
            "<noscript>",
            "You can print a copy of your Outcome answers",
            "Line 1\nLine 2",
            "&lt;script&gt;unsafe&lt;/script&gt;")
        .containsOnlyOnce("ccms-phase-banner-active")
        .containsOnlyOnce(">case<")
        .containsPattern("<link(?=[^>]*href=\"/ccms/ccms.css\")(?=[^>]*media=\"screen\")[^>]*>")
        .doesNotContain(
            "Request Case Discharge", "Discharge details", "<form", "nextOutcomeSummary", "??");
    assertThat(html.split("href=\"" + SUMMARY + "\\?mode=RETURN\"", -1)).hasSize(3);
    assertThat(html.split("data-print-outcome[ >]", -1)).hasSize(3);
    assertThat(html.split("data-print-outcome hidden", -1)).hasSize(3);
    assertThat(html).containsPattern("Print date:</span>\\s*<span>\\d{2}/\\d{2}/\\d{4}</span>");
    final var navigation =
        Pattern.compile(
                "(?s)<div class=\"govuk-button-group outcome-print-navigation\">(.*?)</div>")
            .matcher(html)
            .results()
            .map(r -> r.group(1))
            .toList();
    assertThat(navigation).hasSize(2);
    assertThat(navigation.getFirst().indexOf("mode=RETURN"))
        .isLessThan(navigation.getFirst().indexOf("data-print-outcome"));
    assertThat(navigation.getLast().indexOf("data-print-outcome"))
        .isLessThan(navigation.getLast().indexOf("mode=RETURN"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"?mode=RETURN", "/print"})
  void summaryAndPrintKeepGroupedRecoveryAndAssetCellsInOrderAndEscapeEveryValue(String path)
      throws Exception {
    renderTemplates();
    session.setAttribute(OUTCOME_SUMMARY, snapshot());
    final String html =
        mvc.perform(get(SUMMARY + path).session(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    final var tables =
        Pattern.compile("(?s)<table class=\"govuk-table ccms-outcome-summary-table\">(.*?)</table>")
            .matcher(html)
            .results()
            .map(r -> r.group(1))
            .toList();
    assertThat(tables).hasSize(2);
    for (final var table : tables) {
      assertThat(table)
          .containsPattern(
              "<th[^>]*scope=\"col\"[^>]*class=\"govuk-table__header govuk-summary-list__key\"[^>]*>")
          .containsOnlyOnce("govuk-summary-list__key");
    }
    assertThat(tables.getFirst())
        .contains(
            "Recovery",
            "Amount",
            "Date Received",
            "Paid to LAA",
            "scope=\"col\"",
            "scope=\"row\"",
            "Solicitor",
            "04/02/2026",
            "&lt;script&gt;cell unsafe&lt;/script&gt;");
    assertThat(tables.getFirst().indexOf("04/02/2026"))
        .isLessThan(tables.getFirst().indexOf("&lt;script&gt;cell unsafe&lt;/script&gt;"));
    assertThat(tables.getLast())
        .contains("Percent", "Amount", "Disputed", "50%", "scope=\"row\"")
        .containsPattern("<th[^>]*scope=\"col\"[^>]*>Award and Recovery</th>");
    assertThat(html)
        .contains("Award becomes effective on:")
        .containsOnlyOnce("Please supply details of any offer that has been made by the debtor(s)")
        .containsOnlyOnce("Recovery offer details")
        .doesNotContain(
            "Please supply details of any offer made by the debtor(s):",
            "<script>cell unsafe</script>",
            "??");
    assertThat(html.indexOf("Recovery offer details"))
        .isLessThan(html.indexOf("If a determination of the debtor"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"?mode=RETURN", "/print"})
  void summaryAndPrintRenderUnavailablePartyAlongsideResolvedParty(String path) throws Exception {
    renderTemplates();
    session.setAttribute(
        OUTCOME_SUMMARY,
        new OutcomeSummaryDisplay(
            "case",
            providerId,
            List.of(
                new Section(
                    "case.outcomeSummary.liableParty",
                    3,
                    List.of(new Row("case.liableParties.partyDetailsUnavailable", ""))),
                new Section(
                    "case.outcomeSummary.liableParty",
                    3,
                    List.of(new Row("case.outcomeSummary.partyName", "Resolved party")))),
            null));

    final String html =
        mvc.perform(get(SUMMARY + path).session(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .containsOnlyOnce("Party details unavailable")
        .containsOnlyOnce("Resolved party")
        .doesNotContain("??");
    assertThat(html.indexOf("Party details unavailable"))
        .isLessThan(html.indexOf("Resolved party"));
  }

  @Test
  void viewOutcomeSummarisesSessionCaseOutcomeWithoutDraftSnapshotOrReload() throws Exception {
    currentCase.setAvailableFunctions(List.of("VO"));
    final var summary = snapshot();
    when(summaries.buildCaseOutcomeSummary(currentCase, providerId)).thenReturn(summary);
    mvc.perform(viewOutcome("case"))
        .andExpect(status().isOk())
        .andExpect(view().name("application/view-outcome"))
        .andExpect(model().attribute("outcomeSummary", summary))
        .andExpect(model().attribute("returnUrl", "/case/overview"));
    assertThat(session.getAttribute(OUTCOME_SUMMARY)).isNull();
    verify(summaries, never()).buildSummary(any(), any(), any());
    verifyNoInteractions(outcomes, lookup, applications);
  }

  @Test
  void viewOutcomeLoadsNamedCaseForProviderWithoutReplacingSessionCase() throws Exception {
    final var otherCase =
        new ApplicationDetail()
            .caseReferenceNumber("other")
            .availableFunctions(List.of("VO"))
            .client(new ClientDetail().firstName("Other").surname("Client"));
    final var summary = snapshot();
    when(applications.getCase("other", user.getProvider().getId(), user.getLoginId()))
        .thenReturn(otherCase);
    when(summaries.buildCaseOutcomeSummary(otherCase, providerId)).thenReturn(summary);

    mvc.perform(viewOutcome("other"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("outcomeSummary", summary))
        .andExpect(model().attribute("returnUrl", "/application/other/view"))
        .andExpect(
            model()
                .attribute(
                    ACTIVE_CASE,
                    org.hamcrest.Matchers.hasProperty(
                        "caseReferenceNumber", org.hamcrest.Matchers.is("other"))));

    assertThat(session.getAttribute(CASE)).isSameAs(currentCase);
    verify(summaries, never()).buildCaseOutcomeSummary(currentCase, providerId);
  }

  @Test
  void viewOutcomeRefusesWhenNamedCaseCannotBeLoadedAsThatCase() {
    when(applications.getCase("other", user.getProvider().getId(), user.getLoginId()))
        .thenReturn(new ApplicationDetail().caseReferenceNumber("case"));
    assertThatThrownBy(() -> mvc.perform(viewOutcome("other")))
        .hasRootCauseInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(outcomes, summaries, lookup);
  }

  @Test
  void viewOutcomeTreatsCaseNotFoundAsNotAuthorisedWithoutMaskingOtherErrors() {
    when(applications.getCase("other", user.getProvider().getId(), user.getLoginId()))
        .thenThrow(new EbsApiClientException("Not found", HttpStatus.NOT_FOUND));
    assertThatThrownBy(() -> mvc.perform(viewOutcome("other")))
        .hasRootCauseInstanceOf(EbsApiClientException.class)
        .cause()
        .isInstanceOf(AccessDeniedException.class);

    final var upstreamError = new EbsApiClientException("Down", HttpStatus.INTERNAL_SERVER_ERROR);
    doThrow(upstreamError)
        .when(applications)
        .getCase("other", user.getProvider().getId(), user.getLoginId());
    assertThatThrownBy(() -> mvc.perform(viewOutcome("other"))).cause().isSameAs(upstreamError);
    verifyNoInteractions(outcomes, summaries, lookup);
  }

  @Test
  void viewOutcomeRequiresCaseReference() throws Exception {
    mvc.perform(get(VIEW_OUTCOME).session(session)).andExpect(status().isBadRequest());
    verifyNoInteractions(outcomes, summaries, lookup, applications);
  }

  @Test
  void viewOutcomeIsRefusedWhenCaseDoesNotOfferVo() {
    currentCase.setAvailableFunctions(List.of("PO", "POD"));
    assertThatThrownBy(() -> mvc.perform(viewOutcome("case")))
        .hasRootCauseInstanceOf(AccessDeniedException.class);
    currentCase.setAvailableFunctions(null);
    assertThatThrownBy(() -> mvc.perform(viewOutcome("case")))
        .hasRootCauseInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(outcomes, summaries, lookup, applications);
  }

  @Test
  void viewOutcomeRendersOutcomeCaseHeaderOverStaleActiveCaseWithoutJourneyControls()
      throws Exception {
    renderTemplates();
    session.setAttribute(
        ACTIVE_CASE,
        ActiveCase.builder()
            .caseReferenceNumber("draft-ref")
            .client("Draft Person")
            .providerCaseReferenceNumber("Draft provider ref")
            .build());
    currentCase.setAvailableFunctions(List.of("VO"));
    currentCase.setClient(new ClientDetail().firstName("Test").surname("Client"));
    currentCase.setProviderDetails(
        new ApplicationProviderDetails().providerCaseReference("Provider reference"));
    when(summaries.buildCaseOutcomeSummary(currentCase, providerId)).thenReturn(snapshot());

    final String html =
        mvc.perform(viewOutcome("case"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("Your cases and applications")
        .contains("Test Client")
        .contains("Provider reference")
        .doesNotContain("Draft Person")
        .doesNotContain("Draft provider ref")
        .contains("href=\"/case/overview\"")
        .contains("Return to case overview")
        .contains("id=\"view-outcome-content\"")
        .contains("Cost Award")
        .contains("Recovery offer details")
        .contains("Request Case Discharge")
        .contains("Discharge details")
        .contains("&lt;script&gt;unsafe&lt;/script&gt;")
        .doesNotContain("<script>unsafe</script>")
        .doesNotContain("nextOutcomeSummary")
        .doesNotContain("backOutcomeSummary")
        .doesNotContain("printOutcome")
        .doesNotContain("/case/outcome-and-awards")
        .doesNotContain("??");
    assertThat(html.indexOf("Cost Award")).isLessThan(html.indexOf("Request Case Discharge"));
    assertThat(html.split("id=\"main-content\"", -1)).hasSize(2);
    assertThat(((ActiveCase) session.getAttribute(ACTIVE_CASE)).getCaseReferenceNumber())
        .isEqualTo("draft-ref");
  }

  private MockHttpServletRequestBuilder viewOutcome(String caseReference) {
    return get(VIEW_OUTCOME).param("caseReferenceNumber", caseReference).session(session);
  }

  private OutcomeSummaryDisplay snapshot() {
    return new OutcomeSummaryDisplay(
        "case",
        providerId,
        List.of(
            new Section(
                "case.outcomeSummary.costAward",
                2,
                List.of(
                    new Row("case.outcomeSummary.costOtherDetails", "<script>unsafe</script>"),
                    new Row("case.outcomeSummary.description", "Line 1\nLine 2"))),
            new Section(
                "case.outcomeSummary.recovery",
                0,
                List.of(
                    new Row(
                        "case.outcomeSummary.solicitor",
                        "\u00a310.00",
                        List.of("04/02/2026", "<script>cell unsafe</script>"))),
                List.of(
                    "case.outcomeSummary.recovery",
                    "case.outcomeSummary.amount",
                    "case.outcomeSummary.dateReceived",
                    "case.outcomeSummary.paidToLaa")),
            new Section(
                "case.outcomeSummary.recovery",
                0,
                List.of(
                    new Row("case.outcomeSummary.offerDetails", "Recovery offer details"),
                    new Row("case.outcomeSummary.offeredAmount", "\u00a310.00"))),
            new Section(
                "case.outcomeSummary.awardAndRecovery",
                0,
                List.of(new Row("case.outcomeSummary.disputed", "50%", List.of("\u00a3100.00"))),
                List.of(
                    "case.outcomeSummary.awardAndRecovery",
                    "case.outcomeSummary.percent",
                    "case.outcomeSummary.amount")),
            new Section(
                "case.outcomeSummary.awardBecomesEffectiveOn",
                3,
                List.of(new Row("case.outcomeSummary.triggeringEvent", "Event")))),
        new Section(
            "case.outcomeSummary.discharge",
            2,
            List.of(new Row("case.outcomeSummary.dischargeOtherDetails", "Discharge details"))));
  }

  private void renderTemplates() {
    final var resolver = new ClassLoaderTemplateResolver();
    resolver.setPrefix("templates/");
    resolver.setSuffix(".html");
    resolver.setCharacterEncoding("UTF-8");
    final var messages = new ResourceBundleMessageSource();
    messages.setBasename("messages");
    messages.setDefaultEncoding("UTF-8");
    final var engine = new SpringTemplateEngine();
    engine.setTemplateResolver(resolver);
    engine.setTemplateEngineMessageSource(messages);
    final var views = new ThymeleafViewResolver();
    views.setTemplateEngine(engine);
    views.setCharacterEncoding("UTF-8");
    mvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setViewResolvers(views)
            .setControllerAdvice(
                new ActiveCaseModelAdvice(), new CaseControllerTest.TestUserModelAdvice())
            .build();
  }
}
