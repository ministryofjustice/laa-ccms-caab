package uk.gov.laa.ccms.caab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.returnsSecondArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_EMERGENCY;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_EXCEPTIONAL_CASE_FUNDING;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.OPPONENT_TYPE_INDIVIDUAL;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.OPPONENT_TYPE_ORGANISATION;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.STATUS_DRAFT;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.STATUS_UNSUBMITTED_ACTUAL_VALUE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CASE_ADDRESS_OPTION;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CASE_LINK_TYPE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CONTACT_TITLE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_ORGANISATION_TYPES;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RELATIONSHIP_TO_CLIENT;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MEANS;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MEANS_PREPOP;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MERITS;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MERITS_PREPOP;
import static uk.gov.laa.ccms.caab.util.ApplicationDetailUtils.buildFullApplicationDetail;
import static uk.gov.laa.ccms.caab.util.ApplicationDetailUtils.expectedApplicationSectionDisplay;
import static uk.gov.laa.ccms.caab.util.CaabModelUtils.buildApplicationDetail;
import static uk.gov.laa.ccms.caab.util.CaabModelUtils.buildApplicationProviderDetails;
import static uk.gov.laa.ccms.caab.util.CaabModelUtils.buildOpponent;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildCaseDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildCaseReferenceSummary;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildCategoryOfLawLookupValueDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildClientDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildProviderDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildRelationshipToCaseLookupDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildUserDetail;

