package uk.gov.laa.ccms.caab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_EXCEPTIONAL_CASE_FUNDING;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS;
import static uk.gov.laa.ccms.caab.util.ApplicationDetailUtils.buildFullApplicationDetail;
import static uk.gov.laa.ccms.caab.util.ApplicationDetailUtils.expectedApplicationSectionDisplay;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentAttributeDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentEntityDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentEntityTypeDetail;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.billing.UndertakingFormData;
import uk.gov.laa.ccms.caab.bean.costs.AllocateCostsFormData;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.constants.CcmsModule;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.constants.QuickEditTypeConstants;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.SoaApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.SoaApplicationMapperImpl;
import uk.gov.laa.ccms.caab.mapper.context.CaseMappingContext;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetails;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.BaseApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.CostEntryDetail;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetails;
import uk.gov.laa.ccms.caab.model.sections.ApplicationSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.PriorAuthoritySectionDisplay;
import uk.gov.laa.ccms.caab.util.DateUtils;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.AssessmentScreen;
import uk.gov.laa.ccms.soa.gateway.model.CaseDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseTransactionResponse;
import uk.gov.laa.ccms.soa.gateway.model.OpaAttribute;
import uk.gov.laa.ccms.soa.gateway.model.OpaEntity;
import uk.gov.laa.ccms.soa.gateway.model.OpaInstance;
import uk.gov.laa.ccms.soa.gateway.model.SubmittedApplicationDetails;

@DisplayName("Amendment service test")
@ExtendWith(MockitoExtension.class)
class AmendmentServiceTest {

  @Mock private ApplicationService applicationService;
  @Mock private CaabApiClient caabApiClient;
  @Mock private SoaApiClient soaApiClient;
  @Mock private SoaApplicationMapper soaApplicationMapper;
  @Mock private EvidenceService evidenceService;

  @Mock private AssessmentService assessmentService;

  private AmendmentService amendmentService;

  @BeforeEach
  void beforeEach() {
    amendmentService =
        new AmendmentService(
            applicationService,
            caabApiClient,
            soaApiClient,
            soaApplicationMapper,
            assessmentService,
            evidenceService);

    // Default: no amendment documents uploaded, so quick amendments submit with no case docs.
    lenient()
        .when(evidenceService.getEvidenceDocumentsForCase(any(), any()))
        .thenReturn(Mono.just(new EvidenceDocumentDetails()));
    lenient()
        .when(evidenceService.getRegisteredDocumentsForSubmission(any(), any(), any()))
        .thenReturn(Mono.just(List.of()));
  }

  @Nested
  @DisplayName("submitAmendment() tests")
  class SubmitAmendmentTests {

    private ApplicationDetail amendment(final String caseRef) {
      final ApplicationDetail amendment = new ApplicationDetail();
      amendment.setId(77);
      amendment.setCaseReferenceNumber(caseRef);
      return amendment;
    }

    private UserDetail user() {
      return new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
    }

    @Test
    @DisplayName("Should register, upload and attach amendment documents on submit")
    void shouldAttachAmendmentDocuments() {
      // Given
      final String caseRef = "300001407940";
      final EvidenceDocumentDetails pendingDocuments =
          new EvidenceDocumentDetails().addContentItem(new BaseEvidenceDocumentDetail().id(55));
      final List<BaseEvidenceDocumentDetail> registeredDocuments =
          List.of(new BaseEvidenceDocumentDetail().id(55).registeredDocumentId("REG-55"));

      when(assessmentService.getAssessments(any(), any(), any()))
          .thenReturn(Mono.just(new AssessmentDetails().content(List.of())));
      when(evidenceService.getEvidenceDocumentsForCase(eq(caseRef), eq(CcmsModule.AMENDMENT)))
          .thenReturn(Mono.just(pendingDocuments));
      when(evidenceService.uploadAndUpdateDocuments(any(), eq(caseRef), eq(null), any()))
          .thenReturn(Mono.empty());
      when(evidenceService.getRegisteredDocumentsForSubmission("77", caseRef, CcmsModule.AMENDMENT))
          .thenReturn(Mono.just(registeredDocuments));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("LegalAmendment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-1")));

      final UserDetail user = user();

      // When
      final String transactionId = amendmentService.submitAmendment(amendment(caseRef), user);

      // Then
      verify(evidenceService).registerPreviouslyUploadedDocuments(pendingDocuments, user);
      verify(evidenceService).uploadAndUpdateDocuments(pendingDocuments, caseRef, null, user);

