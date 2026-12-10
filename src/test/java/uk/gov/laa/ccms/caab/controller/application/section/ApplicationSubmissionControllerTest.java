package uk.gov.laa.ccms.caab.controller.application.section;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.CcmsModule.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.ClientActionConstants.ACTION_VIEW;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;
import static uk.gov.laa.ccms.caab.controller.application.section.ApplicationSubmissionController.CHILD_LOOKUP;
import static uk.gov.laa.ccms.caab.controller.application.section.ApplicationSubmissionController.PARENT_LOOKUP;
import static uk.gov.laa.ccms.caab.util.CaabModelUtils.buildApplicationDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildClientDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildUserDetail;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.validation.Errors;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.assessment.model.AuditDetail;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.bean.opponent.AbstractOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityDetailsFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityFlowFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityTypeFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFlowFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataMatterTypeDetails;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataProceedingDetails;
import uk.gov.laa.ccms.caab.bean.validators.application.ProviderDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.CorrespondenceAddressValidator;
import uk.gov.laa.ccms.caab.bean.validators.declaration.DeclarationSubmissionValidator;
import uk.gov.laa.ccms.caab.bean.validators.opponent.IndividualOpponentValidator;
import uk.gov.laa.ccms.caab.bean.validators.opponent.OrganisationOpponentValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityTypeDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingFurtherDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingMatterTypeDetailsValidator;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentName;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.mapper.EbsClientDetailMapper;
import uk.gov.laa.ccms.caab.mapper.ProceedingAndCostsMapper;
import uk.gov.laa.ccms.caab.mapper.SubmissionSummaryDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.context.submission.GeneralDetailsSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.mapper.context.submission.OpponentSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.mapper.context.submission.ProceedingSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.CostLimitDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetails;
import uk.gov.laa.ccms.caab.model.PriorAuthorityDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.summary.GeneralDetailsSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.OpponentsAndOtherPartiesSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.ProceedingAndCostSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.ProviderSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.SubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.AssessmentService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.EvidenceService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.SentApplications;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupValueDetail;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseTransactionResponse;

@ExtendWith(MockitoExtension.class)
class ApplicationSubmissionControllerTest {

  private MockMvc mockMvc;

  @Mock private Model model;

  private static final String ERROR_ATTRIBUTE = "errorMessages";

  @Mock private ApplicationService applicationService;

  @Mock private AssessmentService assessmentService;

  @Mock private LookupService lookupService;

  @Mock private ClientService clientService;

  @Mock private EvidenceService evidenceService;

  @Mock private EbsClientDetailMapper ebsClientDetailMapper;

  @Mock private SubmissionSummaryDisplayMapper submissionSummaryDisplayMapper;

  @Mock private DeclarationSubmissionValidator declarationSubmissionValidator;

  @Mock private ProceedingAndCostsMapper proceedingAndCostsMapper;

  @Mock private ProviderDetailsValidator providerDetailsValidator;
  @Mock private CorrespondenceAddressValidator correspondenceAddressValidator;
  @Mock private ProceedingMatterTypeDetailsValidator matterTypeValidator;
  @Mock private ProceedingDetailsValidator proceedingTypeValidator;
  @Mock private ProceedingFurtherDetailsValidator furtherDetailsValidator;
  @Mock private PriorAuthorityTypeDetailsValidator priorAuthorityTypeValidator;
  @Mock private PriorAuthorityDetailsValidator priorAuthorityDetailsValidator;
  @Mock private OrganisationOpponentValidator organisationOpponentValidator;
  @Mock private IndividualOpponentValidator individualOpponentValidator;

  @Mock private MessageSource messageSource;

  @InjectMocks private ApplicationSubmissionController applicationSubmissionController;

  private ActiveCase activeCase;

  private static final UserDetail userDetail = buildUserDetail();

  @BeforeEach
  public void setup() {
    mockMvc = MockMvcBuilders.standaloneSetup(applicationSubmissionController).build();

    activeCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("abc123")
            .clientReferenceNumber("xyz123")
            .build();
  }

