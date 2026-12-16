package uk.gov.laa.ccms.caab.controller.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_EMERGENCY;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.STATUS_UNSUBMITTED_ACTUAL_VALUE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DOCUMENT_TYPES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_COSTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_REFERENCE_NUMBER;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.COST_ALLOCATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.COURT_SEARCH_CRITERIA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.PROCEEDING_OUTCOME_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SELECTED_COURT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.controller.notifications.ActionsAndNotificationsController.NOTIFICATION_ID;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildUserDetail;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.ActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.advice.GlobalExceptionHandler;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.CourtSearchCriteria;
import uk.gov.laa.ccms.caab.bean.PreCertificateAndLegalHelpCostsFormData;
import uk.gov.laa.ccms.caab.bean.costs.AllocateCostsFormData;
import uk.gov.laa.ccms.caab.bean.evidence.EvidenceUploadFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingOutcomeFormData;
import uk.gov.laa.ccms.caab.bean.validators.application.PreCertificateAndLegalHelpCostsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingOutcomeValidator;
import uk.gov.laa.ccms.caab.bean.validators.request.ProviderRequestDocumentUploadValidator;
import uk.gov.laa.ccms.caab.client.CaabApiClientException;
import uk.gov.laa.ccms.caab.constants.CcmsModule;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.EvidenceMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.model.BaseApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.ClientDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.CostEntryDetail;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetails;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.IntDisplayValue;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.PriorAuthorityDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.sections.ApplicationSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualAddressContactDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualEmploymentDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualGeneralDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.OrganisationAddressDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.OrganisationDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.OrganisationOrganisationDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.AvScanResultHandler;
import uk.gov.laa.ccms.caab.service.AvScanService;
import uk.gov.laa.ccms.caab.service.CaseOutcomeService;
import uk.gov.laa.ccms.caab.service.EvidenceService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.OutcomeResultLookupDetail;
import uk.gov.laa.ccms.data.model.OutcomeResultLookupValueDetail;
import uk.gov.laa.ccms.data.model.StageEndLookupDetail;
import uk.gov.laa.ccms.data.model.StageEndLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
class CaseControllerTest {

  @Mock private ApplicationService applicationService;
  @Mock private LookupService lookupService;
  @Mock private CaseOutcomeService caseOutcomeService;
  @Mock private OutcomeSubmissionService submissionService;
  @Mock private ProceedingOutcomeValidator proceedingOutcomeValidator;
  @Mock private PreCertificateAndLegalHelpCostsValidator preCertificateAndLegalHelpCostsValidator;
  @Mock private ProviderRequestDocumentUploadValidator providerRequestDocumentUploadValidator;
  @Mock private EvidenceService evidenceService;
  @Mock private AvScanService avScanService;
  @Mock private AvScanResultHandler avScanResultHandler;
  @Mock private EvidenceMapper evidenceMapper;
  @Mock private MessageSource messageSource;

  @InjectMocks private CaseController caseController;

  private MockMvcTester mockMvc;

  private UserDetail user;

  private String returnUrl;