      final ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());
      assertThat(contextCaptor.getValue().getCaseDocs()).isEqualTo(registeredDocuments);
      assertThat(transactionId).isEqualTo("TX-1");
    }

    @Test
    @DisplayName("Should attach documents that were transferred before this submission")
    void shouldAttachAlreadyTransferredDocuments() {
      // Given - nothing pending, e.g. a retry after the upload succeeded but the update failed
      final String caseRef = "300001407940";
      final List<BaseEvidenceDocumentDetail> registeredDocuments =
          List.of(new BaseEvidenceDocumentDetail().id(55).registeredDocumentId("REG-55"));

      when(assessmentService.getAssessments(any(), any(), any()))
          .thenReturn(Mono.just(new AssessmentDetails().content(List.of())));
      when(evidenceService.getRegisteredDocumentsForSubmission("77", caseRef, CcmsModule.AMENDMENT))
          .thenReturn(Mono.just(registeredDocuments));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("LegalAmendment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-3")));

      // When
      amendmentService.submitAmendment(amendment(caseRef), user());

      // Then
      verify(evidenceService, never()).uploadAndUpdateDocuments(any(), any(), any(), any());

      final ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());
      assertThat(contextCaptor.getValue().getCaseDocs()).isEqualTo(registeredDocuments);
    }

    @Test
    @DisplayName("Should submit with no case docs when no amendment documents were uploaded")
    void shouldSubmitWithNoCaseDocs() {
      // Given - the default stub returns an empty EvidenceDocumentDetails
      final String caseRef = "300001407940";

      when(assessmentService.getAssessments(any(), any(), any()))
          .thenReturn(Mono.just(new AssessmentDetails().content(List.of())));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("LegalAmendment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-2")));

      // When
      amendmentService.submitAmendment(amendment(caseRef), user());

      // Then
      verify(evidenceService, never()).registerPreviouslyUploadedDocuments(any(), any());

      final ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());
      assertThat(contextCaptor.getValue().getCaseDocs()).isEmpty();
    }

    @Test
    @DisplayName("Should take available functions from the case when the amended means has none")
    void shouldPopulateAvailableFunctionsFromCase() {
      // Given - a TDS-loaded amendment never carries available functions
      final String caseRef = "300001407940";
      final ApplicationDetail amendment = amendment(caseRef);
      amendment.setMeansAssessmentAmended(true);

      when(assessmentService.getAssessments(any(), any(), any()))
          .thenReturn(Mono.just(new AssessmentDetails().content(List.of())));
      when(applicationService.getCase(eq(caseRef), eq(10L), eq("123")))
          .thenReturn(new ApplicationDetail().availableFunctions(List.of("MNLA", "MNR")));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("LegalAmendment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-3")));

      // When
      amendmentService.submitAmendment(amendment, user());

      // Then
      assertThat(amendment.getAvailableFunctions()).containsExactly("MNLA", "MNR");
    }

    @Test
    @DisplayName("Quick amendment keeps the case LAR flag and preferred address after stripping")
    void shouldRestoreCaseLevelDataOnQuickAmendment() {
      // Given - the amendment is built from the case, then the strip nulls both fields
      final String caseRef = "300000630332";
      final ApplicationDetail amendment = amendment(caseRef);
      amendment.setProviderDetails(new ApplicationProviderDetails());
      amendment.setLarScopeFlag(true);
      amendment.setCorrespondenceAddress(new AddressDetail().preferredAddress("POST"));

      when(applicationService.getTdsApplicationSummary(eq(caseRef), any()))
          .thenReturn(new BaseApplicationDetail());
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("MeansReassessment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-5")));

      // When
      amendmentService.submitMeansReassessment(user(), amendment, new AssessmentDetail());

      // Then - both survive, and the rest of the address does not come back with them
      assertThat(amendment.getLarScopeFlag()).isTrue();
      assertThat(amendment.getCorrespondenceAddress().getPreferredAddress()).isEqualTo("POST");
      assertThat(amendment.getCorrespondenceAddress().getAddressLine1()).isNull();
    }

    @Test
    @DisplayName("Should not read the case when the means assessment was not amended")
    void shouldNotReadCaseWhenMeansNotAmended() {
      // Given
      final String caseRef = "300001407940";
      final ApplicationDetail amendment = amendment(caseRef);
      amendment.setMeansAssessmentAmended(false);

      when(assessmentService.getAssessments(any(), any(), any()))
          .thenReturn(Mono.just(new AssessmentDetails().content(List.of())));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), eq("LegalAmendment")))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TX-4")));

      // When
      amendmentService.submitAmendment(amendment, user());

      // Then
      verify(applicationService, never()).getCase(any(), anyLong(), any());
    }
  }

  @Nested
  @DisplayName("createAndSubmitAmendmentForCase() tests")
  class CreateAndSubmitAmendmentForCaseTests {

    @Test
    @DisplayName("Should create and submit amendment for a case")
    void shouldCreateAndSubmitAmendmentForACase() {
      // Given
      ApplicationFormData applicationFormData = new ApplicationFormData();
      applicationFormData.setApplicationTypeCategory(APP_TYPE_SUBSTANTIVE);
      applicationFormData.setDelegatedFunctions(true);
      applicationFormData.setDelegatedFunctionUsedDate("01/01/2025");
      UserDetail userDetails = new UserDetail().loginId("123").provider(new BaseProvider().id(10));
      userDetails.setProvider(new BaseProvider().id(1001));
      userDetails.setLoginId("LoginID");
      ApplicationDetail amendment = buildFullApplicationDetail();
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber("12345");
      caseDetail.setAvailableFunctions(
          Collections.singletonList(FunctionConstants.MEANS_ASSESSMENT_LEGAL_AMENDMENT));

      when(applicationService.getTdsApplications(any(), any(), any(), any()))
          .thenReturn(new ApplicationDetails().content(Collections.emptyList()));
      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(amendment);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      // When
      ApplicationDetail result =
          amendmentService.createAndSubmitAmendmentForCase(
              applicationFormData, caseDetail, userDetails);
      // Then
      assertNotNull(result);
      assertThat(result.getAmendment()).isTrue();
      assertThat(result.getApplicationType().getId())
          .isEqualTo(APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS);
      assertThat(result.getApplicationType().getDevolvedPowers().getUsed()).isTrue();
      assertThat(result.getApplicationType().getDevolvedPowers().getDateUsed())
          .isEqualTo(DateUtils.convertToDate("01/01/2025"));
      assertThat(result.getAvailableFunctions())
          .containsExactly(FunctionConstants.MEANS_ASSESSMENT_LEGAL_AMENDMENT);
    }

    @Test
    @DisplayName("Should use session case category of law if fetched case category is missing")
    void shouldUseSessionCaseCategoryOfLawIfFetchedCaseCategoryIsMissing() {
      // Given
      ApplicationFormData applicationFormData = new ApplicationFormData();
      applicationFormData.setApplicationTypeCategory(APP_TYPE_SUBSTANTIVE);
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber("12345");
      UserDetail userDetails =
          new UserDetail().loginId("LoginID").provider(new BaseProvider().id(1001));
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCategoryOfLaw(null);

      when(applicationService.getTdsApplications(any(), any(), any(), any()))
          .thenReturn(new ApplicationDetails().content(Collections.emptyList()));
      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(amendment);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));

      // When
      amendmentService.createAndSubmitAmendmentForCase(
          applicationFormData, caseDetail, userDetails);

      // Then
      verify(caabApiClient)
          .createApplication(
              any(),
              argThat(
                  application ->
                      application.getCategoryOfLaw() != null
                          && caseDetail
                              .getCategoryOfLaw()
                              .getId()
                              .equals(application.getCategoryOfLaw().getId())));
    }

    @Test
    @DisplayName("Should throw exception if application already exists for case reference")
    void shouldThrowExceptionIfApplicationAlreadyExistsForCaseReference() {
      // Given
      ApplicationFormData applicationFormData = new ApplicationFormData();
      applicationFormData.setApplicationTypeCategory(APP_TYPE_SUBSTANTIVE);
      applicationFormData.setDelegatedFunctions(true);
      applicationFormData.setDelegatedFunctionUsedDate("01/01/2025");
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber("12345");
      UserDetail userDetails = new UserDetail().loginId("123").provider(new BaseProvider().id(10));
      userDetails.setProvider(new BaseProvider().id(1001));
      userDetails.setLoginId("LoginID");

      when(applicationService.getTdsApplications(any(), any(), any(), any()))
          .thenReturn(
              new ApplicationDetails()
                  .content(Collections.singletonList(new BaseApplicationDetail())));
      // When / Then
      assertThatThrownBy(
              () ->
                  amendmentService.createAndSubmitAmendmentForCase(
                      applicationFormData, caseDetail, userDetails))
          .isInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Application already exists for case reference: 12345");
    }
  }

  @Nested
  @DisplayName("getAmendmentSections() tests")
  class GetAmendmentSectionsTests {

    @Test
    @DisplayName("Should return amendment sections with document upload disabled")
    void shouldReturnAmendmentSectionsWithDocumentUploadDisabled() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      amendment.setMeritsAssessmentAmended(false);
      amendment.setMeansAssessmentAmended(false);
      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);
      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);
      // Then
      assertThat(result).isNotNull();
      assertThat(result.getDocumentUpload()).isNotNull();
      assertThat(result.getDocumentUpload().isEnabled()).isFalse();
    }

    @Test
    @DisplayName(
        "Should return amendment sections with document upload enabled when draft prior authority")
    void shouldReturnAmendmentSectionsWithDocumentUploadEnabledWhenDraftPriorAuthority() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.setPriorAuthorities(
          Collections.singletonList(
              PriorAuthoritySectionDisplay.builder().status("Draft").build()));
      amendment.setMeritsAssessmentAmended(false);
      amendment.setMeansAssessmentAmended(false);
      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);
      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);
      // Then
      assertThat(result).isNotNull();
      assertThat(result.getDocumentUpload()).isNotNull();
      assertThat(result.getDocumentUpload().isEnabled()).isTrue();
    }

    @Test
    @DisplayName(
        "Should return amendment sections with document upload enabled when merits complete")
    void shouldReturnAmendmentSectionsWithDocumentUploadEnabledWhenMeritsComplete() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeritsAssessment().setStatus("Complete");
      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);
      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);
      // Then
      assertThat(result).isNotNull();
      assertThat(result.getDocumentUpload()).isNotNull();
      assertThat(result.getDocumentUpload().isEnabled()).isTrue();
    }

    @Test
    @DisplayName(
        "Should return amendment sections with document upload enabled when means complete")
    void shouldReturnAmendmentSectionsWithDocumentUploadEnabledWhenMeansComplete() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeansAssessment().setStatus("Complete");
      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);
      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);
      // Then
      assertThat(result).isNotNull();
      assertThat(result.getDocumentUpload()).isNotNull();
      assertThat(result.getDocumentUpload().isEnabled()).isTrue();
    }

    @Test
    @DisplayName("Should enable means assessment when MNLA function is available")
    void shouldEnableMeansAssessmentWhenMnlaFunctionIsAvailable() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.getApplicationType().setId(APP_TYPE_EXCEPTIONAL_CASE_FUNDING);
      amendment.setAvailableFunctions(
          Collections.singletonList(FunctionConstants.MEANS_ASSESSMENT_LEGAL_AMENDMENT));

      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeansAssessment().setEnabled(false);

      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);

      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);

      // Then
      assertThat(result).isNotNull();
      assertThat(result.getMeansAssessment().isEnabled()).isTrue();
      assertThat(result.getMeansAssessment().getStatus()).isEqualTo("Not started");
    }

    @Test
    @DisplayName(
        "Should set means assessment status to Not started when enabled and status is empty")
    void shouldSetMeansAssessmentStatusToNotStartedWhenEnabledAndStatusIsEmpty() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.getApplicationType().setId(APP_TYPE_EXCEPTIONAL_CASE_FUNDING);
      amendment.setAvailableFunctions(
          Collections.singletonList(FunctionConstants.MEANS_ASSESSMENT_LEGAL_AMENDMENT));

      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeansAssessment().setEnabled(false);
      originalDisplay.getMeansAssessment().setStatus("");

      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);

      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);

      // Then
      assertThat(result).isNotNull();
      assertThat(result.getMeansAssessment().isEnabled()).isTrue();
      assertThat(result.getMeansAssessment().getStatus()).isEqualTo("Not started");
    }

    @Test
    @DisplayName("Should disable means assessment for non-ECF cases")
    void shouldDisableMeansAssessmentForNonEcfCases() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.getApplicationType().setId(APP_TYPE_SUBSTANTIVE);

      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeansAssessment().setEnabled(true);

      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);

      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);

      // Then
      assertThat(result).isNotNull();
      assertThat(result.getMeansAssessment().isEnabled()).isFalse();
    }

    @Test
    @DisplayName("Should disable means assessment when MNLA function is unavailable")
    void shouldDisableMeansAssessmentWhenMnlaFunctionUnavailable() {
      // Given
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.getApplicationType().setId(APP_TYPE_EXCEPTIONAL_CASE_FUNDING);
      amendment.setQuickEditType(
          QuickEditTypeConstants.MESSAGE_TYPE_MEANS_ASSESSMENT_LEGAL_AMENDMENT);
      amendment.setAvailableFunctions(Collections.emptyList());

      UserDetail userDetails = new UserDetail().loginId("123");
      ApplicationSectionDisplay originalDisplay = expectedApplicationSectionDisplay();
      originalDisplay.getMeansAssessment().setEnabled(false);

      when(applicationService.getApplicationSections(amendment, userDetails))
          .thenReturn(originalDisplay);

      // When
      ApplicationSectionDisplay result =
          amendmentService.getAmendmentSections(amendment, userDetails);

      // Then
      assertThat(result).isNotNull();
      assertThat(result.getMeansAssessment().isEnabled()).isFalse();
    }
  }

  @Nested
  @DisplayName("submitQuickAmendmentCorrespondenceAddress() tests")
  class SubmitQuickAmendmentCorrespondenceAddressTests {

    @Test
    @DisplayName("Should submit quick amend correspondence address")
    void shouldSubmitQuickAmendmentCorrespondenceAddress() {
      // Given
      AddressFormData addressFormData = new AddressFormData();
      addressFormData.setAddressLine1("Line 1");
      addressFormData.setAddressLine2("Line 2");
      addressFormData.setCareOf("CO");
      addressFormData.setCityTown("Town");
      addressFormData.setCountry("Country");
      addressFormData.setCounty("County");
      addressFormData.setHouseNameNumber("123");
      addressFormData.setPostcode("NE1 2BC");
      addressFormData.setPreferredAddress("Preferred Address");

      String caseRef = "12345";

      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));
      // When
      String transactionId =
          amendmentService.submitQuickAmendmentCorrespondenceAddress(
              addressFormData, caseRef, userDetails);
      // Then
      verify(caabApiClient, times(1))
          .createApplication(
              eq("123"),
              argThat(
                  application ->
                      application.getCategoryOfLaw() != null
                          && caseDetail
                              .getCategoryOfLaw()
                              .getId()
                              .equals(application.getCategoryOfLaw().getId())));
      verify(soaApiClient, times(1))
          .updateCase(
              eq("123"),
              eq("Type"),
              any(),
              eq(QuickEditTypeConstants.MESSAGE_TYPE_CASE_CORRESPONDENCE_PREFERENCE));
      assertThat(transactionId).isNotNull();
      assertThat(transactionId).isEqualTo("12345");
    }

    @Test
    @DisplayName("Should not create quick amendment application when TDS application exists")
    void shouldNotCreateQuickAmendmentApplicationWhenTdsApplicationExists() {
      // Given
      AddressFormData addressFormData = new AddressFormData();
      addressFormData.setAddressLine1("Line 1");

      String caseRef = "12345";

      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(applicationService.getTdsApplicationSummary(eq(caseRef), eq(userDetails)))
          .thenReturn(new BaseApplicationDetail().caseReferenceNumber(caseRef));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));

      // When
      String transactionId =
          amendmentService.submitQuickAmendmentCorrespondenceAddress(
              addressFormData, caseRef, userDetails);

      // Then
      verify(caabApiClient, never()).createApplication(any(), any());
      verify(soaApiClient, times(1))
          .updateCase(
              eq("123"),
              eq("Type"),
              any(),
              eq(QuickEditTypeConstants.MESSAGE_TYPE_CASE_CORRESPONDENCE_PREFERENCE));
      assertThat(transactionId).isEqualTo("12345");
    }

    @Test
    @DisplayName("Should register, upload and attach amendment documents on submit")
    void shouldRegisterUploadAndAttachAmendmentDocuments() {
      // Given
      AddressFormData addressFormData = new AddressFormData();
      addressFormData.setAddressLine1("Line 1");

      String caseRef = "12345";

      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      EvidenceDocumentDetails amendmentDocuments =
          new EvidenceDocumentDetails()
              .addContentItem(
                  new BaseEvidenceDocumentDetail().id(55).registeredDocumentId("REG-55"));

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(applicationService.getTdsApplicationSummary(eq(caseRef), eq(userDetails)))
          .thenReturn(new BaseApplicationDetail().caseReferenceNumber(caseRef));
      when(evidenceService.getEvidenceDocumentsForCase(eq(caseRef), eq(CcmsModule.AMENDMENT)))
          .thenReturn(Mono.just(amendmentDocuments));
      when(evidenceService.uploadAndUpdateDocuments(any(), eq(caseRef), eq(null), eq(userDetails)))
          .thenReturn(Mono.empty());
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));

      // When
      amendmentService.submitQuickAmendmentCorrespondenceAddress(
          addressFormData, caseRef, userDetails);

      // Then
      verify(evidenceService).registerPreviouslyUploadedDocuments(amendmentDocuments, userDetails);
      verify(evidenceService)
          .uploadAndUpdateDocuments(amendmentDocuments, caseRef, null, userDetails);

      ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());
      assertThat(contextCaptor.getValue().getCaseDocs()).isEqualTo(amendmentDocuments.getContent());
    }
  }

  @Nested
  @DisplayName("submitQuickAmendmentProviderDetails() tests")
  class SubmitQuickAmendmentProviderDetailsTests {

    @Test
    @DisplayName("Should submit quick amend provider details")
    void shouldSubmitQuickAmendmentProviderDetails() {
      // Given
      ApplicationFormData providerDetails = new ApplicationFormData();
      providerDetails.setOfficeId(2);
      providerDetails.setFeeEarnerId(3);
      providerDetails.setSupervisorId(4);
      providerDetails.setProviderCaseReference("caseRef");
      providerDetails.setContactNameId("contactId");

      String caseRef = "12345";

      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));
      // When
      String transactionId =
          amendmentService.submitQuickAmendmentProviderDetails(
              providerDetails, caseRef, userDetails);
      // Then
      verify(caabApiClient, times(1))
          .createApplication(
              eq("123"),
              argThat(
                  application ->
                      application.getProviderDetails() != null
                          && application.getProviderDetails().getOffice().getId().equals(2)
                          && application.getProviderDetails().getFeeEarner().getId().equals("3")
                          && application.getProviderDetails().getSupervisor().getId().equals("4")
                          && application
                              .getProviderDetails()
                              .getProviderCaseReference()
                              .equals("caseRef")
                          && application
                              .getProviderDetails()
                              .getProviderContact()
                              .getId()
                              .equals("contactId")));
      verify(soaApiClient, times(1))
          .updateCase(
              eq("123"), eq("Type"), any(), eq(QuickEditTypeConstants.MESSAGE_TYPE_EDIT_PROVIDER));
      assertThat(transactionId).isNotNull();
      assertThat(transactionId).isEqualTo("12345");
    }

    @Test
    @DisplayName("Should submit quick amend provider details with null fee earner and supervisor")
    void shouldSubmitQuickAmendmentProviderDetailsWithNulls() {
      // Given
      ApplicationFormData providerDetails = new ApplicationFormData();
      providerDetails.setOfficeId(2);
      providerDetails.setFeeEarnerId(null);
      providerDetails.setSupervisorId(null);
      providerDetails.setProviderCaseReference("caseRef");
      providerDetails.setContactNameId("contactId");

      String caseRef = "12345";

      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));
      // When
      String transactionId =
          amendmentService.submitQuickAmendmentProviderDetails(
              providerDetails, caseRef, userDetails);
      // Then
      verify(caabApiClient, times(1))
          .createApplication(
              eq("123"),
              argThat(
                  application ->
                      application.getProviderDetails() != null
                          && application.getProviderDetails().getFeeEarner() == null
                          && application.getProviderDetails().getSupervisor() == null));
      assertThat(transactionId).isEqualTo("12345");
    }
  }

  @Nested
  @DisplayName("submission diagnostic logging tests")
  @ExtendWith(OutputCaptureExtension.class)
  class SubmissionDiagnosticLoggingTests {

    private UserDetail user() {
      return new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
    }

    private void stubSubmission() {
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));
    }

    @Test
    @DisplayName("Should log the assessment shape without logging any attribute value")
    void shouldLogAssessmentShapeWithoutAttributeValues(final CapturedOutput output) {
      // Given - a completed means assessment carrying the client's financial data
      final AssessmentDetail meansAssessment =
          new AssessmentDetail()
              .status("COMPLETE")
              .entityTypes(
                  List.of(
                      new AssessmentEntityTypeDetail()
                          .name("global")
                          .entities(
                              List.of(
                                  new AssessmentEntityDetail()
                                      .name("300000630332")
                                      .attributes(
                                          List.of(
                                              new AssessmentAttributeDetail()
                                                  .name("CLIENT_PROV_LA")
                                                  .value("true"),
                                              new AssessmentAttributeDetail()
                                                  .name("BANK_ACCOUNT_BALANCE")
                                                  .value("12345.67")))))));

      final ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("300000630332");
      stubSubmission();

      // When
      amendmentService.submitMeansReassessment(user(), amendment, meansAssessment);

      // Then - the shape and the goal outcome are recorded
      assertThat(output).contains("DIAG-SUBMIT");
      assertThat(output).contains("300000630332");
      assertThat(output).contains("valuedAttrs=2");
      assertThat(output).contains("CLIENT_PROV_LA=true");

      // ...but the client's financial data never reaches the log
      assertThat(output).doesNotContain("12345.67");
      assertThat(output).doesNotContain("BANK_ACCOUNT_BALANCE");
    }

    @Test
    @DisplayName("Should count what the mapped case update actually carries")
    void shouldCountMappedCaseUpdate(final CapturedOutput output) {
      // Given - a mapped case update carrying a populated means assessment
      final CaseDetail mapped =
          new CaseDetail()
              .applicationDetails(
                  new SubmittedApplicationDetails()
                      .applicationAmendmentType("SUB")
                      .meansAssessmentAmended(true)
                      .meansAssessments(
                          List.of(
                              new uk.gov.laa.ccms.soa.gateway.model.AssessmentResult()
                                  .addAssessmentDetailsItem(
                                      new AssessmentScreen()
                                          .screenName("SUMMARY")
                                          .addEntityItem(
                                              new OpaEntity()
                                                  .entityName("global")
                                                  .addInstancesItem(
                                                      new OpaInstance()
                                                          .addAttributesItem(new OpaAttribute())
                                                          .addAttributesItem(
                                                              new OpaAttribute())))))));

      final ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("300000630332");
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(mapped);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      // When
      amendmentService.submitMeansReassessment(user(), amendment, new AssessmentDetail());

      // Then - the counts EBS will receive, and merits correctly reported as absent
      assertThat(output)
          .contains("mapped: amendmentType=SUB meansAmended=true")
          .contains("means=results=1,screens=1,entities=1,attrs=2")
          .contains("merits=absent");
    }

    @Test
    @DisplayName("Should record an absent assessment rather than failing the submission")
    void shouldRecordAbsentAssessment(final CapturedOutput output) {
      // Given
      final ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("300000630332");
      stubSubmission();

      // When - no means assessment at all
      final String transactionId =
          amendmentService.submitMeansReassessment(user(), amendment, null);

      // Then
      assertThat(output).contains("meansAssessment held: none");
      assertThat(transactionId).isEqualTo("TRANS123");
    }
  }

  @Nested
  @DisplayName("submitMeansReassessment() tests")
  class SubmitMeansReassessmentTests {

    @Test
    @DisplayName("Should send completed means answers through the real mapper to the SOA client")
    void shouldSendMeansAnswersWithRealMapper() {
      final UserDetail user =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      final ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("12345");
      amendment.setAvailableFunctions(List.of("MNLA", "MNSB"));
      amendment.getApplicationType().setId("SUB");
      final AssessmentDetail assessment =
          new AssessmentDetail()
              .status("COMPLETE")
              .addEntityTypesItem(
                  new AssessmentEntityTypeDetail()
                      .name("global")
                      .addEntitiesItem(
                          new AssessmentEntityDetail()
                              .name("12345")
                              .addAttributesItem(
                                  new AssessmentAttributeDetail()
                                      .name("CLIENT_PROV_LA")
                                      .type("boolean")
                                      .value("true"))
                              .addAttributesItem(
                                  new AssessmentAttributeDetail()
                                      .name("TEST_INCOME")
                                      .type("number")
                                      .value("123.45")
                                      .prepopulated(false))));
      final SoaApplicationMapper realMapper = new SoaApplicationMapperImpl();
      when(soaApplicationMapper.toCaseDetail(any()))
          .thenAnswer(invocation -> realMapper.toCaseDetail(invocation.getArgument(0)));
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      assertThat(amendmentService.submitMeansReassessment(user, amendment, assessment))
          .isEqualTo("TRANS123");

      final ArgumentCaptor<CaseDetail> payload = ArgumentCaptor.forClass(CaseDetail.class);
      verify(soaApiClient)
          .updateCase(
              eq("123"),
              eq("Type"),
              payload.capture(),
              eq(QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT));
      final SubmittedApplicationDetails details = payload.getValue().getApplicationDetails();
      assertThat(details.getApplicationAmendmentType()).isEqualTo("SUB");
      assertThat(details.isMeansAssessmentAmended()).isTrue();
      assertThat(details.isMeritsAssessmentAmended()).isFalse();
      assertThat(details.getMeritsAssessments()).isEmpty();
      final var means = details.getMeansAssessments().getFirst();
      assertThat(means.getResults().getFirst().getAttribute()).isEqualTo("CLIENT_PROV_LA");
      final var instance =
          means.getAssessmentDetails().getFirst().getEntity().getFirst().getInstances().getFirst();
      assertThat(instance.getInstanceLabel()).isEqualTo("12345");
      assertThat(instance.getAttributes())
          .extracting(OpaAttribute::getResponseValue)
          .containsExactly("true", "123.45");
      assertThat(instance.getAttributes().get(1).isUserDefinedInd()).isTrue();
    }

    @Test
    @DisplayName("Should submit means reassessment with completed means assessment")
    void shouldSubmitMeansReassessmentWithCompletedMeansAssessment() {
      // Given
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("12345");
      AssessmentDetail meansAssessment = new AssessmentDetail().status("COMPLETE");

      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      // When
      String transactionId =
          amendmentService.submitMeansReassessment(userDetails, amendment, meansAssessment);

      // Then
      ArgumentCaptor<CaseMappingContext> mappingContextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(mappingContextCaptor.capture());
      CaseMappingContext mappingContext = mappingContextCaptor.getValue();

      assertThat(mappingContext.getMeansAssessment()).isSameAs(meansAssessment);
      assertThat(mappingContext.getMeritsAssessment()).isNull();
      assertThat(mappingContext.getTdsApplication().getQuickEditType())
          .isEqualTo(QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT);
      assertThat(mappingContext.getTdsApplication().getMeansAssessmentAmended()).isTrue();
      assertThat(mappingContext.getTdsApplication().getMeritsAssessmentAmended()).isFalse();
      verify(soaApiClient)
          .updateCase(
              eq("123"),
              eq("Type"),
              any(),
              eq(QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT));
      assertThat(transactionId).isEqualTo("TRANS123");
    }

    @Test
    @DisplayName(
        "Should persist the draft with its costs intact, stripping them only for submission")
    void shouldPersistDraftWithCostsBeforeStrippingForSubmission() {
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail amendment = buildFullApplicationDetail();
      amendment.setCaseReferenceNumber("12345");
      assertThat(amendment.getCosts()).isNotNull();

      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      // createApplication and toCaseDetail share the same amendment instance, which clean mutates
      // in place, so snapshot the persisted state at call time rather than at verify time.
      final boolean[] costsPresentWhenPersisted = {false};
      when(caabApiClient.createApplication(any(), any()))
          .thenAnswer(
              invocation -> {
                costsPresentWhenPersisted[0] =
                    ((ApplicationDetail) invocation.getArgument(1)).getCosts() != null;
                return Mono.just("123");
              });

      amendmentService.submitMeansReassessment(
          userDetails, amendment, new AssessmentDetail().status("COMPLETE"));

      // The draft is persisted with its costs, so a later Amend Case cannot NPE on it...
      assertThat(costsPresentWhenPersisted[0]).isTrue();
      // ...while the submission payload is still stripped of costs.
      ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());
      assertThat(contextCaptor.getValue().getTdsApplication().getCosts()).isNull();
    }
  }

  @Nested
  @DisplayName("submitQuickAmendmentCostAllocation() tests")
  class SubmitQuickAmendmentCostAllocationTests {

    @Test
    @DisplayName("Should submit quick amend cost allocation")
    void shouldSubmitQuickAmendmentCostAllocation() {
      // Given
      String caseRef = "12345";
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));

      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();
      allocateCostsFormData.setRequestedCostLimitation(new BigDecimal("15000"));

      List<CostEntryDetail> entries = new ArrayList<>();
      entries.add(
          new CostEntryDetail()
              .resourceName("Some Resource")
              .requestedCosts(new BigDecimal("5000"))
              .lscResourceId("123"));
      allocateCostsFormData.setCostEntries(entries);

      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));

      // When
      String transactionId =
          amendmentService.submitQuickAmendmentCostAllocation(
              allocateCostsFormData, caseRef, userDetails);

      // Then
      assertThat(transactionId).isEqualTo("12345");

      ArgumentCaptor<CaseDetail> caseDetailCaptor = ArgumentCaptor.forClass(CaseDetail.class);
      verify(soaApiClient)
          .updateCase(
              any(),
              any(),
              caseDetailCaptor.capture(),
              eq(QuickEditTypeConstants.MESSAGE_TYPE_ALLOCATE_COST_LIMIT));

      verify(applicationService).getCase(eq(caseRef), anyLong(), any());

      CaseDetail sent = caseDetailCaptor.getValue();
      assertThat(sent).isNotNull();
    }

    @Test
    @DisplayName(
        "Should keep the case's requested cost limitation when the form does not carry one")
    void shouldKeepCaseRequestedCostLimitationWhenFormHasNone() {
      // Given the review screen does not render the requested cost limitation, so it binds as null.
      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();
      allocateCostsFormData.setRequestedCostLimitation(null);
      allocateCostsFormData.setCostEntries(
          new ArrayList<>(List.of(new CostEntryDetail().requestedCosts(new BigDecimal("5000")))));

      // When
      CostStructureDetail submittedCosts = submitAndCaptureCosts(allocateCostsFormData);

      // Then the case's own requested limit survives, rather than falling back to the default of
      // 2000.00, which would submit the wrong requested amount to EBS.
      assertThat(submittedCosts.getRequestedCostLimitation())
          .isEqualByComparingTo(new BigDecimal("1500.00"));
    }

    @Test
    @DisplayName("Should omit the cost limit id for a newly added counsel")
    void shouldOmitCostLimitIdForNewCounsel() {
      // Given a newly added counsel, whose EBS id binds from the form as a blank string.
      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();
      allocateCostsFormData.setCostEntries(
          new ArrayList<>(
              List.of(
                  new CostEntryDetail()
                      .ebsId("")
                      .resourceName("NEW COUNSEL LTD")
                      .lscResourceId("11")
                      .costCategory("COUNSEL")
                      .requestedCosts(new BigDecimal("2500")))));

      // When
      CostStructureDetail submittedCosts = submitAndCaptureCosts(allocateCostsFormData);

      // Then the id is absent, not blank: EBS inserts a cost limitation only when it has no id.
      assertThat(submittedCosts.getCostEntries().getFirst().getEbsId()).isNull();
      assertThat(submittedCosts.getCostEntries().getFirst().getLscResourceId()).isEqualTo("11");
    }

    @Test
    @DisplayName("Should not fabricate a resource id or name for an incomplete cost entry")
    void shouldNotFabricateCostEntryIdentifiers() {
      // Given a cost entry missing its identifiers.
      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();
      allocateCostsFormData.setCostEntries(
          new ArrayList<>(List.of(new CostEntryDetail().requestedCosts(new BigDecimal("100")))));

      // When
      CostStructureDetail submittedCosts = submitAndCaptureCosts(allocateCostsFormData);

      // Then placeholders are not invented, which would silently submit a bogus billing provider.
      CostEntryDetail submitted = submittedCosts.getCostEntries().getFirst();
      assertThat(submitted.getLscResourceId()).isNull();
      assertThat(submitted.getResourceName()).isNull();
      assertThat(submitted.getCostCategory()).isNull();
      assertThat(submitted.getAmountBilled()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Should normalise monetary amounts to 2 decimal places, including defaulted zeros")
    void shouldNormaliseMonetaryAmountScale() {
      // Given entries with unscaled, over-scaled and missing amounts.
      AllocateCostsFormData allocateCostsFormData = new AllocateCostsFormData();
      allocateCostsFormData.setCostEntries(
          new ArrayList<>(
              List.of(
                  new CostEntryDetail()
                      .requestedCosts(new BigDecimal("100"))
                      .amountBilled(new BigDecimal("50.125")),
                  new CostEntryDetail())));

      // When
      CostStructureDetail submittedCosts = submitAndCaptureCosts(allocateCostsFormData);

      // Then EBS receives 2dp values rather than a mix of 0 and 0.00.
      CostEntryDetail scaled = submittedCosts.getCostEntries().getFirst();
      assertThat(scaled.getRequestedCosts()).isEqualTo(new BigDecimal("100.00"));
      assertThat(scaled.getAmountBilled()).isEqualTo(new BigDecimal("50.13"));

      CostEntryDetail defaulted = submittedCosts.getCostEntries().getLast();
      assertThat(defaulted.getRequestedCosts()).isEqualTo(new BigDecimal("0.00"));
      assertThat(defaulted.getAmountBilled()).isEqualTo(new BigDecimal("0.00"));
    }

    /** Submits the given costs and returns the cost structure that was mapped for EBS. */
    private CostStructureDetail submitAndCaptureCosts(final AllocateCostsFormData formData) {
      String caseRef = "12345";
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));

      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("12345")));

      amendmentService.submitQuickAmendmentCostAllocation(formData, caseRef, userDetails);

      ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());

      return contextCaptor.getValue().getTdsApplication().getCosts();
    }
  }

  @Nested
  @DisplayName("submitQuickAmendmentUndertaking() tests")
  class SubmitQuickAmendmentUndertakingTests {

    @Test
    @DisplayName("Should submit quick amend undertaking with undertaking fields")
    void shouldSubmitQuickAmendmentUndertaking() {
      // Given
      String caseRef = "12345";
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(caabApiClient.createApplication(any(), any())).thenReturn(Mono.just("123"));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      // When
      UndertakingFormData undertakingFormData =
          new UndertakingFormData()
              .setUndertakingAmount("1234.5")
              .setUndertakingMaximumAmount(new BigDecimal("9000"));
      String transactionId =
          amendmentService.submitQuickAmendmentUndertaking(
              undertakingFormData, caseRef, userDetails);

      // Then
      assertThat(transactionId).isEqualTo("TRANS123");

      verify(soaApiClient)
          .updateCase(
              eq("123"), eq("Type"), any(), eq(QuickEditTypeConstants.MESSAGE_TYPE_UNDERTAKING));

      ArgumentCaptor<CaseMappingContext> contextCaptor =
          ArgumentCaptor.forClass(CaseMappingContext.class);
      verify(soaApplicationMapper).toCaseDetail(contextCaptor.capture());

      ApplicationDetail submittedAmendment = contextCaptor.getValue().getTdsApplication();
      assertThat(submittedAmendment.getQuickEditType())
          .isEqualTo(QuickEditTypeConstants.MESSAGE_TYPE_UNDERTAKING);
      assertThat(submittedAmendment.getMeansAssessmentAmended()).isFalse();
      assertThat(submittedAmendment.getMeritsAssessmentAmended()).isFalse();
      assertThat(submittedAmendment.getUndertakingAmount()).isEqualByComparingTo("1234.5");
      assertThat(submittedAmendment.getUndertakingMaximumAmount()).isEqualByComparingTo("9000");
    }

    @Test
    @DisplayName("Should not create quick amendment application when TDS application exists")
    void shouldNotCreateQuickAmendmentApplicationWhenTdsApplicationExists() {
      // Given
      String caseRef = "12345";
      UserDetail userDetails =
          new UserDetail().loginId("123").userType("Type").provider(new BaseProvider().id(10));
      ApplicationDetail caseDetail = buildFullApplicationDetail();
      caseDetail.setCaseReferenceNumber(caseRef);

      when(applicationService.getCase(any(), anyLong(), any())).thenReturn(caseDetail);
      when(applicationService.getTdsApplicationSummary(eq(caseRef), eq(userDetails)))
          .thenReturn(new BaseApplicationDetail().caseReferenceNumber(caseRef));
      when(soaApplicationMapper.toCaseDetail(any())).thenReturn(new CaseDetail());
      when(soaApiClient.updateCase(any(), any(), any(), any()))
          .thenReturn(Mono.just(new CaseTransactionResponse().transactionId("TRANS123")));

      // When
      UndertakingFormData undertakingFormData =
          new UndertakingFormData()
              .setUndertakingAmount("1234.5")
              .setUndertakingMaximumAmount(new BigDecimal("9000"));
      String transactionId =
          amendmentService.submitQuickAmendmentUndertaking(
              undertakingFormData, caseRef, userDetails);

      // Then
      verify(caabApiClient, never()).createApplication(any(), any());
      verify(soaApiClient, times(1))
          .updateCase(
              eq("123"), eq("Type"), any(), eq(QuickEditTypeConstants.MESSAGE_TYPE_UNDERTAKING));
      assertThat(transactionId).isEqualTo("TRANS123");
    }
  }
}