  @Test
  @DisplayName("Test /application/abandon")
  void testViewAbandonApplicationConfirmation() throws Exception {

    mockMvc
        .perform(get("/application/abandon").sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-abandon-confirmation"));
  }

  @Test
  @DisplayName("Test abandonApplication - success")
  void testAbandonApplication() throws Exception {
    final ApplicationDetail applicationDetail = buildApplicationDetail(1, true, new Date());

    when(applicationService.getApplication("1")).thenReturn(Mono.just(applicationDetail));

    mockMvc
        .perform(
            post("/application/abandon/confirmed")
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/home"));

    verify(applicationService, times(1)).abandonApplication(applicationDetail, userDetail);
  }

  @Test
  @DisplayName("Test applicationSummary - success")
  void testApplicationSummary() throws Exception {
    final ApplicationDetail applicationDetail = buildApplicationDetail(1, true, new Date());

    final AssessmentDetail meansTestAssessment = new AssessmentDetail();
    meansTestAssessment.setName(AssessmentRulebase.MEANS.getName());
    final AssessmentDetail meritsTestAssessment = new AssessmentDetail();
    meritsTestAssessment.setName(AssessmentRulebase.MERITS.getName());
    final AssessmentDetails assessmentDetails =
        new AssessmentDetails().content(List.of(meansTestAssessment, meritsTestAssessment));

    final ClientFlowFormData clientFlowFormData = new ClientFlowFormData(ACTION_VIEW);
    final List<AssessmentSummaryEntityLookupValueDetail> assessmentSummaryLookups = List.of();
    final AssessmentSummaryEntityLookupDetail assessmentSummaryEntityLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    assessmentSummaryEntityLookupDetail.setContent(assessmentSummaryLookups);
    final ProceedingSubmissionSummaryMappingContext proceedingContext =
        ProceedingSubmissionSummaryMappingContext.builder().build();
    final OpponentSubmissionSummaryMappingContext opponentContext =
        OpponentSubmissionSummaryMappingContext.builder().build();
    final GeneralDetailsSubmissionSummaryMappingContext generalDetailsContext =
        GeneralDetailsSubmissionSummaryMappingContext.builder().build();

    when(applicationService.getApplication(any())).thenReturn(Mono.just(applicationDetail));
    when(assessmentService.getAssessments(any(), any(), any()))
        .thenReturn(Mono.just(assessmentDetails));
    when(clientService.getClient(any())).thenReturn(Mono.just(buildClientDetail()));
    when(lookupService.getAssessmentSummaryAttributes(any()))
        .thenReturn(Mono.just(assessmentSummaryEntityLookupDetail));
    when(lookupService.getProceedingSubmissionMappingContext())
        .thenReturn(Mono.just(proceedingContext));
    when(lookupService.getOpponentSubmissionMappingContext())
        .thenReturn(Mono.just(opponentContext));
    when(lookupService.getGeneralDetailsSubmissionMappingContext())
        .thenReturn(Mono.just(generalDetailsContext));
    when(ebsClientDetailMapper.toClientFlowFormData(any())).thenReturn(clientFlowFormData);

    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(List.of());
    when(submissionSummaryDisplayMapper.toProviderSummaryDisplay(any()))
        .thenReturn(new ProviderSubmissionSummaryDisplay());
    when(lookupService.getClientSummaryListLookups(any())).thenReturn(Mono.just(new HashMap<>()));
    when(submissionSummaryDisplayMapper.toGeneralDetailsSummaryDisplay(any(), any()))
        .thenReturn(new GeneralDetailsSubmissionSummaryDisplay());
    when(submissionSummaryDisplayMapper.toProceedingAndCostSummaryDisplay(any(), any()))
        .thenReturn(new ProceedingAndCostSubmissionSummaryDisplay());
    when(submissionSummaryDisplayMapper.toOpponentsAndOtherPartiesSummaryDisplay(any(), any()))
        .thenReturn(new OpponentsAndOtherPartiesSubmissionSummaryDisplay());

    mockMvc
        .perform(
            get("/{caseContext}/submit/summary", CaseContext.APPLICATION)
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/application-summary-complete"))
        .andExpect(model().attributeExists("submissionSummary"));

    verify(applicationService, times(1)).getApplication(any());
    verify(assessmentService, times(1)).getAssessments(any(), any(), any());
    verify(clientService, times(1)).getClient(any());
    verify(lookupService, times(1)).getAssessmentSummaryAttributes(PARENT_LOOKUP);
    verify(lookupService, times(1)).getAssessmentSummaryAttributes(CHILD_LOOKUP);
    verify(lookupService, times(1)).getProceedingSubmissionMappingContext();
    verify(lookupService, times(1)).getOpponentSubmissionMappingContext();
    verify(lookupService, times(1)).getGeneralDetailsSubmissionMappingContext();
  }

  @Test
  @DisplayName("Test applicationSummary print - success")
  void testApplicationSummaryPrint() throws Exception {
    final SubmissionSummaryDisplay submissionSummary = SubmissionSummaryDisplay.builder().build();

    mockMvc
        .perform(
            get("/application/summary/print").sessionAttr(SUBMISSION_SUMMARY, submissionSummary))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/application-summary-complete-printable"))
        .andExpect(model().attributeExists("submissionSummary"));

    Mockito.verifyNoInteractions(
        applicationService,
        assessmentService,
        clientService,
        lookupService,
        submissionSummaryDisplayMapper);
  }

  @Test
  @DisplayName("Test applicationSummaryPost - success")
  void testApplicationSummaryPost_success() throws Exception {
    final String applicationId = "12345";
    final UserDetail mockUser = buildUserDetail();
    final ActiveCase mockActiveCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("caseRef123")
            .clientReferenceNumber("clientRef456")
            .build();
    final SummarySubmissionFormData formData = new SummarySubmissionFormData();
    final SubmissionSummaryDisplay submissionSummary = SubmissionSummaryDisplay.builder().build();

    mockMvc
        .perform(
            post("/{caseContext}/submit/summary", CaseContext.APPLICATION)
                .flashAttr("summarySubmissionFormData", formData)
                .sessionAttr(SUBMISSION_SUMMARY, submissionSummary)
                .sessionAttr(APPLICATION_ID, applicationId)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(ACTIVE_CASE, mockActiveCase))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/declaration"));

    Mockito.verifyNoInteractions(
        applicationService,
        assessmentService,
        clientService,
        lookupService,
        submissionSummaryDisplayMapper);
  }

  @Test
  @DisplayName("Test applicationDeclaration GET - success")
  void testApplicationDeclarationGet_success() throws Exception {
    final DeclarationLookupDetail declarationLookupDetail = new DeclarationLookupDetail();
    final List<DynamicCheckbox> checkboxes = List.of(new DynamicCheckbox());

    when(lookupService.getDeclarations(any())).thenReturn(Mono.just(declarationLookupDetail));
    when(submissionSummaryDisplayMapper.toDeclarationFormDataDynamicOptionList(any()))
        .thenReturn(checkboxes);

    mockMvc
        .perform(get("/application/declaration"))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/application-submit-declaration"))
        .andExpect(model().attributeExists("summarySubmissionFormData"));

    verify(lookupService, times(1)).getDeclarations(any());
    verify(submissionSummaryDisplayMapper, times(1))
        .toDeclarationFormDataDynamicOptionList(declarationLookupDetail);
  }

  @Test
  @DisplayName("Test applicationDeclarationPost - success")
  void testApplicationDeclarationPost_success() throws Exception {
    final SummarySubmissionFormData formData = new SummarySubmissionFormData();

    // Mock user session attributes
    final UserDetail mockUser = buildUserDetail();
    final ActiveCase mockActiveCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("caseRef123")
            .clientReferenceNumber("clientRef456")
            .draftApplication(true)
            .build();

    // Mock evidence service behavior
    final EvidenceDocumentDetails mockEvidenceDocDetails = mock(EvidenceDocumentDetails.class);
    when(evidenceService.getEvidenceDocumentsForCase(anyString(), eq(APPLICATION)))
        .thenReturn(Mono.just(mockEvidenceDocDetails));
    doNothing().when(evidenceService).registerPreviouslyUploadedDocuments(any(), any());
    when(evidenceService.uploadAndUpdateDocuments(any(), anyString(), eq(null), any()))
        .thenReturn(Mono.empty());
    final List<BaseEvidenceDocumentDetail> registeredDocs =
        List.of(new BaseEvidenceDocumentDetail().id(5).registeredDocumentId("REG-5"));
    when(evidenceService.getRegisteredDocumentsForSubmission("1", "caseRef123", APPLICATION))
        .thenReturn(Mono.just(registeredDocs));

    // Mock application service
    final ApplicationDetail mockApplicationDetail = mock(ApplicationDetail.class);
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(mockApplicationDetail));

    // Mock assessment service
    final AssessmentDetails mockMeansAssessments = mock(AssessmentDetails.class);
    final AssessmentDetails mockMeritsAssessments = mock(AssessmentDetails.class);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(Mono.just(mockMeansAssessments))
        .thenReturn(Mono.just(mockMeritsAssessments));

    // Mock application service case creation
    final CaseTransactionResponse mockCaseTransactionResponse = mock(CaseTransactionResponse.class);
    when(applicationService.createCase(any(), any(), any(), any(), any()))
        .thenReturn(mockCaseTransactionResponse);
    when(mockCaseTransactionResponse.getTransactionId()).thenReturn("transactionId123");

    // Perform the test
    final MockHttpSession session = new MockHttpSession();
    mockMvc
        .perform(
            post("/application/declaration")
                .session(session)
                .flashAttr("summarySubmissionFormData", formData)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(ACTIVE_CASE, mockActiveCase))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/%s".formatted(SUBMISSION_SUBMIT_CASE)));
    assertEquals(Optional.of("transactionId123"), SentApplications.transactionFor(session, 1));

    // Verify interactions
    verify(declarationSubmissionValidator, times(1)).validate(any(), any());
    verify(evidenceService, times(1)).getEvidenceDocumentsForCase(anyString(), eq(APPLICATION));
    verify(evidenceService, times(1)).registerPreviouslyUploadedDocuments(any(), any());
    verify(evidenceService, times(1)).uploadAndUpdateDocuments(any(), anyString(), eq(null), any());
    verify(applicationService, times(1)).getApplication(anyString());
    verify(assessmentService, times(2)).getAssessments(anyList(), anyString(), anyString());
    verify(applicationService, times(1)).createCase(any(), any(), any(), any(), eq(registeredDocs));
    // Once sent, the application is no longer treated as a draft.
    assertFalse(mockActiveCase.isDraftApplication());

    // Ensure no other interactions occur
    Mockito.verifyNoMoreInteractions(applicationService, evidenceService, assessmentService);
  }

  @Test
  @DisplayName("Test /application/validate - success and validation failure")
  void testApplicationValidate() throws Exception {

    // Mock user session attributes
    final UserDetail mockUser = buildUserDetail();

    final String applicationId = "12345";

    // Mocking the data returned by the service methods
    final ApplicationFormData mockProviderDetails = new ApplicationFormData();
    final AddressFormData mockGeneralDetails = new AddressFormData();

    final ProceedingDetail mockProceedingDetail = new ProceedingDetail();
    mockProceedingDetail.setTypeOfOrder(
        new StringDisplayValue().id("orderTypeId").displayValue("Order Type"));

    final PriorAuthorityDetail mockPriorAuthorityDetail = new PriorAuthorityDetail();

    final ApplicationDetail mockApplicationDetail = new ApplicationDetail();
    mockApplicationDetail.setProceedings(List.of(mockProceedingDetail));
    mockApplicationDetail.setPriorAuthorities(List.of(mockPriorAuthorityDetail));

    final IndividualOpponentFormData mockIndividualOpponent = new IndividualOpponentFormData();
    mockIndividualOpponent.setRelationshipToCase("OPP");
    final List<AbstractOpponentFormData> mockOpponents = List.of(mockIndividualOpponent);

    final RelationshipToCaseLookupValueDetail relationship =
        new RelationshipToCaseLookupValueDetail();
    relationship.setCode("OPP");
    relationship.setDateOfBirthMandatory(false);

    final RelationshipToCaseLookupDetail mockPersonToCaseRelationships =
        new RelationshipToCaseLookupDetail();
    mockPersonToCaseRelationships.setContent(List.of(relationship));

    final ProceedingFlowFormData proceedingFlowFormData = new ProceedingFlowFormData("edit");
    proceedingFlowFormData.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
    proceedingFlowFormData.setProceedingDetails(new ProceedingFormDataProceedingDetails());

    final PriorAuthorityFlowFormData priorAuthorityFlowFormData =
        new PriorAuthorityFlowFormData("edit");
    priorAuthorityFlowFormData.setPriorAuthorityTypeFormData(new PriorAuthorityTypeFormData());
    priorAuthorityFlowFormData.setPriorAuthorityDetailsFormData(
        new PriorAuthorityDetailsFormData());

    when(applicationService.getMonoProviderDetailsFormData(applicationId))
        .thenReturn(Mono.just(mockProviderDetails));
    when(applicationService.getMonoCorrespondenceAddressFormData(applicationId))
        .thenReturn(Mono.just(mockGeneralDetails));
    when(applicationService.getApplication(applicationId))
        .thenReturn(Mono.just(mockApplicationDetail));
    when(applicationService.getOpponents(applicationId)).thenReturn(mockOpponents);
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(mockPersonToCaseRelationships));
    when(lookupService.getOrderTypeDescription(any()))
        .thenReturn(Mono.just("Order Type Description"));

    when(proceedingAndCostsMapper.toProceedingFlow(any(), any()))
        .thenReturn(proceedingFlowFormData);
    when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any()))
        .thenReturn(priorAuthorityFlowFormData);