  private static final String SEARCH_URL = "SEARCH_URL";

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcTester.create(
            MockMvcBuilders.standaloneSetup(caseController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setControllerAdvice(new ActiveCaseModelAdvice())
                .build());
    this.user = ApplicationTestUtils.buildUser();
    returnUrl = "returnUrl";
    lenient()
        .when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
        .thenReturn(
            Optional.of(new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList())));
    lenient()
        .when(caseOutcomeService.getOrCreateCaseOutcome(anyString(), anyInt(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              String caseReferenceNumber = invocation.getArgument(0);
              Integer providerId = invocation.getArgument(1);
              return caseOutcomeService
                  .getCaseOutcome(caseReferenceNumber, providerId)
                  .orElseGet(
                      () -> new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList()));
            });
    lenient()
        .when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(Mono.just(new CommonLookupDetail().content(Collections.emptyList())));
    lenient()
        .when(providerRequestDocumentUploadValidator.getValidExtensions())
        .thenReturn(List.of());
    lenient().when(providerRequestDocumentUploadValidator.getMaxFileSize()).thenReturn("8MB");
    lenient()
        .when(evidenceService.getEvidenceDocumentsForCase(anyString(), any()))
        .thenReturn(Mono.just(new EvidenceDocumentDetails().content(Collections.emptyList())));
    lenient()
        .when(messageSource.getMessage(anyString(), any(), any()))
        .thenReturn("Test Translation");
    lenient()
        .when(lookupService.getDocumentTypeDescription(anyString()))
        .thenReturn(Mono.just("Document description"));
  }

  @Nested
  class OutcomeSubmission {
    private MockMvc mvc;
    private MockHttpSession session;
    private ApplicationDetail currentCase;
    private CaseOutcomeDetail draft;

    @BeforeEach
    void setup() {
      mvc = MockMvcBuilders.standaloneSetup(caseController).build();
      doCallRealMethod().when(submissionService).requireSubmissionPermission(any(), any());
      lenient().doCallRealMethod().when(submissionService).submissionErrors(any(), any(), any());
      user.setFunctions(List.of("POD", "SUBOUT"));
      currentCase =
          new ApplicationDetail().caseReferenceNumber("case").availableFunctions(List.of("POD"));
      draft = new CaseOutcomeDetail().id(42);
      session = new MockHttpSession();
      session.setAttribute(CASE, currentCase);
      session.setAttribute(USER_DETAILS, user);
    }

    @Test
    void initialSubmitRoutesEligibleCaseWithoutUnnecessaryWrites() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      when(submissionService.canDischarge(currentCase, user, draft)).thenReturn(true);
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards/discharge"));
      verify(submissionService, never()).hasChanges(any(), any());
      verify(submissionService, never()).clearDischarge(any(), any());
      verify(submissionService).requireSubmissionPermission(currentCase, user);
      verify(submissionService).prepareSubmission(currentCase, user);
      verify(submissionService).submissionErrors(currentCase, user, draft);
      verify(submissionService, times(2)).canDischarge(currentCase, user, draft);
      verify(submissionService).awardErrors(draft);
      verifyNoMoreInteractions(submissionService);
    }

    @Test
    void nonDischargeSubmitRequiresChangesAndClearsDischargeBeforeSummary() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      when(submissionService.hasChanges(currentCase, draft)).thenReturn(true);
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards/summary"));
      verify(submissionService).clearDischarge(draft, user.getLoginId());
    }

    @Test
    void unchangedOutcomeReturnsAnErrorWithoutWrites() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards"))
          .andExpect(flash().attributeExists("outcomeSubmissionErrors"));
      verify(submissionService, never()).clearDischarge(any(), any());
    }

    @Test
    void initialSubmitUsesPersistedCostsAndIgnoresObsoleteSessionEdits() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      when(submissionService.canDischarge(currentCase, user, draft)).thenReturn(true);
      draft.preCertificateCosts(new BigDecimal("12.50"));
      session.setAttribute(
          "preCertificateAndLegalHelpCostsFormData:case", "Obsolete session edits");
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards/discharge"));
      assertThat(draft.getPreCertificateCosts().get()).isEqualByComparingTo("12.50");
      verify(submissionService, never()).clearDischarge(any(), any());
    }

    @Test
    void noRemainingAwardPartiesBlockRoutingAndSaving() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      when(submissionService.awardErrors(draft))
          .thenReturn(List.of("case.outcomeSubmission.costParties"));
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards"))
          .andExpect(flash().attributeExists("outcomeSubmissionErrors"));
      verify(submissionService, never()).clearDischarge(any(), any());
      verify(submissionService, never()).hasChanges(any(), any());
    }

    @Test
    void failedDischargeClearIsReportedAndDoesNotAdvance() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user)).thenReturn(draft);
      when(submissionService.hasChanges(currentCase, draft)).thenReturn(true);
      doThrow(new CaabApiClientException("save failed", HttpStatus.BAD_REQUEST))
          .when(submissionService)
          .clearDischarge(draft, user.getLoginId());
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards"))
          .andExpect(flash().attributeExists("outcomeSubmissionErrors"));
    }

    @Test
    void failedCleanupIsReportedAndDoesNotAdvance() throws Exception {
      when(submissionService.prepareSubmission(currentCase, user))
          .thenThrow(
              new CaabApiClientException("cleanup failed", HttpStatus.INTERNAL_SERVER_ERROR));
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(redirectedUrl("/case/outcome-and-awards"))
          .andExpect(flash().attributeExists("outcomeSubmissionErrors"));
      verify(submissionService, never()).awardErrors(any());
      verify(submissionService, never()).clearDischarge(any(), any());
    }

    @Test
    void submissionPermissionIsRequiredBeforeLoadingOrCleaningDraft() throws Exception {
      user.setFunctions(List.of("POD"));
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(status().isForbidden());
      verify(submissionService, never()).prepareSubmission(any(), any());
    }

    @Test
    void caseMustPermitEditingEvenWhenUserCanSubmit() throws Exception {
      currentCase.setAvailableFunctions(List.of("VO"));
      mvc.perform(post("/case/outcome-and-awards/submit").session(session))
          .andExpect(status().isForbidden());
      verify(submissionService, never()).prepareSubmission(any(), any());
    }
  }

  private ThymeleafViewResolver thymeleafViewResolver() {
    final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
    resolver.setPrefix("templates/");
    resolver.setSuffix(".html");
    resolver.setTemplateMode(TemplateMode.HTML);
    resolver.setCharacterEncoding("UTF-8");

    final ResourceBundleMessageSource templateMessageSource = new ResourceBundleMessageSource();
    templateMessageSource.setBasename("messages");
    templateMessageSource.setDefaultEncoding("UTF-8");

    final SpringTemplateEngine templateEngine = new SpringTemplateEngine();
    templateEngine.setTemplateResolver(resolver);
    templateEngine.setTemplateEngineMessageSource(templateMessageSource);

    final ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(templateEngine);
    viewResolver.setCharacterEncoding("UTF-8");
    return viewResolver;
  }

  private MockMvc renderedMockMvc() {
    return MockMvcBuilders.standaloneSetup(caseController)
        .setViewResolvers(thymeleafViewResolver())
        .setControllerAdvice(
            new GlobalExceptionHandler(), new ActiveCaseModelAdvice(), new TestUserModelAdvice())
        .build();
  }

  @ControllerAdvice
  static class TestUserModelAdvice {

    @ModelAttribute
    void addUser(final Model model) {
      model.addAttribute("user", new UserDetail().functions(List.of()));
    }
  }

  @Nested
  @DisplayName("/case/overview tests")
  class CaseOverview {

    @Test
    @DisplayName("Case overview refetches case when missing from session")
    public void caseOverviewRefetchesCaseWhenMissingFromSession() {
      final String selectedCaseRef = "2";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";

      // EBS Case
      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null,
              List.of(FunctionConstants.AMEND_CASE));

      when(applicationService.getCase(
              selectedCaseRef, user.getProvider().getId(), user.getLoginId()))
          .thenReturn(applicationDetail);

      assertThat(
              mockMvc.perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE_REFERENCE_NUMBER, selectedCaseRef)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        CASE, value -> assertThat(value).isEqualTo(applicationDetail));
              });

      verify(applicationService)
          .getCase(selectedCaseRef, user.getProvider().getId(), user.getLoginId());
    }

    @Test
    @DisplayName("Case overview screen loads case details")
    public void caseOverviewLoadsCaseDetails() {
      final String selectedCaseRef = "2";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";

      // EBS Case
      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null,
              List.of(FunctionConstants.AMEND_CASE));

      final ActiveCase activeCase =
          getActiveCase(
              selectedCaseRef,
              providerId,
              clientFirstname,
              clientSurname,
              clientReference,
              providerReference);

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        CASE, value -> assertThat(value).isEqualTo(applicationDetail))
                    .hasEntrySatisfying(
                        ACTIVE_CASE, value -> assertThat(value).isEqualTo(activeCase));
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "hasEbsAmendments",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isFalse())
                    .hasEntrySatisfying(
                        "draftProceedings",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .isEmpty())
                    .hasEntrySatisfying("draftCosts", value -> assertThat(value).isNull())
                    .hasEntrySatisfying(
                        "availableActions",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1))
                    .hasEntrySatisfying(
                        "returnTo", value -> assertThat(value).isEqualTo("caseSearchResults"))
                    .hasEntrySatisfying(NOTIFICATION_ID, value -> assertThat(value).isNull());
              });
    }

    @Test
    @DisplayName("Outcome and awards treats legacy local clear marker as cleared and not clearable")
    public void outcomeAndAwardsIgnoresLegacyClearMarker() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      final ProceedingOutcomeDetail legacyMarker =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .description("Proceeding 1")
              .proceedingType(new StringDisplayValue().id("P1").displayValue("Type 1"))
              .stageEnd(new StringDisplayValue().id("").displayValue(""))
              .result(new StringDisplayValue().id("").displayValue(""))
              .resolutionMethod("")
              .resultInfo("")
              .alternativeResolution("")
              .adrInfo("")
              .courtCode("")
              .courtName("")
              .outcomeCourtCaseNo("")
              .widerBenefits("");
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              Optional.of(new CaseOutcomeDetail().proceedingOutcomes(List.of(legacyMarker))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isNull();
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable).containsKey("pc1");
                assertThat(clearable.get("pc1")).isNull();
              });
    }

    @Test
    @DisplayName(
        "Outcome and awards treats Not Available court placeholders as cleared and not clearable")
    public void outcomeAndAwardsIgnoresLegacyCourtPlaceholdersInClearMarker() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      final ProceedingOutcomeDetail legacyMarker =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .description("Proceeding 1")
              .proceedingType(new StringDisplayValue().id("P1").displayValue("Type 1"))
              .stageEnd(new StringDisplayValue().id("").displayValue(""))
              .result(new StringDisplayValue().id("").displayValue(""))
              .resolutionMethod("")
              .resultInfo("")
              .alternativeResolution("")
              .adrInfo("")
              .courtCode("Not Available")
              .courtName("Not Available")
              .outcomeCourtCaseNo("")
              .widerBenefits("");
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(legacyMarker))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isNull();
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable).containsKey("pc1");
                assertThat(clearable.get("pc1")).isNull();
              });
    }

    @Test
    @DisplayName("Case overview clears cost allocation flow data")
    public void caseOverviewClearsCostAllocationFlowData() {
      final String selectedCaseRef = "2";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";

      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null);

      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(COST_ALLOCATION_FORM_DATA, allocateCostsFormData)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response ->
                  assertThat(response)
                      .request()
                      .sessionAttributes()
                      .doesNotContainKey(COST_ALLOCATION_FORM_DATA));
    }

    @Test
    @DisplayName("Case overview screen correctly sets return link")
    public void caseOverviewSetsReturnTo() {
      final String selectedCaseRef = "2";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";
      final String notificationId = "5";

      // EBS Case
      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null);

      final ActiveCase activeCase =
          getActiveCase(
              selectedCaseRef,
              providerId,
              clientFirstname,
              clientSurname,
              clientReference,
              providerReference);

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(NOTIFICATION_ID, notificationId)
                      .sessionAttr(SEARCH_URL, returnUrl)
                      .header("referer", "/notifications/%s".formatted(notificationId))))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        CASE, value -> assertThat(value).isEqualTo(applicationDetail))
                    .hasEntrySatisfying(
                        ACTIVE_CASE, value -> assertThat(value).isEqualTo(activeCase));
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "hasEbsAmendments",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isFalse())
                    .hasEntrySatisfying(
                        "draftProceedings",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .isEmpty())
                    .hasEntrySatisfying("draftCosts", value -> assertThat(value).isNull())
                    .hasEntrySatisfying(
                        "availableActions",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1))
                    .hasEntrySatisfying(
                        "returnTo", value -> assertThat(value).isEqualTo("notification"))
                    .hasEntrySatisfying(
                        NOTIFICATION_ID, value -> assertThat(value).isEqualTo(notificationId));
              });
    }

    @Test
    @DisplayName("Record proceeding outcome treats legacy local clear marker as cleared")
    public void recordProceedingOutcomeUsesEbsWhenLegacyMarkerExists() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail().proceedingCaseId("pc1").resultInfo("EBS result info");
      final ProceedingOutcomeDetail legacyMarker =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .description("Proceeding 1")
              .proceedingType(new StringDisplayValue().id("P1").displayValue("Type 1"));
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(legacyMarker))));
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/record-proceeding-outcome")
          .model()
          .hasEntrySatisfying(
              "proceedingOutcome",
              value -> {
                ProceedingOutcomeFormData formData = (ProceedingOutcomeFormData) value;
                assertThat(formData.getResultInfo()).isNull();
              });
    }

    @Test
    @DisplayName("Case overview screen sets amendments details from EBS case")
    public void caseOverviewSetsEbsCaseAmendments() {
      final String selectedCaseRef = "2";
      final String appRef = "3";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";
      final boolean hasEbsAmendments = true;
      final Integer proceedingId = 2;
      final String costId = "4";

      // EBS Case
      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              hasEbsAmendments,
              proceedingId,
              costId);

      final ActiveCase activeCase =
          getActiveCase(
              selectedCaseRef,
              providerId,
              clientFirstname,
              clientSurname,
              clientReference,
              providerReference);

      // TDS application
      BaseApplicationDetail tdsApplication =
          new BaseApplicationDetail()
              .id(Integer.parseInt(appRef))
              .status(new StringDisplayValue().id(STATUS_UNSUBMITTED_ACTUAL_VALUE))
              .caseReferenceNumber(selectedCaseRef);

      when(applicationService.getApplication(any())).thenReturn(Mono.empty());
      when(applicationService.isAmendment(any(), any())).thenReturn(Boolean.TRUE);

      ProceedingDetail expectedProceeding = new ProceedingDetail().id(proceedingId);
      CostStructureDetail expectedCost =
          new CostStructureDetail().addCostEntriesItem(new CostEntryDetail().ebsId(costId));

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(APPLICATION_SUMMARY, tdsApplication)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        CASE, value -> assertThat(value).isEqualTo(applicationDetail))
                    .hasEntrySatisfying(
                        ACTIVE_CASE, value -> assertThat(value).isEqualTo(activeCase));
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "hasEbsAmendments",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isEqualTo(hasEbsAmendments))
                    .hasEntrySatisfying(
                        "draftProceedings",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1)
                                .contains(expectedProceeding))
                    .hasEntrySatisfying(
                        "draftCosts", value -> assertThat(value).isEqualTo(expectedCost))
                    .hasEntrySatisfying(
                        "availableActions",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1))
                    .hasEntrySatisfying(
                        "returnTo", value -> assertThat(value).isEqualTo("caseSearchResults"))
                    .hasEntrySatisfying(NOTIFICATION_ID, value -> assertThat(value).isNull());
              });
    }

    @Test
    @DisplayName("Case overview shows a pending EBS cost increase as requested, not granted")
    void caseOverviewShowsPendingCostIncreaseAsRequested() throws Exception {
      final ApplicationDetail ebsCase =
          getEbsCase("300001755637", 1, "ref", "client", "smith", "clientRef", true, 2, "4");
      ebsCase.setStatus(new StringDisplayValue().id("APPL").displayValue("Live"));
      ebsCase.setCategoryOfLaw(new StringDisplayValue().id("FAMILY").displayValue("Family"));
      ebsCase.setApplicationType(
          new ApplicationType().id("SUBDP").displayValue("Substantive Devolved Powers"));
      ebsCase.setAmendmentProceedingsInEbs(
          List.of(
              new ProceedingDetail()
                  .id(2)
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding"))
                  .matterType(new StringDisplayValue().id("M").displayValue("Matter"))
                  .levelOfService(new StringDisplayValue().id("L").displayValue("Full"))
                  .clientInvolvement(new StringDisplayValue().id("A").displayValue("Applicant"))
                  .status(new StringDisplayValue().id("DRAFT").displayValue("Draft"))));
      ebsCase
          .getCosts()
          .grantedCostLimitation(new BigDecimal("2250"))
          .requestedCostLimitation(new BigDecimal("25000"));

      final String html =
          renderedMockMvc()
              .perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(SEARCH_URL, returnUrl))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString()
              .replaceAll("\\s+", " ");

      assertThat(html)
          .containsPattern("id=\"cost-limit-value\">\\D*2,250\\.00<")
          .containsPattern("id=\"requested-amount-value\">\\D*25,000\\.00<")
          .doesNotContain("Granted amount");
    }

    @Test
    @DisplayName("Case overview screen sets amendments details from TDS")
    public void caseOverviewSetsTdsAmendments() {
      final String selectedCaseRef = "2";
      final String appRef = "3";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";
      final boolean hasEbsAmendments = false;
      final Integer proceedingId = 2;
      final String costId = "4";

      // EBS Case
      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              hasEbsAmendments,
              null,
              null);

      final ActiveCase activeCase =
          getActiveCase(
              selectedCaseRef,
              providerId,
              clientFirstname,
              clientSurname,
              clientReference,
              providerReference);

      // TDS application
      BaseApplicationDetail tdsApplication =
          new BaseApplicationDetail()
              .id(Integer.parseInt(appRef))
              .status(new StringDisplayValue().id(STATUS_UNSUBMITTED_ACTUAL_VALUE))
              .caseReferenceNumber(selectedCaseRef);

      ProceedingDetail expectedProceeding = new ProceedingDetail().id(proceedingId);
      CostStructureDetail expectedCost =
          new CostStructureDetail().addCostEntriesItem(new CostEntryDetail().ebsId(costId));

      ApplicationDetail amendments =
          new ApplicationDetail().proceedings(List.of(expectedProceeding)).costs(expectedCost);

      when(applicationService.getApplication(any())).thenReturn(Mono.just(amendments));
      when(applicationService.isAmendment(any(), any())).thenReturn(Boolean.TRUE);

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(APPLICATION_SUMMARY, tdsApplication)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        CASE, value -> assertThat(value).isEqualTo(applicationDetail))
                    .hasEntrySatisfying(
                        ACTIVE_CASE, value -> assertThat(value).isEqualTo(activeCase));
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "hasEbsAmendments",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isEqualTo(hasEbsAmendments))
                    .hasEntrySatisfying(
                        "draftProceedings",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1)
                                .contains(expectedProceeding))
                    .hasEntrySatisfying(
                        "draftCosts", value -> assertThat(value).isEqualTo(expectedCost))
                    .hasEntrySatisfying(
                        "availableActions",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                                .hasSize(1))
                    .hasEntrySatisfying(
                        "returnTo", value -> assertThat(value).isEqualTo("caseSearchResults"))
                    .hasEntrySatisfying(NOTIFICATION_ID, value -> assertThat(value).isNull());
              });
    }

    @Test
    @DisplayName("Case overview refreshes TDS amendment summary when missing from session")
    public void caseOverviewRefreshesTdsSummaryWhenMissing() {
      final String selectedCaseRef = "7";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";

      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null,
              List.of(FunctionConstants.AMEND_CASE));

      BaseApplicationDetail tdsApplication =
          new BaseApplicationDetail()
              .id(100)
              .status(new StringDisplayValue().id(STATUS_UNSUBMITTED_ACTUAL_VALUE))
              .caseReferenceNumber(selectedCaseRef);

      ProceedingDetail expectedProceeding = new ProceedingDetail().id(2);
      CostStructureDetail expectedCost =
          new CostStructureDetail().addCostEntriesItem(new CostEntryDetail().ebsId("4"));

      ApplicationDetail amendments =
          new ApplicationDetail().proceedings(List.of(expectedProceeding)).costs(expectedCost);

      when(applicationService.getTdsApplicationSummary(any(), any())).thenReturn(tdsApplication);
      when(applicationService.getApplication(any())).thenReturn(Mono.just(amendments));
      when(applicationService.isAmendment(any(), any())).thenReturn(Boolean.TRUE);

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .hasEntrySatisfying(
                        APPLICATION_SUMMARY, value -> assertThat(value).isEqualTo(tdsApplication));
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "isAmendment",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isTrue());
              });
    }

    @Test
    @DisplayName("Case overview clears stale TDS amendment when not found")
    public void caseOverviewClearsStaleTdsAmendment() {
      final String selectedCaseRef = "2";
      final Integer providerId = 1;
      final String providerReference = "providerReference";
      final String clientFirstname = "firstname";
      final String clientSurname = "surname";
      final String clientReference = "clientReference";
      final String applicationId = "applicationId";
      final ApplicationDetail amendmentApplication = new ApplicationDetail().id(99);
      final CostStructureDetail amendmentCosts = new CostStructureDetail();
      final String applicationFormData = "applicationFormData";

      ApplicationDetail applicationDetail =
          getEbsCase(
              selectedCaseRef,
              providerId,
              providerReference,
              clientFirstname,
              clientSurname,
              clientReference,
              false,
              null,
              null);

      BaseApplicationDetail tdsApplication =
          new BaseApplicationDetail().id(3).caseReferenceNumber(selectedCaseRef);

      when(applicationService.getApplication(any()))
          .thenReturn(Mono.error(new CaabApiClientException("not found", HttpStatus.NOT_FOUND)));
      when(applicationService.isAmendment(any(), any())).thenReturn(Boolean.TRUE);

      assertThat(
              mockMvc.perform(
                  get("/case/overview", selectedCaseRef)
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, applicationDetail)
                      .sessionAttr(APPLICATION_SUMMARY, tdsApplication)
                      .sessionAttr(APPLICATION_ID, applicationId)
                      .sessionAttr(APPLICATION, amendmentApplication)
                      .sessionAttr(APPLICATION_COSTS, amendmentCosts)
                      .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasViewName("application/case-overview")
          .satisfies(
              response -> {
                assertThat(response)
                    .request()
                    .sessionAttributes()
                    .doesNotContainKey(APPLICATION_SUMMARY)
                    .doesNotContainKey(APPLICATION_ID)
                    .doesNotContainKey(APPLICATION)
                    .doesNotContainKey(APPLICATION_COSTS)
                    .doesNotContainKey(APPLICATION_FORM_DATA);
                assertThat(response)
                    .model()
                    .hasEntrySatisfying(
                        "isAmendment",
                        value ->
                            assertThat(value)
                                .asInstanceOf(InstanceOfAssertFactories.BOOLEAN)
                                .isFalse());
              });
    }

    @Test
    @DisplayName("Case overview screen shows no available actions when ebsCase has no functions")
    public void caseOverviewNoAvailableFunctionsShowsNoActions() {
      final String selectedCaseRef = "3";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              Collections.emptyList());

      assertThat(
              mockMvc.perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "availableActions",
              value ->
                  assertThat(value).asInstanceOf(InstanceOfAssertFactories.COLLECTION).isEmpty());
    }

    @Test
    @DisplayName("Outcome and awards page loads")
    public void outcomeAndAwardsPageLoads() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));
      ebsCase.setCaseOutcome(new CaseOutcomeDetail().proceedingOutcomes(List.of(ebsOutcome)));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable.get("pc1")).isNull();
              });

      verify(caseOutcomeService)
          .getOrCreateCaseOutcome(
              selectedCaseRef,
              user.getProvider().getId().intValue(),
              user.getLoginId(),
              ebsCase.getCaseOutcome());
    }

    @Test
    @DisplayName("Outcome and awards page falls back to EBS outcome when bootstrap create fails")
    public void outcomeAndAwardsPageFallsBackToEbsWhenBootstrapFails() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      final CostAwardDetail ebsCostAward = new CostAwardDetail().awardType("COST");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));
      ebsCase.setCaseOutcome(
          new CaseOutcomeDetail()
              .proceedingOutcomes(List.of(ebsOutcome))
              .costAwards(List.of(ebsCostAward)));
      doThrow(new CaabApiClientException("CAAB unavailable"))
          .when(caseOutcomeService)
          .getOrCreateCaseOutcome(anyString(), anyInt(), anyString(), any());

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isSameAs(ebsOutcome);
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable.get("pc1")).isNull();
              })
          .hasEntrySatisfying(
              "awards",
              value ->
                  assertThat(value)
                      .asInstanceOf(InstanceOfAssertFactories.list(BaseAwardDetail.class))
                      .containsExactly(ebsCostAward))
          .containsEntry("awardEditAllowed", false);
    }

    @Test
    @DisplayName("Outcome and awards page does not bootstrap local outcome for read-only access")
    public void outcomeAndAwardsPageDoesNotBootstrapLocalOutcomeForReadOnlyAccess() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      final CostAwardDetail ebsCostAward = new CostAwardDetail().id(7).awardType("COST");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.VIEW_CASE_OUTCOME));
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));
      ebsCase.setCaseOutcome(
          new CaseOutcomeDetail()
              .proceedingOutcomes(List.of(ebsOutcome))
              .costAwards(List.of(ebsCostAward)));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt())).thenReturn(Optional.empty());

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isSameAs(ebsOutcome);
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable.get("pc1")).isNull();
              })
          .hasEntrySatisfying(
              "awards",
              value ->
                  assertThat(value)
                      .asInstanceOf(InstanceOfAssertFactories.list(BaseAwardDetail.class))
                      .containsExactly(ebsCostAward))
          .hasEntrySatisfying(
              "awardEditAllowed",
              value -> assertThat(value).asInstanceOf(InstanceOfAssertFactories.BOOLEAN).isFalse());

      verify(caseOutcomeService, times(0))
          .getOrCreateCaseOutcome(anyString(), anyInt(), anyString(), any());
      verify(caseOutcomeService)
          .getCaseOutcome(selectedCaseRef, user.getProvider().getId().intValue());
    }

    @Test
    @DisplayName("Outcome and awards page includes every award type")
    public void outcomeAndAwardsPageIncludesEveryAwardType() {
      final String selectedCaseRef = "8";
      final ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      final CostAwardDetail costAward = new CostAwardDetail();
      final FinancialAwardDetail financialAward = new FinancialAwardDetail();
      final LandAwardDetail landAward = new LandAwardDetail();
      final OtherAssetAwardDetail otherAssetAward = new OtherAssetAwardDetail();
      final CaseOutcomeDetail caseOutcome =
          new CaseOutcomeDetail()
              .id(42)
              .costAwards(List.of(costAward))
              .financialAwards(List.of(financialAward))
              .landAwards(List.of(landAward))
              .otherAssetAwards(List.of(otherAssetAward));
      doReturn(caseOutcome)
          .when(caseOutcomeService)
          .getOrCreateCaseOutcome(
              selectedCaseRef, user.getProvider().getId().intValue(), user.getLoginId(), null);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "awards",
              value ->
                  assertThat(value)
                      .asInstanceOf(InstanceOfAssertFactories.list(BaseAwardDetail.class))
                      .containsExactly(costAward, financialAward, landAward, otherAssetAward));
    }

    @Test
    @DisplayName("Outcome and awards page displays total cost award value")
    public void outcomeAndAwardsPageCalculatesCostAwardAmount() {
      final String selectedCaseRef = "8";
      final ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      final CostAwardDetail costAward =
          new CostAwardDetail()
              .preCertificateLscCost(new BigDecimal("10.25"))
              .preCertificateOtherCost(new BigDecimal("20.50"))
              .certificateCostLsc(new BigDecimal("30.75"))
              .certificateCostMarket(new BigDecimal("40.00"));
      costAward.setAwardAmount(BigDecimal.ONE);
      final CostAwardDetail partialCostAward =
          new CostAwardDetail().certificateCostMarket(new BigDecimal("12.50"));
      final FinancialAwardDetail financialAward = new FinancialAwardDetail();
      financialAward.setAwardAmount(new BigDecimal("50.00"));
      final CaseOutcomeDetail caseOutcome =
          new CaseOutcomeDetail()
              .costAwards(List.of(costAward, partialCostAward))
              .financialAwards(List.of(financialAward));
      doReturn(caseOutcome)
          .when(caseOutcomeService)
          .getOrCreateCaseOutcome(
              selectedCaseRef, user.getProvider().getId().intValue(), user.getLoginId(), null);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "awards",
              value ->
                  assertThat(value)
                      .asInstanceOf(InstanceOfAssertFactories.list(BaseAwardDetail.class))
                      .containsExactly(costAward, partialCostAward, financialAward));
      assertThat(costAward.getAwardAmount()).isEqualByComparingTo("101.50");
      assertThat(partialCostAward.getAwardAmount()).isEqualByComparingTo("12.50");
      assertThat(financialAward.getAwardAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Outcome and awards page orders each award type newest first")
    public void outcomeAndAwardsPageOrdersEachAwardTypeByDescendingId() {
      final String selectedCaseRef = "8";
      final ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      final CostAwardDetail oldCost = new CostAwardDetail().id(10);
      final CostAwardDetail newCost = new CostAwardDetail().id(20);
      final CostAwardDetail unsavedCost = new CostAwardDetail();
      final FinancialAwardDetail oldFinancial = new FinancialAwardDetail().id(11);
      final FinancialAwardDetail newFinancial = new FinancialAwardDetail().id(21);
      final LandAwardDetail oldLand = new LandAwardDetail().id(12);
      final LandAwardDetail newLand = new LandAwardDetail().id(22);
      final OtherAssetAwardDetail oldAsset = new OtherAssetAwardDetail().id(13);
      final OtherAssetAwardDetail newAsset = new OtherAssetAwardDetail().id(23);
      final CaseOutcomeDetail caseOutcome =
          new CaseOutcomeDetail()
              .costAwards(List.of(oldCost, unsavedCost, newCost))
              .financialAwards(List.of(newFinancial, oldFinancial))
              .landAwards(List.of(oldLand, newLand))
              .otherAssetAwards(List.of(newAsset, oldAsset));
      doReturn(caseOutcome)
          .when(caseOutcomeService)
          .getOrCreateCaseOutcome(
              selectedCaseRef, user.getProvider().getId().intValue(), user.getLoginId(), null);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "awards",
              value ->
                  assertThat(value)
                      .asInstanceOf(InstanceOfAssertFactories.list(BaseAwardDetail.class))
                      .containsExactly(
                          newCost,
                          oldCost,
                          unsavedCost,
                          newFinancial,
                          oldFinancial,
                          newLand,
                          oldLand,
                          newAsset,
                          oldAsset));
      assertThat(caseOutcome.getCostAwards()).containsExactly(oldCost, unsavedCost, newCost);
    }

    @Test
    @DisplayName("Pre-certificate and legal help costs page loads with existing saved values")
    public void preCertificateAndLegalHelpCostsPageLoadsWithSavedValues() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null)
              .availableFunctions(List.of("PO"));
      when(caseOutcomeService.getCaseOutcome(
              selectedCaseRef, user.getProvider().getId().intValue()))
          .thenReturn(Optional.of(savedCostsOutcome()));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr("preCertificateAndLegalHelpCostsFormData:8", "Obsolete edits")))
          .hasStatusOk()
          .hasViewName("application/pre-certificate-and-legal-help-costs")
          .model()
          .hasEntrySatisfying(
              "preCertificateAndLegalHelpCosts",
              value -> {
                PreCertificateAndLegalHelpCostsFormData formData =
                    (PreCertificateAndLegalHelpCostsFormData) value;
                assertThat(formData.getPreCertificateCosts()).isEqualTo("12.50");
                assertThat(formData.getLegalHelpCosts()).isEqualTo("7.25");
                assertThat(formData.getOfficeCode()).isEqualTo("1A234B");
                assertThat(formData.getUniqueFileNumber()).isEqualTo("010124/001");
              });
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
        strings = {"local", "ebs", "none", "omitted", "null-wrapper"})
    void nullCostsLoadAsZeroRatherThanBlank(String source) {
      final var costs =
          "omitted".equals(source)
              ? new CaseOutcomeDetail()
              : new CaseOutcomeDetail().preCertificateCosts(null).legalCosts(null);
      if ("null-wrapper".equals(source)) {
        costs.setPreCertificateCosts(null);
        costs.setLegalCosts(null);
        costs.setOfficeCode(null);
        costs.setUniqueFileNo(null);
      }
      final boolean local = List.of("local", "omitted", "null-wrapper").contains(source);
      final var baseline = local ? savedCostsOutcome() : costs;
      final var ebsCase =
          getEbsCase("8", 1, "ref", "client", "smith", "clientRef", false, null, null)
              .availableFunctions(List.of("PO"))
              .caseOutcome("none".equals(source) ? null : baseline);
      when(caseOutcomeService.getCaseOutcome("8", user.getProvider().getId().intValue()))
          .thenReturn(local ? Optional.of(costs) : Optional.empty());
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "preCertificateAndLegalHelpCosts",
              value -> {
                final var form = (PreCertificateAndLegalHelpCostsFormData) value;
                assertThat(form.getPreCertificateCosts()).isEqualTo("0.00");
                assertThat(form.getLegalHelpCosts()).isEqualTo("0.00");
                assertThat(form.getOfficeCode()).isNull();
                assertThat(form.getUniqueFileNumber()).isNull();
              });
    }

    @Test
    @DisplayName("Pre-certificate and legal help costs post returns form when validation fails")
    public void preCertificateAndLegalHelpCostsPostReturnsFormWhenValidationFails() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null)
              .availableFunctions(List.of("PO"));

      org.mockito.Mockito.doAnswer(
              invocation -> {
                ((org.springframework.validation.Errors) invocation.getArgument(1))
                    .rejectValue("officeCode", "invalid.format");
                return null;
              })
          .when(preCertificateAndLegalHelpCostsValidator)
          .validate(any(), any());

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("preCertificateCosts", "12.50")
                      .param("legalHelpCosts", "7.25")
                      .param("officeCode", "BAD")
                      .param("uniqueFileNumber", "010124/001")))
          .hasStatusOk()
          .hasViewName("application/pre-certificate-and-legal-help-costs");
      verify(caseOutcomeService, never())
          .updatePreCertificateAndLegalHelpCosts(any(), any(), any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"PO", "POD"})
    @DisplayName("Pre-certificate and legal help costs post saves to backend and redirects")
    public void preCertificateAndLegalHelpCostsPostSavesAndRedirects(String function) {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null)
              .availableFunctions(List.of(function));
      doNothing().when(preCertificateAndLegalHelpCostsValidator).validate(any(), any());

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("preCertificateCosts", "12.50")
                      .param("legalHelpCosts", "7.25")
                      .param("officeCode", "1A234B")
                      .param("uniqueFileNumber", "010124/001")))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards")
          .satisfies(
              response ->
                  assertThat(response)
                      .request()
                      .sessionAttributes()
                      .doesNotContainKey("preCertificateAndLegalHelpCostsFormData:8"));
      final var captor = ArgumentCaptor.forClass(PreCertificateAndLegalHelpCostsFormData.class);
      verify(caseOutcomeService)
          .updatePreCertificateAndLegalHelpCosts(
              eq(selectedCaseRef), eq(user.getProvider().getId().intValue()),
              captor.capture(), eq(user.getLoginId()));
      assertThat(captor.getValue().getPreCertificateCosts()).isEqualTo("12.50");
      assertThat(captor.getValue().getLegalHelpCosts()).isEqualTo("7.25");
      assertThat(captor.getValue().getOfficeCode()).isEqualTo("1A234B");
      assertThat(captor.getValue().getUniqueFileNumber()).isEqualTo("010124/001");
    }

    @Test
    @DisplayName("Outcome and awards shows saved pre-certificate and legal help costs")
    public void outcomeAndAwardsShowsSavedPreCertificateAndLegalHelpCosts() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      when(caseOutcomeService.getCaseOutcome(
              selectedCaseRef, user.getProvider().getId().intValue()))
          .thenReturn(Optional.of(savedCostsOutcome()));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "preCertificateAndLegalHelpCostsSummary",
              value -> {
                PreCertificateAndLegalHelpCostsFormData formData =
                    (PreCertificateAndLegalHelpCostsFormData) value;
                assertThat(formData.getPreCertificateCosts()).isEqualTo("12.50");
                assertThat(formData.getLegalHelpCosts()).isEqualTo("7.25");
                assertThat(formData.getOfficeCode()).isEqualTo("1A234B");
                assertThat(formData.getUniqueFileNumber()).isEqualTo("010124/001");
              });
    }

    @Test
    @DisplayName("Outcome and awards ignores obsolete costs held in session")
    public void outcomeAndAwardsIgnoresObsoleteSessionCosts() {
      ApplicationDetail ebsCase =
          getEbsCase("9", 1, "ref", "client", "smith", "clientRef", false, null, null);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr("preCertificateAndLegalHelpCostsFormData:9", "Obsolete edits")))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "preCertificateAndLegalHelpCostsSummary",
              value -> {
                PreCertificateAndLegalHelpCostsFormData formData =
                    (PreCertificateAndLegalHelpCostsFormData) value;
                assertThat(formData.getPreCertificateCosts()).isEqualTo("0.00");
                assertThat(formData.getLegalHelpCosts()).isEqualTo("0.00");
                assertThat(formData.getOfficeCode()).isNull();
                assertThat(formData.getUniqueFileNumber()).isNull();
              });
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"api", "missing"})
    void preCertificateAndLegalHelpCostsSaveFailureRetainsFormAndReportsError(String failure) {
      final ApplicationDetail ebsCase =
          getEbsCase("8", 1, "ref", "client", "smith", "clientRef", false, null, null)
              .availableFunctions(List.of("PO"));
      final RuntimeException exception =
          "api".equals(failure)
              ? new CaabApiClientException("Save failed")
              : new IllegalStateException("No outcome");
      doThrow(exception)
          .when(caseOutcomeService)
          .updatePreCertificateAndLegalHelpCosts(any(), any(), any(), any());
      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("preCertificateCosts", "12.50")
                      .param("legalHelpCosts", "7.25")
                      .param("officeCode", "1A234B")
                      .param("uniqueFileNumber", "010124/001")))
          .hasStatusOk()
          .hasViewName("application/pre-certificate-and-legal-help-costs")
          .model()
          .hasEntrySatisfying(
              "preCertificateAndLegalHelpCosts",
              value -> {
                final var form = (PreCertificateAndLegalHelpCostsFormData) value;
                assertThat(form.getPreCertificateCosts()).isEqualTo("12.50");
                assertThat(form.getLegalHelpCosts()).isEqualTo("7.25");
                assertThat(form.getOfficeCode()).isEqualTo("1A234B");
                assertThat(form.getUniqueFileNumber()).isEqualTo("010124/001");
              })
          .hasEntrySatisfying(
              "org.springframework.validation.BindingResult.preCertificateAndLegalHelpCosts",
              value ->
                  assertThat(
                          ((org.springframework.validation.BindingResult) value)
                              .getGlobalError()
                              .getCode())
                      .isEqualTo("preCertificateAndLegalHelpCosts.save.failed"));
    }

    @Test
    void costsRowRequiresALocalOrEbsOutcome() {
      final var ebsCase =
          new ApplicationDetail().caseReferenceNumber("8").availableFunctions(List.of("VO"));
      when(caseOutcomeService.getCaseOutcome("8", user.getProvider().getId().intValue()))
          .thenReturn(Optional.empty());

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .containsEntry("costsOutcomeAvailable", false);

      ebsCase.setCaseOutcome(savedCostsOutcome());
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .containsEntry("costsOutcomeAvailable", true);

      ebsCase.setCaseOutcome(null);
      when(caseOutcomeService.getCaseOutcome("8", user.getProvider().getId().intValue()))
          .thenReturn(Optional.of(savedCostsOutcome()));
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .containsEntry("costsOutcomeAvailable", true);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"VO", "none", "missing", "ebs-only"})
    void readOnlyCostsCannotBeEditedOrSaved(String source) {
      final var ebsCase =
          new ApplicationDetail()
              .caseReferenceNumber("8")
              .availableFunctions(
                  "missing".equals(source)
                      ? null
                      : "none".equals(source) ? List.of() : List.of("VO"))
              .caseOutcome(savedCostsOutcome());
      lenient()
          .when(caseOutcomeService.getCaseOutcome("8", user.getProvider().getId().intValue()))
          .thenReturn(
              "ebs-only".equals(source) ? Optional.empty() : Optional.of(savedCostsOutcome()));
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("preCertificateCosts", "999")))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
      verify(caseOutcomeService, never())
          .updatePreCertificateAndLegalHelpCosts(any(), any(), any(), any());
      verify(preCertificateAndLegalHelpCostsValidator, never()).validate(any(), any());
    }

    @Test
    void costsCannotBeSavedWhenCaseBecomesReadOnlyAfterFormLoad() {
      final var ebsCase =
          new ApplicationDetail().caseReferenceNumber("8").availableFunctions(List.of("PO"));
      when(caseOutcomeService.getCaseOutcome("8", user.getProvider().getId().intValue()))
          .thenReturn(Optional.of(savedCostsOutcome()));
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/pre-certificate-and-legal-help-costs");

      ebsCase.setAvailableFunctions(List.of("VO"));
      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/preCertificateAndLegalHelpCosts")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("preCertificateCosts", "999")))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
      verify(caseOutcomeService, never())
          .updatePreCertificateAndLegalHelpCosts(any(), any(), any(), any());
      verify(preCertificateAndLegalHelpCostsValidator, never()).validate(any(), any());
    }

    private CaseOutcomeDetail savedCostsOutcome() {
      return new CaseOutcomeDetail()
          .id(42)
          .preCertificateCosts(new BigDecimal("12.50"))
          .legalCosts(new BigDecimal("7.25"))
          .officeCode("1A234B")
          .uniqueFileNo("010124/001");
    }

    @Test
    @DisplayName("Outcome and awards document upload page loads")
    public void outcomeAndAwardsDocumentUploadPageLoads() {
      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards-document-upload")
          .model()
          .containsKeys(
              "outcomeAndAwardsDocumentUploadForm",
              "documentTypes",
              "validExtensions",
              "maxFileSize");
    }

    @Test
    @DisplayName("Outcome and awards document upload succeeds and redirects")
    public void outcomeAndAwardsDocumentUploadPostRedirectsOnSuccess() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", "document.pdf", "application/pdf", "content".getBytes()));
      formData.setSanitisedFileName("document.pdf");
      formData.setFileExtension("pdf");
      formData.setDocumentType("DOC1");
      formData.setDocumentDescription("A description");
      formData.setEvidenceTypes(List.of("OUTCOMES_EVIDENCE"));

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      formData.setProviderId(1);
      formData.setDocumentSender("user");
      formData.setCcmsModule(CcmsModule.OUTCOME);
      formData.setCaseReferenceNumber("ref");

      final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
      when(evidenceMapper.toEvidenceDocumentDetail(formData)).thenReturn(evidenceDocumentDetail);
      when(avScanResultHandler.isScanRejected(any(EvidenceUploadFormData.class), any()))
          .thenReturn(false);
      when(evidenceService.registerDocument(
              anyString(), anyString(), any(), anyString(), anyString(), anyString(), any()))
          .thenReturn(Mono.just("registeredDocId"));
      when(evidenceService.addDocument(eq(evidenceDocumentDetail), anyString()))
          .thenReturn(Mono.just("saved"));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(avScanResultHandler).isScanRejected(any(EvidenceUploadFormData.class), any());
      verify(evidenceService)
          .registerDocument(eq("DOC1"), eq("pdf"), any(), any(), any(), any(), any());
      verify(evidenceService).addDocument(eq(evidenceDocumentDetail), anyString());
    }

    @Test
    @DisplayName("Outcome and awards document upload re-renders view on validation error")
    public void outcomeAndAwardsDocumentUploadPostReturnsViewOnValidationError() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();

      org.mockito.Mockito.doAnswer(
              invocation -> {
                final org.springframework.validation.Errors errors = invocation.getArgument(1);
                errors.rejectValue("file", "required.file", "Please select a file");
                return null;
              })
          .when(providerRequestDocumentUploadValidator)
          .validate(any(), any());

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasViewName("application/outcome-and-awards-document-upload")
          .model()
          .containsKeys("documentTypes", "validExtensions", "maxFileSize");

      verify(evidenceService, org.mockito.Mockito.never()).addDocument(any(), any());
    }

    @ParameterizedTest(name = "Validation error: {0} (field: {1})")
    @CsvSource({
      "file type error, file, invalid.extension, File type .exe is not allowed, document.exe",
      "file size error, file, file.size.exceeded, File size exceeds maximum of 8MB, large.pdf",
      "missing document type, documentType, required.documentType, Please select a document type, document.pdf",
    })
    @DisplayName("Outcome and awards document upload re-renders view on validation errors")
    public void outcomeAndAwardsDocumentUploadPostReturnsViewOnValidationError(
        String errorName,
        String fieldName,
        String errorCode,
        String errorMessage,
        String fileName) {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      if ("missing document type".equals(errorName)) {
        formData.setFile(
            new org.springframework.mock.web.MockMultipartFile(
                "file", fileName, "application/pdf", "content".getBytes()));
        formData.setDocumentType(null);
      } else if ("file size error".equals(errorName)) {
        formData.setFile(
            new org.springframework.mock.web.MockMultipartFile(
                "file", fileName, "application/pdf", new byte[9_000_000]));
      } else {
        formData.setFile(
            new org.springframework.mock.web.MockMultipartFile(
                "file", fileName, "application/octet-stream", "content".getBytes()));
      }

      org.mockito.Mockito.doAnswer(
              invocation -> {
                final org.springframework.validation.Errors errors = invocation.getArgument(1);
                errors.rejectValue(fieldName, errorCode, errorMessage);
                return null;
              })
          .when(providerRequestDocumentUploadValidator)
          .validate(any(), any());

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasViewName("application/outcome-and-awards-document-upload")
          .model()
          .containsKeys("documentTypes", "validExtensions", "maxFileSize");

      verify(evidenceService, org.mockito.Mockito.never()).addDocument(any(), any());
    }

    @ParameterizedTest(name = "File type: {0}")
    @CsvSource({
      "pdf, application/pdf, DOC1, PDF document",
      "docx, application/vnd.openxmlformats-officedocument.wordprocessingml.document, DOC2, DOCX document",
      "rtf, application/rtf, DOC3, RTF document",
      "tiff, image/tiff, DOC4, TIFF image",
    })
    @DisplayName("Outcome and awards document upload succeeds with supported file types")
    public void outcomeAndAwardsDocumentUploadSucceedsWithSupportedFileTypes(
        String fileExtension, String mimeType, String docTypeCode, String description) {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      final String fileName = "document." + fileExtension;
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", fileName, mimeType, "content".getBytes()));
      formData.setSanitisedFileName(fileName);
      formData.setFileExtension(fileExtension);
      formData.setDocumentType(docTypeCode);
      formData.setDocumentDescription(description);
      formData.setEvidenceTypes(List.of("OUTCOMES_EVIDENCE"));

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
      when(evidenceMapper.toEvidenceDocumentDetail(formData)).thenReturn(evidenceDocumentDetail);
      when(evidenceService.registerDocument(
              anyString(), anyString(), any(), anyString(), anyString(), anyString(), any()))
          .thenReturn(Mono.just("registeredDocId"));
      when(evidenceService.addDocument(eq(evidenceDocumentDetail), anyString()))
          .thenReturn(Mono.just("saved"));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(evidenceService)
          .registerDocument(eq(docTypeCode), eq(fileExtension), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Remove outcome and awards document succeeds")
    public void removeOutcomeAndAwardsDocumentRedirectsOnSuccess() {
      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/123/remove")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(evidenceService)
          .removeDocumentForCase(
              ebsCase.getCaseReferenceNumber(), 123, CcmsModule.OUTCOME, user.getLoginId());
    }

    @Test
    @DisplayName("Remove outcome and awards document fails for non-existent document")
    public void removeOutcomeAndAwardsDocumentFailsForNonExistentDocument() {
      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      doThrow(new CaabApplicationException("Document not found"))
          .when(evidenceService)
          .removeDocumentForCase(anyString(), anyInt(), any(), anyString());

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/999/remove")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class);
    }

    @ParameterizedTest(name = "Upload with permission {0}: {1}")
    @CsvSource({
      "OUTCOME_WITH_DISCHARGE, true",
      "OUTCOME_NO_DISCHARGE, true",
      "AMEND_CASE, false",
    })
    @DisplayName("Outcome and awards document upload link visibility based on permissions")
    public void outcomeAndAwardsDocumentUploadLinkVisibilityBasedOnPermissions(
        String permissionCodeName, boolean shouldBeVisible) {
      String permissionCode = getFunctionConstantByName(permissionCodeName);
      final List<String> permissions = List.of(permissionCode);
      final ApplicationDetail ebsCase =
          getEbsCase("8", 1, "ref", "client", "smith", "clientRef", false, null, null, permissions);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "outcomeDocumentActionAllowed",
              value -> assertThat(value).isEqualTo(shouldBeVisible));
    }

    @ParameterizedTest(name = "Remove link with permission {0}: {1}")
    @CsvSource({
      "OUTCOME_NO_DISCHARGE, true",
      "OUTCOME_WITH_DISCHARGE, true",
      "VIEW_CASE, false",
    })
    @DisplayName("Outcome and awards document remove link visibility based on permissions")
    public void outcomeAndAwardsDocumentRemoveLinkVisibilityBasedOnPermissions(
        String permissionCodeName, boolean shouldBeVisible) {
      String permissionCode = getFunctionConstantByName(permissionCodeName);
      final List<String> permissions = List.of(permissionCode);
      final ApplicationDetail ebsCase =
          getEbsCase("8", 1, "ref", "client", "smith", "clientRef", false, null, null, permissions);

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "outcomeDocumentActionAllowed",
              value -> assertThat(value).isEqualTo(shouldBeVisible));
    }

    private String getFunctionConstantByName(String name) {
      return switch (name) {
        case "OUTCOME_WITH_DISCHARGE" -> FunctionConstants.OUTCOME_WITH_DISCHARGE;
        case "OUTCOME_NO_DISCHARGE" -> FunctionConstants.OUTCOME_NO_DISCHARGE;
        case "AMEND_CASE" -> FunctionConstants.AMEND_CASE;
        case "VIEW_CASE" -> FunctionConstants.VIEW_CASE;
        default -> throw new IllegalArgumentException("Unknown function constant: " + name);
      };
    }

    @Test
    @DisplayName("Outcome and awards document upload fails on AV scan error")
    public void outcomeAndAwardsDocumentUploadFailsOnAvScanError() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", "infected.pdf", "application/pdf", "content".getBytes()));
      formData.setSanitisedFileName("infected.pdf");
      formData.setFileExtension("pdf");
      formData.setDocumentType("DOC1");
      formData.setDocumentDescription("A description");
      formData.setProviderId(1);
      formData.setDocumentSender("user");
      formData.setCcmsModule(CcmsModule.OUTCOME);
      formData.setCaseReferenceNumber("ref");

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      when(avScanResultHandler.isScanRejected(any(EvidenceUploadFormData.class), any()))
          .thenReturn(true);

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasStatus(org.springframework.http.HttpStatus.OK)
          .hasViewName("application/outcome-and-awards-document-upload");

      verify(evidenceService, org.mockito.Mockito.never())
          .registerDocument(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Outcome and awards document upload fails on registration error")
    public void outcomeAndAwardsDocumentUploadFailsOnRegistrationError() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", "document.pdf", "application/pdf", "content".getBytes()));
      formData.setSanitisedFileName("document.pdf");
      formData.setFileExtension("pdf");
      formData.setDocumentType("DOC1");
      formData.setDocumentDescription("A description");
      formData.setEvidenceTypes(List.of("OUTCOMES_EVIDENCE"));
      formData.setProviderId(1);
      formData.setDocumentSender("user");
      formData.setCcmsModule(CcmsModule.OUTCOME);
      formData.setCaseReferenceNumber("ref");

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      when(avScanResultHandler.isScanRejected(any(EvidenceUploadFormData.class), any()))
          .thenReturn(false);
      when(evidenceService.registerDocument(
              anyString(), anyString(), any(), anyString(), anyString(), anyString(), any()))
          .thenReturn(Mono.error(new CaabApplicationException("Registration failed")));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Registration failed");

      verify(avScanResultHandler).isScanRejected(any(EvidenceUploadFormData.class), any());
    }

    @Test
    @DisplayName("Outcome and awards document upload fails on add document error")
    public void outcomeAndAwardsDocumentUploadFailsOnAddDocumentError() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", "document.pdf", "application/pdf", "content".getBytes()));
      formData.setSanitisedFileName("document.pdf");
      formData.setFileExtension("pdf");
      formData.setDocumentType("DOC1");
      formData.setDocumentDescription("A description");
      formData.setEvidenceTypes(List.of("OUTCOMES_EVIDENCE"));

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
      when(evidenceMapper.toEvidenceDocumentDetail(formData)).thenReturn(evidenceDocumentDetail);
      when(evidenceService.registerDocument(
              anyString(), anyString(), any(), anyString(), anyString(), anyString(), any()))
          .thenReturn(Mono.just("registeredDocId"));
      when(evidenceService.addDocument(eq(evidenceDocumentDetail), anyString()))
          .thenReturn(Mono.error(new CaabApplicationException("Failed to add document")));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Failed to add document");
    }

    @Test
    @DisplayName("Outcome and awards document upload succeeds without explicit evidence types")
    public void outcomeAndAwardsDocumentUploadSucceedsWithoutEvidenceTypes() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file", "document.pdf", "application/pdf", "content".getBytes()));
      formData.setSanitisedFileName("document.pdf");
      formData.setFileExtension("pdf");
      formData.setDocumentType("DOC1");
      formData.setDocumentDescription("A description");
      formData.setEvidenceTypes(null);

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));

      final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
      when(evidenceMapper.toEvidenceDocumentDetail(formData)).thenReturn(evidenceDocumentDetail);
      when(evidenceService.addDocument(eq(evidenceDocumentDetail), anyString()))
          .thenReturn(Mono.just("saved"));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(evidenceService, org.mockito.Mockito.never())
          .registerDocument(any(), any(), any(), any(), any(), any(), any());
      verify(evidenceService).addDocument(eq(evidenceDocumentDetail), anyString());
    }

    @Test
    @DisplayName(
        "Outcome and awards document upload with OUTCOME_NO_DISCHARGE permission allows upload")
    public void outcomeAndAwardsDocumentUploadPageLoadsWithNoDischargePermission() {
      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_NO_DISCHARGE));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/document/upload")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards-document-upload")
          .model()
          .containsKeys(
              "outcomeAndAwardsDocumentUploadForm",
              "documentTypes",
              "validExtensions",
              "maxFileSize");
    }

    @Test
    @DisplayName("Outcome and awards document upload with both outcome permissions")
    public void outcomeAndAwardsDocumentUploadSucceedsWithBothPermissions() {
      final EvidenceUploadFormData formData = new EvidenceUploadFormData();
      formData.setFile(
          new org.springframework.mock.web.MockMultipartFile(
              "file",
              "document.docx",
              "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
              "content".getBytes()));
      formData.setSanitisedFileName("document.docx");
      formData.setFileExtension("docx");
      formData.setDocumentType("DOC2");
      formData.setDocumentDescription("Multi-word description with numbers 123");
      formData.setEvidenceTypes(List.of("OUTCOMES_EVIDENCE"));

      final ApplicationDetail ebsCase =
          getEbsCase(
              "8",
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(
                  FunctionConstants.OUTCOME_WITH_DISCHARGE,
                  FunctionConstants.OUTCOME_NO_DISCHARGE));

      final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
      when(evidenceMapper.toEvidenceDocumentDetail(formData)).thenReturn(evidenceDocumentDetail);
      when(evidenceService.registerDocument(
              anyString(), anyString(), any(), anyString(), anyString(), anyString(), any()))
          .thenReturn(Mono.just("registeredDocId"));
      when(evidenceService.addDocument(eq(evidenceDocumentDetail), anyString()))
          .thenReturn(Mono.just("saved"));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/document/upload")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .flashAttr("outcomeAndAwardsDocumentUploadForm", formData)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(evidenceService)
          .registerDocument(eq("DOC2"), eq("docx"), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Outcome and awards retains EBS proceeding outcome when no local save exists")
    public void outcomeAndAwardsRetainsEbsOutcomeWhenNoLocalSave() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));

      // No CAAB record at all means outcomes have never been managed for this case → fall back to
      // EBS.
      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved).containsKey("pc1");
                assertThat(resolved.get("pc1").getResult().getId()).isEqualTo("R1");
              })
          .hasEntrySatisfying(
              "proceedings",
              value -> {
                // Session object is NOT mutated — original EBS outcome is preserved
                @SuppressWarnings("unchecked")
                List<ProceedingDetail> proceedings = (List<ProceedingDetail>) value;
                assertThat(proceedings).hasSize(1);
                assertThat(proceedings.get(0).getOutcome()).isSameAs(ebsOutcome);
              });
    }

    @Test
    @DisplayName(
        "Outcome and awards shows EBS outcome but no clearable local outcome when EBS only")
    public void outcomeAndAwardsEbsOnlyIsNotClearable() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isSameAs(ebsOutcome);
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable.get("pc1")).isNull();
              });
    }

    @Test
    @DisplayName(
        "Outcome and awards falls back to EBS outcome when local case outcome exists without this proceeding")
    public void outcomeAndAwardsFallsBackToEbsOutcomeWhenLocalCaseOutcomeHasNoMatchingProceeding() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome"));
      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcome)));

      // A local case outcome exists, but there is no local record for this proceeding, so this
      // proceeding should still fall back to EBS.
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              Optional.of(new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList())));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved).containsKey("pc1");
                assertThat(resolved.get("pc1").getResult().getId()).isEqualTo("R1");
              });
    }

    @Test
    @DisplayName("Record proceeding outcome page loads for selected proceeding")
    public void recordProceedingOutcomePageLoads() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .description("Proceeding 1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      when(lookupService.getStageEnds("P1", null))
          .thenReturn(
              Mono.just(
                  new StageEndLookupDetail()
                      .addContentItem(
                          new StageEndLookupValueDetail()
                              .stageEnd("SE1")
                              .description("Stage End 1"))));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(
              Mono.just(
                  new OutcomeResultLookupDetail()
                      .addContentItem(
                          new OutcomeResultLookupValueDetail()
                              .outcomeResult("R1")
                              .outcomeResultDescription("Result 1"))));
      lenient()
          .when(lookupService.getCourt(anyString()))
          .thenReturn(
              Mono.just(
                  new CommonLookupDetail()
                      .addContentItem(
                          new CommonLookupValueDetail().code("CT1").description("Court 1"))));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(
              Mono.just(
                  new CommonLookupDetail()
                      .addContentItem(
                          new CommonLookupValueDetail()
                              .code("C1")
                              .description("Common option 1"))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/record-proceeding-outcome");
    }

    @Test
    @DisplayName(
        "Record proceeding outcome renders a visible optional court case number field when no court is selected")
    public void recordProceedingOutcomeWithoutCourtRendersVisibleOptionalCourtCaseNumber()
        throws Exception {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .outcomeCourtCaseNo("CASE-123")
              .resultInfo("EBS result info");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(java.util.Optional.empty());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      final MockMvc renderedMockMvc = renderedMockMvc();
      final UserDetail renderingUser = ApplicationTestUtils.buildUser();
      renderingUser.setFunctions(List.of());

      final var result =
          renderedMockMvc
              .perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, renderingUser)
                      .sessionAttr(CASE, ebsCase))
              .andReturn();

      assertThat(result.getResponse().getStatus()).isEqualTo(200);
      assertThat(result.getResponse().getContentAsString())
          .contains("for=\"outcomeCourtCaseNo\"")
          .contains("type=\"text\"")
          .contains("id=\"outcomeCourtCaseNo\"")
          .contains("name=\"outcomeCourtCaseNo\"")
          .contains("value=\"CASE-123\"")
          .contains("Court case number (optional)")
          .doesNotContain("type=\"hidden\" id=\"outcomeCourtCaseNo\"");
    }

    @Test
    @DisplayName(
        "Record proceeding outcome treats legacy Not Available court values as no selected court")
    public void
        recordProceedingOutcomeLegacyNotAvailableCourtRendersVisibleOptionalCourtCaseNumber()
            throws Exception {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .courtCode("Not Available")
              .courtName("Not Available")
              .outcomeCourtCaseNo("CASE-123")
              .resultInfo("EBS result info");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(java.util.Optional.empty());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      final MockMvc renderedMockMvc = renderedMockMvc();
      final UserDetail renderingUser = ApplicationTestUtils.buildUser();
      renderingUser.setFunctions(List.of());

      final var result =
          renderedMockMvc
              .perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, renderingUser)
                      .sessionAttr(CASE, ebsCase))
              .andReturn();

      assertThat(result.getResponse().getStatus()).isEqualTo(200);
      assertThat(result.getResponse().getContentAsString())
          .contains("for=\"outcomeCourtCaseNo\"")
          .contains("type=\"text\"")
          .contains("id=\"outcomeCourtCaseNo\"")
          .contains("name=\"outcomeCourtCaseNo\"")
          .contains("value=\"CASE-123\"")
          .contains("Court case number (optional)")
          .doesNotContain("type=\"hidden\" id=\"outcomeCourtCaseNo\"");
    }

    @Test
    @DisplayName(
        "Record proceeding outcome renders only the visible court case number field when a court is selected")
    public void recordProceedingOutcomeWithCourtRendersOnlyVisibleCourtCaseNumber()
        throws Exception {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .courtCode("CT1")
              .courtName("Court 1")
              .outcomeCourtCaseNo("CASE-123")
              .resultInfo("EBS result info");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(java.util.Optional.empty());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      final MockMvc renderedMockMvc = renderedMockMvc();
      final UserDetail renderingUser = ApplicationTestUtils.buildUser();
      renderingUser.setFunctions(List.of());

      final var result =
          renderedMockMvc
              .perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, renderingUser)
                      .sessionAttr(CASE, ebsCase))
              .andReturn();

      assertThat(result.getResponse().getStatus()).isEqualTo(200);
      assertThat(result.getResponse().getContentAsString())
          .contains("for=\"outcomeCourtCaseNo\"")
          .contains("type=\"text\"")
          .contains("id=\"outcomeCourtCaseNo\"")
          .contains("name=\"outcomeCourtCaseNo\"")
          .doesNotContain("type=\"hidden\" id=\"outcomeCourtCaseNo\"");
    }

    @Test
    @DisplayName("Record proceeding outcome falls back to EBS outcome when no local save exists")
    public void recordProceedingOutcomeUsesEbsOutcomeWhenNoLocalSave() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail().proceedingCaseId("pc1").resultInfo("EBS result info");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      // No local save — no CAAB case outcome record exists.
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(java.util.Optional.empty());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/record-proceeding-outcome")
          .model()
          .hasEntrySatisfying(
              "proceedingOutcome",
              value -> {
                ProceedingOutcomeFormData formData = (ProceedingOutcomeFormData) value;
                assertThat(formData.getResultInfo()).isEqualTo("EBS result info");
              });
    }

    @Test
    @DisplayName("Record proceeding outcome page redirects for read-only case")
    public void recordProceedingOutcomePageRedirectsForReadOnlyCase() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.VIEW_CASE_OUTCOME));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(caseOutcomeService, never()).getCaseOutcome(anyString(), anyInt());
    }

    @Test
    @DisplayName(
        "Record proceeding outcome falls back to EBS outcome when local case outcome has no matching proceeding")
    public void recordProceedingOutcomeShowsBlankWhenProceedingClearedInCaab() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcome =
          new ProceedingOutcomeDetail().proceedingCaseId("pc1").resultInfo("EBS result info");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(new StringDisplayValue().id("P1").displayValue("Proceeding name"))
                  .outcome(ebsOutcome)));

      // A local case outcome exists but there is no matching local proceeding outcome, so this
      // proceeding should still use EBS.
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList())));
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/record-proceeding-outcome")
          .model()
          .hasEntrySatisfying(
              "proceedingOutcome",
              value -> {
                ProceedingOutcomeFormData formData = (ProceedingOutcomeFormData) value;
                assertThat(formData.getResultInfo()).isEqualTo("EBS result info");
              });
    }

    @Test
    @DisplayName(
        "Outcome and awards falls back to EBS for untouched proceeding when other local outcome exists")
    public void outcomeAndAwardsFallsBackToEbsForUntouchedProceedingWhenLocalRecordExists() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail ebsOutcomePc1 =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("EBS outcome 1"));
      final ProceedingOutcomeDetail localOutcomePc2 =
          new ProceedingOutcomeDetail()
              .id(200)
              .proceedingCaseId("pc2")
              .result(new StringDisplayValue().id("R2").displayValue("Local outcome 2"));
      final ProceedingOutcomeDetail ebsOutcomePc2 =
          new ProceedingOutcomeDetail()
              .proceedingCaseId("pc2")
              .result(new StringDisplayValue().id("R3").displayValue("EBS outcome 2"));

      ApplicationDetail ebsCase =
          getEbsCase(selectedCaseRef, 1, "ref", "client", "smith", "clientRef", false, null, null);
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail().proceedingCaseId("pc1").outcome(ebsOutcomePc1),
              new ProceedingDetail().proceedingCaseId("pc2").outcome(ebsOutcomePc2)));

      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              Optional.of(new CaseOutcomeDetail().proceedingOutcomes(List.of(localOutcomePc2))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/outcome-and-awards")
          .model()
          .hasEntrySatisfying(
              "resolvedOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> resolved =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(resolved.get("pc1")).isSameAs(ebsOutcomePc1);
                assertThat(resolved.get("pc2")).isSameAs(localOutcomePc2);
              })
          .hasEntrySatisfying(
              "clearableOutcomes",
              value -> {
                @SuppressWarnings("unchecked")
                Map<String, ProceedingOutcomeDetail> clearable =
                    (Map<String, ProceedingOutcomeDetail>) value;
                assertThat(clearable.get("pc1")).isNull();
                assertThat(clearable.get("pc2")).isSameAs(localOutcomePc2);
              });
    }

    @Test
    @DisplayName("Record proceeding outcome post redirects to outcome and awards")
    public void recordProceedingOutcomePostRedirectsToOutcomeAndAwards() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .id(77)
                  .proceedingCaseId("pc1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      doNothing().when(proceedingOutcomeValidator).validate(any(), any());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(
              Mono.just(
                  new StageEndLookupDetail()
                      .addContentItem(
                          new StageEndLookupValueDetail()
                              .stageEnd("SE1")
                              .description("Stage End 1"))));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(
              Mono.just(
                  new OutcomeResultLookupDetail()
                      .addContentItem(
                          new OutcomeResultLookupValueDetail()
                              .outcomeResult("R1")
                              .outcomeResultDescription("Result 1"))));
      when(lookupService.getCourt(anyString()))
          .thenReturn(
              Mono.just(
                  new CommonLookupDetail()
                      .addContentItem(
                          new CommonLookupValueDetail().code("CT1").description("Court 1"))));
      doNothing()
          .when(caseOutcomeService)
          .updateProceedingOutcome(anyString(), anyInt(), any(), anyString(), any());

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("dateOfFinalWork", "01/01/2026")
                      .param("stageEnd", "SE1")
                      .param("resolutionMethod", "RM1")
                      .param("result", "R1")
                      .param("resultInfo", "Result info")
                      .param("alternativeResolution", "ADR1")
                      .param("adrInfo", "ADR info")
                      .param("courtCode", "CT1")
                      .param("outcomeCourtCaseNo", "123")
                      .param("widerBenefits", "WB1")))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
    }

    @Test
    @DisplayName(
        "Record proceeding outcome post normalises Not Available court placeholders before saving")
    public void recordProceedingOutcomePostNormalisesLegacyCourtPlaceholdersBeforeSaving() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .id(77)
                  .proceedingCaseId("pc1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      doNothing().when(proceedingOutcomeValidator).validate(any(), any());
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(
              Mono.just(
                  new StageEndLookupDetail()
                      .addContentItem(
                          new StageEndLookupValueDetail()
                              .stageEnd("SE1")
                              .description("Stage End 1"))));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(
              Mono.just(
                  new OutcomeResultLookupDetail()
                      .addContentItem(
                          new OutcomeResultLookupValueDetail()
                              .outcomeResult("R1")
                              .outcomeResultDescription("Result 1"))));
      doNothing()
          .when(caseOutcomeService)
          .updateProceedingOutcome(anyString(), anyInt(), any(), anyString(), any());

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .param("dateOfFinalWork", "01/01/2026")
                      .param("stageEnd", "SE1")
                      .param("resolutionMethod", "RM1")
                      .param("result", "R1")
                      .param("resultInfo", "Result info")
                      .param("alternativeResolution", "ADR1")
                      .param("adrInfo", "ADR info")
                      .param("courtCode", "Not Available")
                      .param("courtName", "Not Available")
                      .param("outcomeCourtCaseNo", "123")
                      .param("widerBenefits", "WB1")))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      final ArgumentCaptor<ProceedingOutcomeDetail> outcomeCaptor =
          ArgumentCaptor.forClass(ProceedingOutcomeDetail.class);
      verify(caseOutcomeService)
          .updateProceedingOutcome(
              eq(selectedCaseRef),
              eq(user.getProvider().getId().intValue()),
              outcomeCaptor.capture(),
              eq(user.getLoginId()),
              any());
      assertThat(outcomeCaptor.getValue().getCourtCode()).isNull();
      assertThat(outcomeCaptor.getValue().getCourtName()).isNull();
    }

    @Test
    @DisplayName(
        "Clear proceeding outcome confirmation redirects when only legacy local clear marker exists")
    public void clearProceedingOutcomePageRedirectsWhenLegacyMarkerExists() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail legacyMarker =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .description("Proceeding 1")
              .proceedingType(new StringDisplayValue().id("P1").displayValue("Type 1"));
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(legacyMarker))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
    }

    @Test
    @DisplayName("Clear proceeding outcome confirmation page loads for allowed proceeding")
    public void clearProceedingOutcomePageLoadsForAllowedProceeding() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail localOutcome =
          new ProceedingOutcomeDetail()
              .id(99)
              .proceedingCaseId("pc1")
              .result(new StringDisplayValue().id("R1").displayValue("Local outcome"));
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(localOutcome))));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatusOk()
          .hasViewName("application/clear-proceeding-outcome")
          .model()
          .containsEntry("proceeding", proceeding)
          .containsEntry("proceedingIndex", 0)
          .containsEntry("resolvedOutcome", localOutcome);
    }

    @Test
    @DisplayName("Clear proceeding outcome confirmation redirects when action not allowed")
    public void clearProceedingOutcomePageRedirectsWhenActionNotAllowed() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of())
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
    }

    @Test
    @DisplayName("Clear proceeding outcome confirmation redirects for read-only case")
    public void clearProceedingOutcomePageRedirectsForReadOnlyCase() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.VIEW_CASE_OUTCOME));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(caseOutcomeService, never()).getCaseOutcome(anyString(), anyInt());
    }

    @Test
    @DisplayName("Clear proceeding outcome confirmation rejects negative proceeding index")
    public void clearProceedingOutcomePageRejectsNegativeIndex() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(List.of(new ProceedingDetail().proceedingCaseId("pc1")));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/-1/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .failure()
          .hasCauseInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Could not find proceeding with index: -1");
    }

    @Test
    @DisplayName(
        "Clear proceeding outcome confirmation redirects when only EBS outcome exists and no local persisted outcome")
    public void clearProceedingOutcomePageRedirectsWhenNoLocalPersistedOutcome() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList())));

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");
    }

    @Test
    @DisplayName("Clear proceeding outcome confirm clears data and redirects")
    public void clearProceedingOutcomeConfirmClearsDataAndRedirects() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail localOutcome =
          new ProceedingOutcomeDetail().id(99).proceedingCaseId("pc1").resultInfo("Local outcome");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(localOutcome))));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(caseOutcomeService)
          .clearProceedingOutcome(eq("8"), eq(123), eq("pc1"), eq(user.getLoginId()));
    }

    @Test
    @DisplayName(
        "Clear proceeding outcome confirm redirects without clearing when action not allowed")
    public void clearProceedingOutcomeConfirmRedirectsWhenActionNotAllowed() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of())
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(caseOutcomeService, times(0))
          .clearProceedingOutcome(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    @DisplayName(
        "Clear proceeding outcome confirm redirects without clearing when only EBS outcome exists")
    public void clearProceedingOutcomeConfirmRedirectsWhenNoLocalPersistedOutcome() {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(Collections.emptyList())));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/case/outcome-and-awards");

      verify(caseOutcomeService, never())
          .clearProceedingOutcome(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    @DisplayName("Clear proceeding outcome confirm wraps API failures in CaabApplicationException")
    public void clearProceedingOutcomeConfirmThrowsCaabApplicationExceptionWhenServiceFails() {
      final String selectedCaseRef = "8";
      final ProceedingOutcomeDetail localOutcome =
          new ProceedingOutcomeDetail().id(99).proceedingCaseId("pc1").resultInfo("Local outcome");
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .description("1854553")
              .proceedingCaseId("pc1")
              .availableFunctions(List.of(FunctionConstants.CLEAR_RECORDED_OUTCOME))
              .outcome(new ProceedingOutcomeDetail().id(99));
      ebsCase.setProceedings(List.of(proceeding));
      when(caseOutcomeService.getCaseOutcome(anyString(), anyInt()))
          .thenReturn(
              java.util.Optional.of(
                  new CaseOutcomeDetail().proceedingOutcomes(List.of(localOutcome))));

      doThrow(new CaabApiClientException("Downstream failure"))
          .when(caseOutcomeService)
          .clearProceedingOutcome(eq("8"), eq(123), eq("pc1"), eq(user.getLoginId()));

      assertThat(
              mockMvc.perform(
                  post("/case/outcome-and-awards/proceeding/0/outcome/clear")
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(USER_DETAILS, user)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Failed to clear proceeding outcome.");
    }

    @Test
    @DisplayName("Record proceeding outcome court search pre-populates the existing court")
    public void recordProceedingOutcomeCourtSearchPrePopulatesExistingCourt() throws Exception {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .id(77)
                  .proceedingCaseId("pc1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      var result =
          mockMvc.perform(
              post("/case/outcome-and-awards/proceeding/0/outcome/court-search")
                  .sessionAttr(USER_DETAILS, user)
                  .sessionAttr(CASE, ebsCase)
                  .param("dateOfFinalWork", "01/01/2026")
                  .param("courtCode", "CT1")
                  .param("courtName", "Test Court"));

      assertThat(result)
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/court/search?proceedingIndex=0");

      ProceedingOutcomeFormData savedFormData =
          (ProceedingOutcomeFormData)
              result.getRequest().getSession().getAttribute(PROCEEDING_OUTCOME_FORM_DATA);
      assertThat(savedFormData)
          .hasFieldOrPropertyWithValue("courtCode", "CT1")
          .hasFieldOrPropertyWithValue("courtName", "Test Court");

      CourtSearchCriteria courtSearchCriteria =
          (CourtSearchCriteria)
              result.getRequest().getSession().getAttribute(COURT_SEARCH_CRITERIA);
      assertThat(courtSearchCriteria)
          .hasFieldOrPropertyWithValue("courtCode", "CT1")
          .hasFieldOrPropertyWithValue("courtName", "Test Court");
    }

    @Test
    @DisplayName("Record proceeding outcome court search redirects for read-only case")
    public void recordProceedingOutcomeCourtSearchRedirectsForReadOnlyCase() throws Exception {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.VIEW_CASE_OUTCOME));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .id(77)
                  .proceedingCaseId("pc1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      var result =
          mockMvc.perform(
              post("/case/outcome-and-awards/proceeding/0/outcome/court-search")
                  .sessionAttr(USER_DETAILS, user)
                  .sessionAttr(CASE, ebsCase)
                  .param("dateOfFinalWork", "01/01/2026")
                  .param("courtCode", "CT1")
                  .param("courtName", "Test Court"));

      assertThat(result).hasStatus3xxRedirection().hasRedirectedUrl("/case/outcome-and-awards");
      assertThat(result.getRequest().getSession().getAttribute(PROCEEDING_OUTCOME_FORM_DATA))
          .isNull();
      assertThat(result.getRequest().getSession().getAttribute(COURT_SEARCH_CRITERIA)).isNull();
    }

    @Test
    @DisplayName(
        "Record proceeding outcome court search normalises Not Available court placeholders before preserving")
    public void recordProceedingOutcomeCourtSearchNormalisesLegacyCourtPlaceholders()
        throws Exception {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .id(77)
                  .proceedingCaseId("pc1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      var result =
          mockMvc.perform(
              post("/case/outcome-and-awards/proceeding/0/outcome/court-search")
                  .sessionAttr(USER_DETAILS, user)
                  .sessionAttr(CASE, ebsCase)
                  .param("dateOfFinalWork", "01/01/2026")
                  .param("courtCode", "Not Available")
                  .param("courtName", "Not Available"));

      assertThat(result)
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/court/search?proceedingIndex=0");

      ProceedingOutcomeFormData savedFormData =
          (ProceedingOutcomeFormData)
              result.getRequest().getSession().getAttribute(PROCEEDING_OUTCOME_FORM_DATA);
      assertThat(savedFormData)
          .hasFieldOrPropertyWithValue("courtCode", null)
          .hasFieldOrPropertyWithValue("courtName", null);

      CourtSearchCriteria courtSearchCriteria =
          (CourtSearchCriteria)
              result.getRequest().getSession().getAttribute(COURT_SEARCH_CRITERIA);
      assertThat(courtSearchCriteria)
          .hasFieldOrPropertyWithValue("courtCode", null)
          .hasFieldOrPropertyWithValue("courtName", null);
    }

    @Test
    @DisplayName(
        "Returning from court search keeps the in-progress outcome and applies the chosen court")
    public void recordProceedingOutcomeRestoresInProgressFormDataOnReturnFromCourtSearch()
        throws Exception {
      final String selectedCaseRef = "8";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.OUTCOME_WITH_DISCHARGE));
      ebsCase.setProceedings(
          List.of(
              new ProceedingDetail()
                  .proceedingCaseId("pc1")
                  .description("Proceeding 1")
                  .proceedingType(
                      new StringDisplayValue().id("P1").displayValue("Proceeding name"))));

      // No getCaseOutcome stub: the in-progress form data comes from session, so the controller
      // never falls back to resolving the outcome. Stubbing it fails as an unnecessary stubbing,
      // which is itself the proof that the saved form data is what gets used.
      when(lookupService.getStageEnds("P1", null))
          .thenReturn(Mono.just(new StageEndLookupDetail()));
      when(lookupService.getOutcomeResults("P1", null))
          .thenReturn(Mono.just(new OutcomeResultLookupDetail()));
      when(lookupService.getCommonValues(anyString()))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      // What the user had typed on the outcome screen before going to find a Court, carrying the
      // court the outcome already held.
      final ProceedingOutcomeFormData inProgress = new ProceedingOutcomeFormData();
      inProgress.setDateOfFinalWork("01/01/2026");
      inProgress.setResultInfo("Half-written result info");
      inProgress.setOutcomeCourtCaseNo("CASE-123");
      inProgress.setCourtCode("Not Available");
      inProgress.setCourtName("Not Available");

      final CommonLookupValueDetail chosenCourt =
          new CommonLookupValueDetail()
              .code("127C1")
              .description("Birmingham Civil Justice Centre");

      assertThat(
              mockMvc.perform(
                  get("/case/outcome-and-awards/proceeding/0/outcome")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(PROCEEDING_OUTCOME_FORM_DATA, inProgress)
                      .sessionAttr(SELECTED_COURT, chosenCourt)))
          .hasStatusOk()
          .hasViewName("application/record-proceeding-outcome")
          .model()
          .hasEntrySatisfying(
              "proceedingOutcome",
              value -> {
                ProceedingOutcomeFormData formData = (ProceedingOutcomeFormData) value;
                // Nothing typed before the detour is lost.
                assertThat(formData.getDateOfFinalWork()).isEqualTo("01/01/2026");
                assertThat(formData.getResultInfo()).isEqualTo("Half-written result info");
                assertThat(formData.getOutcomeCourtCaseNo()).isEqualTo("CASE-123");
                // And the Court just chosen replaces whatever the outcome held before.
                assertThat(formData.getCourtCode()).isEqualTo("127C1");
                assertThat(formData.getCourtName()).isEqualTo("Birmingham Civil Justice Centre");
              });
    }

    @Test
    @DisplayName(
        "Case overview screen shows 'Continue Amendment' when AMEND_CASE is available and it's a TDS amendment")
    public void caseOverviewAmendCaseIsTdsAmendmentShowsContinueAmendment() {
      final String selectedCaseRef = "4";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.AMEND_CASE));
      BaseApplicationDetail tdsApplication =
          new BaseApplicationDetail().id(100); // Indicates an amendment

      ProceedingDetail expectedProceeding = new ProceedingDetail().id(2);
      CostStructureDetail expectedCost =
          new CostStructureDetail().addCostEntriesItem(new CostEntryDetail().ebsId("4"));

      ApplicationDetail amendments =
          new ApplicationDetail().proceedings(List.of(expectedProceeding)).costs(expectedCost);

      when(applicationService.getApplication(any())).thenReturn(Mono.just(amendments));
      when(applicationService.isAmendment(any(), any())).thenReturn(Boolean.TRUE);

      assertThat(
              mockMvc.perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(APPLICATION_SUMMARY, tdsApplication)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "availableActions",
              value ->
                  assertThat(value).asInstanceOf(InstanceOfAssertFactories.COLLECTION).hasSize(1));
    }

    @Test
    @DisplayName(
        "Case overview screen shows 'Continue Amendment' when AMEND_CASE is available and there are EBS amendments")
    public void caseOverviewAmendCaseHasEbsAmendmentsShowsContinueAmendment() throws Exception {
      final String selectedCaseRef = "5";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              true,
              1,
              "cost1",
              List.of(FunctionConstants.AMEND_CASE)); // hasEbsAmendments = true

      assertThat(
              mockMvc.perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "availableActions",
              value ->
                  assertThat(value).asInstanceOf(InstanceOfAssertFactories.COLLECTION).hasSize(1));
    }

    @Test
    @DisplayName(
        "Case overview screen filters available actions based on predefined list and ebsCase functions")
    public void caseOverviewFiltersAvailableActions() throws Exception {
      final String selectedCaseRef = "6";
      ApplicationDetail ebsCase =
          getEbsCase(
              selectedCaseRef,
              1,
              "ref",
              "client",
              "smith",
              "clientRef",
              false,
              null,
              null,
              List.of(FunctionConstants.AMEND_CASE, FunctionConstants.BILLING));

      assertThat(
              mockMvc.perform(
                  get("/case/overview")
                      .sessionAttr(USER_DETAILS, user)
                      .sessionAttr(CASE, ebsCase)
                      .sessionAttr(SEARCH_URL, returnUrl)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying(
              "availableActions",
              value ->
                  assertThat(value).asInstanceOf(InstanceOfAssertFactories.COLLECTION).hasSize(2));
    }
  }

  @Nested
  @DisplayName("GET: /case/details")
  class CaseDetails {

    @Test
    @DisplayName("Should return view and model when case details exist")
    void caseDetailsReturnsViewAndModelWhenCaseDetailsExist() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ApplicationSectionDisplay display = ApplicationSectionDisplay.builder().build();
      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(display);

      assertThat(mockMvc.perform(get("/case/details").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/case-details")
          .model()
          .containsEntry("summary", display);
    }

    @Test
    @DisplayName("Should return view and model for case cost details")
    void caseCostDetailsReturnsViewAndModel() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ApplicationSectionDisplay display = ApplicationSectionDisplay.builder().build();

      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(display);

      assertThat(mockMvc.perform(get("/case/details/costs").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/case-cost-details")
          .model()
          .containsEntry("summary", display);
    }

    @Test
    @DisplayName("Should throw exception when case details missing for case cost details")
    void caseCostDetailsThrowsExceptionWhenCaseDetailsMissing() {
      ApplicationDetail ebsCase = new ApplicationDetail();

      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(null);

      assertThat(mockMvc.perform(get("/case/details/costs").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Failed to retrieve case details");
    }

    @Test
    @DisplayName("Should throw exception when case details missing")
    void caseDetailsThrowsExceptionWhenCaseDetailsMissing() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(null);

      assertThat(mockMvc.perform(get("/case/details").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Failed to retrieve case details");
    }
  }

  @Nested
  @DisplayName("GET: /case/details/other-party/{index}")
  class CaseDetailsOtherParty {

    @Test
    @DisplayName("Should return view and model when case details exist")
    void caseDetailsOtherPartyReturnsViewAndModelWhenCaseDetailsExist() {
      OpponentDetail opponent = new OpponentDetail();
      opponent.setType("Individual");
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setOpponents(Collections.singletonList(opponent));
      IndividualDetailsSectionDisplay otherParty =
          new IndividualDetailsSectionDisplay(
              new IndividualGeneralDetailsSectionDisplay(),
              new IndividualAddressContactDetailsSectionDisplay(),
              new IndividualEmploymentDetailsSectionDisplay());
      when(applicationService.getIndividualDetailsSectionDisplay(any())).thenReturn(otherParty);
      assertThat(mockMvc.perform(get("/case/details/other-party/0").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/case-details-other-party")
          .model()
          .containsEntry("otherParty", otherParty);
    }

    @Test
    @DisplayName("Should throw exception when other party list null")
    void caseDetailsOtherPartyThrowsExceptionWhenOtherPartyListNull() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setOpponents(null);

      assertThat(mockMvc.perform(get("/case/details/other-party/0").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Could not find opponent with index 0");
    }

    @Test
    @DisplayName("Should throw exception when other party doesn't exist")
    void caseDetailsOtherPartyThrowsExceptionWhenOtherPartyDoesNotExist() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setOpponents(Collections.emptyList());

      assertThat(mockMvc.perform(get("/case/details/other-party/0").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Could not find opponent with index 0");
    }
  }

  @Nested
  @DisplayName("/case/details/proceeding/{index} tests")
  class CaseDetailsProceeding {

    @Test
    @DisplayName("Should return view and model when case details exist")
    void caseDetailsProceedingReturnsViewAndModelWhenCaseDetailsExist() {
      ProceedingDetail proceeding = new ProceedingDetail();
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setApplicationType(new ApplicationType().id("APP_TYPE"));
      ebsCase.setCategoryOfLaw(new StringDisplayValue());
      ebsCase.setProceedings(Collections.singletonList(proceeding));
      assertThat(mockMvc.perform(get("/case/details/proceeding/0").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/proceeding-details")
          .model()
          .containsEntry("proceeding", proceeding);
    }

    @Test
    @DisplayName("Should throw exception when proceeding list null")
    void caseDetailsProceedingThrowsExceptionWhenOtherPartyListNull() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setProceedings(null);

      assertThat(mockMvc.perform(get("/case/details/proceeding/0").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Could not find proceeding with index: 0");
    }

    @Test
    @DisplayName("Should throw exception when proceeding doesn't exist")
    void caseDetailsProceedingThrowsExceptionWhenOtherPartyDoesNotExist() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setProceedings(List.of());

      assertThat(mockMvc.perform(get("/case/details/proceeding/1").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Could not find proceeding with index: 1");
    }

    @Test
    @DisplayName("Should throw exception when proceeding index is negative")
    void caseDetailsProceedingThrowsExceptionWhenIndexNegative() {
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setProceedings(List.of(new ProceedingDetail()));

      assertThat(mockMvc.perform(get("/case/details/proceeding/-1").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Could not find proceeding with index: -1");
    }

    @Test
    @DisplayName("Should return view and model when case details exist for an organisation")
    void caseDetailsOtherPartyOrganisationReturnsViewAndModelWhenCaseDetailsExist() {
      OpponentDetail opponent = new OpponentDetail();
      opponent.setType("Organisation");
      ApplicationDetail ebsCase = new ApplicationDetail();
      ebsCase.setOpponents(Collections.singletonList(opponent));
      OrganisationDetailsSectionDisplay otherParty =
          new OrganisationDetailsSectionDisplay(
              new OrganisationOrganisationDetailsSectionDisplay(),
              new OrganisationAddressDetailsSectionDisplay());

      when(applicationService.getOrganisationDetailsSectionDisplay(any())).thenReturn(otherParty);
      assertThat(mockMvc.perform(get("/case/details/other-party/0").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/case-details-other-party-organisation")
          .model()
          .containsEntry("otherPartyOrganisation", otherParty);
    }
  }

  @Test
  void handleAbandonGetReturnsCorrectView() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    assertThat(mockMvc.perform(get("/case/amendment/abandon").sessionAttr(APPLICATION, ebsCase)))
        .hasStatusOk()
        .hasViewName("application/amendment-remove");
  }

  @Test
  void handleAbandonPostCallsServiceAndReturnsCorrectView() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    final UserDetail user = buildUserDetail();
    doNothing().when(applicationService).abandonApplication(ebsCase, user);

    assertThat(
            mockMvc.perform(
                post("/case/amendment/abandon")
                    .sessionAttr(APPLICATION, ebsCase)
                    .sessionAttr(USER_DETAILS, user)))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/case/overview");

    verify(applicationService, times(1)).abandonApplication(ebsCase, user);
  }

  @Test
  void handleAbandonPostCallsServiceAndReturnsErrorView() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    final UserDetail user = buildUserDetail();

    doThrow(new CaabApplicationException("Something went wrong"))
        .when(applicationService)
        .abandonApplication(ebsCase, user);

    assertThat(
            mockMvc.perform(
                post("/case/amendment/abandon")
                    .sessionAttr(APPLICATION, ebsCase)
                    .sessionAttr(USER_DETAILS, user)))
        .failure()
        .hasCauseInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("Something went wrong");

    verify(applicationService, times(1)).abandonApplication(ebsCase, user);
  }

  @Test
  void getCaseDetailsViewReturnsViewAndModelForValidIndex() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
    priorAuthority.setType(new StringDisplayValue().id("EXPERT").displayValue("Expert"));
    ebsCase.setPriorAuthorities(List.of(priorAuthority));

    assertThat(mockMvc.perform(get("/case/details/prior-authority/0").sessionAttr(CASE, ebsCase)))
        .hasStatusOk()
        .hasViewName("application/prior-authority-review")
        .model()
        .containsEntry("priorAuthority", priorAuthority);
  }

  @Test
  void getCaseDetailsViewThrowsExceptionWhenPriorAuthoritiesAreEmpty() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    ebsCase.setPriorAuthorities(List.of());

    assertThat(mockMvc.perform(get("/case/details/prior-authority/0").sessionAttr(CASE, ebsCase)))
        .failure()
        .hasCauseInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Could not find prior authority with index: 0");
  }

  @Test
  void getCaseDetailsViewThrowsExceptionForInvalidIndex() {
    ApplicationDetail ebsCase = new ApplicationDetail();
    ebsCase.setPriorAuthorities(List.of(new PriorAuthorityDetail()));

    assertThat(mockMvc.perform(get("/case/details/prior-authority/1").sessionAttr(CASE, ebsCase)))
        .failure()
        .hasCauseInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Could not find prior authority with index: 1");
  }

  @Test
  @DisplayName("editGeneralDetails redirects to delegated functions for emergency app type")
  void editGeneralDetailsRedirectsToDelegatedFunctionsForEmergency() {
    ApplicationDetail tdsApplication = new ApplicationDetail();
    tdsApplication.setId(123);
    tdsApplication.setApplicationType(
        new uk.gov.laa.ccms.caab.model.ApplicationType().id(APP_TYPE_EMERGENCY));

    assertThat(
            mockMvc.perform(
                get("/case/amendment/edit-general-details")
                    .sessionAttr(APPLICATION, tdsApplication)))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/amendments/edit-delegated-functions");
  }

  @Test
  @DisplayName("editGeneralDetails redirects to linked cases for non-emergency app type")
  void editGeneralDetailsRedirectsToLinkedCasesForNonEmergency() {
    ApplicationDetail tdsApplication = new ApplicationDetail();
    tdsApplication.setId(456);
    tdsApplication.setApplicationType(
        new uk.gov.laa.ccms.caab.model.ApplicationType().id("NON_EMERGENCY"));

    assertThat(
            mockMvc.perform(
                get("/case/amendment/edit-general-details")
                    .sessionAttr(APPLICATION, tdsApplication)))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/amendments/sections/linked-cases");
  }

  @Test
  @DisplayName("editGeneralDetails throws exception if application type is null")
  void editGeneralDetailsThrowsIfApplicationTypeNull() {
    ApplicationDetail tdsApplication = new ApplicationDetail();
    tdsApplication.setId(789);

    assertThat(
            mockMvc.perform(
                get("/case/amendment/edit-general-details")
                    .sessionAttr(APPLICATION, tdsApplication)))
        .failure()
        .hasCauseInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("TDS Application type must not be null");
  }

  private ApplicationDetail getEbsCase(
      String selectedCaseRef,
      Integer providerId,
      String providerReference,
      String clientFirstname,
      String clientSurname,
      String clientReference,
      boolean hasEbsAmendments,
      Integer proceedingId,
      String costId) { // Keep existing signature for other tests
    return getEbsCase(
        selectedCaseRef,
        providerId,
        providerReference,
        clientFirstname,
        clientSurname,
        clientReference,
        hasEbsAmendments,
        proceedingId,
        costId,
        List.of(FunctionConstants.AMEND_CASE)); // Default with AMEND_CASE
  }

  // Overloaded method to specify available functions
  private ApplicationDetail getEbsCase(
      String selectedCaseRef,
      Integer providerId,
      String providerReference,
      String clientFirstname,
      String clientSurname,
      String clientReference,
      boolean hasEbsAmendments,
      Integer proceedingId,
      String costId,
      List<String> availableFunctions) {
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(selectedCaseRef)
            .providerDetails(
                new ApplicationProviderDetails()
                    .provider(new IntDisplayValue().id(providerId))
                    .providerCaseReference(providerReference))
            .client(
                new ClientDetail()
                    .firstName(clientFirstname)
                    .surname(clientSurname)
                    .reference(clientReference))
            .availableFunctions(availableFunctions) // Use provided functions
            .amendment(false);

    if (costId != null) {
      ebsCase.setCosts(
          new CostStructureDetail().addCostEntriesItem(new CostEntryDetail().ebsId(costId)));
    }

    if (hasEbsAmendments
        && proceedingId
            != null) { // ensure proceedingId is not null if hasEbsAmendments is true for this setup
      ebsCase.setAmendmentProceedingsInEbs(List.of(new ProceedingDetail().id(proceedingId)));
    }

    return ebsCase;
  }

  private ActiveCase getActiveCase(
      String selectedCaseRef,
      Integer providerId,
      String clientFirstname,
      String clientSurname,
      String clientReference,
      String providerReference) {
    return ActiveCase.builder()
        .caseReferenceNumber(selectedCaseRef)
        .providerId(providerId)
        .client("%s %s".formatted(clientFirstname, clientSurname))
        .clientReferenceNumber(clientReference)
        .providerCaseReferenceNumber(providerReference)
        .build();
  }

  @Nested
  @DisplayName("caseCostAllocation tests")
  class CaseCostAllocationTests {

    @Test
    @DisplayName("Should display cost allocation page with calculated values")
    void shouldDisplayCostAllocationPageWithCalculatedValues() {
      // Given
      final java.math.BigDecimal grantedCost = new java.math.BigDecimal("1000.00");
      final java.math.BigDecimal counselCost1 = new java.math.BigDecimal("300.00");
      final java.math.BigDecimal counselCost2 = new java.math.BigDecimal("200.00");
      final java.math.BigDecimal mainProviderAllocation = new java.math.BigDecimal("500.00");
      final java.math.BigDecimal currentProviderBilled = new java.math.BigDecimal("150.00");

      final ApplicationDetail ebsCase = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      costs.setGrantedCostLimitation(grantedCost);

      final CostEntryDetail counsel1 = new CostEntryDetail();
      counsel1.setRequestedCosts(counselCost1);
      counsel1.setResourceName("Counsel One");

      final CostEntryDetail counsel2 = new CostEntryDetail();
      counsel2.setRequestedCosts(counselCost2);
      counsel2.setResourceName("Counsel Two");

      costs.setCostEntries(List.of(counsel1, counsel2));
      costs.setCurrentProviderBilledAmount(currentProviderBilled);
      ebsCase.setCosts(costs);

      final ApplicationSectionDisplay applicationSectionDisplay =
          ApplicationSectionDisplay.builder().build();

      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(applicationSectionDisplay);
      when(applicationService.calculateMainProviderAllocation(ebsCase))
          .thenReturn(mainProviderAllocation);
      when(applicationService.getCurrentProviderBilledAmount(ebsCase))
          .thenReturn(currentProviderBilled);

      // When/Then
      assertThat(mockMvc.perform(get("/case/details/costs/allocation").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/cost-limit-allocation")
          .model()
          .containsEntry("summary", applicationSectionDisplay)
          .containsEntry("case", ebsCase)
          .containsEntry("mainProviderAllocation", mainProviderAllocation)
          .containsEntry("currentProviderBilledAmount", currentProviderBilled);

      verify(applicationService).calculateMainProviderAllocation(ebsCase);
      verify(applicationService).getCurrentProviderBilledAmount(ebsCase);
    }

    @Test
    @DisplayName("Should handle null current provider billed amount")
    void shouldHandleNullCurrentProviderBilledAmount() {
      // Given
      final ApplicationDetail ebsCase = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      costs.setGrantedCostLimitation(new java.math.BigDecimal("1000.00"));
      costs.setCostEntries(Collections.emptyList());
      costs.setCurrentProviderBilledAmount(null);
      ebsCase.setCosts(costs);

      final ApplicationSectionDisplay applicationSectionDisplay =
          ApplicationSectionDisplay.builder().build();
      final java.math.BigDecimal mainProviderAllocation = new java.math.BigDecimal("1000.00");

      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(applicationSectionDisplay);
      when(applicationService.calculateMainProviderAllocation(ebsCase))
          .thenReturn(mainProviderAllocation);
      when(applicationService.getCurrentProviderBilledAmount(ebsCase)).thenReturn(null);

      // When/Then
      assertThat(mockMvc.perform(get("/case/details/costs/allocation").sessionAttr(CASE, ebsCase)))
          .hasStatusOk()
          .hasViewName("application/cost-limit-allocation")
          .model()
          .containsEntry("summary", applicationSectionDisplay)
          .containsEntry("case", ebsCase)
          .containsEntry("mainProviderAllocation", mainProviderAllocation)
          .containsEntry("currentProviderBilledAmount", null);

      verify(applicationService).calculateMainProviderAllocation(ebsCase);
      verify(applicationService).getCurrentProviderBilledAmount(ebsCase);
    }

    @Test
    @DisplayName("Should throw exception when case details display fails")
    void shouldThrowExceptionWhenCaseDetailsDisplayFails() {
      // Given
      final ApplicationDetail ebsCase = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      ebsCase.setCosts(costs);

      when(applicationService.getCaseDetailsDisplay(ebsCase)).thenReturn(null);

      // When/Then
      assertThat(mockMvc.perform(get("/case/details/costs/allocation").sessionAttr(CASE, ebsCase)))
          .failure()
          .hasCauseInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Failed to retrieve case details");
    }
  }
}