import java.math.BigDecimal;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.CaseSearchCriteria;
import uk.gov.laa.ccms.caab.bean.metric.PuiMetricService;
import uk.gov.laa.ccms.caab.bean.opponent.AbstractOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData;
import uk.gov.laa.ccms.caab.builders.EbsApplicationMappingContextBuilder;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.CaabApiClientException;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.config.UserRole;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.QuickEditTypeConstants;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentStatus;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.exception.TooManyResultsException;
import uk.gov.laa.ccms.caab.mapper.AddressFormDataMapper;
import uk.gov.laa.ccms.caab.mapper.ApplicationFormDataMapper;
import uk.gov.laa.ccms.caab.mapper.CopyApplicationMapperImpl;
import uk.gov.laa.ccms.caab.mapper.EbsApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.IndividualDetailsSectionDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.OpponentMapper;
import uk.gov.laa.ccms.caab.mapper.OrganisationDetailsSectionDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.SoaApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.context.EbsApplicationMappingContext;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetails;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.model.AuditDetail;
import uk.gov.laa.ccms.caab.model.BaseApplicationDetail;
import uk.gov.laa.ccms.caab.model.ClientDetail;
import uk.gov.laa.ccms.caab.model.CostEntryDetail;
import uk.gov.laa.ccms.caab.model.CostLimitDetail;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.DevolvedPowersDetail;
import uk.gov.laa.ccms.caab.model.IntDisplayValue;
import uk.gov.laa.ccms.caab.model.LinkedCaseDetail;
import uk.gov.laa.ccms.caab.model.LinkedCaseResultRowDisplay;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;
import uk.gov.laa.ccms.caab.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.sections.ApplicationSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.OrganisationDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupValueDetail;
import uk.gov.laa.ccms.data.model.CaseDetail;
import uk.gov.laa.ccms.data.model.CaseDetails;
import uk.gov.laa.ccms.data.model.CaseReferenceSummary;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.CaseStatusLookupValueDetail;
import uk.gov.laa.ccms.data.model.CaseSummary;
import uk.gov.laa.ccms.data.model.CategoryOfLawLookupValueDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.ProviderDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupValueDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetails;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ContractDetail;
import uk.gov.laa.ccms.soa.gateway.model.ContractDetails;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {
  @Mock private CaabApiClient caabApiClient;
  @Mock private SoaApiClient soaApiClient;
  @Mock private EbsApiClient ebsApiClient;

  @Mock private LookupService lookupService;
  @Mock private AssessmentService assessmentService;

  @Mock private PuiMetricService puiMetricService;
  @Mock private uk.gov.laa.ccms.caab.security.SecurityEventLogger securityEventLogger;

  @Mock EvidenceService evidenceService;
  @Mock private ProviderService providerService;

  @Mock private ApplicationFormDataMapper applicationFormDataMapper;

  @Mock private SoaApplicationMapper soaApplicationMapper;
  @Mock private EbsApplicationMapper ebsApplicationMapper;

  @Mock private AddressFormDataMapper addressFormDataMapper;

  @Mock private ResultDisplayMapper resultDisplayMapper;

  @Mock private CopyApplicationMapperImpl copyApplicationMapper;

  @Mock private IndividualDetailsSectionDisplayMapper individualDetailsSectionDisplayMapper;

  @Mock private OrganisationDetailsSectionDisplayMapper organisationDetailsSectionDisplayMapper;

  @Mock private OpponentMapper opponentMapper;

  @Mock private SearchConstants searchConstants;

  @Mock private EbsApplicationMappingContextBuilder ebsApplicationMappingContextBuilder;

  @InjectMocks private ApplicationService applicationService;

  @Test
  void getCaseReference_returnsCaseReferenceSummary_Successful() {

    final CaseReferenceSummary mockCaseReferenceSummary = new CaseReferenceSummary();

    when(ebsApiClient.postAllocateNextCaseReference())
        .thenReturn(Mono.just(mockCaseReferenceSummary));

    final Mono<CaseReferenceSummary> caseReferenceSummaryMono =
        applicationService.getCaseReference();

    StepVerifier.create(caseReferenceSummaryMono)
        .expectNextMatches(summary -> summary == mockCaseReferenceSummary)
        .verifyComplete();
  }

  @Test
  void isAmendment_ReturnsTrue_WhenEbsCaseExistsAndTdsRecordFlaggedAsAmendment() {
    final ApplicationDetail ebsCase = new ApplicationDetail();
    final BaseApplicationDetail tdsApplication = new BaseApplicationDetail().amendment(true);

    assertTrue(applicationService.isAmendment(ebsCase, tdsApplication));
  }

  @Test
  void isAmendment_ReturnsFalse_WhenTdsRecordIsNotFlaggedAsAmendment() {
    final ApplicationDetail ebsCase = new ApplicationDetail();
    final BaseApplicationDetail tdsApplication = new BaseApplicationDetail().amendment(false);

    assertFalse(applicationService.isAmendment(ebsCase, tdsApplication));
  }

  @Test
  void isAmendment_ReturnsFalse_WhenTdsAmendmentFlagIsNull() {
    final ApplicationDetail ebsCase = new ApplicationDetail();
    final BaseApplicationDetail tdsApplication = new BaseApplicationDetail();

    assertFalse(applicationService.isAmendment(ebsCase, tdsApplication));
  }

  @Test
  void getCases_IsAuditedWithTheCriteriaNamesAndTheResultCount() {
    final CaseSearchCriteria criteria = new CaseSearchCriteria();
    criteria.setClientSurname("asurname");
    criteria.setCaseReference("123");
    criteria.setStatus(STATUS_UNSUBMITTED_ACTUAL_VALUE);
    final UserDetail userDetail = buildUserDetail();
    when(caabApiClient.getApplications(criteria, userDetail.getProvider().getId(), 0, 10))
        .thenReturn(
            Mono.just(new ApplicationDetails().addContentItem(new BaseApplicationDetail())));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(10);

    applicationService.getCases(criteria, userDetail);

    verify(securityEventLogger)
        .searched(
            "CASE",
            java.util.List.of("caseReference", "clientSurname", "status"),
            1,
            null,
            true,
            null);
  }

  @Test
  void getCases_TooManyResultsIsAuditedWithoutACountAndStillThrown() {
    final CaseSearchCriteria criteria = new CaseSearchCriteria();
    criteria.setClientSurname("asurname");
    criteria.setStatus(STATUS_DRAFT);
    final UserDetail userDetail = buildUserDetail();
    when(ebsApiClient.getCases(criteria, userDetail.getProvider().getId(), 0, 10))
        .thenReturn(Mono.just(new CaseDetails().totalElements(11)));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(10);

    assertThrows(
        uk.gov.laa.ccms.caab.exception.TooManyResultsException.class,
        () -> applicationService.getCases(criteria, userDetail));

    verify(securityEventLogger)
        .searched(
            "CASE",
            java.util.List.of("clientSurname", "status"),
            null,
            null,
            true,
            "TOO_MANY_RESULTS");
  }

  @Test
  void getCases_AFailureIsAuditedAsAFailureAndStillThrown() {
    final CaseSearchCriteria criteria = new CaseSearchCriteria();
    criteria.setClientSurname("asurname");
    criteria.setStatus(STATUS_DRAFT);
    final UserDetail userDetail = buildUserDetail();
    when(ebsApiClient.getCases(criteria, userDetail.getProvider().getId(), 0, 10))
        .thenReturn(Mono.error(new IllegalStateException("boom")));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(10);

    assertThrows(
        IllegalStateException.class, () -> applicationService.getCases(criteria, userDetail));

    verify(securityEventLogger)
        .searched(
            "CASE",
            java.util.List.of("clientSurname", "status"),
            null,
            null,
            false,
            "IllegalStateException");
  }

  @Test
  void getCases_UnSubmittedStatusDoesNotQuerySOA() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");

    caseSearchCriteria.setStatus(STATUS_UNSUBMITTED_ACTUAL_VALUE);

    final UserDetail userDetail = buildUserDetail();
    final int page = 0;
    final int size = 10;

    final ApplicationDetails mockApplicationDetails =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail());

    when(caabApiClient.getApplications(
            caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockApplicationDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    final List<BaseApplicationDetail> results =
        applicationService.getCases(caseSearchCriteria, userDetail);

    verifyNoInteractions(soaApiClient);
    verify(caabApiClient)
        .getApplications(caseSearchCriteria, userDetail.getProvider().getId(), page, size);

    assertNotNull(results);
    assertEquals(mockApplicationDetails.getContent(), results);
  }

  @Test
  void getCases_DraftStatusQueriesEBSAndTDS() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");

    caseSearchCriteria.setStatus(STATUS_DRAFT);

    final UserDetail userDetail = buildUserDetail();

    final int page = 0;
    final int size = 10;

    final CaseDetails mockCaseDetails =
        new CaseDetails()
            .totalElements(1)
            .size(1)
            .addContentItem(new CaseSummary().caseReferenceNumber("2"));

    final BaseApplicationDetail mockEbsApplication =
        new BaseApplicationDetail().caseReferenceNumber("2");

    final ApplicationDetails mockTdsApplicationDetails =
        new ApplicationDetails()
            .totalElements(1)
            .size(1)
            .addContentItem(new BaseApplicationDetail().caseReferenceNumber("1"));

    // expected result, sorted by case reference
    final List<BaseApplicationDetail> expectedResult =
        List.of(mockTdsApplicationDetails.getContent().getFirst(), mockEbsApplication);

    when(ebsApiClient.getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockCaseDetails));
    when(soaApplicationMapper.toBaseApplication(mockCaseDetails.getContent().getFirst()))
        .thenReturn(mockEbsApplication);
    when(caabApiClient.getApplications(
            caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockTdsApplicationDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    final List<BaseApplicationDetail> result =
        applicationService.getCases(caseSearchCriteria, userDetail);

    verify(ebsApiClient).getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size);
    verify(caabApiClient)
        .getApplications(caseSearchCriteria, userDetail.getProvider().getId(), page, size);

    assertNotNull(result);
    assertEquals(expectedResult, result);
  }

  @Test
  void getCases_RemovesDuplicates_RetainingEbsCase() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");

    caseSearchCriteria.setStatus(STATUS_DRAFT);

    final UserDetail userDetail = buildUserDetail();

    final int page = 0;
    final int size = 10;

    final CaseSummary soaCaseSummary =
        new CaseSummary().caseReferenceNumber("1").caseStatusDisplay("the soa one");

    final BaseApplicationDetail mockEbsApplication =
        new BaseApplicationDetail()
            .caseReferenceNumber(soaCaseSummary.getCaseReferenceNumber())
            .status(new StringDisplayValue().displayValue(soaCaseSummary.getCaseStatusDisplay()));

    final BaseApplicationDetail mockTdsApplication =
        new BaseApplicationDetail()
            .caseReferenceNumber("1")
            .status(new StringDisplayValue().displayValue("the tds one"));

    final CaseDetails mockCaseDetails =
        new CaseDetails().totalElements(1).size(1).addContentItem(soaCaseSummary);

    final ApplicationDetails mockTdsApplicationDetails =
        new ApplicationDetails().totalElements(1).size(1).addContentItem(mockTdsApplication);

    // expected result, only the soa case retained
    final List<BaseApplicationDetail> expectedResult = List.of(mockEbsApplication);

    when(ebsApiClient.getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockCaseDetails));
    when(soaApplicationMapper.toBaseApplication(mockCaseDetails.getContent().getFirst()))
        .thenReturn(mockEbsApplication);
    when(caabApiClient.getApplications(
            caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockTdsApplicationDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    final List<BaseApplicationDetail> result =
        applicationService.getCases(caseSearchCriteria, userDetail);

    verify(ebsApiClient).getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size);
    verify(caabApiClient)
        .getApplications(caseSearchCriteria, userDetail.getProvider().getId(), page, size);

    assertNotNull(result);
    assertEquals(expectedResult, result);
    assertNull(mockEbsApplication.getAmendment());
  }

  @Test
  void getCases_RemovesDuplicatesAndMarksAmendment_WhenTdsRecordIsAmendment() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");
    caseSearchCriteria.setStatus(STATUS_DRAFT);

    final UserDetail userDetail = buildUserDetail();
    final int page = 0;
    final int size = 10;

    final CaseSummary soaCaseSummary =
        new CaseSummary().caseReferenceNumber("1").caseStatusDisplay("the soa one");

    final BaseApplicationDetail mockEbsApplication =
        new BaseApplicationDetail()
            .caseReferenceNumber(soaCaseSummary.getCaseReferenceNumber())
            .status(new StringDisplayValue().displayValue(soaCaseSummary.getCaseStatusDisplay()));

    final BaseApplicationDetail mockTdsApplication =
        new BaseApplicationDetail()
            .caseReferenceNumber("1")
            .amendment(true)
            .status(new StringDisplayValue().displayValue("the tds one"));

    final CaseDetails mockCaseDetails =
        new CaseDetails().totalElements(1).size(1).addContentItem(soaCaseSummary);

    final ApplicationDetails mockTdsApplicationDetails =
        new ApplicationDetails().totalElements(1).size(1).addContentItem(mockTdsApplication);

    when(ebsApiClient.getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockCaseDetails));
    when(soaApplicationMapper.toBaseApplication(mockCaseDetails.getContent().getFirst()))
        .thenReturn(mockEbsApplication);
    when(caabApiClient.getApplications(
            caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockTdsApplicationDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    final List<BaseApplicationDetail> result =
        applicationService.getCases(caseSearchCriteria, userDetail);

    assertNotNull(result);
    assertEquals(1, result.size());
    assertEquals(mockEbsApplication, result.getFirst());
    assertTrue(Boolean.TRUE.equals(mockEbsApplication.getAmendment()));
  }

  @Test
  void getCases_TooManySoaResults_ThrowsException() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");

    final UserDetail userDetail = buildUserDetail();

    final int page = 0;
    final int size = 1;

    caseSearchCriteria.setStatus(STATUS_DRAFT);

    final CaseDetails mockCaseDetails =
        new CaseDetails()
            .totalElements(2)
            .size(2)
            .addContentItem(new CaseSummary())
            .addContentItem(new CaseSummary());

    when(ebsApiClient.getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockCaseDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    assertThrows(
        TooManyResultsException.class,
        () -> applicationService.getCases(caseSearchCriteria, userDetail));
  }

  @Test
  void getCases_TooManyOverallResults_ThrowsException() {
    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference("123");
    caseSearchCriteria.setProviderCaseReference("456");
    caseSearchCriteria.setFeeEarnerId(789);
    caseSearchCriteria.setOfficeId(999);
    caseSearchCriteria.setClientSurname("asurname");

    final UserDetail userDetail = buildUserDetail();

    final int page = 0;
    final int size = 2;

    caseSearchCriteria.setStatus(STATUS_DRAFT);

    final CaseDetails mockCaseDetails =
        new CaseDetails()
            .totalElements(2)
            .size(2)
            .addContentItem(new CaseSummary().caseReferenceNumber("1"))
            .addContentItem(new CaseSummary().caseReferenceNumber("2"));

    final ApplicationDetails mockTdsApplicationDetails =
        new ApplicationDetails()
            .totalElements(1)
            .size(1)
            .addContentItem(new BaseApplicationDetail().caseReferenceNumber("3"));

    when(ebsApiClient.getCases(caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockCaseDetails));
    when(soaApplicationMapper.toBaseApplication(mockCaseDetails.getContent().getFirst()))
        .thenReturn(
            new BaseApplicationDetail()
                .caseReferenceNumber(
                    mockCaseDetails.getContent().getFirst().getCaseReferenceNumber()));
    when(soaApplicationMapper.toBaseApplication(mockCaseDetails.getContent().get(1)))
        .thenReturn(
            new BaseApplicationDetail()
                .caseReferenceNumber(mockCaseDetails.getContent().get(1).getCaseReferenceNumber()));
    when(caabApiClient.getApplications(
            caseSearchCriteria, userDetail.getProvider().getId(), page, size))
        .thenReturn(Mono.just(mockTdsApplicationDetails));
    when(searchConstants.getMaxSearchResultsCases()).thenReturn(size);

    assertThrows(
        TooManyResultsException.class,
        () -> applicationService.getCases(caseSearchCriteria, userDetail));
  }

  @Test
  void getCopyCaseStatus_returnsData() {
    final CaseStatusLookupDetail caseStatusLookupDetail = new CaseStatusLookupDetail();
    caseStatusLookupDetail.addContentItem(new CaseStatusLookupValueDetail());

    when(lookupService.getCaseStatusValues(Boolean.TRUE))
        .thenReturn(Mono.just(caseStatusLookupDetail));

    final CaseStatusLookupValueDetail lookupValue = applicationService.getCopyCaseStatus();

    assertNotNull(lookupValue);
    assertEquals(caseStatusLookupDetail.getContent().getFirst(), lookupValue);
  }

  @Test
  void getCopyCaseStatus_handlesNullResponse() {

    when(lookupService.getCaseStatusValues(Boolean.TRUE)).thenReturn(Mono.empty());

    final CaseStatusLookupValueDetail lookupValue = applicationService.getCopyCaseStatus();

    assertNull(lookupValue);
  }

  @Test
  void createApplication_success() throws ParseException {
    final ApplicationFormData applicationFormData = buildApplicationFormData();
    final UserDetail user = buildUserDetail();

    // Mocking dependencies
    final CaseReferenceSummary caseReferenceSummary =
        new CaseReferenceSummary().caseReferenceNumber("REF123");
    final CategoryOfLawLookupValueDetail categoryOfLawValue =
        new CategoryOfLawLookupValueDetail()
            .code(applicationFormData.getCategoryOfLawId())
            .matterTypeDescription("DESC1");
    final ContractDetails contractDetails = new ContractDetails();

    final AmendmentTypeLookupValueDetail amendmentType =
        new AmendmentTypeLookupValueDetail()
            .applicationTypeCode("TEST")
            .applicationTypeDescription("TEST")
            .defaultLarScopeFlag("Y");

    final AmendmentTypeLookupDetail amendmentTypes =
        new AmendmentTypeLookupDetail().addContentItem(amendmentType);

    when(ebsApiClient.postAllocateNextCaseReference()).thenReturn(Mono.just(caseReferenceSummary));
    when(soaApiClient.getContractDetails(anyInt(), anyInt(), anyString(), anyString()))
        .thenReturn(Mono.just(contractDetails));
    when(lookupService.getCategoryOfLaw(applicationFormData.getCategoryOfLawId()))
        .thenReturn(Mono.just(Optional.of(categoryOfLawValue)));
    when(ebsApiClient.getAmendmentTypes(any())).thenReturn(Mono.just(amendmentTypes));
    when(caabApiClient.createApplication(anyString(), any())).thenReturn(Mono.empty());

    final Mono<String> applicationMono =
        applicationService.createApplication(applicationFormData, buildClientDetail(), user);

    StepVerifier.create(applicationMono).verifyComplete();

    verify(ebsApiClient).postAllocateNextCaseReference();
    verify(lookupService).getCategoryOfLaw(applicationFormData.getCategoryOfLawId());
    verify(soaApiClient).getContractDetails(anyInt(), anyInt(), anyString(), anyString());
    verify(ebsApiClient).getAmendmentTypes(any());
    verify(caabApiClient).createApplication(anyString(), any());
    verify(puiMetricService, times(1)).incrementCreatedApplicationsCount("REF123");
  }

  @Test
  void applyCostLimitations_setsDefaultCostLimitationFromMaxProceedingCostLimit() {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    application.getProceedings().get(0).setCostLimitation(new BigDecimal("3000"));
    application.getProceedings().get(1).setCostLimitation(new BigDecimal("5000"));
    // simulate the draft amendment not carrying a default cost limitation
    application.getCosts().setDefaultCostLimitation(null);

    applicationService.applyCostLimitations(application);

    // the highest proceeding cost limitation becomes the default
    assertEquals(
        0, new BigDecimal("5000.00").compareTo(application.getCosts().getDefaultCostLimitation()));
  }

  @Test
  void applyCostLimitations_withNullProceedings_derivesDefaultFromRequestedWithoutNpe() {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    application.setProceedings(null);
    application.getCosts().setDefaultCostLimitation(null);
    application.getCosts().setGrantedCostLimitation(BigDecimal.ZERO);
    application.getCosts().setRequestedCostLimitation(new BigDecimal("5000"));

    applicationService.applyCostLimitations(application);

    // with no proceedings the default falls back to the requested cost limitation
    assertEquals(
        0, new BigDecimal("5000.00").compareTo(application.getCosts().getDefaultCostLimitation()));
  }

  @Test
  void enrichDevolvedPowersFromEbs_sourcesContractFlagFromProviderWhenDraftAndEbsLackIt() {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    // draft amendment that does not carry devolved powers (a no-delegated-functions case)
    application.getApplicationType().setDevolvedPowers(null);
    application.setCaseReferenceNumber("300000123");
    application.setCategoryOfLaw(new StringDisplayValue().id("COM"));

    final UserDetail user = buildUserDetail();

    // the EBS case has no devolved powers to copy
    final ApplicationDetail ebsCase =
        new ApplicationDetail().applicationType(new ApplicationType());
    when(ebsApiClient.getCase(eq("300000123"), anyLong(), anyString()))
        .thenReturn(Mono.just(new CaseDetail()));
    when(ebsApplicationMappingContextBuilder.buildApplicationMappingContext(any(CaseDetail.class)))
        .thenReturn(EbsApplicationMappingContext.builder().build());
    when(ebsApplicationMapper.toApplicationDetail(any(EbsApplicationMappingContext.class)))
        .thenReturn(ebsCase);

    // the provider's contract authorises devolved powers for this category of law
    final ContractDetails contractDetails =
        new ContractDetails()
            .addContractsItem(
                new ContractDetail()
                    .categoryofLaw("COM")
                    .contractualDevolvedPowers("Yes - Excluding JR Proceedings"));
    when(soaApiClient.getContractDetails(anyInt(), anyInt(), anyString(), anyString()))
        .thenReturn(Mono.just(contractDetails));

    applicationService.enrichDevolvedPowersFromEbs(application, user);

    assertEquals(
        "Yes - Excluding JR Proceedings",
        application.getApplicationType().getDevolvedPowers().getContractFlag());
  }

  @Test
  void enrichDevolvedPowersFromEbs_preservesDraftDateUsedAndDoesNotHitEbsWhenDatePresent() {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    final Date draftDate = new Date(123456789L);
    // draft already carries the delegated-functions date but no contract flag
    application
        .getApplicationType()
        .setDevolvedPowers(new DevolvedPowersDetail().used(true).dateUsed(draftDate));
    application.setCaseReferenceNumber("300000123");
    application.setCategoryOfLaw(new StringDisplayValue().id("COM"));

    final UserDetail user = buildUserDetail();

    final ContractDetails contractDetails =
        new ContractDetails()
            .addContractsItem(
                new ContractDetail()
                    .categoryofLaw("COM")
                    .contractualDevolvedPowers("Yes - Excluding JR Proceedings"));
    when(soaApiClient.getContractDetails(anyInt(), anyInt(), anyString(), anyString()))
        .thenReturn(Mono.just(contractDetails));

    applicationService.enrichDevolvedPowersFromEbs(application, user);

    // the draft date is preserved and EBS is not consulted (the date is already present)
    assertEquals(draftDate, application.getApplicationType().getDevolvedPowers().getDateUsed());
    assertEquals(
        "Yes - Excluding JR Proceedings",
        application.getApplicationType().getDevolvedPowers().getContractFlag());
    verify(ebsApiClient, never()).getCase(anyString(), anyLong(), anyString());
  }

  @Test
  void createApplication_Copy_success() throws ParseException {
    String copyCaseReference = "1111";
    String userName = "John";

    ApplicationFormData applicationFormData = buildApplicationFormData();
    applicationFormData.setCopyCaseReferenceNumber(copyCaseReference);
    CaseReferenceSummary caseReferenceSummary = buildCaseReferenceSummary();
    UserDetail user = buildUserDetail();

    // Mock everything that is needed to look up the copy Case and map it
    // to an ApplicationDetail.
    CaseDetail ebsCase = buildCaseDetail(APP_TYPE_EMERGENCY);
    ebsCase.setCaseReferenceNumber(copyCaseReference);
    // Reduce down to a single ProceedingDetail for this test
    ebsCase
        .getApplicationDetails()
        .getProceedings()
        .remove(ebsCase.getApplicationDetails().getProceedings().size() - 1);

    when(ebsApiClient.getCase(
            copyCaseReference, Long.valueOf(user.getProvider().getId()), "testUser"))
        .thenReturn(Mono.just(ebsCase));

    when(ebsApiClient.postAllocateNextCaseReference()).thenReturn(Mono.just(caseReferenceSummary));

    // Add just a couple portions to EbsApplicationMappingContext. This is build using
    //  EbsApplicationMappingContextBuilder.class.
    CommonLookupValueDetail applicationTypeLookup = new CommonLookupValueDetail();
    ProviderDetail providerDetail =
        buildProviderDetail(
            ebsCase.getApplicationDetails().getProviderDetails().getProviderOfficeId(),
            ebsCase.getApplicationDetails().getProviderDetails().getFeeEarnerContactId(),
            ebsCase.getApplicationDetails().getProviderDetails().getSupervisorContactId());

    EbsApplicationMappingContext build =
        EbsApplicationMappingContext.builder()
            .applicationType(applicationTypeLookup)
            .providerDetail(providerDetail)
            .build();

    when(ebsApplicationMappingContextBuilder.buildApplicationMappingContext(any(CaseDetail.class)))
        .thenReturn(build);
    ApplicationDetail applicationToCopy = buildApplicationDetail(1, true, new Date());
    when(ebsApplicationMapper.toApplicationDetail(any(EbsApplicationMappingContext.class)))
        .thenReturn(applicationToCopy);

    // Mock out the additional calls for copying the application
    when(lookupService.getCategoryOfLaw(applicationToCopy.getCategoryOfLaw().getId()))
        .thenReturn(Mono.just(Optional.of(new CategoryOfLawLookupValueDetail())));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(new RelationshipToCaseLookupDetail()));
    when(soaApiClient.getContractDetails(
            user.getProvider().getId(),
            applicationToCopy.getProviderDetails().getOffice().getId(),
            user.getLoginId(),
            user.getUserType()))
        .thenReturn(Mono.just(new ContractDetails()));

    when(copyApplicationMapper.copyApplication(any(ApplicationDetail.class), eq(applicationToCopy)))
        .thenReturn(applicationToCopy);

    when(caabApiClient.createApplication(anyString(), any())).thenReturn(Mono.empty());

    // Call the method under test
    Mono<String> applicationMono =
        applicationService.createApplication(applicationFormData, buildClientDetail(), user);

    StepVerifier.create(applicationMono).verifyComplete();

    verify(copyApplicationMapper)
        .copyApplication(any(ApplicationDetail.class), eq(applicationToCopy));
    verify(puiMetricService, times(1))
        .incrementCopyAndCreatedCount(
            eq(applicationFormData.getCopyCaseReferenceNumber()), anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "true, 1, 10, other, false, false, false",
    "true, 10, 1, other, false, false, false",
    "false, 10, 1, other, false, false, false",
    "false, 10, 1, other, false, true, false",
    "false, 10, 1, " + OPPONENT_TYPE_INDIVIDUAL + ", true, true, false",
    "false, 10, 1, " + OPPONENT_TYPE_INDIVIDUAL + ", false, true, true"
  })
  void testCopyApplication(
      Boolean copyCostLimit,
      BigDecimal costLimit1,
      BigDecimal costLimit2,
      String opponentType,
      Boolean opponentShared,
      Boolean opponentRelCopyParty,
      Boolean opponentEbsIdCleared) {
    // Now add mocks for the actual copying.

    // Build the application to copy from
    ApplicationDetail applicationToCopy = buildApplicationDetail(2, Boolean.FALSE, new Date());
    UserDetail userDetail = buildUserDetail();

    CaseReferenceSummary caseReferenceSummary = buildCaseReferenceSummary();

    // Update the cost limitations for this test
    applicationToCopy.getProceedings().getFirst().setCostLimitation(costLimit1);
    applicationToCopy.getProceedings().get(1).setCostLimitation(costLimit2);

    // Update the opponent type for this test
    applicationToCopy.getOpponents().getFirst().setType(opponentType);
    applicationToCopy.getOpponents().getFirst().setSharedInd(opponentShared);

    when(ebsApiClient.postAllocateNextCaseReference()).thenReturn(Mono.just(caseReferenceSummary));

    CategoryOfLawLookupValueDetail categoryOfLawLookupValueDetail =
        buildCategoryOfLawLookupValueDetail(copyCostLimit);
    // Update the category of law lookup for this test
    categoryOfLawLookupValueDetail.setCopyCostLimit(copyCostLimit);

    when(lookupService.getCategoryOfLaw(applicationToCopy.getCategoryOfLaw().getId()))
        .thenReturn(Mono.just(Optional.of(categoryOfLawLookupValueDetail)));

    RelationshipToCaseLookupDetail relationshipToCaseLookupDetail =
        buildRelationshipToCaseLookupDetail();
    // Update the relationshipToCase lookup for this test
    relationshipToCaseLookupDetail.getContent().getFirst().setCopyParty(opponentRelCopyParty);

    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(relationshipToCaseLookupDetail));

    when(soaApiClient.getContractDetails(
            userDetail.getProvider().getId(),
            applicationToCopy.getProviderDetails().getOffice().getId(),
            userDetail.getLoginId(),
            userDetail.getUserType()))
        .thenReturn(Mono.just(new ContractDetails()));

    // If the category of law has copyCostLimit set to TRUE the requested cost
    // limit from the applicationToCopy's costs should be used.
    BigDecimal expectedRequestedCostLimit =
        copyCostLimit ? applicationToCopy.getCosts().getRequestedCostLimitation() : BigDecimal.ZERO;

    // Get the max cost limitation
    BigDecimal expectedDefaultCostLimit = costLimit1.max(costLimit2);

    ArgumentCaptor<ApplicationDetail> newApplicationCaptor =
        ArgumentCaptor.forClass(ApplicationDetail.class);

    when(copyApplicationMapper.copyApplication(
            newApplicationCaptor.capture(), eq(applicationToCopy)))
        .then(returnsSecondArg());

    /* Call the method under test */
    Mono<ApplicationDetail> resultMono =
        applicationService.copyApplication(applicationToCopy, buildClientDetail(), userDetail);

    // If the opponent is an INDIVIDUAL, it is not shared, and the opponents relationship
    // to the case is set to 'Copy Party' then the ebsId should be null.
    StepVerifier.create(resultMono)
        .expectNextMatches(
            applicationDetail ->
                opponentEbsIdCleared
                        == (applicationDetail.getOpponents().getFirst().getEbsId() == null)
                    && expectedDefaultCostLimit.equals(
                        newApplicationCaptor.getValue().getCosts().getDefaultCostLimitation())
                    && expectedRequestedCostLimit.equals(
                        newApplicationCaptor.getValue().getCosts().getRequestedCostLimitation()))
        .verifyComplete();
  }

  @Test
  void getApplicationSummary_returnsApplicationSummary_Successful() {

    final UserDetail user = buildUserDetail();

    // Create mock data for successful Mono results
    final RelationshipToCaseLookupDetail orgRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    orgRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail());

    final RelationshipToCaseLookupDetail personRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    personRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail());

    final CommonLookupDetail relationshipToClientLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());

    final CommonLookupDetail contactTitleLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());

    final AuditDetail auditDetail = new AuditDetail();
    auditDetail.setLastSaved(Date.from(Instant.now()));
    auditDetail.setLastSavedBy("TestUser");

    final CostStructureDetail costStructure = new CostStructureDetail();
    costStructure.setAuditTrail(auditDetail);

    final ClientDetail client = new ClientDetail();
    client.setFirstName("bob");
    client.setSurname("ross");

    final ApplicationType applicationType = new ApplicationType();
    applicationType.id("test 123");
    applicationType.setDisplayValue("testing123");

    ApplicationProviderDetails providerDetails = buildApplicationProviderDetails(1);
    providerDetails.setProviderContact(
        null); // used to determine the provider status in the builder.

    AddressDetail address = new AddressDetail().preferredAddress("prefAdd");

    final ApplicationDetail applicationDetail = new ApplicationDetail();
    applicationDetail.setProviderDetails(providerDetails);
    applicationDetail.setAuditTrail(auditDetail);
    applicationDetail.setClient(client);
    applicationDetail.setApplicationType(applicationType);
    applicationDetail.setProceedings(new ArrayList<>());
    applicationDetail.setPriorAuthorities(new ArrayList<>());
    applicationDetail.setOpponents(new ArrayList<>());
    applicationDetail.setCosts(costStructure);
    applicationDetail.setCorrespondenceAddress(address);

    final AssessmentDetails meansAssessmentDetails =
        new AssessmentDetails()
            .addContentItem(new AssessmentDetail().status(AssessmentStatus.INCOMPLETE.getStatus()));

    final AssessmentDetails meritsAssessmentDetails =
        new AssessmentDetails()
            .addContentItem(new AssessmentDetail().status(AssessmentStatus.COMPLETE.getStatus()));

    CommonLookupValueDetail correspondenceMethodLookup =
        new CommonLookupValueDetail().description("correspondence method1");

    when(lookupService.getCommonValue(
            COMMON_VALUE_CASE_ADDRESS_OPTION,
            applicationDetail.getCorrespondenceAddress().getPreferredAddress()))
        .thenReturn(Mono.just(Optional.of(correspondenceMethodLookup)));
    when(lookupService.getOrganisationToCaseRelationships())
        .thenReturn(Mono.just(orgRelationshipsDetail));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(personRelationshipsDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_RELATIONSHIP_TO_CLIENT))
        .thenReturn(Mono.just(relationshipToClientLookupDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_CONTACT_TITLE))
        .thenReturn(Mono.just(contactTitleLookupDetail));

    when(assessmentService.getAssessments(
            List.of("meansAssessment"),
            user.getProvider().getId().toString(),
            applicationDetail.getCaseReferenceNumber()))
        .thenReturn(Mono.just(meansAssessmentDetails));
    when(assessmentService.getAssessments(
            List.of("meritsAssessment"),
            user.getProvider().getId().toString(),
            applicationDetail.getCaseReferenceNumber()))
        .thenReturn(Mono.just(meritsAssessmentDetails));
    when(evidenceService.isEvidenceRequired(
            any(AssessmentDetail.class),
            any(AssessmentDetail.class),
            eq(applicationType),
            anyList()))
        .thenReturn(false);

    final ApplicationSectionDisplay summary =
        applicationService.getApplicationSections(applicationDetail, user);

    assertNotNull(summary);
    assertEquals("Complete", summary.getGeneralDetails().getStatus());
    assertEquals(
        correspondenceMethodLookup.getDescription(),
        summary.getGeneralDetails().getCorrespondenceMethod());
    assertEquals("bob ross", summary.getClient().getClientFullName());
    assertEquals(applicationType.getDisplayValue(), summary.getApplicationType().getDescription());
    assertEquals("Started", summary.getProvider().getStatus());
    assertEquals("Complete", summary.getClient().getStatus());
    assertEquals("Not started", summary.getProceedingsAndCosts().getStatus());
    assertEquals("Not started", summary.getOpponentsAndOtherParties().getStatus());
  }

  @Test
  @DisplayName(
      "getApplicationSections tolerates a costs-null draft (quick amendment orphaned by a "
          + "timed-out session) instead of throwing a NullPointerException")
  void getApplicationSections_costsNull_doesNotThrow() {

    final UserDetail user = buildUserDetail();

    final RelationshipToCaseLookupDetail orgRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    orgRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail());

    final RelationshipToCaseLookupDetail personRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    personRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail());

    final CommonLookupDetail relationshipToClientLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());

    final CommonLookupDetail contactTitleLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());

    final AuditDetail auditDetail = new AuditDetail();
    auditDetail.setLastSaved(Date.from(Instant.now()));
    auditDetail.setLastSavedBy("TestUser");

    final ClientDetail client = new ClientDetail();
    client.setFirstName("bob");
    client.setSurname("ross");

    final ApplicationType applicationType = new ApplicationType();
    applicationType.id("test 123");
    applicationType.setDisplayValue("testing123");

    final ApplicationProviderDetails providerDetails = buildApplicationProviderDetails(1);
    providerDetails.setProviderContact(null);

    final AddressDetail address = new AddressDetail().preferredAddress("prefAdd");

    final ApplicationDetail applicationDetail = new ApplicationDetail();
    applicationDetail.setProviderDetails(providerDetails);
    applicationDetail.setAuditTrail(auditDetail);
    applicationDetail.setClient(client);
    applicationDetail.setApplicationType(applicationType);
    applicationDetail.setProceedings(new ArrayList<>());
    applicationDetail.setPriorAuthorities(new ArrayList<>());
    applicationDetail.setOpponents(new ArrayList<>());
    // The orphaned quick-amendment draft has no cost structure.
    applicationDetail.setCosts(null);
    applicationDetail.setCorrespondenceAddress(address);

    final AssessmentDetails meansAssessmentDetails =
        new AssessmentDetails()
            .addContentItem(new AssessmentDetail().status(AssessmentStatus.INCOMPLETE.getStatus()));

    final AssessmentDetails meritsAssessmentDetails =
        new AssessmentDetails()
            .addContentItem(new AssessmentDetail().status(AssessmentStatus.COMPLETE.getStatus()));

    final CommonLookupValueDetail correspondenceMethodLookup =
        new CommonLookupValueDetail().description("correspondence method1");

    when(lookupService.getCommonValue(
            COMMON_VALUE_CASE_ADDRESS_OPTION,
            applicationDetail.getCorrespondenceAddress().getPreferredAddress()))
        .thenReturn(Mono.just(Optional.of(correspondenceMethodLookup)));
    when(lookupService.getOrganisationToCaseRelationships())
        .thenReturn(Mono.just(orgRelationshipsDetail));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(personRelationshipsDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_RELATIONSHIP_TO_CLIENT))
        .thenReturn(Mono.just(relationshipToClientLookupDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_CONTACT_TITLE))
        .thenReturn(Mono.just(contactTitleLookupDetail));

    when(assessmentService.getAssessments(
            List.of("meansAssessment"),
            user.getProvider().getId().toString(),
            applicationDetail.getCaseReferenceNumber()))
        .thenReturn(Mono.just(meansAssessmentDetails));
    when(assessmentService.getAssessments(
            List.of("meritsAssessment"),
            user.getProvider().getId().toString(),
            applicationDetail.getCaseReferenceNumber()))
        .thenReturn(Mono.just(meritsAssessmentDetails));
    when(evidenceService.isEvidenceRequired(
            any(AssessmentDetail.class),
            any(AssessmentDetail.class),
            eq(applicationType),
            anyList()))
        .thenReturn(false);

    final ApplicationSectionDisplay summary =
        applicationService.getApplicationSections(applicationDetail, user);

    assertNotNull(summary);
    // The guard initialises an empty cost structure rather than throwing.
    assertNotNull(applicationDetail.getCosts());
  }

  @Test
  void shouldReturnCaseDetailsDisplay() {

    final RelationshipToCaseLookupDetail orgRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    orgRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail().code("SSS"));

    final RelationshipToCaseLookupDetail personRelationshipsDetail =
        new RelationshipToCaseLookupDetail();
    personRelationshipsDetail.addContentItem(new RelationshipToCaseLookupValueDetail().code("DES"));

    final CommonLookupDetail relationshipToClientLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail().code("ABC"));

    final CommonLookupDetail contactTitleLookupDetail =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail().code("GGG"));

    final CommonLookupDetail linkedCaseLookupDetail =
        new CommonLookupDetail()
            .addContentItem(
                new CommonLookupValueDetail().code("LEGAL").description("Linked Legal Issue"));

    ApplicationDetail applicationDetail = buildFullApplicationDetail();

    CommonLookupValueDetail correspondenceMethodLookup =
        new CommonLookupValueDetail().description("correspondence method1");

    when(lookupService.getCommonValue(
            COMMON_VALUE_CASE_ADDRESS_OPTION,
            applicationDetail.getCorrespondenceAddress().getPreferredAddress()))
        .thenReturn(Mono.just(Optional.of(correspondenceMethodLookup)));
    when(lookupService.getOrganisationToCaseRelationships())
        .thenReturn(Mono.just(orgRelationshipsDetail));
    when(lookupService.getPersonToCaseRelationships())
        .thenReturn(Mono.just(personRelationshipsDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_RELATIONSHIP_TO_CLIENT))
        .thenReturn(Mono.just(relationshipToClientLookupDetail));
    when(lookupService.getCommonValues(COMMON_VALUE_CONTACT_TITLE))
        .thenReturn(Mono.just(contactTitleLookupDetail));

    when(lookupService.getCommonValues(COMMON_VALUE_CASE_LINK_TYPE))
        .thenReturn(Mono.just(linkedCaseLookupDetail));

    final ApplicationSectionDisplay summary =
        applicationService.getCaseDetailsDisplay(applicationDetail);

    assertThat(summary)
        .isNotNull()
        .usingRecursiveComparison()
        .isEqualTo(expectedApplicationSectionDisplay());
  }

  @Test
  void getCaseDetailsDisplayThrowsExceptionWhenLookupsMissing() {
    ApplicationDetail application = new ApplicationDetail();
    when(lookupService.getOrganisationToCaseRelationships()).thenReturn(Mono.empty());
    when(lookupService.getPersonToCaseRelationships()).thenReturn(Mono.empty());
    when(lookupService.getCommonValues(any())).thenReturn(Mono.empty());
    when(lookupService.getCommonValues(any())).thenReturn(Mono.empty());

    assertThatThrownBy(() -> applicationService.getCaseDetailsDisplay(application))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessage("Failed to retrieve application summary");
  }

  @Test
  void testGetApplicationTypeFormData() {
    final String id = "12345";
    final ApplicationFormData mockApplicationFormData = new ApplicationFormData();
    final ApplicationType applicationType = new ApplicationType();
    // Set up any necessary mocks for caabApiClient.getApplicationType

    when(caabApiClient.getApplicationType(id)).thenReturn(Mono.just(applicationType));
    when(applicationFormDataMapper.toApplicationTypeFormData(applicationType))
        .thenReturn(mockApplicationFormData);

    final ApplicationFormData result = applicationService.getApplicationTypeFormData(id);

    assertEquals(mockApplicationFormData, result);
  }

  @Test
  void testGetProviderDetailsFormData() {
    final String id = "12345";
    final ApplicationFormData mockApplicationFormData = new ApplicationFormData();
    final ApplicationProviderDetails providerDetails = new ApplicationProviderDetails();

    when(caabApiClient.getProviderDetails(id)).thenReturn(Mono.just(providerDetails));
    when(applicationFormDataMapper.toApplicationProviderDetailsFormData(providerDetails))
        .thenReturn(mockApplicationFormData);

    final ApplicationFormData result = applicationService.getProviderDetailsFormData(id);

    assertEquals(mockApplicationFormData, result);
  }

  @Test
  @DisplayName("getMonoProviderDetailsFormData returns Mono of ApplicationFormData when successful")
  void testGetMonoProviderDetailsFormData_Successful() {
    final String id = "12345";
    final ApplicationProviderDetails mockProviderDetails = new ApplicationProviderDetails();
    final ApplicationFormData expectedApplicationFormData = new ApplicationFormData();

    when(caabApiClient.getProviderDetails(id)).thenReturn(Mono.just(mockProviderDetails));
    when(applicationFormDataMapper.toApplicationProviderDetailsFormData(mockProviderDetails))
        .thenReturn(expectedApplicationFormData);

    final Mono<ApplicationFormData> result = applicationService.getMonoProviderDetailsFormData(id);

    StepVerifier.create(result)
        .expectNextMatches(
            applicationFormData -> applicationFormData == expectedApplicationFormData)
        .verifyComplete();

    verify(caabApiClient).getProviderDetails(id);
    verify(applicationFormDataMapper).toApplicationProviderDetailsFormData(mockProviderDetails);
  }

  @Test
  void testGetCorrespondenceAddressFormData() {
    final String id = "12345";
    final AddressDetail mockAddress = new AddressDetail();
    final AddressFormData expectedAddressFormData = new AddressFormData();

    when(caabApiClient.getCorrespondenceAddress(id)).thenReturn(Mono.just(mockAddress));

    when(addressFormDataMapper.toAddressFormData(mockAddress)).thenReturn(expectedAddressFormData);

    final AddressFormData result = applicationService.getCorrespondenceAddressFormData(id);

    assertNotNull(result);
    assertEquals(expectedAddressFormData, result);

    verify(caabApiClient).getCorrespondenceAddress(id);
    verify(addressFormDataMapper).toAddressFormData(mockAddress);
  }

  @Test
  @DisplayName(
      "getMonoCorrespondenceAddressFormData returns Mono of AddressFormData when successful")
  void testGetMonoCorrespondenceAddressFormData_Successful() {
    final String id = "12345";
    final AddressDetail mockAddress = new AddressDetail();
    final AddressFormData expectedAddressFormData = new AddressFormData();

    when(caabApiClient.getCorrespondenceAddress(id)).thenReturn(Mono.just(mockAddress));
    when(addressFormDataMapper.toAddressFormData(mockAddress)).thenReturn(expectedAddressFormData);

    final Mono<AddressFormData> result =
        applicationService.getMonoCorrespondenceAddressFormData(id);

    StepVerifier.create(result)
        .expectNextMatches(addressFormData -> addressFormData == expectedAddressFormData)
        .verifyComplete();

    verify(caabApiClient).getCorrespondenceAddress(id);
    verify(addressFormDataMapper).toAddressFormData(mockAddress);
  }

  @Test
  void getLinkedCasesShouldReturnMappedResultsWhenAllServicesProvideData() {
    // Arrange
    CommonLookupValueDetail lookup1 =
        new CommonLookupValueDetail().code("LNK01").description("Parent Case");
    CommonLookupValueDetail lookup2 =
        new CommonLookupValueDetail().code("LNK02").description("Child Case");
    CommonLookupDetail commonLookupDetail =
        new CommonLookupDetail().content(Arrays.asList(lookup1, lookup2));
    Map<String, String> expectedLookupMap = Map.of("LNK01", "Parent Case", "LNK02", "Child Case");

    when(lookupService.getCommonValues(COMMON_VALUE_CASE_LINK_TYPE))
        .thenReturn(Mono.just(commonLookupDetail));

    LinkedCaseDetail detail1 =
        new LinkedCaseDetail().lscCaseReference("Case001").relationToCase("LNK01");
    LinkedCaseDetail detail2 =
        new LinkedCaseDetail().lscCaseReference("Case002").relationToCase("LNK02");
    when(caabApiClient.getLinkedCases("APPLICATION_ID"))
        .thenReturn(Mono.just(Arrays.asList(detail1, detail2)));

    LinkedCaseResultRowDisplay row1 = new LinkedCaseResultRowDisplay();
    row1.setRelationToCase("Parent Case");
    row1.setLscCaseReference("Case001");
    LinkedCaseResultRowDisplay row2 = new LinkedCaseResultRowDisplay();
    row2.setRelationToCase("Child Case");
    row2.setLscCaseReference("Case002");

    when(resultDisplayMapper.toLinkedCaseResultRowDisplay(detail1, expectedLookupMap))
        .thenReturn(row1);
    when(resultDisplayMapper.toLinkedCaseResultRowDisplay(detail2, expectedLookupMap))
        .thenReturn(row2);

    ResultsDisplay<LinkedCaseResultRowDisplay> actualResults =
        applicationService.getLinkedCases("APPLICATION_ID");

    assertThat(actualResults.getContent()).isNotNull().hasSize(2).containsExactly(row1, row2);
  }

  @Test
  void removeLinkedCase_success() {
    final String linkedCaseId = "67890";
    final UserDetail user = new UserDetail().loginId("userLoginId");

    when(caabApiClient.removeLinkedCase(linkedCaseId, user.getLoginId())).thenReturn(Mono.empty());

    applicationService.removeLinkedCase(linkedCaseId, user);

    verify(caabApiClient).removeLinkedCase(linkedCaseId, user.getLoginId());
  }

  @Test
  void updateLinkedCase_success() {
    final String linkedCaseId = "linkedCaseId";
    final LinkedCaseResultRowDisplay data = new LinkedCaseResultRowDisplay();
    final UserDetail user = new UserDetail().loginId("userLoginId");
    final LinkedCaseDetail linkedCase = new LinkedCaseDetail();

    when(resultDisplayMapper.toLinkedCase(data)).thenReturn(linkedCase);
    when(caabApiClient.updateLinkedCase(linkedCaseId, linkedCase, user.getLoginId()))
        .thenReturn(Mono.empty());

    applicationService.updateLinkedCase(linkedCaseId, data, user);

    verify(resultDisplayMapper).toLinkedCase(data);
    verify(caabApiClient).updateLinkedCase(linkedCaseId, linkedCase, user.getLoginId());
  }

  @Test
  void updateCorrespondenceAddress_success() {
    final String id = "applicationId";
    final AddressFormData addressFormData = new AddressFormData();
    final UserDetail user = new UserDetail().loginId("userLoginId");
    final AddressDetail correspondenceAddress = new AddressDetail();

    when(addressFormDataMapper.toAddress(addressFormData)).thenReturn(correspondenceAddress);
    when(caabApiClient.putApplication(
            id, user.getLoginId(), correspondenceAddress, "correspondence-address"))
        .thenReturn(Mono.empty());

    applicationService.updateCorrespondenceAddress(id, addressFormData, user);

    verify(addressFormDataMapper).toAddress(addressFormData);
    verify(caabApiClient)
        .putApplication(id, user.getLoginId(), correspondenceAddress, "correspondence-address");
  }

  @Test
  void testPatchApplicationType() throws ParseException {
    final String id = "12345";
    final ApplicationFormData applicationFormData = new ApplicationFormData();
    final UserDetail user = new UserDetail().loginId("TEST123");

    when(caabApiClient.putApplication(eq(id), eq(user.getLoginId()), any(), eq("application-type")))
        .thenReturn(Mono.empty());

    applicationService.updateApplicationType(id, applicationFormData, user);

    verify(caabApiClient)
        .putApplication(eq(id), eq(user.getLoginId()), any(), eq("application-type"));
  }

  @Test
  void makeLeadProceeding_UpdatesLeadProceeding_Successful() {
    final String applicationId = "app123";
    final Integer newLeadProceedingId = 2;
    final UserDetail user = new UserDetail().loginId("user1");

    final List<ProceedingDetail> mockProceedings =
        Arrays.asList(
            new ProceedingDetail().id(1).leadProceedingInd(true),
            new ProceedingDetail().id(2).leadProceedingInd(false));

    when(caabApiClient.getProceedings(applicationId)).thenReturn(Mono.just(mockProceedings));
    when(caabApiClient.updateProceeding(
            anyInt(), any(ProceedingDetail.class), eq(user.getLoginId())))
        .thenReturn(Mono.empty());
    when(caabApiClient.patchApplication(
            eq(applicationId), any(ApplicationDetail.class), eq(user.getLoginId())))
        .thenReturn(Mono.empty());

    applicationService.makeLeadProceeding(applicationId, newLeadProceedingId, user);

    final ArgumentCaptor<ProceedingDetail> proceedingArgumentCaptor =
        ArgumentCaptor.forClass(ProceedingDetail.class);
    verify(caabApiClient, times(2))
        .updateProceeding(anyInt(), proceedingArgumentCaptor.capture(), eq(user.getLoginId()));

    final List<ProceedingDetail> capturedProceedings = proceedingArgumentCaptor.getAllValues();

    assertFalse(capturedProceedings.getFirst().getLeadProceedingInd());
    assertTrue(capturedProceedings.get(1).getLeadProceedingInd());

    verify(caabApiClient)
        .patchApplication(eq(applicationId), any(ApplicationDetail.class), eq(user.getLoginId()));
  }

  @Test
  void testBuildIndividualOpponentFormData_noLookupMatchReturnsCodes() {
    OpponentDetail opponent = buildOpponent(new Date());
    opponent.setType(OPPONENT_TYPE_INDIVIDUAL);

    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getPersonToCaseRelationship(opponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));

    String expectedPartyName =
        opponent.getTitle() + " " + opponent.getFirstName() + " " + opponent.getSurname();

    when(opponentMapper.toOpponentFormData(
            opponent,
            expectedPartyName,
            null,
            opponent.getRelationshipToCase(),
            opponent.getRelationshipToClient(),
            "thecountry",
            true))
        .thenReturn(new IndividualOpponentFormData());

    AbstractOpponentFormData result = applicationService.buildOpponentFormData(opponent);

    assertNotNull(result);
    verify(opponentMapper)
        .toOpponentFormData(
            opponent,
            expectedPartyName,
            null,
            opponent.getRelationshipToCase(),
            opponent.getRelationshipToClient(),
            "thecountry",
            true);
  }

  @Test
  void testBuildOrgOpponentFormData_ReturnsOrganisationName() {
    OpponentDetail opponent = buildOpponent(new Date());
    opponent.setType(OPPONENT_TYPE_ORGANISATION);

    when(lookupService.getCommonValue(
            COMMON_VALUE_ORGANISATION_TYPES, opponent.getOrganisationType()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getOrganisationToCaseRelationship(opponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));
    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle()))
        .thenReturn(Mono.just(Optional.empty()));

    String expectedPartyName = opponent.getOrganisationName();

    when(opponentMapper.toOpponentFormData(
            opponent,
            expectedPartyName,
            opponent.getOrganisationType(),
            opponent.getRelationshipToCase(),
            opponent.getRelationshipToClient(),
            "thecountry",
            true))
        .thenReturn(new OrganisationOpponentFormData());

    AbstractOpponentFormData result = applicationService.buildOpponentFormData(opponent);

    assertNotNull(result);
    verify(opponentMapper)
        .toOpponentFormData(
            opponent,
            expectedPartyName,
            opponent.getOrganisationType(),
            opponent.getRelationshipToCase(),
            opponent.getRelationshipToClient(),
            "thecountry",
            true);
  }

  @Test
  void testBuildOrgOpponentFormData_lookupMatchesReturnDisplayValues() {
    OpponentDetail opponent = buildOpponent(new Date());
    opponent.setType(OPPONENT_TYPE_ORGANISATION);

    CommonLookupValueDetail organisationTypeLookup =
        new CommonLookupValueDetail().code(opponent.getOrganisationType()).description("org type");

    when(lookupService.getCommonValue(
            COMMON_VALUE_ORGANISATION_TYPES, opponent.getOrganisationType()))
        .thenReturn(Mono.just(Optional.of(organisationTypeLookup)));

    RelationshipToCaseLookupValueDetail orgRelationshipToCase =
        new RelationshipToCaseLookupValueDetail()
            .code(opponent.getRelationshipToCase())
            .description("org rel");

    when(lookupService.getOrganisationToCaseRelationship(opponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.of(orgRelationshipToCase)));

    CommonLookupValueDetail relationshipToClient =
        new CommonLookupValueDetail()
            .code(opponent.getRelationshipToClient())
            .description("rel 2 client");

    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.of(relationshipToClient)));
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));

    CommonLookupValueDetail titleLookup =
        new CommonLookupValueDetail().code(opponent.getTitle()).description("Mr");

    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle()))
        .thenReturn(Mono.just(Optional.of(titleLookup)));

    String expectedPartyName = opponent.getOrganisationName();

    when(opponentMapper.toOpponentFormData(
            opponent,
            expectedPartyName,
            organisationTypeLookup.getDescription(),
            orgRelationshipToCase.getDescription(),
            relationshipToClient.getDescription(),
            "thecountry",
            true))
        .thenReturn(new OrganisationOpponentFormData());

    AbstractOpponentFormData result = applicationService.buildOpponentFormData(opponent);

    assertNotNull(result);
    verify(opponentMapper)
        .toOpponentFormData(
            opponent,
            expectedPartyName,
            organisationTypeLookup.getDescription(),
            orgRelationshipToCase.getDescription(),
            relationshipToClient.getDescription(),
            "thecountry",
            true);
  }

  @Test
  void testBuildIndividualOpponentFormData_lookupMatchesReturnDisplayValues() {
    OpponentDetail opponent = buildOpponent(new Date());
    opponent.setType(OPPONENT_TYPE_INDIVIDUAL);

    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle()))
        .thenReturn(Mono.just(Optional.empty()));

    RelationshipToCaseLookupValueDetail personRelationshipToCase =
        new RelationshipToCaseLookupValueDetail()
            .code(opponent.getRelationshipToCase())
            .description("ind rel");

    when(lookupService.getPersonToCaseRelationship(opponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.of(personRelationshipToCase)));

    CommonLookupValueDetail relationshipToClient =
        new CommonLookupValueDetail()
            .code(opponent.getRelationshipToClient())
            .description("rel 2 client");

    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.of(relationshipToClient)));
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));

    String expectedPartyName =
        opponent.getTitle() + " " + opponent.getFirstName() + " " + opponent.getSurname();

    when(opponentMapper.toOpponentFormData(
            opponent,
            expectedPartyName,
            null,
            personRelationshipToCase.getDescription(),
            relationshipToClient.getDescription(),
            "thecountry",
            true))
        .thenReturn(new IndividualOpponentFormData());

    AbstractOpponentFormData result = applicationService.buildOpponentFormData(opponent);

    assertNotNull(result);
    verify(opponentMapper)
        .toOpponentFormData(
            opponent,
            expectedPartyName,
            null,
            personRelationshipToCase.getDescription(),
            relationshipToClient.getDescription(),
            "thecountry",
            true);
  }

  @Test
  void testGetOpponents_queriesLookupData() {
    final String applicationId = "123";
    OpponentDetail opponent = buildOpponent(new Date());
    opponent.setType(OPPONENT_TYPE_INDIVIDUAL);

    when(caabApiClient.getOpponents(applicationId)).thenReturn(Mono.just(List.of(opponent)));

    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getPersonToCaseRelationship(opponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));

    when(opponentMapper.toOpponentFormData(
            eq(opponent),
            anyString(),
            isNull(),
            anyString(),
            anyString(),
            anyString(),
            anyBoolean()))
        .thenReturn(new IndividualOpponentFormData());

    List<AbstractOpponentFormData> result = applicationService.getOpponents(applicationId);

    assertNotNull(result);
    assertEquals(1, result.size());

    verify(opponentMapper)
        .toOpponentFormData(
            eq(opponent),
            anyString(),
            isNull(),
            anyString(),
            anyString(),
            anyString(),
            anyBoolean());
  }

  @Test
  void testGetOpponents_fetchesCountriesLookupOnce() {
    final String applicationId = "123";
    OpponentDetail firstOpponent = buildOpponent(new Date());
    firstOpponent.setType(OPPONENT_TYPE_INDIVIDUAL);
    OpponentDetail secondOpponent = buildOpponent(new Date());
    secondOpponent.setType(OPPONENT_TYPE_INDIVIDUAL);

    when(caabApiClient.getOpponents(applicationId))
        .thenReturn(Mono.just(List.of(firstOpponent, secondOpponent)));

    when(lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, firstOpponent.getTitle()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getPersonToCaseRelationship(firstOpponent.getRelationshipToCase()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, firstOpponent.getRelationshipToClient()))
        .thenReturn(Mono.just(Optional.empty()));
    when(lookupService.getCountries())
        .thenReturn(
            Mono.just(
                new CommonLookupDetail()
                    .addContentItem(
                        new CommonLookupValueDetail()
                            .code("thecountry")
                            .description("The Country"))));

    when(opponentMapper.toOpponentFormData(
            any(OpponentDetail.class),
            anyString(),
            isNull(),
            anyString(),
            anyString(),
            anyString(),
            anyBoolean()))
        .thenReturn(new IndividualOpponentFormData());

    List<AbstractOpponentFormData> result = applicationService.getOpponents(applicationId);

    assertEquals(2, result.size());

    // The countries list is fetched for the batch, not once per opponent.
    verify(lookupService, times(1)).getCountries();
    verify(opponentMapper, times(2))
        .toOpponentFormData(
            any(OpponentDetail.class),
            anyString(),
            isNull(),
            anyString(),
            anyString(),
            eq("The Country"),
            anyBoolean());
  }

  private ApplicationFormData buildApplicationFormData() {
    final ApplicationFormData applicationFormData = new ApplicationFormData();
    applicationFormData.setOfficeId(1);
    applicationFormData.setCategoryOfLawId("COL");
    applicationFormData.setExceptionalFunding(false);
    applicationFormData.setApplicationTypeCategory(APP_TYPE_SUBSTANTIVE);
    applicationFormData.setDelegatedFunctions(true);
    applicationFormData.setDelegatedFunctionUsedDate("1/1/2022");
    return applicationFormData;
  }

  @Test
  void getApplication_returnsApplicationDetail_Successful() {
    final String applicationId = "12345";
    final ApplicationDetail mockApplicationDetail = new ApplicationDetail();

    when(caabApiClient.getApplication(applicationId)).thenReturn(Mono.just(mockApplicationDetail));

    final Mono<ApplicationDetail> applicationDetailMono =
        applicationService.getApplication(applicationId);

    StepVerifier.create(applicationDetailMono)
        .expectNextMatches(applicationDetail -> applicationDetail == mockApplicationDetail)
        .verifyComplete();
  }

  @Test
  void getApplication_rejectsCrossProviderRecordWhenProviderContextActive() {
    final String applicationId = "12345";
    final ApplicationDetail otherProviderApplication =
        new ApplicationDetail().providerDetails(buildApplicationProviderDetails(99999));
    when(caabApiClient.getApplication(applicationId))
        .thenReturn(Mono.just(otherProviderApplication));

    ProviderContext.setProviderId("12345");
    try {
      StepVerifier.create(applicationService.getApplication(applicationId))
          .expectError(AccessDeniedException.class)
          .verify();
    } finally {
      ProviderContext.clear();
    }
  }

  @Test
  void getApplication_rejectsRecordWithMissingProviderWhenProviderContextActive() {
    final String applicationId = "12345";
    final ApplicationDetail unownedApplication = new ApplicationDetail();
    when(caabApiClient.getApplication(applicationId)).thenReturn(Mono.just(unownedApplication));

    ProviderContext.setProviderId("12345");
    try {
      StepVerifier.create(applicationService.getApplication(applicationId))
          .expectError(AccessDeniedException.class)
          .verify();
    } finally {
      ProviderContext.clear();
    }
  }

  @Test
  void getApplication_allowsMatchingProviderRecordWhenProviderContextActive() {
    final String applicationId = "12345";
    final ApplicationDetail ownApplication =
        new ApplicationDetail().providerDetails(buildApplicationProviderDetails(12345));
    when(caabApiClient.getApplication(applicationId)).thenReturn(Mono.just(ownApplication));

    ProviderContext.setProviderId("12345");
    try {
      StepVerifier.create(applicationService.getApplication(applicationId))
          .expectNext(ownApplication)
          .verifyComplete();
    } finally {
      ProviderContext.clear();
    }
  }

  @Test
  void abandonApplication_success() {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    List<String> expectedAssessmentNames =
        List.of(MEANS.getName(), MEANS_PREPOP.getName(), MERITS.getName(), MERITS_PREPOP.getName());
    final UserDetail user = new UserDetail().loginId("userLoginId");

    when(evidenceService.removeDocuments(application.getCaseReferenceNumber(), user.getLoginId()))
        .thenReturn(Mono.empty());

    when(caabApiClient.deleteApplication(String.valueOf(application.getId()), user.getLoginId()))
        .thenReturn(Mono.empty());

    when(assessmentService.deleteAssessments(
            user, expectedAssessmentNames, application.getCaseReferenceNumber(), null))
        .thenReturn(Mono.empty());

    applicationService.abandonApplication(application, user);

    verify(evidenceService)
        .removeDocuments(application.getCaseReferenceNumber(), user.getLoginId());

    verify(caabApiClient).deleteApplication(String.valueOf(application.getId()), user.getLoginId());

    verify(assessmentService)
        .deleteAssessments(
            user, expectedAssessmentNames, application.getCaseReferenceNumber(), null);

    verify(puiMetricService).incrementAbandonedCount(application.getCaseReferenceNumber());
  }

  @Test
  void removeSubmittedAmendment_deletesDraftAndAssessments() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    // The prepop survives a submission (old PUI removeNonFinancialOpaSessionsExcludingPrepop).
    final List<String> expectedAssessmentNames = List.of(MEANS.getName(), MERITS.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));
    when(caabApiClient.deleteApplication("42", user.getLoginId())).thenReturn(Mono.empty());
    when(assessmentService.deleteAssessments(
            user, expectedAssessmentNames, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    applicationService.removeSubmittedAmendment(caseReferenceNumber, user, null);

    verify(caabApiClient).deleteApplication("42", user.getLoginId());
    verify(assessmentService)
        .deleteAssessments(user, expectedAssessmentNames, caseReferenceNumber, null);
    // Submitted (not abandoned): no evidence-doc removal and no abandonment metric.
    verify(evidenceService, never()).removeDocuments(any(), any());
    verify(puiMetricService, never()).incrementAbandonedCount(any());
  }

  @Test
  void removeSubmittedAmendment_meansReassessmentWithAmendChanges_preservesDraft() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    final List<String> meansOnly = List.of(MEANS.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));

    // The draft carries an amend-case change (an added opponent). It has no quickEditType, because
    // the draft was created by the Amend Case journey and the means reassessment reused it - the
    // type is never written to the TDS, so the submitted type must come from the caller.
    final ApplicationDetail amendment =
        new ApplicationDetail().id(42).opponents(List.of(new OpponentDetail()));
    when(caabApiClient.getApplication("42")).thenReturn(Mono.just(amendment));

    // The EBS base case has no opponents, so hasChanges detects the added opponent.
    final ApplicationDetail baseCase = new ApplicationDetail().opponents(List.of());
    when(ebsApiClient.getCase(eq(caseReferenceNumber), anyLong(), anyString()))
        .thenReturn(Mono.just(new CaseDetail()));
    when(ebsApplicationMappingContextBuilder.buildApplicationMappingContext(any(CaseDetail.class)))
        .thenReturn(EbsApplicationMappingContext.builder().build());
    when(ebsApplicationMapper.toApplicationDetail(any(EbsApplicationMappingContext.class)))
        .thenReturn(baseCase);

    when(assessmentService.deleteAssessments(user, meansOnly, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    applicationService.removeSubmittedAmendment(
        caseReferenceNumber, user, QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT);

    // The amend case is preserved: the draft application is NOT deleted, only the means assessment.
    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService).deleteAssessments(user, meansOnly, caseReferenceNumber, null);
  }

  @Test
  void removeSubmittedAmendment_pureMeansReassessment_deletesDraftAndNonFinancialAssessments() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    // The prepop survives a submission (old PUI removeNonFinancialOpaSessionsExcludingPrepop).
    final List<String> expectedAssessmentNames = List.of(MEANS.getName(), MERITS.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));

    // The draft carries no amend-case change: it matches the EBS base case, and the reassessment
    // itself does not count (hasAmendCaseChanges clears the amended flags before comparing).
    final ApplicationDetail amendment = new ApplicationDetail().id(42).opponents(List.of());
    when(caabApiClient.getApplication("42")).thenReturn(Mono.just(amendment));

    final ApplicationDetail baseCase = new ApplicationDetail().opponents(List.of());
    when(ebsApiClient.getCase(eq(caseReferenceNumber), anyLong(), anyString()))
        .thenReturn(Mono.just(new CaseDetail()));
    when(ebsApplicationMappingContextBuilder.buildApplicationMappingContext(any(CaseDetail.class)))
        .thenReturn(EbsApplicationMappingContext.builder().build());
    when(ebsApplicationMapper.toApplicationDetail(any(EbsApplicationMappingContext.class)))
        .thenReturn(baseCase);

    when(caabApiClient.deleteApplication("42", user.getLoginId())).thenReturn(Mono.empty());
    when(assessmentService.deleteAssessments(
            user, expectedAssessmentNames, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    applicationService.removeSubmittedAmendment(
        caseReferenceNumber, user, QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT);

    // Nothing is left to continue, so the whole draft goes - not just the means assessment - and
    // merits is removed alongside it.
    verify(caabApiClient).deleteApplication("42", user.getLoginId());
    verify(assessmentService)
        .deleteAssessments(user, expectedAssessmentNames, caseReferenceNumber, null);
    // Submitted (not abandoned): no evidence-doc removal and no abandonment metric.
    verify(evidenceService, never()).removeDocuments(any(), any());
    verify(puiMetricService, never()).incrementAbandonedCount(any());
  }

  @Test
  void removeSubmittedAmendment_fullAmendmentWithChanges_deletesDraft() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    // The prepop survives a submission (old PUI removeNonFinancialOpaSessionsExcludingPrepop).
    final List<String> expectedAssessmentNames = List.of(MEANS.getName(), MERITS.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));
    when(caabApiClient.deleteApplication("42", user.getLoginId())).thenReturn(Mono.empty());
    when(assessmentService.deleteAssessments(
            user, expectedAssessmentNames, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    // A full case amendment submits everything, so its draft is spent even though it has changes.
    applicationService.removeSubmittedAmendment(caseReferenceNumber, user, null);

    verify(caabApiClient).deleteApplication("42", user.getLoginId());
    // The draft is not loaded: only a means reassessment needs the amend-case comparison.
    verify(caabApiClient, never()).getApplication(any());
  }

  @Test
  void removeSubmittedAmendment_meansReassessment_ebsCaseLoadFails_preservesDraft() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    final List<String> meansOnly = List.of(MEANS.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));

    // Means reassessment whose amend-case change is detectable from an internal marker (cost limit
    // changed), so it survives even when the EBS base case cannot be loaded.
    final ApplicationDetail amendment =
        new ApplicationDetail().id(42).costLimit(new CostLimitDetail().changed(true));
    when(caabApiClient.getApplication("42")).thenReturn(Mono.just(amendment));

    // The EBS case load fails: getCase throws and the helper must fall back to a null base case
    // rather than aborting the whole cleanup.
    when(ebsApiClient.getCase(eq(caseReferenceNumber), anyLong(), anyString()))
        .thenReturn(Mono.error(new RuntimeException("EBS unavailable")));

    when(assessmentService.deleteAssessments(user, meansOnly, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    applicationService.removeSubmittedAmendment(
        caseReferenceNumber, user, QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT);

    // Draft preserved despite the EBS failure: the application is NOT deleted, only the means
    // assessment is removed.
    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService).deleteAssessments(user, meansOnly, caseReferenceNumber, null);
  }

  @Test
  void removeSubmittedAmendment_nonAmendmentDraft_isNoOp() {
    final UserDetail user = buildUserDetail();
    final ApplicationDetails tdsApplications =
        new ApplicationDetails()
            .addContentItem(new BaseApplicationDetail().id(42).amendment(false));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));

    applicationService.removeSubmittedAmendment("CASE-123", user, null);

    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService, never()).deleteAssessments(any(), any(), any(), any());
  }

  @Test
  void removeSubmittedAmendment_noDraft_isNoOp() {
    final UserDetail user = buildUserDetail();
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(new ApplicationDetails()));

    applicationService.removeSubmittedAmendment("CASE-123", user, null);

    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService, never()).deleteAssessments(any(), any(), any(), any());
  }

  @Test
  void removeSubmittedApplication_deletesDraftAndAssessments() {
    final UserDetail user = buildUserDetail();
    final String caseReferenceNumber = "CASE-123";
    // A new application takes the prepop with it (old PUI ClearSubmittedData.removeApplication uses
    // removeOpaSessionsForAssessmentIncludingPrepop), unlike an amendment which keeps it.
    final List<String> expectedAssessmentNames =
        List.of(MEANS.getName(), MEANS_PREPOP.getName(), MERITS.getName(), MERITS_PREPOP.getName());

    final ApplicationDetails tdsApplications =
        new ApplicationDetails()
            .addContentItem(new BaseApplicationDetail().id(42).amendment(false));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));
    when(caabApiClient.deleteApplication("42", user.getLoginId())).thenReturn(Mono.empty());
    when(assessmentService.deleteAssessments(
            user, expectedAssessmentNames, caseReferenceNumber, null))
        .thenReturn(Mono.empty());

    applicationService.removeSubmittedApplication(caseReferenceNumber, user);

    verify(caabApiClient).deleteApplication("42", user.getLoginId());
    verify(assessmentService)
        .deleteAssessments(user, expectedAssessmentNames, caseReferenceNumber, null);
    // Submitted (not abandoned): the evidence documents are already registered against the case in
    // EBS, and no abandonment metric is recorded.
    verify(evidenceService, never()).removeDocuments(any(), any());
    verify(puiMetricService, never()).incrementAbandonedCount(any());
  }

  @Test
  void removeSubmittedApplication_amendmentDraft_isNoOp() {
    final UserDetail user = buildUserDetail();
    // An amendment draft against the same case reference belongs to the amendment journey, which
    // has its own cleanup - a new-application submission must not remove it.
    final ApplicationDetails tdsApplications =
        new ApplicationDetails().addContentItem(new BaseApplicationDetail().id(42).amendment(true));
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(tdsApplications));

    applicationService.removeSubmittedApplication("CASE-123", user);

    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService, never()).deleteAssessments(any(), any(), any(), any());
  }

  @Test
  void removeSubmittedApplication_noDraft_isNoOp() {
    final UserDetail user = buildUserDetail();
    when(caabApiClient.getApplications(any(), eq(user.getProvider().getId()), eq(0), eq(1)))
        .thenReturn(Mono.just(new ApplicationDetails()));

    applicationService.removeSubmittedApplication("CASE-123", user);

    verify(caabApiClient, never()).deleteApplication(any(), any());
    verify(assessmentService, never()).deleteAssessments(any(), any(), any(), any());
  }

  @Test
  void getDefaultScopeLimitation_withEmergencyApplicationType_returnsEmergencyScopeLimitations() {
    String categoryOfLaw = "Family";
    String matterType = "FAM";
    String proceedingCode = "PC001";
    String levelOfService = "3";
    String applicationType =
        APP_TYPE_EMERGENCY; // Assume this is one of the emergency application type codes

    uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
        new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
            .categoryOfLaw(categoryOfLaw)
            .matterType(matterType)
            .proceedingCode(proceedingCode)
            .levelOfService(levelOfService)
            .emergency(true)
            .emergencyScopeDefault(true);

    ScopeLimitationDetails mockScopeLimitationDetails = new ScopeLimitationDetails();

    when(lookupService.getScopeLimitationDetails(criteria))
        .thenReturn(Mono.just(mockScopeLimitationDetails));

    Mono<ScopeLimitationDetails> result =
        applicationService.getDefaultScopeLimitation(
            categoryOfLaw, matterType, proceedingCode, levelOfService, applicationType);

    StepVerifier.create(result)
        .expectNextMatches(
            scopeLimitationDetails -> scopeLimitationDetails == mockScopeLimitationDetails)
        .verifyComplete();
  }

  @Test
  void
      getDefaultScopeLimitation_withSubstantiveDevolvedPowersApplicationType_returnsEmergencyScopeLimitations() {
    String categoryOfLaw = "Criminal";
    String matterType = "CRM";
    String proceedingCode = "PC002";
    String levelOfService = "2";
    String applicationType = APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS;

    uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
        new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
            .categoryOfLaw(categoryOfLaw)
            .matterType(matterType)
            .proceedingCode(proceedingCode)
            .levelOfService(levelOfService)
            .emergency(true)
            .emergencyScopeDefault(true);

    ScopeLimitationDetails mockScopeLimitationDetails = new ScopeLimitationDetails();

    when(lookupService.getScopeLimitationDetails(criteria))
        .thenReturn(Mono.just(mockScopeLimitationDetails));

    Mono<ScopeLimitationDetails> result =
        applicationService.getDefaultScopeLimitation(
            categoryOfLaw, matterType, proceedingCode, levelOfService, applicationType);

    StepVerifier.create(result)
        .expectNextMatches(
            scopeLimitationDetails -> scopeLimitationDetails == mockScopeLimitationDetails)
        .verifyComplete();
  }

  @Test
  void getDefaultScopeLimitation_withNonEmergencyApplicationType_returnsDefaultScopeLimitations() {
    String categoryOfLaw = "Housing";
    String matterType = "HOU";
    String proceedingCode = "PC003";
    String levelOfService = "1";
    String applicationType =
        APP_TYPE_SUBSTANTIVE; // Assume this is a non-emergency application type

    uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
        new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
            .categoryOfLaw(categoryOfLaw)
            .matterType(matterType)
            .proceedingCode(proceedingCode)
            .levelOfService(levelOfService)
            .scopeDefault(true);

    ScopeLimitationDetails mockScopeLimitationDetails = new ScopeLimitationDetails();

    when(lookupService.getScopeLimitationDetails(criteria))
        .thenReturn(Mono.just(mockScopeLimitationDetails));

    Mono<ScopeLimitationDetails> result =
        applicationService.getDefaultScopeLimitation(
            categoryOfLaw, matterType, proceedingCode, levelOfService, applicationType);

    StepVerifier.create(result)
        .expectNextMatches(
            scopeLimitationDetails -> scopeLimitationDetails == mockScopeLimitationDetails)
        .verifyComplete();
  }

  @Test
  void getProceedingCostLimitation_withEmergencyApplicationType_returnsMaxCostLimitation() {
    String categoryOfLaw = "Family";
    String matterType = "FAM";
    String proceedingCode = "PC001";
    String levelOfService = "3";
    String applicationType =
        APP_TYPE_EMERGENCY; // Assume this is one of the emergency application type codes
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")),
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL2")));

    ScopeLimitationDetails mockScopeLimitationDetails1 =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .costLimitation(BigDecimal.valueOf(500)));
    ScopeLimitationDetails mockScopeLimitationDetails2 =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .costLimitation(BigDecimal.valueOf(1000)));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails1))
        .thenReturn(Mono.just(mockScopeLimitationDetails2));

    BigDecimal result =
        applicationService.getProceedingCostLimitation(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            applicationType,
            scopeLimitations);

    assertEquals(BigDecimal.valueOf(1000).setScale(2), result.setScale(2));
  }

  @Test
  void getProceedingCostLimitation_withNonEmergencyApplicationType_returnsMaxCostLimitation() {
    String categoryOfLaw = "Housing";
    String matterType = "HOU";
    String proceedingCode = "PC003";
    String levelOfService = "1";
    String applicationType = APP_TYPE_SUBSTANTIVE;
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")),
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL2")));

    ScopeLimitationDetails mockScopeLimitationDetails1 =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .costLimitation(BigDecimal.valueOf(300)));
    ScopeLimitationDetails mockScopeLimitationDetails2 =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .costLimitation(BigDecimal.valueOf(800)));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails1))
        .thenReturn(Mono.just(mockScopeLimitationDetails2));

    BigDecimal result =
        applicationService.getProceedingCostLimitation(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            applicationType,
            scopeLimitations);

    assertEquals(BigDecimal.valueOf(800).setScale(2), result.setScale(2));
  }

  @Test
  void getProceedingCostLimitation_withEmptyScopeLimitations_returnsZero() {
    String categoryOfLaw = "Immigration";
    String matterType = "IMG";
    String proceedingCode = "PC004";
    String levelOfService = "2";
    String applicationType = APP_TYPE_SUBSTANTIVE; // Any non-emergency application type
    List<ScopeLimitationDetail> scopeLimitations = Collections.emptyList();

    BigDecimal result =
        applicationService.getProceedingCostLimitation(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            applicationType,
            scopeLimitations);

    assertEquals(BigDecimal.ZERO.setScale(2), result.setScale(2));
  }

  @Test
  void getProceedingStage_singleScopeLimitation_returnsMinStage() {
    String categoryOfLaw = "Family";
    String matterType = "FAM";
    String proceedingCode = "PC001";
    String levelOfService = "3";
    boolean isAmendment = false;
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")));

    ScopeLimitationDetails mockScopeLimitationDetails =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(1))
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(2));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails));

    Integer result =
        applicationService.getProceedingStage(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            scopeLimitations,
            isAmendment);

    assertEquals(1, result);
  }

  @Test
  void getProceedingStage_multipleScopeLimitationsWithCommonStages_returnsMinCommonStage() {
    String categoryOfLaw = "Criminal";
    String matterType = "CRM";
    String proceedingCode = "PC002";
    String levelOfService = "2";
    boolean isAmendment = false;
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")),
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL2")));

    ScopeLimitationDetails mockScopeLimitationDetails1 =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(1))
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(2));
    ScopeLimitationDetails mockScopeLimitationDetails2 =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(2))
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(3));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails1))
        .thenReturn(Mono.just(mockScopeLimitationDetails2));

    Integer result =
        applicationService.getProceedingStage(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            scopeLimitations,
            isAmendment);

    assertEquals(1, result);
  }

  @Test
  void getProceedingStage_multipleScopeLimitationsWithoutCommonStages_returnsMinOfMinStages() {
    String categoryOfLaw = "Housing";
    String matterType = "HOU";
    String proceedingCode = "PC003";
    String levelOfService = "1";
    boolean isAmendment = false;
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")),
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL2")));

    ScopeLimitationDetails mockScopeLimitationDetails1 =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(1))
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(3));
    ScopeLimitationDetails mockScopeLimitationDetails2 =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(4))
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(5));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails1))
        .thenReturn(Mono.just(mockScopeLimitationDetails2));

    Integer result =
        applicationService.getProceedingStage(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            scopeLimitations,
            isAmendment);

    assertEquals(1, result);
  }

  @Test
  void getProceedingStage_isAmendmentIgnored_returnsStageBasedOnScopeLimitations() {
    String categoryOfLaw = "Immigration";
    String matterType = "IMG";
    String proceedingCode = "PC004";
    String levelOfService = "4";
    boolean isAmendment = true;
    List<ScopeLimitationDetail> scopeLimitations =
        List.of(new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")));

    ScopeLimitationDetails mockScopeLimitationDetails =
        new ScopeLimitationDetails()
            .addContentItem(new uk.gov.laa.ccms.data.model.ScopeLimitationDetail().stage(2));

    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(mockScopeLimitationDetails));

    Integer result =
        applicationService.getProceedingStage(
            categoryOfLaw,
            matterType,
            proceedingCode,
            levelOfService,
            scopeLimitations,
            isAmendment);

    assertEquals(2, result);
  }

  @Test
  void getScopeLimitations_patchesNonDefaultWordingRequirementFromEbsLookup() {
    final ApplicationDetail application =
        new ApplicationDetail()
            .categoryOfLaw(new StringDisplayValue().id("FAM"))
            .applicationType(new ApplicationType().id(APP_TYPE_SUBSTANTIVE));
    final ProceedingDetail proceeding =
        new ProceedingDetail()
            .id(123)
            .matterType(new StringDisplayValue().id("MAT"))
            .proceedingType(new StringDisplayValue().id("PROC"))
            .levelOfService(new StringDisplayValue().id("LOS"));
    final List<ScopeLimitationDetail> caabScopeLimitations =
        List.of(
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1")),
            new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL2")));
    final ScopeLimitationDetails ebsEditableScopeLimitation =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .nonStandardWordingRequired(Boolean.TRUE));
    final ScopeLimitationDetails ebsReadOnlyScopeLimitation =
        new ScopeLimitationDetails()
            .addContentItem(
                new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                    .nonStandardWordingRequired(Boolean.FALSE));

    when(caabApiClient.getScopeLimitations(proceeding.getId()))
        .thenReturn(Mono.just(caabScopeLimitations));
    when(lookupService.getScopeLimitationDetails(
            any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
        .thenReturn(Mono.just(ebsEditableScopeLimitation))
        .thenReturn(Mono.just(ebsReadOnlyScopeLimitation));

    final List<ScopeLimitationDetail> result =
        applicationService.getScopeLimitations(application, proceeding);

    assertTrue(result.get(0).getNonDefaultWordingReqd());
    assertFalse(result.get(1).getNonDefaultWordingReqd());
    verify(caabApiClient).getScopeLimitations(proceeding.getId());
    verify(lookupService, times(2))
        .getScopeLimitationDetails(any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class));
  }

  @Test
  void updateProviderDetails_updatesProviderDetailsSuccessfully() {
    String id = "12345";
    UserDetail user = buildUserDetail();
    ApplicationFormData applicationFormData = new ApplicationFormData();
    applicationFormData.setOfficeId(2);
    applicationFormData.setOfficeName("Office Name");
    applicationFormData.setFeeEarnerId(201);
    applicationFormData.setSupervisorId(301);
    applicationFormData.setContactNameId("401");
    applicationFormData.setProviderCaseReference("CaseRef123");

    user.getProvider().name("Provider Name");
    ContactDetail feeEarner = new ContactDetail().id(201).name("Fee Earner Name");
    ContactDetail supervisor = new ContactDetail().id(301).name("Supervisor Name");

    when(providerService.getOfficeFeeEarners(user.getProvider().getId(), 2))
        .thenReturn(Mono.just(List.of(feeEarner, supervisor)));
    when(providerService.getContacts(user.getProvider().getId()))
        .thenReturn(Mono.just(List.of(new ContactDetail().id(401).name("Contact Name"))));

    when(caabApiClient.putApplication(eq(id), eq(user.getLoginId()), any(), eq("provider-details")))
        .thenReturn(Mono.empty());

    applicationService.updateProviderDetails(id, applicationFormData, user);

    ArgumentCaptor<ApplicationProviderDetails> providerDetailsCaptor =
        ArgumentCaptor.forClass(ApplicationProviderDetails.class);

    verify(caabApiClient)
        .putApplication(
            eq(id), eq(user.getLoginId()), providerDetailsCaptor.capture(), eq("provider-details"));

    ApplicationProviderDetails capturedProviderDetails = providerDetailsCaptor.getValue();

    assertNotNull(capturedProviderDetails);
    assertEquals(user.getProvider().getId(), capturedProviderDetails.getProvider().getId());
    assertEquals("Provider Name", capturedProviderDetails.getProvider().getDisplayValue());
    assertEquals("Contact Name", capturedProviderDetails.getProviderContact().getDisplayValue());
    assertEquals(applicationFormData.getOfficeId(), capturedProviderDetails.getOffice().getId());
    assertEquals(feeEarner.getId().toString(), capturedProviderDetails.getFeeEarner().getId());
    assertEquals(supervisor.getId().toString(), capturedProviderDetails.getSupervisor().getId());
    assertEquals(
        applicationFormData.getProviderCaseReference(),
        capturedProviderDetails.getProviderCaseReference());
  }

  @Test
  void updateProviderDetails_handlesNullFeeEarnerAndSupervisor() {
    String id = "12345";
    UserDetail user = buildUserDetail();
    ApplicationFormData applicationFormData = new ApplicationFormData();
    applicationFormData.setOfficeId(2);
    applicationFormData.setOfficeName("Office Name");
    applicationFormData.setFeeEarnerId(null);
    applicationFormData.setSupervisorId(null);
    applicationFormData.setContactNameId("401");
    applicationFormData.setProviderCaseReference("CaseRef123");

    when(providerService.getOfficeFeeEarners(user.getProvider().getId(), 2))
        .thenReturn(Mono.just(List.of(new ContactDetail().id(201).name("Fee Earner Name"))));
    when(providerService.getContacts(user.getProvider().getId()))
        .thenReturn(Mono.just(List.of(new ContactDetail().id(401).name("Contact Name"))));

    when(caabApiClient.putApplication(eq(id), eq(user.getLoginId()), any(), eq("provider-details")))
        .thenReturn(Mono.empty());

    applicationService.updateProviderDetails(id, applicationFormData, user);

    ArgumentCaptor<ApplicationProviderDetails> providerDetailsCaptor =
        ArgumentCaptor.forClass(ApplicationProviderDetails.class);

    verify(caabApiClient)
        .putApplication(
            eq(id), eq(user.getLoginId()), providerDetailsCaptor.capture(), eq("provider-details"));

    ApplicationProviderDetails capturedProviderDetails = providerDetailsCaptor.getValue();

    assertNotNull(capturedProviderDetails);
    assertNull(capturedProviderDetails.getFeeEarner());
    assertNull(capturedProviderDetails.getSupervisor());
  }

  @Test
  void prepareProceedingSummary_updatesCostsCorrectly() {
    String id = "12345";
    UserDetail user = new UserDetail().loginId("userLoginId");

    ApplicationDetail application = getApplicationDetail();

    when(caabApiClient.updateCostStructure(
            eq(id), any(CostStructureDetail.class), eq(user.getLoginId())))
        .thenReturn(Mono.empty());

    applicationService.prepareProceedingSummary(id, application, false, user);

    ArgumentCaptor<CostStructureDetail> costsCaptor =
        ArgumentCaptor.forClass(CostStructureDetail.class);

    verify(caabApiClient).updateCostStructure(eq(id), costsCaptor.capture(), eq(user.getLoginId()));

    CostStructureDetail capturedCosts = costsCaptor.getValue();
    assertNotNull(capturedCosts.getRequestedCostLimitation());
    assertEquals(
        0, capturedCosts.getRequestedCostLimitation().compareTo(new BigDecimal("1500.00")));
  }

  @Test
  void testAddOpponent() {
    String appplicationId = "12345";
    UserDetail user = new UserDetail().loginId("userLoginId");
    ApplicationDetail application = getApplicationDetail();

    AbstractOpponentFormData opponentFormData = new IndividualOpponentFormData();
    OpponentDetail opponent = new OpponentDetail();

    when(opponentMapper.toOpponent(opponentFormData)).thenReturn(opponent);
    when(caabApiClient.getApplication(appplicationId)).thenReturn(Mono.just(application));
    when(caabApiClient.addOpponent(appplicationId, opponent, user.getLoginId()))
        .thenReturn(Mono.empty());

    applicationService.addOpponent(appplicationId, opponentFormData, user);

    verify(caabApiClient).addOpponent(appplicationId, opponent, user.getLoginId());

    assertEquals(application.getAppMode(), opponent.getAppMode());
    assertEquals(application.getAmendment(), opponent.getAmendment());
    assertTrue(opponent.getDeleteInd());
  }

  @Test
  void hasSharedOrganisationOpponent_returnsTrueWhenEbsIdMatches() {
    String applicationId = "12345";
    String partyId = "ORG-123";
    OpponentDetail opponent =
        new OpponentDetail().type(OPPONENT_TYPE_ORGANISATION).sharedInd(true).ebsId(partyId);

    when(caabApiClient.getOpponents(applicationId)).thenReturn(Mono.just(List.of(opponent)));

    assertTrue(applicationService.hasSharedOrganisationOpponent(applicationId, partyId));
  }

  @Test
  void hasSharedOrganisationOpponent_returnsFalseWhenOrganisationIsNotShared() {
    String applicationId = "12345";
    String partyId = "ORG-123";
    OpponentDetail opponent =
        new OpponentDetail().type(OPPONENT_TYPE_ORGANISATION).sharedInd(false).ebsId(partyId);

    when(caabApiClient.getOpponents(applicationId)).thenReturn(Mono.just(List.of(opponent)));

    assertFalse(applicationService.hasSharedOrganisationOpponent(applicationId, partyId));
  }

  @Test
  void testGetCaseStatus() {
    // Given
    String transactionId = "12345";
    TransactionStatus expected =
        new TransactionStatus().submissionStatus("Success").referenceNumber("123");
    when(ebsApiClient.getCaseStatus(transactionId)).thenReturn(Mono.just(expected));
    // When
    Mono<TransactionStatus> result = ebsApiClient.getCaseStatus(transactionId);
    // Then
    assertEquals(expected, result.block());
  }

  @Test
  @DisplayName("Should return case if present")
  void shouldReturnCaseIfPresent() {
    // Given
    String caseRef = "12345";
    long providerId = 123456789L;
    String userName = "John";
    CaseDetail caseDetails = new CaseDetail();
    ApplicationDetail applicationDetail = new ApplicationDetail();

    when(ebsApiClient.getCase(caseRef, providerId, userName)).thenReturn(Mono.just(caseDetails));
    EbsApplicationMappingContext ebsApplicationMappingContext =
        EbsApplicationMappingContext.builder().build();
    when(ebsApplicationMappingContextBuilder.buildApplicationMappingContext(caseDetails))
        .thenReturn(ebsApplicationMappingContext);
    when(ebsApplicationMapper.toApplicationDetail(ebsApplicationMappingContext))
        .thenReturn(applicationDetail);
    // When
    ApplicationDetail result = applicationService.getCase(caseRef, providerId, userName);
    // Then
    assertNotNull(result);
    assertEquals(applicationDetail, result);
  }

  @Test
  @DisplayName("Should throw exception if case not found")
  void shouldThrowExceptionIfCaseNotFound() {
    // Given
    String caseRef = "12345";
    long providerId = 123456789L;
    String userName = "John";
    when(ebsApiClient.getCase(caseRef, providerId, userName))
        .thenThrow(new EbsApiClientException("not found", HttpStatus.NOT_FOUND));
    // When / Then
    assertThrows(
        EbsApiClientException.class,
        () -> applicationService.getCase(caseRef, providerId, userName));
  }

  @Test
  @DisplayName("getCaseDetailsDisplay should apply cost limitation logic")
  void shouldReturnCaseDetailsDisplay_AppliesCostLimitationLogic() {
    // Given
    ApplicationDetail application = buildFullApplicationDetail();
    // buildFullApplicationDetail has one proceeding with 1000.00 cost limit.
    // Default in costs is 2000.00.

    // Let's modify it to trigger a change
    application.getProceedings().get(0).setCostLimitation(new BigDecimal("2500.00"));
    // currentDefault(2000) != currentRequested(1500). So costManuallyChanged = true.
    // requested stays 1500.00.
    // default becomes 2500.00.

    RelationshipToCaseLookupDetail relLookup = new RelationshipToCaseLookupDetail();
    relLookup.setContent(Collections.emptyList());

    CommonLookupDetail commonLookup = new CommonLookupDetail();
    commonLookup.setContent(Collections.emptyList());

    when(lookupService.getOrganisationToCaseRelationships()).thenReturn(Mono.just(relLookup));
    when(lookupService.getPersonToCaseRelationships()).thenReturn(Mono.just(relLookup));
    when(lookupService.getCommonValues(anyString())).thenReturn(Mono.just(commonLookup));
    when(lookupService.getCommonValue(eq(COMMON_VALUE_CASE_ADDRESS_OPTION), anyString()))
        .thenReturn(Mono.just(Optional.of(new CommonLookupValueDetail().description("method"))));

    // When
    ApplicationSectionDisplay result = applicationService.getCaseDetailsDisplay(application);

    // Then
    assertNotNull(result);
    assertThat(result.getProceedingsAndCosts().getDefaultCostLimitation())
        .isEqualTo(new BigDecimal("2500.00"));
    assertThat(result.getProceedingsAndCosts().getRequestedCostLimitation())
        .isEqualTo(new BigDecimal("1500.00"));
  }

  @Test
  @DisplayName(
      "getCaseDetailsDisplay should return fallback default cost limitation when proceeding amounts are zero")
  void shouldReturnCaseDetailsDisplay_DefaultCostLimitationShouldNotBeZeroWhenAmountsArePresent() {
    // Given
    ApplicationDetail application = buildFullApplicationDetail();
    // User scenario: granted amount is 2250, requested amount is 2250, but default is returning
    // 0.00
    application.getCosts().setGrantedCostLimitation(new BigDecimal("2250.00"));
    application.getCosts().setRequestedCostLimitation(new BigDecimal("2250.00"));

    // Force proceedings to have null or zero cost limitations
    application.getProceedings().get(0).setCostLimitation(BigDecimal.ZERO);

    RelationshipToCaseLookupDetail relLookup = new RelationshipToCaseLookupDetail();
    relLookup.setContent(Collections.emptyList());

    CommonLookupDetail commonLookup = new CommonLookupDetail();
    commonLookup.setContent(Collections.emptyList());

    when(lookupService.getOrganisationToCaseRelationships()).thenReturn(Mono.just(relLookup));
    when(lookupService.getPersonToCaseRelationships()).thenReturn(Mono.just(relLookup));
    when(lookupService.getCommonValues(anyString())).thenReturn(Mono.just(commonLookup));
    when(lookupService.getCommonValue(eq(COMMON_VALUE_CASE_ADDRESS_OPTION), anyString()))
        .thenReturn(Mono.just(Optional.of(new CommonLookupValueDetail().description("method"))));

    // When
    ApplicationSectionDisplay result = applicationService.getCaseDetailsDisplay(application);

    // Then
    assertNotNull(result);
    assertThat(result.getProceedingsAndCosts().getDefaultCostLimitation())
        .isGreaterThan(BigDecimal.ZERO);
    assertThat(result.getProceedingsAndCosts().getDefaultCostLimitation())
        .isEqualTo(new BigDecimal("2250.00"));
  }

  private static ApplicationDetail getApplicationDetail() {
    ApplicationDetail application = new ApplicationDetail();
    application.setAmendment(false);
    CostStructureDetail costs = new CostStructureDetail();
    costs.setDefaultCostLimitation(
        new BigDecimal("1000.00")); // Assume this gets set within getDefaultCostLimitation
    application.setCosts(costs);

    ProceedingDetail proceeding = new ProceedingDetail();
    proceeding.setCostLimitation(
        new BigDecimal("1500.00")); // This should trigger an update to default cost limitation
    application.setProceedings(List.of(proceeding));
    return application;
  }

  @Test
  @DisplayName("Should return mapped response when getting individual details")
  void shouldReturnMappedResponseWhenGettingIndividualDetailsSectionDisplay() {
    // Given
    IndividualDetailsSectionDisplay expected =
        new IndividualDetailsSectionDisplay(null, null, null);
    when(individualDetailsSectionDisplayMapper.toIndividualDetailsSectionDisplay(any()))
        .thenReturn(expected);
    // When
    IndividualDetailsSectionDisplay result =
        applicationService.getIndividualDetailsSectionDisplay(new OpponentDetail());
    // Then
    assertNotNull(result);
    assertThat(result).isEqualTo(expected);
  }

  @Test
  @DisplayName("Should return mapped response when getting organisation details")
  void shouldReturnMappedResponseWhenGettingOrganisationDetailsSectionDisplay() {
    // Given
    OrganisationDetailsSectionDisplay expected = new OrganisationDetailsSectionDisplay(null, null);
    when(organisationDetailsSectionDisplayMapper.toOrganisationDetailsSectionDisplay(any()))
        .thenReturn(expected);
    // When
    OrganisationDetailsSectionDisplay result =
        applicationService.getOrganisationDetailsSectionDisplay(new OpponentDetail());
    // Then
    assertNotNull(result);
    assertThat(result).isEqualTo(expected);
  }

  @Test
  void putApplicationTypeFormDataCallsApiClientWithCorrectParameters() {
    Integer id = 123;
    ApplicationType applicationType = new ApplicationType();
    UserDetail user = new UserDetail().loginId("testUser");

    when(caabApiClient.putApplicationType(id, "testUser", applicationType))
        .thenReturn(Mono.empty());

    applicationService.putApplicationTypeFormData(id, applicationType, user);

    verify(caabApiClient).putApplicationType(id, "testUser", applicationType);
  }

  @Test
  void putApplicationTypeFormDataHandlesApiClientException() {
    Integer id = 123;
    ApplicationType applicationType = new ApplicationType();
    UserDetail user = new UserDetail().loginId("testUser");

    when(caabApiClient.putApplicationType(id, "testUser", applicationType))
        .thenReturn(Mono.error(new CaabApiClientException("API error")));

    assertThrows(
        CaabApiClientException.class,
        () -> applicationService.putApplicationTypeFormData(id, applicationType, user));
  }

  @Nested
  @DisplayName("getOriginalProceedingLookup")
  class GetOriginalProceedingLookupTest {

    @Test
    @DisplayName("Should return null values for proceedings with no matching case proceeding")
    void getOriginalProceedingLookupNoMatchingCaseProceeding() {
      List<ProceedingDetail> proceedings = List.of(new ProceedingDetail().id(1));

      Map<Integer, ProceedingDetail> expected = new HashMap<>();
      expected.put(1, null);

      Map<Integer, ProceedingDetail> actual =
          applicationService.getOriginalProceedingLookup(proceedings, null);

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName(
        "Should return original proceeding value for proceedings with matching case proceeding")
    void getOriginalProceedingLookupMatchingCaseProceeding() {
      List<ProceedingDetail> proceedings = List.of(new ProceedingDetail().id(1).ebsId("2"));

      ProceedingDetail caseProceeding = new ProceedingDetail().ebsId("2");

      ApplicationDetail ebsCase = new ApplicationDetail().proceedings(List.of(caseProceeding));

      Map<Integer, ProceedingDetail> expected = new HashMap<>();
      expected.put(1, caseProceeding);

      Map<Integer, ProceedingDetail> actual =
          applicationService.getOriginalProceedingLookup(proceedings, ebsCase);

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName("Should return empty lookup when no proceedings are provided")
    void getOriginalProceedingLookupShouldReturnEmptyLookupWhenNoProceedings() {
      Map<Integer, ProceedingDetail> expected = new HashMap<>();

      Map<Integer, ProceedingDetail> actual =
          applicationService.getOriginalProceedingLookup(List.of(), null);

      assertEquals(expected, actual);
    }
  }

  @Nested
  @DisplayName("getDeleteProceedingAllowedLookup")
  class GetDeleteProceedingAllowedLookupTest {

    @ParameterizedTest
    @CsvSource({"application", "amendments"})
    @DisplayName("Should always return false for lead proceedings")
    void shouldAlwaysReturnFalseForLeadProceedings(String caseContext) {

      Map<Integer, Boolean> expected = Map.of(1, false);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.fromPathValue(caseContext),
              true,
              List.of(new ProceedingDetail().id(1).leadProceedingInd(true)),
              Map.of());

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName("Should return true for non-lead proceedings on new applications")
    void shouldReturnTrueForNonLeadProceedingsOnNewApplications() {

      Map<Integer, Boolean> expected = Map.of(1, true);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.APPLICATION, true, List.of(new ProceedingDetail().id(1)), Map.of());

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName("Should return false for amendments when editProceedingAllowed is false")
    void shouldReturnFalseForAmendmentsWhenEditProceedingAllowedIsFalse() {

      Map<Integer, Boolean> expected = Map.of(1, false);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.AMENDMENTS, false, List.of(new ProceedingDetail().id(1)), Map.of());

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName(
        "Should return false for amendments when editProceedingAllowed is true, "
            + "but the original proceeding does not contain the delete proceeding function")
    void shouldReturnFalseForAmendmentsWhenEditProceedingAllowedIsTrueButMissingFunction() {

      Map<Integer, Boolean> expected = Map.of(1, false);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.AMENDMENTS,
              true,
              List.of(new ProceedingDetail().id(1)),
              Map.of(1, new ProceedingDetail().availableFunctions(List.of())));

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName(
        "Should return false for amendments when editProceedingAllowed is true, "
            + "and the original proceeding has the delete proceeding function, "
            + "but the original proceeding has an outcome")
    void shouldReturnFalseForAmendmentsWhenEditProceedingAllowedIsTrueButHasOutcome() {

      Map<Integer, Boolean> expected = Map.of(1, false);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.AMENDMENTS,
              true,
              List.of(new ProceedingDetail().id(1)),
              Map.of(
                  1,
                  new ProceedingDetail()
                      .availableFunctions(List.of(UserRole.DELETE_PROCEEDING.getCode()))
                      .outcome(new ProceedingOutcomeDetail().id(1))));

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName(
        "Should return true for amendments when editProceedingAllowed is true, "
            + "and the original proceeding has the delete proceeding function, "
            + "and the original proceeding does not have an outcome")
    void shouldReturnTrueForAmendmentsWhenEditProceedingAllowedIsTrueAndDoesNotHaveOutcome() {

      Map<Integer, Boolean> expected = Map.of(1, true);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.AMENDMENTS,
              true,
              List.of(new ProceedingDetail().id(1)),
              Map.of(
                  1,
                  new ProceedingDetail()
                      .availableFunctions(List.of(UserRole.DELETE_PROCEEDING.getCode()))
                      .outcome(null)));

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName(
        "Should return true for amendments when editProceedingAllowed is true, "
            + "and the proceeding is newly drafted (there is no matching original proceeding)")
    void shouldReturnTrueForAmendmentsWhenProceedingIsNewlyDrafted() {

      Map<Integer, Boolean> expected = Map.of(1, true);

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(1, null);

      Map<Integer, Boolean> actual =
          applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.AMENDMENTS,
              true,
              List.of(new ProceedingDetail().id(1)),
              originalProceedingLookup);

      assertEquals(expected, actual);
    }
  }

  @Nested
  @DisplayName("isUpdateProceedingAllowed")
  class IsUpdateProceedingAllowedTest {

    @ParameterizedTest
    @CsvSource({"application, true", "amendments, false"})
    @DisplayName("Should return true for applications")
    void shouldReturnTrueForApplications(String caseContext, boolean expected) {

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(1, null);

      boolean actual =
          applicationService.isUpdateProceedingAllowed(
              CaseContext.fromPathValue(caseContext),
              false,
              new ProceedingDetail().id(1),
              originalProceedingLookup);

      assertEquals(expected, actual);
    }

    @Test
    @DisplayName("Should return false for amendments when editProceedingsAllowed is false")
    void shouldReturnFalseForAmendmentsIfEditProceedingAllowedIsFalse() {

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(
          1,
          new ProceedingDetail()
              .availableFunctions(List.of(UserRole.UPDATE_PROCEEDING.getCode()))
              .outcome(null));

      boolean actual =
          applicationService.isUpdateProceedingAllowed(
              CaseContext.AMENDMENTS,
              false,
              new ProceedingDetail().id(1),
              originalProceedingLookup);

      assertFalse(actual);
    }

    @Test
    @DisplayName(
        "Should return false for amendments when editProceedingsAllowed is true, "
            + "but the original proceeding is missing the update proceeding function")
    void shouldReturnFalseForAmendmentsIfEditProceedingAllowedIsTrueButMissingFunction() {

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(
          1, new ProceedingDetail().availableFunctions(List.of()).outcome(null));

      boolean actual =
          applicationService.isUpdateProceedingAllowed(
              CaseContext.AMENDMENTS, true, new ProceedingDetail().id(1), originalProceedingLookup);

      assertFalse(actual);
    }

    @Test
    @DisplayName(
        "Should return false for amendments when editProceedingsAllowed is true, "
            + "and the original proceeding has the update proceeding function, "
            + "but the original proceeding has an outcome")
    void shouldReturnFalseForAmendmentsIfEditProceedingAllowedIsTrueButHasOutcome() {

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(
          1,
          new ProceedingDetail()
              .availableFunctions(List.of(UserRole.UPDATE_PROCEEDING.getCode()))
              .outcome(new ProceedingOutcomeDetail().id(1)));

      boolean actual =
          applicationService.isUpdateProceedingAllowed(
              CaseContext.AMENDMENTS, true, new ProceedingDetail().id(1), originalProceedingLookup);

      assertFalse(actual);
    }

    @Test
    @DisplayName(
        "Should return true for amendments when editProceedingsAllowed is true, "
            + "and the original proceeding has the update proceeding function, "
            + "but the original proceeding does not have an outcome")
    void
        shouldReturnTrueForAmendmentsIfEditProceedingAllowedIsTrueAndHasFunctionAndDoesNotHaveOutcome() {

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(
          1,
          new ProceedingDetail()
              .availableFunctions(List.of(UserRole.UPDATE_PROCEEDING.getCode()))
              .outcome(null));

      boolean actual =
          applicationService.isUpdateProceedingAllowed(
              CaseContext.AMENDMENTS, true, new ProceedingDetail().id(1), originalProceedingLookup);

      assertTrue(actual);
    }
  }

  @Nested
  @DisplayName("isCategoryOfLawValid")
  class IsCategoryOfLawValidTests {

    @Test
    @DisplayName("Should use the EBS category of law lookup for an ECF amendment")
    void shouldUseEbsCategoryOfLawForEcfAmendment() {
      String categoryOfLaw = "categoryOfLaw";
      ApplicationDetail application =
          new ApplicationDetail()
              .amendment(true)
              .applicationType(new ApplicationType().id(APP_TYPE_EXCEPTIONAL_CASE_FUNDING))
              .categoryOfLaw(new StringDisplayValue().id(categoryOfLaw));

      when(lookupService.getCategoryOfLaw(categoryOfLaw))
          .thenReturn(
              Mono.just(Optional.of(new CategoryOfLawLookupValueDetail().code(categoryOfLaw))));

      boolean actual = applicationService.isCategoryOfLawValid(application, new UserDetail());

      assertTrue(actual);
      verify(lookupService).getCategoryOfLaw(categoryOfLaw);
      verifyNoInteractions(soaApiClient);
    }

    @Test
    @DisplayName("Should reject an ECF amendment category missing from EBS")
    void shouldRejectEcfAmendmentCategoryMissingFromEbs() {
      String categoryOfLaw = "categoryOfLaw";
      ApplicationDetail application =
          new ApplicationDetail()
              .amendment(true)
              .applicationType(new ApplicationType().id(APP_TYPE_EXCEPTIONAL_CASE_FUNDING))
              .categoryOfLaw(new StringDisplayValue().id(categoryOfLaw));

      when(lookupService.getCategoryOfLaw(categoryOfLaw)).thenReturn(Mono.just(Optional.empty()));

      boolean actual = applicationService.isCategoryOfLawValid(application, new UserDetail());

      assertFalse(actual);
      verify(lookupService).getCategoryOfLaw(categoryOfLaw);
      verifyNoInteractions(soaApiClient);
    }

    @Test
    @DisplayName(
        "Should return true when returned contract detail "
            + "contains application category of law")
    void shouldReturnTrueWhenContractDetailHasCategoryOfLaw() {
      Integer providerId = 1;
      Integer officeId = 2;
      String loginId = "loginId";
      String userType = "userType";

      String categoryOfLaw = "categoryOfLaw";

      ApplicationDetail application =
          new ApplicationDetail()
              .providerDetails(
                  new ApplicationProviderDetails()
                      .provider(new IntDisplayValue().id(providerId))
                      .office(new IntDisplayValue().id(officeId)))
              .categoryOfLaw(new StringDisplayValue().id(categoryOfLaw));

      UserDetail user = new UserDetail().loginId(loginId).userType(userType);

      when(soaApiClient.getContractDetails(providerId, officeId, loginId, userType))
          .thenReturn(
              Mono.just(
                  new ContractDetails()
                      .contracts(List.of(new ContractDetail().categoryofLaw(categoryOfLaw)))));

      boolean actual = applicationService.isCategoryOfLawValid(application, user);

      assertTrue(actual);
    }

    @Test
    @DisplayName("Should return false when returned contract detail is empty")
    void shouldReturnFalseWhenContractDetailIsEmpty() {
      Integer providerId = 1;
      Integer officeId = 2;
      String loginId = "loginId";
      String userType = "userType";

      String categoryOfLaw = "categoryOfLaw";

      ApplicationDetail application =
          new ApplicationDetail()
              .providerDetails(
                  new ApplicationProviderDetails()
                      .provider(new IntDisplayValue().id(providerId))
                      .office(new IntDisplayValue().id(officeId)))
              .categoryOfLaw(new StringDisplayValue().id(categoryOfLaw));

      UserDetail user = new UserDetail().loginId(loginId).userType(userType);

      when(soaApiClient.getContractDetails(providerId, officeId, loginId, userType))
          .thenReturn(Mono.just(new ContractDetails().contracts(List.of())));

      boolean actual = applicationService.isCategoryOfLawValid(application, user);

      assertFalse(actual);
    }

    @Test
    @DisplayName("Should return false when returned contract detail category of law does not match")
    void shouldReturnFalseWhenContractDetailCategoryOfLawDoesNotMatch() {
      Integer providerId = 1;
      Integer officeId = 2;
      String loginId = "loginId";
      String userType = "userType";

      String categoryOfLaw = "categoryOfLaw";

      ApplicationDetail application =
          new ApplicationDetail()
              .providerDetails(
                  new ApplicationProviderDetails()
                      .provider(new IntDisplayValue().id(providerId))
                      .office(new IntDisplayValue().id(officeId)))
              .categoryOfLaw(new StringDisplayValue().id(categoryOfLaw));

      UserDetail user = new UserDetail().loginId(loginId).userType(userType);

      when(soaApiClient.getContractDetails(providerId, officeId, loginId, userType))
          .thenReturn(
              Mono.just(
                  new ContractDetails()
                      .contracts(
                          List.of(new ContractDetail().categoryofLaw("anotherCategoryOfLaw")))));

      boolean actual = applicationService.isCategoryOfLawValid(application, user);

      assertFalse(actual);
    }
  }

  @Nested
  @DisplayName("Cost Allocation Calculations")
  class CostAllocationCalculations {

    @Test
    @DisplayName("calculateCounselCosts - should return zero when costs is null")
    void shouldReturnZeroWhenCostsIsNull() {
      ApplicationDetail application = new ApplicationDetail();
      application.setCosts(null);

      BigDecimal result = applicationService.calculateCounselCosts(application);

      assertEquals(BigDecimal.ZERO, result);
    }

    @Test
    @DisplayName("calculateCounselCosts - should return zero when cost entries is null")
    void shouldReturnZeroWhenCostEntriesIsNull() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setCostEntries(null);
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateCounselCosts(application);

      assertEquals(BigDecimal.ZERO, result);
    }

    @Test
    @DisplayName("calculateCounselCosts - should return zero when cost entries is empty")
    void calculateCounselCosts_costEntriesEmpty_returnsZero() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setCostEntries(new ArrayList<>());
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateCounselCosts(application);

      assertEquals(BigDecimal.ZERO, result);
    }

    @Test
    @DisplayName("calculateCounselCosts - should sum all counsel requested costs")
    void calculateCounselCosts_withMultipleCounsels_returnsSumOfCosts() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();

      CostEntryDetail counsel1 = new CostEntryDetail();
      counsel1.setRequestedCosts(new BigDecimal("100.00"));

      CostEntryDetail counsel2 = new CostEntryDetail();
      counsel2.setRequestedCosts(new BigDecimal("200.50"));

      CostEntryDetail counsel3 = new CostEntryDetail();
      counsel3.setRequestedCosts(new BigDecimal("50.25"));

      costs.setCostEntries(List.of(counsel1, counsel2, counsel3));
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateCounselCosts(application);

      assertEquals(new BigDecimal("350.75"), result);
    }

    @Test
    @DisplayName("calculateCounselCosts - should treat null requested costs as zero")
    void calculateCounselCosts_withNullRequestedCosts_treatsAsZero() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();

      CostEntryDetail counsel1 = new CostEntryDetail();
      counsel1.setRequestedCosts(new BigDecimal("100.00"));

      CostEntryDetail counsel2 = new CostEntryDetail();
      counsel2.setRequestedCosts(null);

      costs.setCostEntries(List.of(counsel1, counsel2));
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateCounselCosts(application);

      assertEquals(new BigDecimal("100.00"), result);
    }

    @Test
    @DisplayName("calculateMainProviderAllocation - should return zero when costs is null")
    void calculateMainProviderAllocation_costsNull_returnsZero() {
      ApplicationDetail application = new ApplicationDetail();
      application.setCosts(null);

      BigDecimal result = applicationService.calculateMainProviderAllocation(application);

      assertEquals(BigDecimal.ZERO, result);
    }

    @Test
    @DisplayName("calculateMainProviderAllocation - should return zero when granted cost is null")
    void calculateMainProviderAllocation_grantedCostNull_returnsZero() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setGrantedCostLimitation(null);
      costs.setCostEntries(new ArrayList<>());
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateMainProviderAllocation(application);

      assertEquals(BigDecimal.ZERO, result);
    }

    @Test
    @DisplayName(
        "calculateMainProviderAllocation - should subtract counsel costs from granted limitation")
    void calculateMainProviderAllocation_withCounselCosts_returnsCorrectAllocation() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setGrantedCostLimitation(new BigDecimal("1000.00"));

      CostEntryDetail counsel1 = new CostEntryDetail();
      counsel1.setRequestedCosts(new BigDecimal("300.00"));

      CostEntryDetail counsel2 = new CostEntryDetail();
      counsel2.setRequestedCosts(new BigDecimal("200.00"));

      costs.setCostEntries(List.of(counsel1, counsel2));
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateMainProviderAllocation(application);

      assertEquals(new BigDecimal("500.00"), result);
    }

    @Test
    @DisplayName(
        "calculateMainProviderAllocation - should return full granted amount when no counsels")
    void calculateMainProviderAllocation_noCounsels_returnsFullGrantedAmount() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setGrantedCostLimitation(new BigDecimal("1000.00"));
      costs.setCostEntries(new ArrayList<>());
      application.setCosts(costs);

      BigDecimal result = applicationService.calculateMainProviderAllocation(application);

      assertEquals(new BigDecimal("1000.00"), result);
    }

    @Test
    @DisplayName("getCurrentProviderBilledAmount - should return null when costs is null")
    void getCurrentProviderBilledAmount_costsNull_returnsNull() {
      ApplicationDetail application = new ApplicationDetail();
      application.setCosts(null);

      BigDecimal result = applicationService.getCurrentProviderBilledAmount(application);

      assertNull(result);
    }

    @Test
    @DisplayName("getCurrentProviderBilledAmount - should return billed amount when available")
    void getCurrentProviderBilledAmount_amountAvailable_returnsAmount() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setCurrentProviderBilledAmount(new BigDecimal("750.50"));
      application.setCosts(costs);

      BigDecimal result = applicationService.getCurrentProviderBilledAmount(application);

      assertEquals(new BigDecimal("750.50"), result);
    }

    @Test
    @DisplayName("getCurrentProviderBilledAmount - should return null when billed amount is null")
    void getCurrentProviderBilledAmount_amountNull_returnsNull() {
      ApplicationDetail application = new ApplicationDetail();
      CostStructureDetail costs = new CostStructureDetail();
      costs.setCurrentProviderBilledAmount(null);
      application.setCosts(costs);

      BigDecimal result = applicationService.getCurrentProviderBilledAmount(application);

      assertNull(result);
    }
  }
}