    // Mock validation errors
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject("provider.required", "Provider validation failed.");
              return null;
            })
        .when(providerDetailsValidator)
        .validate(any(), any());

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject("correspondence.required", "General details validation failed.");
              return null;
            })
        .when(correspondenceAddressValidator)
        .validate(any(), any());

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject("proceeding.required", "Proceeding validation failed.");
              return null;
            })
        .when(matterTypeValidator)
        .validate(any(), any());

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.APPLICATION)
                    .sessionAttr(APPLICATION_ID, applicationId)
                    .sessionAttr(USER_DETAILS, mockUser))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("providerDetailsErrors"))
        .andExpect(model().attributeExists("generalDetailsErrors"))
        .andExpect(model().attributeExists("proceedingsErrors"))
        .andExpect(model().attributeExists("generalDetailsFormData"))
        .andExpect(model().attributeExists("providerDetailsFormData"));

    verify(applicationService).getMonoProviderDetailsFormData(applicationId);
    verify(applicationService).getMonoCorrespondenceAddressFormData(applicationId);
    verify(applicationService).getApplication(applicationId);
    verify(applicationService).getOpponents(applicationId);
    verify(providerDetailsValidator).validate(any(), any());
    verify(correspondenceAddressValidator).validate(any(), any());
    verify(matterTypeValidator).validate(any(), any());
  }

  @Test
  @DisplayName("Amendment validate - ECF means in progress blocks submit")
  void testAmendmentValidate_meansIncompleteBlocks() throws Exception {
    final ApplicationDetail amendment = amendmentApplication(true, true, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("INCOMPLETE", "COMPLETE");
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("meansAssessmentErrors"))
        .andExpect(model().attributeDoesNotExist("meritsAssessmentErrors"));
  }

  @Test
  @DisplayName("Amendment validate - ECF no means assessment requires reassessment")
  void testAmendmentValidate_meansReassessmentRequired() throws Exception {
    final ApplicationDetail amendment = amendmentApplication(true, false, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments(null, "COMPLETE");
    when(assessmentService.isMeansReassessmentRequired(any(), any(), any())).thenReturn(true);
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("meansAssessmentErrors"));
  }

  @Test
  @DisplayName("Amendment validate - merits in progress blocks submit (non-ECF means ignored)")
  void testAmendmentValidate_meritsIncompleteBlocks() throws Exception {
    final ApplicationDetail amendment = amendmentApplication(false, false, true);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("COMPLETE", "INCOMPLETE");

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    // A complete means assessment with no reassessment required does not block; only merits does.
    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("meritsAssessmentErrors"))
        .andExpect(model().attributeDoesNotExist("meansAssessmentErrors"));
  }

  @Test
  @DisplayName(
      "Amendment validate - ECF started means blocks submit even when amended flag is unset")
  void testAmendmentValidate_meansStartedButFlagUnsetBlocks() throws Exception {
    // MNLA available, means assessment started (INCOMPLETE) but meansAmended flag is false. The
    // completeness gate must still fire because the amended flag is not reliably populated for
    // standard amendments before submit-validation.
    final ApplicationDetail amendment = amendmentApplication(true, false, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("INCOMPLETE", "COMPLETE");
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);
    // Means status is INCOMPLETE so the reassessment gate (Gate A) is skipped and
    // isMeansReassessmentRequired is never consulted - completeness (Gate B) blocks it.

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("meansAssessmentErrors"));
  }

  @Test
  @DisplayName("Amendment validate - non-ECF started means does not block submit")
  void testAmendmentValidate_meansStartedNonEcfDoesNotBlock() throws Exception {
    // Without MNLA the means assessment is not part of the amendment, so even a started/INCOMPLETE
    // means status must not block submission.
    final ApplicationDetail amendment = amendmentApplication(false, false, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("INCOMPLETE", "COMPLETE");
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(redirectedUrl("/amendments/submit/summary"));
  }

  @Test
  @DisplayName("Amendment validate - started merits blocks submit even when amended flag is unset")
  void testAmendmentValidate_meritsStartedButFlagUnsetBlocks() throws Exception {
    // meritsAmended is false, but the merits assessment has actually been started (INCOMPLETE).
    // The completeness gate must still fire because the amended flag is not reliably persisted
    // before submit-validation.
    final ApplicationDetail amendment = amendmentApplication(false, false, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("COMPLETE", "INCOMPLETE");
    // Non-ECF, non-MNLA amendment: means validation is skipped. Merits status is INCOMPLETE so the
    // merits reassessment gate (Gate A) is also skipped - completeness (Gate B) blocks it.

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("meritsAssessmentErrors"));
  }

  @Test
  @DisplayName("Amendment validate - untouched merits (not started) does not block submit")
  void testAmendmentValidate_meritsNotStartedDoesNotBlock() throws Exception {
    // No merits assessment for this amendment (null/NOT_STARTED) and not amended: merits must not
    // be forced complete, matching old PUI where an untouched assessment is out of scope.
    final ApplicationDetail amendment = amendmentApplication(false, false, false);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("COMPLETE", null);
    // Non-ECF, non-MNLA amendment: means validation is skipped. Merits has no assessment yet, so
    // the
    // merits reassessment gate is consulted and returns false.
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(redirectedUrl("/amendments/submit/summary"));
  }

  @Test
  @DisplayName("Amendment validate - ECF means and merits complete passes")
  void testAmendmentValidate_assessmentsCompletePass() throws Exception {
    final ApplicationDetail amendment = amendmentApplication(true, true, true);
    stubAmendmentValidationCommon(amendment);
    stubAssessments("COMPLETE", "COMPLETE");
    when(assessmentService.isMeansReassessmentRequired(any(), any(), any())).thenReturn(false);
    when(assessmentService.isMeritsReassessmentRequired(any(), any(), any(), any()))
        .thenReturn(false);

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(redirectedUrl("/amendments/submit/summary"));
  }

  @Test
  @DisplayName(
      "Amendment validate - base form errors short-circuit amendment assessment validation")
  void testAmendmentValidate_baseErrorsSkipAssessmentValidation() throws Exception {
    final ApplicationDetail amendment = amendmentApplication(true, true, true);
    stubAmendmentValidationCommon(amendment);
    // Inject a base (provider details) validation error so baseErrors is true before assessment
    // validation would run.
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject("provider.required", "Provider details validation failed.");
              return null;
            })
        .when(providerDetailsValidator)
        .validate(any(), any());

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("providerDetailsErrors"))
        .andExpect(model().attributeDoesNotExist("meansAssessmentErrors"))
        .andExpect(model().attributeDoesNotExist("meritsAssessmentErrors"));
    // The (blocking, SOA-touching) amendment assessment validation must be skipped entirely.
    verify(assessmentService, never()).getAssessments(any(), any(), any());
    verify(assessmentService, never()).isMeansReassessmentRequired(any(), any(), any());
    verify(assessmentService, never()).isMeritsReassessmentRequired(any(), any(), any(), any());
  }

  @Test
  @DisplayName("GET submit/summary - already submitted redirects to alreadySubmitted page")
  void testApplicationSummary_alreadySubmittedRedirects() throws Exception {
    final UserDetail mockUser = buildUserDetail();
    final ActiveCase mockActiveCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("caseRef123")
            .clientReferenceNumber("clientRef456")
            .build();

    mockMvc
        .perform(
            get("/{caseContext}/submit/summary", CaseContext.AMENDMENTS)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(ACTIVE_CASE, mockActiveCase)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/submissions/alreadySubmitted?returnUrl=/case/overview"));
  }

  @Test
  @DisplayName("GET submit/summary - application already submitted redirects with home return URL")
  void testApplicationSummary_applicationAlreadySubmittedRedirects() throws Exception {
    final UserDetail mockUser = buildUserDetail();
    final ActiveCase mockActiveCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("caseRef123")
            .clientReferenceNumber("clientRef456")
            .build();

    mockMvc
        .perform(
            get("/{caseContext}/submit/summary", CaseContext.APPLICATION)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(ACTIVE_CASE, mockActiveCase)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/submissions/alreadySubmitted?returnUrl=/home"));
  }

  @Test
  @DisplayName(
      "GET submit/summary - amendment with missing ACTIVE_CASE redirects to alreadySubmitted")
  void testApplicationSummary_amendmentMissingActiveCaseRedirects() throws Exception {
    final UserDetail mockUser = buildUserDetail();

    mockMvc
        .perform(
            get("/{caseContext}/submit/summary", CaseContext.AMENDMENTS)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/submissions/alreadySubmitted?returnUrl=/case/overview"));
  }

  @Test
  @DisplayName("POST submit/summary - already submitted redirects to alreadySubmitted page")
  void testApplicationSummaryPost_alreadySubmittedRedirects() throws Exception {
    final UserDetail mockUser = buildUserDetail();
    final SubmissionSummaryDisplay submissionSummary = SubmissionSummaryDisplay.builder().build();
    final ActiveCase mockActiveCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("caseRef123")
            .clientReferenceNumber("clientRef456")
            .build();

    mockMvc
        .perform(
            post("/{caseContext}/submit/summary", CaseContext.AMENDMENTS)
                .sessionAttr(USER_DETAILS, mockUser)
                .sessionAttr(ACTIVE_CASE, mockActiveCase)
                .sessionAttr(APPLICATION_ID, String.valueOf(mockActiveCase.getApplicationId()))
                .sessionAttr(SUBMISSION_SUMMARY, submissionSummary)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/submissions/alreadySubmitted?returnUrl=/case/overview"));
  }

  private ApplicationDetail amendmentApplication(
      final boolean meansLegalAmendment, final boolean meansAmended, final boolean meritsAmended) {
    final ApplicationDetail amendment = new ApplicationDetail();
    amendment.setCaseReferenceNumber("abc123");
    amendment.setAmendment(true);
    amendment.setMeansAssessmentAmended(meansAmended);
    amendment.setMeritsAssessmentAmended(meritsAmended);
    amendment.setProceedings(List.of());
    amendment.setPriorAuthorities(List.of());
    amendment.setCostLimit(new CostLimitDetail().changed(true));
    if (meansLegalAmendment) {
      amendment.setAvailableFunctions(List.of("MNLA"));
    }
    return amendment;
  }

  private void stubAmendmentValidationCommon(final ApplicationDetail amendment) {
    when(applicationService.getMonoProviderDetailsFormData(any()))
        .thenReturn(Mono.just(new ApplicationFormData()));
    when(applicationService.getMonoCorrespondenceAddressFormData(any()))
        .thenReturn(Mono.just(new AddressFormData()));
    when(applicationService.getApplication("1")).thenReturn(Mono.just(amendment));
    when(applicationService.getOpponents(any())).thenReturn(List.of());
    // Validation error messages are resolved via MessageSource; only the error-producing scenarios
    // hit this, so it is stubbed leniently.
    lenient()
        .when(messageSource.getMessage(anyString(), any(), any()))
        .thenReturn("Validation error");
  }

  private void stubAssessments(final String meansStatus, final String meritsStatus) {
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenAnswer(
            invocation -> {
              final List<String> names = invocation.getArgument(0);
              final boolean isMeans = names.contains(AssessmentName.MEANS.getName());
              final String status = isMeans ? meansStatus : meritsStatus;
              if (status == null) {
                return Mono.just(new AssessmentDetails().content(List.of()));
              }
              final AssessmentDetail assessment = new AssessmentDetail();
              assessment.setName(
                  isMeans ? AssessmentName.MEANS.getName() : AssessmentName.MERITS.getName());
              assessment.setStatus(status);
              assessment.setAuditDetail(new AuditDetail());
              return Mono.just(new AssessmentDetails().content(List.of(assessment)));
            });
  }

  @Test
  @DisplayName("Test validateProceedings with proceeding errors")
  void testValidateProceedings_WithErrors() {
    // Mock ProceedingDetail and ProceedingFlowFormData
    final ProceedingDetail proceedingDetail = new ProceedingDetail();
    proceedingDetail.setTypeOfOrder(
        new StringDisplayValue().id("orderTypeId").displayValue("Order Type"));

    final ProceedingFlowFormData proceedingFlowFormData = new ProceedingFlowFormData("edit");
    proceedingFlowFormData.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
    proceedingFlowFormData.setProceedingDetails(new ProceedingFormDataProceedingDetails());

    when(lookupService.getOrderTypeDescription(any()))
        .thenReturn(Mono.just("Order Type Description"));

    when(proceedingAndCostsMapper.toProceedingFlow(any(), any()))
        .thenReturn(proceedingFlowFormData);

    // Mock validation for MatterTypeDetails
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "proceedingMatterTypeDetails.required", "Matter Type validation failed.");
              return null;
            })
        .when(matterTypeValidator)
        .validate(any(), any());

    // Mock validation for FurtherDetails
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "proceedingFurtherDetails.required", "Further Details validation failed.");
              return null;
            })
        .when(furtherDetailsValidator)
        .validate(any(), any());

    when(model.containsAttribute("proceedingMatterTypeDetails")).thenReturn(true);
    when(model.getAttribute("proceedingMatterTypeDetails"))
        .thenReturn(List.of("Matter Type validation failed."));

    when(model.containsAttribute("proceedingTypeDetails")).thenReturn(true);
    when(model.getAttribute("proceedingTypeDetails"))
        .thenReturn(List.of("Proceeding Type validation failed."));

    when(model.containsAttribute("proceedingFurtherDetails")).thenReturn(true);
    when(model.getAttribute("proceedingFurtherDetails"))
        .thenReturn(List.of("Further Details validation failed."));

    final List<ProceedingDetail> proceedings = List.of(proceedingDetail);

    final boolean result =
        Boolean.TRUE.equals(
            applicationSubmissionController.validateProceedings(proceedings, model).block());

    assertTrue(result);
  }

  @Test
  @DisplayName("Test validateProceedings with no proceedings returns false")
  void testValidateProceedings_WithNoProceedings() {
    final List<ProceedingDetail> proceedings = List.of();

    final boolean result =
        Boolean.TRUE.equals(
            applicationSubmissionController.validateProceedings(proceedings, model).block());

    assertFalse(result);
  }

  @Test
  @DisplayName("Test validateProceedings with null proceedings returns false")
  void testValidateProceedings_WithNullProceedings() {
    final boolean result =
        Boolean.TRUE.equals(
            applicationSubmissionController.validateProceedings(null, model).block());

    assertFalse(result);
  }

  @Test
  @DisplayName("Test validatePriorAuthorities with PriorAuthority errors")
  void testValidatePriorAuthorities_WithErrors() {
    final PriorAuthorityDetail priorAuthorityDetail = new PriorAuthorityDetail();
    final PriorAuthorityFlowFormData priorAuthorityFlowFormData =
        new PriorAuthorityFlowFormData("edit");
    priorAuthorityFlowFormData.setPriorAuthorityTypeFormData(new PriorAuthorityTypeFormData());
    priorAuthorityFlowFormData.setPriorAuthorityDetailsFormData(
        new PriorAuthorityDetailsFormData());

    when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any()))
        .thenReturn(priorAuthorityFlowFormData);

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "priorAuthorityType.required", "Prior Authority Type validation failed.");
              return null;
            })
        .when(priorAuthorityTypeValidator)
        .validate(any(), any());

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "priorAuthorityDetails.required", "Prior Authority Details validation failed.");
              return null;
            })
        .when(priorAuthorityDetailsValidator)
        .validate(any(), any());

    when(model.containsAttribute("priorAuthorityType")).thenReturn(true);
    when(model.getAttribute("priorAuthorityType"))
        .thenReturn(List.of("Prior Authority Type validation failed."));

    when(model.containsAttribute("priorAuthorityDetails")).thenReturn(true);
    when(model.getAttribute("priorAuthorityDetails"))
        .thenReturn(List.of("Prior Authority Details validation failed."));

    final List<PriorAuthorityDetail> priorAuthorities = List.of(priorAuthorityDetail);

    final boolean result =
        applicationSubmissionController.validatePriorAuthorities(priorAuthorities, model, false);

    assertTrue(result);
  }

  @Test
  @DisplayName("Test validatePriorAuthorities with no PriorAuthorities returns false")
  void testValidatePriorAuthorities_WithNoPriorAuthorities() {
    final List<PriorAuthorityDetail> priorAuthorities = List.of();

    boolean result =
        applicationSubmissionController.validatePriorAuthorities(priorAuthorities, model, false);

    assertFalse(result);
  }

  @Test
  @DisplayName("Test validatePriorAuthorities with null PriorAuthorities returns false")
  void testValidatePriorAuthorities_WithNullPriorAuthorities() {
    final boolean result =
        applicationSubmissionController.validatePriorAuthorities(null, model, false);

    assertFalse(result);
  }

  @Test
  @DisplayName(
      "Test validateOpponents with IndividualOpponentFormData returns true with errors and date of birth not mandatory")
  void testValidateOpponents_WithIndividualOpponentErrors_DateOfBirthNotMandatory() {
    final IndividualOpponentFormData opponent = new IndividualOpponentFormData();
    opponent.setRelationshipToCase("OPP");
    final List<AbstractOpponentFormData> opponents = List.of(opponent);

    final RelationshipToCaseLookupValueDetail relationship =
        new RelationshipToCaseLookupValueDetail();
    relationship.setCode("OPP");
    relationship.setDateOfBirthMandatory(false);
    final RelationshipToCaseLookupDetail mockPersonToCaseRelationships =
        new RelationshipToCaseLookupDetail();
    mockPersonToCaseRelationships.setContent(List.of(relationship));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(mockPersonToCaseRelationships));

    final ArgumentCaptor<IndividualOpponentFormData> opponentCaptor =
        ArgumentCaptor.forClass(IndividualOpponentFormData.class);

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "individualOpponent.required", "Error: Individual opponent validation failed.");
              return null;
            })
        .when(individualOpponentValidator)
        .validate(opponentCaptor.capture(), any());

    when(model.containsAttribute("individualOpponent")).thenReturn(true);
    when(model.getAttribute("individualOpponent")).thenReturn(List.of("Error 1"));

    final boolean result =
        applicationSubmissionController.validateOpponents(opponents, model, false);

    assertTrue(result);
    assertFalse(opponentCaptor.getValue().isDateOfBirthMandatory());
  }

  @Test
  @DisplayName(
      "Test validateOpponents with IndividualOpponentFormData returns true with errors and date of birth mandatory")
  void testValidateOpponents_WithIndividualOpponentErrors_DateOfBirthMandatory() {
    final IndividualOpponentFormData opponent = new IndividualOpponentFormData();
    opponent.setRelationshipToCase("CHILD");
    final List<AbstractOpponentFormData> opponents = List.of(opponent);

    final RelationshipToCaseLookupValueDetail relationship =
        new RelationshipToCaseLookupValueDetail();
    relationship.setCode("CHILD");
    relationship.setDateOfBirthMandatory(true);

    final RelationshipToCaseLookupDetail mockPersonToCaseRelationships =
        new RelationshipToCaseLookupDetail();
    mockPersonToCaseRelationships.setContent(List.of(relationship));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(mockPersonToCaseRelationships));

    final ArgumentCaptor<IndividualOpponentFormData> opponentCaptor =
        ArgumentCaptor.forClass(IndividualOpponentFormData.class);

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "individualOpponent.required", "Error: Individual opponent validation failed.");
              return null;
            })
        .when(individualOpponentValidator)
        .validate(opponentCaptor.capture(), any());

    when(model.containsAttribute("individualOpponent")).thenReturn(true);
    when(model.getAttribute("individualOpponent")).thenReturn(List.of("Error 1"));

    final boolean result =
        applicationSubmissionController.validateOpponents(opponents, model, false);

    assertTrue(result);
    assertTrue(opponentCaptor.getValue().isDateOfBirthMandatory());
  }

  @Test
  @DisplayName("Test validateOpponents with OrganisationOpponentFormData returns true with errors")
  void testValidateOpponents_WithOrganisationOpponentErrors() {
    final List<AbstractOpponentFormData> opponents = List.of(new OrganisationOpponentFormData());

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.reject(
                  "organisationOpponent.required",
                  "Error: Organisation opponent validation failed.");
              return null;
            })
        .when(organisationOpponentValidator)
        .validate(any(), any());

    when(model.containsAttribute("organisationOpponent")).thenReturn(true);
    when(model.getAttribute("organisationOpponent")).thenReturn(List.of("Error 1"));

    final boolean result =
        applicationSubmissionController.validateOpponents(opponents, model, false);

    assertTrue(result);
  }

  @Test
  @DisplayName("Test validateOpponents with no opponents returns false")
  void testValidateOpponents_WithNoOpponents() {
    final List<AbstractOpponentFormData> opponents = List.of();

    final boolean result =
        applicationSubmissionController.validateOpponents(opponents, model, false);

    assertFalse(result);
  }

  @Test
  @DisplayName("Test validateOpponents with null opponents returns false")
  void testValidateOpponents_WithNullOpponents() {
    final boolean result = applicationSubmissionController.validateOpponents(null, model, false);

    assertFalse(result);
  }

  @Test
  @DisplayName("validatePriorAuthorities - amendment suppresses a missing justification")
  void testValidatePriorAuthorities_amendmentSuppressesJustification() {
    final PriorAuthorityFlowFormData flow = new PriorAuthorityFlowFormData("edit");
    flow.setPriorAuthorityTypeFormData(new PriorAuthorityTypeFormData());
    flow.setPriorAuthorityDetailsFormData(new PriorAuthorityDetailsFormData());
    when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any())).thenReturn(flow);

    doNothing().when(priorAuthorityTypeValidator).validate(any(), any());
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.rejectValue("justification", "required", "Enter a justification.");
              return null;
            })
        .when(priorAuthorityDetailsValidator)
        .validate(any(), any());

    final List<PriorAuthorityDetail> priorAuthorities = List.of(new PriorAuthorityDetail());

    // Application blocks; amendment suppresses.
    lenient().when(model.containsAttribute("priorAuthorityDetails")).thenReturn(true);
    lenient()
        .when(model.getAttribute("priorAuthorityDetails"))
        .thenReturn(List.of("Enter a justification."));
    assertTrue(
        applicationSubmissionController.validatePriorAuthorities(priorAuthorities, model, false));
    assertFalse(
        applicationSubmissionController.validatePriorAuthorities(priorAuthorities, model, true));
  }

  @Test
  @DisplayName("validateOpponents - amendment suppresses a missing opponent title")
  void testValidateOpponents_amendmentSuppressesTitle() {
    final IndividualOpponentFormData opponent = new IndividualOpponentFormData();
    opponent.setRelationshipToCase("OPP");
    final List<AbstractOpponentFormData> opponents = List.of(opponent);

    final RelationshipToCaseLookupValueDetail relationship =
        new RelationshipToCaseLookupValueDetail();
    relationship.setCode("OPP");
    relationship.setDateOfBirthMandatory(false);
    final RelationshipToCaseLookupDetail lookup = new RelationshipToCaseLookupDetail();
    lookup.setContent(List.of(relationship));
    when(lookupService.getPersonToCaseRelationships()).thenReturn(Mono.just(lookup));

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.rejectValue("title", "required", "Enter a title.");
              return null;
            })
        .when(individualOpponentValidator)
        .validate(any(), any());

    lenient().when(model.containsAttribute("individualOpponent")).thenReturn(true);
    lenient().when(model.getAttribute("individualOpponent")).thenReturn(List.of("Enter a title."));

    // Application blocks; amendment suppresses (old PUI's opponentTitleErrorFilter).
    assertTrue(applicationSubmissionController.validateOpponents(opponents, model, false));
    assertFalse(applicationSubmissionController.validateOpponents(opponents, model, true));
  }

  @Test
  @DisplayName("validateOpponents - amendment still blocks non-title opponent errors")
  void testValidateOpponents_amendmentStillBlocksOtherErrors() {
    final IndividualOpponentFormData opponent = new IndividualOpponentFormData();
    opponent.setRelationshipToCase("OPP");
    final List<AbstractOpponentFormData> opponents = List.of(opponent);

    final RelationshipToCaseLookupValueDetail relationship =
        new RelationshipToCaseLookupValueDetail();
    relationship.setCode("OPP");
    relationship.setDateOfBirthMandatory(false);
    final RelationshipToCaseLookupDetail lookup = new RelationshipToCaseLookupDetail();
    lookup.setContent(List.of(relationship));
    when(lookupService.getPersonToCaseRelationships()).thenReturn(Mono.just(lookup));

    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.rejectValue("surname", "required", "Enter a surname.");
              return null;
            })
        .when(individualOpponentValidator)
        .validate(any(), any());

    when(model.containsAttribute("individualOpponent")).thenReturn(true);
    when(model.getAttribute("individualOpponent")).thenReturn(List.of("Enter a surname."));

    assertTrue(applicationSubmissionController.validateOpponents(opponents, model, true));
  }

  @Test
  @DisplayName("validatePriorAuthorities - a granted prior authority is not validated")
  void testValidatePriorAuthorities_grantedPriorAuthoritySkipped() {
    final PriorAuthorityDetail granted = new PriorAuthorityDetail();
    granted.setStatus("Grant");

    assertFalse(
        applicationSubmissionController.validatePriorAuthorities(List.of(granted), model, true));
    assertFalse(
        applicationSubmissionController.validatePriorAuthorities(List.of(granted), model, false));

    verifyNoInteractions(priorAuthorityTypeValidator, priorAuthorityDetailsValidator);
    verify(proceedingAndCostsMapper, never()).toPriorAuthorityFlowFormData(any());
  }

  @Test
  @DisplayName(
      "validatePriorAuthorities - a draft prior authority alongside a granted one is validated")
  void testValidatePriorAuthorities_draftValidatedWhenGrantedPresent() {
    final PriorAuthorityFlowFormData flow = new PriorAuthorityFlowFormData("edit");
    flow.setPriorAuthorityTypeFormData(new PriorAuthorityTypeFormData());
    flow.setPriorAuthorityDetailsFormData(new PriorAuthorityDetailsFormData());
    when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any())).thenReturn(flow);

    doNothing().when(priorAuthorityTypeValidator).validate(any(), any());
    doAnswer(
            invocation -> {
              final Errors errors = invocation.getArgument(1);
              errors.rejectValue("summary", "required", "Enter a summary.");
              return null;
            })
        .when(priorAuthorityDetailsValidator)
        .validate(any(), any());

    when(model.containsAttribute("priorAuthorityDetails")).thenReturn(true);
    when(model.getAttribute("priorAuthorityDetails")).thenReturn(List.of("Enter a summary."));

    final PriorAuthorityDetail granted = new PriorAuthorityDetail();
    granted.setStatus("Grant");
    final PriorAuthorityDetail draft = new PriorAuthorityDetail();
    draft.setStatus("Draft");

    assertTrue(
        applicationSubmissionController.validatePriorAuthorities(
            List.of(granted, draft), model, true));

    // Only the draft prior authority reaches the validators.
    verify(priorAuthorityDetailsValidator, times(1)).validate(any(), any());
  }

  @Test
  @DisplayName("Test getErrorsFromModel returns errors when attribute is present")
  void testGetErrorsFromModel_WithAttributePresent() {
    final List<String> expectedErrors = List.of("Error 1", "Error 2");

    when(model.containsAttribute(ERROR_ATTRIBUTE)).thenReturn(true);
    when(model.getAttribute(ERROR_ATTRIBUTE)).thenReturn(expectedErrors);

    final List<String> actualErrors =
        applicationSubmissionController.getErrorsFromModel(model, ERROR_ATTRIBUTE);

    assertEquals(expectedErrors, actualErrors);
  }

  @Test
  @DisplayName("Test getErrorsFromModel returns empty list when attribute is not present")
  void testGetErrorsFromModel_WithoutAttributePresent() {
    when(model.containsAttribute(ERROR_ATTRIBUTE)).thenReturn(false);

    final List<String> actualErrors =
        applicationSubmissionController.getErrorsFromModel(model, ERROR_ATTRIBUTE);

    assertEquals(Collections.emptyList(), actualErrors);
  }

  @Test
  @DisplayName("Amendment validate - amendment with no changes is blocked")
  void testAmendmentValidate_emptyAmendmentBlocks() throws Exception {
    // No cost change, no amended assessments, no proceedings/opponents and no audit edit: the
    // amendment is empty, so submission must be blocked with a no-changes error (CCMSPUI-932).
    final ApplicationDetail amendment = amendmentApplication(false, false, false);
    amendment.setCostLimit(new CostLimitDetail().changed(false));
    stubAmendmentValidationCommon(amendment);
    stubAssessments("COMPLETE", "COMPLETE");

    final MvcResult mvcResult =
        mockMvc
            .perform(
                get("/{caseContext}/validate", CaseContext.AMENDMENTS)
                    .sessionAttr(APPLICATION_ID, "1")
                    .sessionAttr(USER_DETAILS, buildUserDetail()))
            .andExpect(request().asyncStarted())
            .andReturn();

    mockMvc
        .perform(asyncDispatch(mvcResult))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-validation-error-correction"))
        .andExpect(model().attributeExists("amendmentNoChangesErrors"));
  }
}
