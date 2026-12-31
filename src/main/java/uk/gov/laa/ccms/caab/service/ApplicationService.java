package uk.gov.laa.ccms.caab.service;

import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_EXCEPTIONAL_CASE_FUNDING;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.EMERGENCY_APPLICATION_TYPE_CODES;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.OPPONENT_TYPE_INDIVIDUAL;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.PRIOR_AUTHORITY_STATUS_GRANT;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.STATUS_DRAFT;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.STATUS_UNSUBMITTED_ACTUAL_VALUE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CASE_ADDRESS_OPTION;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CASE_LINK_TYPE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CONTACT_TITLE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_ORGANISATION_TYPES;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RELATIONSHIP_TO_CLIENT;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getMostRecentAssessmentDetail;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getNonFinancialAssessmentNamesExcludingPrepop;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getNonFinancialAssessmentNamesIncludingPrepop;
import static uk.gov.laa.ccms.caab.util.OpponentUtil.getPartyName;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.ParseException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple2;
import reactor.util.function.Tuple4;
import reactor.util.function.Tuple5;
import reactor.util.function.Tuple6;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.CaseSearchCriteria;
import uk.gov.laa.ccms.caab.bean.metric.PuiMetricService;
import uk.gov.laa.ccms.caab.bean.opponent.AbstractOpponentFormData;
import uk.gov.laa.ccms.caab.builders.ApplicationSectionsBuilder;
import uk.gov.laa.ccms.caab.builders.ApplicationTypeBuilder;
import uk.gov.laa.ccms.caab.builders.EbsApplicationMappingContextBuilder;
import uk.gov.laa.ccms.caab.builders.InitialApplicationBuilder;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.config.UserRole;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.QuickEditTypeConstants;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.exception.TooManyResultsException;
import uk.gov.laa.ccms.caab.logging.SearchCriteriaFields;
import uk.gov.laa.ccms.caab.mapper.AddressFormDataMapper;
import uk.gov.laa.ccms.caab.mapper.ApplicationFormDataMapper;
import uk.gov.laa.ccms.caab.mapper.CopyApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.EbsApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.IndividualDetailsSectionDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.OpponentMapper;
import uk.gov.laa.ccms.caab.mapper.OrganisationDetailsSectionDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.SoaApplicationMapper;
import uk.gov.laa.ccms.caab.mapper.context.CaseMappingContext;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetails;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.model.BaseApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.DevolvedPowersDetail;
import uk.gov.laa.ccms.caab.model.IntDisplayValue;
import uk.gov.laa.ccms.caab.model.LinkedCaseDetail;
import uk.gov.laa.ccms.caab.model.LinkedCaseResultRowDisplay;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.PriorAuthorityDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;
import uk.gov.laa.ccms.caab.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.sections.ApplicationSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.IndividualDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.model.sections.OrganisationDetailsSectionDisplay;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.util.AmendmentUtil;
import uk.gov.laa.ccms.caab.util.OpponentUtil;
import uk.gov.laa.ccms.caab.util.ReflectionUtils;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.CaseDetails;
import uk.gov.laa.ccms.data.model.CaseReferenceSummary;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.CaseStatusLookupValueDetail;
import uk.gov.laa.ccms.data.model.CategoryOfLawLookupValueDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.PriorAuthorityTypeDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupValueDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetails;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseTransactionResponse;
import uk.gov.laa.ccms.soa.gateway.model.ContractDetail;
import uk.gov.laa.ccms.soa.gateway.model.ContractDetails;

/** Service class to handle Applications. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ApplicationService {

  private final SoaApiClient soaApiClient;

  private final EbsApiClient ebsApiClient;

  private final CaabApiClient caabApiClient;

  private final AssessmentService assessmentService;

  private final PuiMetricService puiMetricService;

  private final SecurityEventLogger securityEventLogger;

  private final ProviderService providerService;

  private final EvidenceService evidenceService;

  private final ApplicationFormDataMapper applicationFormDataMapper;

  private final AddressFormDataMapper addressFormDataMapper;

  private final SoaApplicationMapper soaApplicationMapper;

  private final EbsApplicationMapper ebsApplicationMapper;

  private final CopyApplicationMapper copyApplicationMapper;

  private final LookupService lookupService;

  private final ResultDisplayMapper resultDisplayMapper;

  private final OpponentMapper opponentMapper;

  private final IndividualDetailsSectionDisplayMapper individualDetailsSectionDisplayMapper;

  private final OrganisationDetailsSectionDisplayMapper organisationDetailsSectionDisplayMapper;

  private final SearchConstants searchConstants;

  private final EbsApplicationMappingContextBuilder ebsApplicationMappingContextBuilder;

  private static final String UPDATE_APPLICATION_APPLICATION_TYPE = "application-type";
  private static final String UPDATE_APPLICATION_CORRESPONDENCE_ADDRESS = "correspondence-address";
  private static final String UPDATE_APPLICATION_PROVIDER_DETAILS = "provider-details";

  /**
   * Performs a combined search of SOA cases and TDS applications based on provided search criteria.
   * Each result is mapped to a BaseApplicationDetail to summarise the details.
   *
   * @param caseSearchCriteria The search criteria to use when fetching cases.
   * @param user The currently logged-in user.
   * @return A List of BaseApplicationDetail.
   */
  public List<BaseApplicationDetail> getCases(
      final CaseSearchCriteria caseSearchCriteria, final UserDetail user)
      throws TooManyResultsException {
    ReflectionUtils.nullifyStrings(caseSearchCriteria);
    final List<String> criteriaFields = SearchCriteriaFields.populated(caseSearchCriteria);
    try {
      final List<BaseApplicationDetail> results = findCases(caseSearchCriteria, user);
      securityEventLogger.searched("CASE", criteriaFields, results.size(), null, true, null);
      return results;
    } catch (final TooManyResultsException e) {
      securityEventLogger.searched("CASE", criteriaFields, null, null, true, "TOO_MANY_RESULTS");
      throw e;
    } catch (final RuntimeException e) {
      securityEventLogger.searched(
          "CASE", criteriaFields, null, null, false, e.getClass().getSimpleName());
      throw e;
    }
  }

  private List<BaseApplicationDetail> findCases(
      final CaseSearchCriteria caseSearchCriteria, final UserDetail user)
      throws TooManyResultsException {

    final List<BaseApplicationDetail> searchResults = new ArrayList<>();

    // Only search for EBS Cases if the user hasn't selected status 'UNSUBMITTED'.
    if (!STATUS_UNSUBMITTED_ACTUAL_VALUE.equals(caseSearchCriteria.getStatus())) {
      // Set page and size to min and max respectively. Because we are combining 2 searches
      // we will have to return all records for pagination by the caller.
      final CaseDetails caseDetails =
          Optional.ofNullable(
                  ebsApiClient
                      .getCases(
                          caseSearchCriteria,
                          user.getProvider().getId(),
                          0,
                          searchConstants.getMaxSearchResultsCases())
                      .block())
              .orElseThrow(() -> new CaabApplicationException("Failed to retrieve EBS Cases"));

      if (caseDetails.getTotalElements() > searchConstants.getMaxSearchResultsCases()) {
        throw new TooManyResultsException(
            "Case Search returned %s results".formatted(caseDetails.getTotalElements()));
      }

      searchResults.addAll(
          caseDetails.getContent().stream().map(soaApplicationMapper::toBaseApplication).toList());
    }

    // We need to fetch all TDS applications regardless of status to check for amendments.
    // Temporarily remove case status from search criteria.
    String caseStatus = caseSearchCriteria.getStatus();
    caseSearchCriteria.setStatus(null);

    // Now retrieve applications from the Transient Data Store
    final List<BaseApplicationDetail> tdsApplications =
        this.getTdsApplications(
                caseSearchCriteria, user, 0, searchConstants.getMaxSearchResultsCases())
            .getContent();

    // Re-add the original case status to the search criteria to retain for pre-poulation
    // of the search form.
    caseSearchCriteria.setStatus(caseStatus);

    /*
     * TODO: Exclude (and remove) any Pending Applications where the SOA
     *  transaction has now completed.
     */
    // tdsApplications = pollPendingApplications(tdsApplications, data, ccmsUser);

    // Handle amendments: where there is a duplicate case from EBS + TDS, set the EBS amendment
    // flag to true, and remove the TDS application from the results.
    searchResults.stream()
        .filter(
            ebsCase ->
                tdsApplications.stream()
                    .anyMatch(
                        tdsApplication ->
                            tdsApplication
                                .getCaseReferenceNumber()
                                .equals(ebsCase.getCaseReferenceNumber())))
        .forEach(
            ebsCase -> {
              final Optional<BaseApplicationDetail> matchingTds =
                  tdsApplications.stream()
                      .filter(
                          tdsApplication ->
                              tdsApplication
                                  .getCaseReferenceNumber()
                                  .equals(ebsCase.getCaseReferenceNumber()))
                      .findFirst();

              // Duplicate EBS/TDS case references only indicate an amendment when the TDS record
              // is explicitly flagged as an amendment.
              if (matchingTds.isPresent()
                  && Boolean.TRUE.equals(matchingTds.get().getAmendment())) {
                ebsCase.setAmendment(true);
              }

              tdsApplications.removeIf(
                  app -> app.getCaseReferenceNumber().equals(ebsCase.getCaseReferenceNumber()));
            });

    // Clear TDS results unless case status search criteria was 'UNSUBMITTED', 'Draft' or unset
    if (caseSearchCriteria.getStatus() != null
        && !STATUS_UNSUBMITTED_ACTUAL_VALUE.equals(caseSearchCriteria.getStatus())
        && !STATUS_DRAFT.equals(caseSearchCriteria.getStatus())) {
      tdsApplications.clear();
    }

    // Now add the remaining TDS applications into the list
    searchResults.addAll(tdsApplications);

    // Final check of the number of results now that the two searches have been combined.
    if (searchResults.size() > searchConstants.getMaxSearchResultsCases()) {
      throw new TooManyResultsException(
          "Case Search returned %s results".formatted(searchResults.size()));
    }

    // Sort the combined list by Case Reference
    searchResults.sort(Comparator.comparing(BaseApplicationDetail::getCaseReferenceNumber));

    return searchResults;
  }

  /**
   * Applies a patch to an existing application.
   *
   * @param id The unique identifier of the application to be patched.
   * @param patch The details of the application patch.
   * @param user The user details, including the login ID.
   * @return A Mono indicating the completion of the patch operation.
   */
  public Mono<Void> patchApplication(
      final String id, final ApplicationDetail patch, final UserDetail user) {
    return caabApiClient.patchApplication(id, patch, user.getLoginId());
  }

  /**
   * Query for Applications in the TDS based on the supplied search criteria.
   *
   * @param caseSearchCriteria - the search criteria
   * @param user - the currently logged-in user
   * @param page - the page number
   * @param size - the page size
   * @return ApplicationDetails containing a List of BaseApplicationDetail.
   */
  public ApplicationDetails getTdsApplications(
      final CaseSearchCriteria caseSearchCriteria,
      final UserDetail user,
      final Integer page,
      final Integer size) {

    return Optional.ofNullable(
            caabApiClient
                .getApplications(caseSearchCriteria, user.getProvider().getId(), page, size)
                .block())
        .orElseThrow(() -> new CaabApplicationException("Failed to query for applications"));
  }

  /**
   * Query for a single application in the TDS based on the provided case reference number.
   *
   * @param caseReferenceNumber - the case reference number to search for.
   * @param user - the currently logged-in user.
   * @return the {code BaseApplicationDetail} if the application was found, null otherwise.
   */
  public BaseApplicationDetail getTdsApplicationSummary(
      String caseReferenceNumber, UserDetail user) {
    if (caseReferenceNumber == null) {
      return null;
    }

    CaseSearchCriteria criteria = new CaseSearchCriteria();
    criteria.setCaseReference(caseReferenceNumber);

    return getTdsApplications(criteria, user, 0, 1).getContent().stream().findFirst().orElse(null);
  }

  /**
   * Retrieve the full details of a Case.
   *
   * @param caseReferenceNumber The reference of the case to be retrieved.
   * @param providerId The identifier for the provider.
   * @param userLoginId The login id of the logged-in user.
   * @return A Mono wrapping the CaseDetails.
   */
  public ApplicationDetail getCase(
      final String caseReferenceNumber, final long providerId, final String userLoginId) {
    uk.gov.laa.ccms.data.model.CaseDetail ebsCase =
        ebsApiClient.getCase(caseReferenceNumber, providerId, userLoginId).block();

    return ebsApplicationMapper.toApplicationDetail(
        ebsApplicationMappingContextBuilder.buildApplicationMappingContext(ebsCase));
  }

  /**
   * Fetches a unique case reference.
   *
   * @return A Mono wrapping the CaseReferenceSummary.
   */
  public Mono<CaseReferenceSummary> getCaseReference() {
    return ebsApiClient.postAllocateNextCaseReference();
  }

  /**
   * Create a draft Application in the CAAB's Transient Data Store.
   *
   * @param applicationFormData - The details of the Application to create
   * @param clientDetail - The client details
   * @param user - The related User.
   * @return a String containing the id of the application
   */
  public Mono<String> createApplication(
      final ApplicationFormData applicationFormData,
      final ClientDetail clientDetail,
      final UserDetail user) {
    Mono<ApplicationDetail> applicationMono;

    boolean isCopyCase = StringUtils.hasText(applicationFormData.getCopyCaseReferenceNumber());
    if (isCopyCase) {
      ApplicationDetail ebsApplicationToCopy =
          this.getCase(
              applicationFormData.getCopyCaseReferenceNumber(),
              user.getProvider().getId(),
              user.getUsername());
      applicationMono = copyApplication(ebsApplicationToCopy, clientDetail, user);
    } else {
      applicationMono = buildNewApplication(applicationFormData, clientDetail, user);
    }

    return applicationMono.flatMap(
        applicationDetail -> {
          Mono<String> application =
              caabApiClient.createApplication(user.getLoginId(), applicationDetail);
          puiMetricService.incrementCreatedApplicationsCount(
              applicationDetail.getCaseReferenceNumber());
          if (isCopyCase) {
            puiMetricService.incrementCopyAndCreatedCount(
                applicationFormData.getCopyCaseReferenceNumber(),
                applicationDetail.getCaseReferenceNumber());
          }
          return application;
        });
  }

  protected Mono<ApplicationDetail> buildNewApplication(
      final ApplicationFormData applicationFormData,
      final ClientDetail clientDetail,
      final UserDetail user) {
    ApplicationType applicationType =
        new ApplicationTypeBuilder()
            .applicationType(
                applicationFormData.getApplicationTypeCategory(),
                applicationFormData.isDelegatedFunctions())
            .devolvedPowers(
                applicationFormData.isDelegatedFunctions(),
                applicationFormData.getDelegatedFunctionUsedDate())
            .build();

    // get case reference Number, category of law value, contractual devolved powers,
    // amendment types
    Mono<
            Tuple4<
                CaseReferenceSummary,
                Optional<CategoryOfLawLookupValueDetail>,
                ContractDetails,
                AmendmentTypeLookupDetail>>
        combinedResult =
            Mono.zip(
                this.getCaseReference(),
                lookupService.getCategoryOfLaw(applicationFormData.getCategoryOfLawId()),
                soaApiClient.getContractDetails(
                    user.getProvider().getId(),
                    applicationFormData.getOfficeId(),
                    user.getLoginId(),
                    user.getUserType()),
                ebsApiClient.getAmendmentTypes(applicationType.getId()));

    return combinedResult.map(
        tuple -> {
          CaseReferenceSummary caseReferenceSummary = tuple.getT1();
          CategoryOfLawLookupValueDetail categoryOfLawLookup =
              tuple
                  .getT2()
                  .orElse(
                      new CategoryOfLawLookupValueDetail()
                          .code(applicationFormData.getCategoryOfLawId())
                          .matterTypeDescription(applicationFormData.getCategoryOfLawId()));

          ContractDetails contractDetails = tuple.getT3();
          AmendmentTypeLookupDetail amendmentTypes = tuple.getT4();

          return new InitialApplicationBuilder()
              .applicationType(applicationType)
              .caseReference(caseReferenceSummary)
              .provider(user)
              .client(clientDetail)
              .categoryOfLaw(applicationFormData.getCategoryOfLawId(), categoryOfLawLookup)
              .office(applicationFormData.getOfficeId(), user.getProvider().getOffices())
              .contractualDevolvedPower(
                  contractDetails.getContracts(), applicationFormData.getCategoryOfLawId())
              .larScopeFlag(amendmentTypes)
              .status()
              .costStructure()
              .correspondenceAddress()
              .build();
        });
  }

  protected Mono<ApplicationDetail> copyApplication(
      final ApplicationDetail applicationToCopy,
      final ClientDetail clientDetail,
      final UserDetail user) {

    // get case reference Number, category of law value, contractual devolved powers,
    // amendment types
    Mono<
            Tuple4<
                CaseReferenceSummary,
                Optional<CategoryOfLawLookupValueDetail>,
                ContractDetails,
                RelationshipToCaseLookupDetail>>
        combinedResult =
            Mono.zip(
                this.getCaseReference(),
                lookupService.getCategoryOfLaw(applicationToCopy.getCategoryOfLaw().getId()),
                soaApiClient.getContractDetails(
                    user.getProvider().getId(),
                    applicationToCopy.getProviderDetails().getOffice().getId(),
                    user.getLoginId(),
                    user.getUserType()),
                lookupService.getPersonToCaseRelationships());

    return combinedResult.map(
        tuple -> {
          final CaseReferenceSummary caseReferenceSummary = tuple.getT1();

          final CategoryOfLawLookupValueDetail categoryOfLawLookupValueDetail =
              tuple
                  .getT2()
                  .orElse(
                      new CategoryOfLawLookupValueDetail()
                          .code(applicationToCopy.getCategoryOfLaw().getId())
                          .matterTypeDescription(applicationToCopy.getCategoryOfLaw().getId()));

          final ContractDetails contractDetails = tuple.getT3();
          final RelationshipToCaseLookupDetail relationshipToCaseLookupDetail = tuple.getT4();

          // Find the max cost limitation across the Proceedings, and set this as the
          // default cost limitation for the application.
          BigDecimal defaultCostLimitation = BigDecimal.ZERO;
          if (applicationToCopy.getProceedings() != null) {
            defaultCostLimitation =
                applicationToCopy.getProceedings().stream()
                    .map(ProceedingDetail::getCostLimitation)
                    .max(Comparator.comparingDouble(BigDecimal::doubleValue))
                    .orElse(BigDecimal.ZERO);
          }

          // Check whether the cost limit should be copied for the case's category of law
          BigDecimal requestedCostLimitation =
              Boolean.TRUE.equals(categoryOfLawLookupValueDetail.getCopyCostLimit())
                  ? applicationToCopy.getCosts().getRequestedCostLimitation()
                  : BigDecimal.ZERO;

          // Use the builder to intialise the application.
          ApplicationDetail newApplication =
              new InitialApplicationBuilder()
                  .caseReference(caseReferenceSummary)
                  .provider(user)
                  .client(clientDetail)
                  .contractualDevolvedPower(
                      contractDetails.getContracts(), applicationToCopy.getCategoryOfLaw().getId())
                  .costStructure(
                      new CostStructureDetail()
                          .requestedCostLimitation(requestedCostLimitation)
                          .defaultCostLimitation(defaultCostLimitation))
                  .status()
                  .build();

          // Use a mapper to copy the relevant attributes into the new application
          newApplication = copyApplicationMapper.copyApplication(newApplication, applicationToCopy);

          setCostLimitations(newApplication, false);

          // Get a Map of RelationshipToCase by code, filtered for those with the 'copyParty'
          // flag set.
          final Map<String, RelationshipToCaseLookupValueDetail> copyPartyRelationships =
              relationshipToCaseLookupDetail.getContent() != null
                  ? relationshipToCaseLookupDetail.getContent().stream()
                      .filter(RelationshipToCaseLookupValueDetail::getCopyParty)
                      .collect(
                          Collectors.toMap(
                              RelationshipToCaseLookupValueDetail::getCode, Function.identity()))
                  : Collections.emptyMap();

          // Clear the ebsId for an opponent if it is of type INDIVIDUAL AND it is NOT shared AND
          // the relationship to case for the opponent is of type Copy Party.
          if (newApplication.getOpponents() != null) {
            newApplication.getOpponents().stream()
                .filter(
                    opponent ->
                        OPPONENT_TYPE_INDIVIDUAL.equalsIgnoreCase(opponent.getType())
                            && copyPartyRelationships.containsKey(opponent.getRelationshipToCase())
                            && !opponent.getSharedInd())
                .forEach(opponent -> opponent.setEbsId(null));
          }

          return newApplication;
        });
  }

  /**
   * Retrieves the case status lookup value that is eligible for copying.
   *
   * @return The CaseStatusLookupValueDetail representing the eligible case status for copying.
   */
  public CaseStatusLookupValueDetail getCopyCaseStatus() {
    CaseStatusLookupDetail caseStatusLookupDetail =
        lookupService.getCaseStatusValues(Boolean.TRUE).block();

    return Optional.ofNullable(caseStatusLookupDetail)
        .map(CaseStatusLookupDetail::getContent)
        .orElse(Collections.emptyList())
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Mono<ApplicationDetail> getApplication(final String id) {
    final String threadProviderId = ProviderContext.getProviderId();
    final Mono<ApplicationDetail> applicationMono = caabApiClient.getApplication(id);
    return Mono.deferContextual(
        contextView -> {
          final String resolved = ProviderContext.resolveProviderId(contextView);
          final String activeProviderId = resolved != null ? resolved : threadProviderId;
          return applicationMono.handle(
              (application, sink) -> {
                final Integer ownerId =
                    Optional.ofNullable(application.getProviderDetails())
                        .map(ApplicationProviderDetails::getProvider)
                        .map(IntDisplayValue::getId)
                        .orElse(null);
                if (activeProviderId != null) {
                  if (ownerId == null) {
                    sink.error(
                        new AccessDeniedException(
                            "Application %s does not contain an active provider owner"
                                .formatted(id)));
                    return;
                  }
                  if (!activeProviderId.equals(String.valueOf(ownerId))) {
                    sink.error(
                        new AccessDeniedException(
                            "Application %s does not belong to active provider".formatted(id)));
                    return;
                  }
                }
                sink.next(application);
              });
        });
  }

  /**
   * Abandon an application by removing all related data from the TDS.
   *
   * @param application - the application to abandon.
   * @param user - the user performing the application abandon.
   */
  public void abandonApplication(final ApplicationDetail application, final UserDetail user) {

    /* Delete the documents in the XXCCMS_EVIDENCE_DOCUMENTS table for an abandoned case */
    final Mono<Void> removeDocsMono =
        evidenceService.removeDocuments(application.getCaseReferenceNumber(), user.getLoginId());

    /*
     * Delete the application itself.
     */
    final Mono<Void> deleteAppMono =
        caabApiClient.deleteApplication(String.valueOf(application.getId()), user.getLoginId());

    /*
     * Delete any non-financial assessments associated with the application.
     */
    final Mono<Void> deleteAssessmentsMono =
        assessmentService.deleteAssessments(
            user,
            getNonFinancialAssessmentNamesIncludingPrepop(),
            application.getCaseReferenceNumber(),
            null);
    /*
     * Increment relevant metrics
     */
    puiMetricService.incrementAbandonedCount(application.getCaseReferenceNumber());

    Mono.when(removeDocsMono, deleteAppMono, deleteAssessmentsMono).block();
  }

  /**
   * Removes the draft application for a case from the TDS once the new case has been confirmed in
   * EBS. This mirrors old PUI's post-submission cleanup for a {@code CASE_ADD} submission ({@code
   * ClearSubmittedData.removeApplication}): the draft and its non-financial assessments are deleted
   * so no obsolete data is left behind to interfere with later amendments, which create their own
   * temporary draft against the same case reference.
   *
   * <p>Unlike {@link #abandonApplication}, this does not remove evidence documents or record an
   * abandonment metric - the application was submitted, not abandoned, and its documents have
   * already been registered against the case in EBS. No-op if no draft exists, or if the only draft
   * held for the case is an amendment.
   *
   * <p>The prepop is removed alongside the live means/merits sessions, matching old PUI's {@code
   * removeOpaSessionsForAssessmentIncludingPrepop} for this journey - a brand new application
   * leaves nothing behind for a later assessment to reuse. This is the one point of difference from
   * {@link #removeSubmittedAmendment}, which keeps the prepop.
   *
   * @param caseReferenceNumber the case whose submitted draft should be removed
   * @param user the user that submitted the application
   */
  public void removeSubmittedApplication(final String caseReferenceNumber, final UserDetail user) {

    final BaseApplicationDetail tdsApplication =
        getTdsApplicationSummary(caseReferenceNumber, user);

    if (tdsApplication == null || Boolean.TRUE.equals(tdsApplication.getAmendment())) {
      return;
    }

    final Mono<Void> deleteAppMono =
        caabApiClient.deleteApplication(String.valueOf(tdsApplication.getId()), user.getLoginId());
    final Mono<Void> deleteAssessmentsMono =
        assessmentService.deleteAssessments(
            user, getNonFinancialAssessmentNamesIncludingPrepop(), caseReferenceNumber, null);

    Mono.when(deleteAppMono, deleteAssessmentsMono).block();
  }

  /**
   * Removes the in-progress amendment / quick-amendment draft for a case from the TDS once it has
   * been confirmed in EBS. This mirrors the old PUI post-submission cleanup ({@code
   * QuickAmendPollingController}: {@code deleteOPASessionData} + {@code removeApplication}): the
   * draft and its non-financial assessments are deleted so a subsequent amendment starts fresh.
   *
   * <p>Unlike {@link #abandonApplication}, this does not remove evidence documents or record an
   * abandonment metric - the amendment was submitted, not abandoned. No-op if no draft exists.
   *
   * @param caseReferenceNumber the case whose submitted draft should be removed
   * @param user the user that submitted the amendment
   * @param quickEditType the quick edit type that was submitted, or {@code null} for a full case
   *     amendment. The type is not persisted against the TDS draft, so it must be supplied by the
   *     journey that performed the submission.
   */
  public void removeSubmittedAmendment(
      final String caseReferenceNumber, final UserDetail user, final String quickEditType) {

    final BaseApplicationDetail tdsApplication = getTdsAmendment(caseReferenceNumber, user);

    if (tdsApplication == null) {
      return;
    }

    // A means reassessment submits ONLY the means assessment (EBS applies means via the
    // "MeansReassessment" message type). If the same shared draft also carries amend-case changes
    // that were NOT submitted - e.g. an opponent added via Amend Case - preserve them: remove only
    // the submitted means assessment and keep the draft so the amendment can still be continued. A
    // pure means reassessment (no other changes) still removes the whole draft, so no stale
    // "continue amendment" is left behind.
    // The prepop is deliberately kept in both branches: old PUI's post-submission cleanup removes
    // the live means/merits sessions but not their prepop
    // (OpaDao.removeNonFinancialOpaSessionsExcludingPrepop), so a later assessment can reuse the
    // answers it holds. The attributes an amendment must not reuse are cleared when the next
    // interview starts (AssessmentService.removeNonReusableAttributes).
    if (QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT.equals(quickEditType)
        && hasAmendCaseChanges(loadAmendment(tdsApplication), caseReferenceNumber, user)) {
      assessmentService
          .deleteAssessments(
              user, List.of(AssessmentRulebase.MEANS.getName()), caseReferenceNumber, null)
          .block();
      return;
    }

    final Mono<Void> deleteAppMono =
        caabApiClient.deleteApplication(String.valueOf(tdsApplication.getId()), user.getLoginId());
    final Mono<Void> deleteAssessmentsMono =
        assessmentService.deleteAssessments(
            user, getNonFinancialAssessmentNamesExcludingPrepop(), caseReferenceNumber, null);

    Mono.when(deleteAppMono, deleteAssessmentsMono).block();
  }

  /**
   * Retrieves the amendment draft held in the TDS for a case, if any.
   *
   * @param caseReferenceNumber the case reference
   * @param user the current user
   * @return the draft amendment, or {@code null} if the case has no amendment draft
   */
  private BaseApplicationDetail getTdsAmendment(
      final String caseReferenceNumber, final UserDetail user) {

    final CaseSearchCriteria caseSearchCriteria = new CaseSearchCriteria();
    caseSearchCriteria.setCaseReference(caseReferenceNumber);

    final BaseApplicationDetail tdsApplication =
        Optional.ofNullable(getTdsApplications(caseSearchCriteria, user, 0, 1).getContent())
            .flatMap(content -> content.stream().findFirst())
            .orElse(null);

    return tdsApplication != null && Boolean.TRUE.equals(tdsApplication.getAmendment())
        ? tdsApplication
        : null;
  }

  /**
   * Loads the full draft amendment behind a TDS summary.
   *
   * @param tdsApplication the draft amendment summary
   * @return the draft amendment, or {@code null} if it could not be loaded
   */
  private ApplicationDetail loadAmendment(final BaseApplicationDetail tdsApplication) {
    try {
      final Mono<ApplicationDetail> amendmentMono =
          getApplication(String.valueOf(tdsApplication.getId()));
      return amendmentMono == null ? null : amendmentMono.block();
    } catch (final Exception e) {
      log.warn("Could not load amendment draft {}", tdsApplication.getId(), e);
      return null;
    }
  }

  /**
   * Determines whether a draft carries amend-case changes beyond a means/merits reassessment (e.g.
   * an added opponent), which the means reassessment journey neither submits nor deletes, and so
   * must preserve.
   *
   * @param amendment the draft amendment, possibly {@code null} if it could not be loaded
   * @param caseReferenceNumber the case reference
   * @param user the current user
   * @return {@code true} if the draft has amend-case changes to preserve
   */
  private boolean hasAmendCaseChanges(
      final ApplicationDetail amendment, final String caseReferenceNumber, final UserDetail user) {
    if (amendment == null) {
      return false;
    }
    // The reassessment itself is not an amend-case change: only structural changes keep the draft.
    amendment.setMeansAssessmentAmended(false);
    amendment.setMeritsAssessmentAmended(false);
    ApplicationDetail baseCase;
    try {
      baseCase = getCase(caseReferenceNumber, user.getProvider().getId(), user.getLoginId());
    } catch (final Exception e) {
      // EBS case unavailable: compare against amendment-internal markers rather than aborting.
      log.warn(
          "Could not load EBS case {} for amend-case comparison; using amendment-internal markers",
          caseReferenceNumber,
          e);
      baseCase = null;
    }
    return AmendmentUtil.hasChanges(amendment, baseCase);
  }

  /**
   * Retrieves the application section display values.
   *
   * @param application the application to retrieve a summary for.
   * @return A Mono of ApplicationSectionDisplay representing the application section display
   *     values.
   */
  public ApplicationSectionDisplay getApplicationSections(
      final ApplicationDetail application, final UserDetail user) {

    String correspondenceMethod = getCorrespondenceMethod(application);

    final Mono<RelationshipToCaseLookupDetail> orgRelationshipsToCaseMono =
        lookupService.getOrganisationToCaseRelationships();

    final Mono<RelationshipToCaseLookupDetail> personRelationshipsToCaseMono =
        lookupService.getPersonToCaseRelationships();

    final Mono<CommonLookupDetail> relationshipsToClientMono =
        lookupService.getCommonValues(COMMON_VALUE_RELATIONSHIP_TO_CLIENT);

    final Mono<CommonLookupDetail> contactTitlesMono =
        lookupService.getCommonValues(COMMON_VALUE_CONTACT_TITLE);

    final Mono<AssessmentDetails> meansAssessmentsMono =
        assessmentService.getAssessments(
            List.of(AssessmentRulebase.MEANS.getName()),
            user.getProvider().getId().toString(),
            application.getCaseReferenceNumber());

    final Mono<AssessmentDetails> meritsAssessmentsMono =
        assessmentService.getAssessments(
            List.of(AssessmentRulebase.MERITS.getName()),
            user.getProvider().getId().toString(),
            application.getCaseReferenceNumber());

    final Tuple6<
            RelationshipToCaseLookupDetail,
            RelationshipToCaseLookupDetail,
            CommonLookupDetail,
            CommonLookupDetail,
            AssessmentDetails,
            AssessmentDetails>
        applicationSummaryMonos =
            Mono.zip(
                    orgRelationshipsToCaseMono,
                    personRelationshipsToCaseMono,
                    relationshipsToClientMono,
                    contactTitlesMono,
                    meansAssessmentsMono,
                    meritsAssessmentsMono)
                .blockOptional()
                .orElseThrow(
                    () ->
                        new CaabApplicationException(
                            "Failed to retrieve lookup details for application summary"));

    final List<RelationshipToCaseLookupValueDetail> organisationRelationships =
        applicationSummaryMonos.getT1().getContent();
    final List<RelationshipToCaseLookupValueDetail> personsRelationships =
        applicationSummaryMonos.getT2().getContent();

    final List<CommonLookupValueDetail> relationshipsToClient =
        applicationSummaryMonos.getT3().getContent();

    final List<CommonLookupValueDetail> contactTitles =
        applicationSummaryMonos.getT4().getContent();

    final AssessmentDetail meansAssessment =
        getMostRecentAssessmentDetail(applicationSummaryMonos.getT5().getContent());

    final AssessmentDetail meritsAssessment =
        getMostRecentAssessmentDetail(applicationSummaryMonos.getT6().getContent());

    // this not only gets the status but also updates them.
    assessmentService.calculateAssessmentStatuses(
        application, meansAssessment, meritsAssessment, user);

    setCostLimitations(application, Boolean.TRUE.equals(application.getAmendment()));

    final boolean evidenceRequired =
        evidenceService.isEvidenceRequired(
            meansAssessment,
            meritsAssessment,
            application.getApplicationType(),
            application.getPriorAuthorities());

    final boolean allEvidenceProvided =
        evidenceService.isAllEvidenceProvided(
            String.valueOf(application.getId()),
            application.getCaseReferenceNumber(),
            application.getProviderDetails().getProvider().getId());

    return new ApplicationSectionsBuilder(application.getAuditTrail())
        .caseReferenceNumber(application.getCaseReferenceNumber())
        .applicationType(application.getApplicationType())
        .client(application.getClient())
        .provider(application.getProviderDetails())
        .generalDetails(
            application.getStatus(), application.getCategoryOfLaw(), correspondenceMethod)
        .proceedingsPriorAuthsAndCosts(
            application.getProceedings(), application.getPriorAuthorities(), application.getCosts())
        .opponentsAndOtherParties(
            application.getOpponents(),
            contactTitles,
            organisationRelationships,
            personsRelationships,
            relationshipsToClient)
        .assessments(
            application,
            meansAssessment,
            meritsAssessment,
            organisationRelationships,
            personsRelationships)
        .documentUpload(evidenceRequired, allEvidenceProvided)
        .build();
  }

  /**
   * Retrieves the case details display values.
   *
   * @param application the application to retrieve a summary for.
   * @return A Mono of ApplicationSectionDisplay representing the application section display
   *     values.
   */
  public ApplicationSectionDisplay getCaseDetailsDisplay(final ApplicationDetail application) {

    final String correspondenceMethod = getCorrespondenceMethod(application);

    final Mono<RelationshipToCaseLookupDetail> orgRelationshipsToCaseMono =
        lookupService.getOrganisationToCaseRelationships();

    final Mono<RelationshipToCaseLookupDetail> personRelationshipsToCaseMono =
        lookupService.getPersonToCaseRelationships();

    final Mono<CommonLookupDetail> relationshipsToClientMono =
        lookupService.getCommonValues(COMMON_VALUE_RELATIONSHIP_TO_CLIENT);

    final Mono<CommonLookupDetail> contactTitlesMono =
        lookupService.getCommonValues(COMMON_VALUE_CONTACT_TITLE);

    Mono<Map<String, String>> linkedCaseLookupMono =
        lookupService
            .getCommonValues(COMMON_VALUE_CASE_LINK_TYPE)
            .flatMapIterable(CommonLookupDetail::getContent)
            .collectMap(CommonLookupValueDetail::getCode, CommonLookupValueDetail::getDescription);

    final Tuple5<
            RelationshipToCaseLookupDetail,
            RelationshipToCaseLookupDetail,
            CommonLookupDetail,
            CommonLookupDetail,
            Map<String, String>>
        applicationSummaryMonos =
            Mono.zip(
                    orgRelationshipsToCaseMono,
                    personRelationshipsToCaseMono,
                    relationshipsToClientMono,
                    contactTitlesMono,
                    linkedCaseLookupMono)
                .blockOptional()
                .orElseThrow(
                    () -> new CaabApplicationException("Failed to retrieve application summary"));

    final List<RelationshipToCaseLookupValueDetail> organisationRelationships =
        applicationSummaryMonos.getT1().getContent();

    final List<RelationshipToCaseLookupValueDetail> personsRelationships =
        applicationSummaryMonos.getT2().getContent();

    final List<CommonLookupValueDetail> relationshipsToClient =
        applicationSummaryMonos.getT3().getContent();

    final List<CommonLookupValueDetail> contactTitles =
        applicationSummaryMonos.getT4().getContent();

    final Map<String, String> linkedCaseLookup = applicationSummaryMonos.getT5();

    setCostLimitations(application, true);

    return new ApplicationSectionsBuilder()
        .caseReferenceNumber(application.getCaseReferenceNumber())
        .applicationType(application.getApplicationType())
        .client(application.getClient())
        .provider(application.getProviderDetails())
        .generalDetails(
            application.getStatus(), application.getCategoryOfLaw(), correspondenceMethod)
        .proceedingsPriorAuthsAndCosts(
            application.getProceedings(), application.getPriorAuthorities(), application.getCosts())
        .opponentsAndOtherParties(
            application.getOpponents(),
            contactTitles,
            organisationRelationships,
            personsRelationships,
            relationshipsToClient)
        .linkedCases(application.getLinkedCases(), linkedCaseLookup)
        .build();
  }

  public IndividualDetailsSectionDisplay getIndividualDetailsSectionDisplay(
      final OpponentDetail opponentDetail) {
    return individualDetailsSectionDisplayMapper.toIndividualDetailsSectionDisplay(opponentDetail);
  }

  public OrganisationDetailsSectionDisplay getOrganisationDetailsSectionDisplay(
      final OpponentDetail opponentDetail) {
    return organisationDetailsSectionDisplayMapper.toOrganisationDetailsSectionDisplay(
        opponentDetail);
  }

  private String getCorrespondenceMethod(ApplicationDetail application) {
    return Optional.ofNullable(application.getCorrespondenceAddress())
        .map(AddressDetail::getPreferredAddress)
        .map(
            correspondenceCode ->
                lookupService
                    .getCommonValue(COMMON_VALUE_CASE_ADDRESS_OPTION, correspondenceCode)
                    .blockOptional()
                    .orElseThrow(
                        () ->
                            new CaabApplicationException(
                                "Failed to retrieve correspondence lookup"))
                    .orElseGet(() -> new CommonLookupValueDetail().description(correspondenceCode))
                    .getDescription())
        .orElse("");
  }

  /**
   * Retrieves the application type form data for a given application type ID.
   *
   * @param id The ID of the application type.
   * @return An ApplicationFormData object containing the application type form data.
   */
  public ApplicationFormData getApplicationTypeFormData(final String id) {
    return caabApiClient
        .getApplicationType(id)
        .map(applicationFormDataMapper::toApplicationTypeFormData)
        .block();
  }

  /**
   * Updates the application type form data for a given application type ID.
   *
   * @param id The ID of the application type.
   * @param applicationType The ApplicationType object containing the updated data.
   * @param user The user details, including the login ID.
   */
  public void putApplicationTypeFormData(
      final Integer id, final ApplicationType applicationType, final UserDetail user) {
    caabApiClient.putApplicationType(id, user.getLoginId(), applicationType).block();
  }

  /**
   * Retrieves the provider details form data for a given provider ID.
   *
   * @param id The ID of the provider.
   * @return An ApplicationFormData object containing the provider details form data.
   */
  public ApplicationFormData getProviderDetailsFormData(final String id) {
    return caabApiClient
        .getProviderDetails(id)
        .map(applicationFormDataMapper::toApplicationProviderDetailsFormData)
        .block();
  }

  /**
   * Maps provider details already held in session into provider details form data.
   *
   * @param providerDetails The provider details held on the active case.
   * @return An ApplicationFormData object containing the provider details form data.
   */
  public ApplicationFormData getProviderDetailsFormData(
      final ApplicationProviderDetails providerDetails) {
    return Optional.ofNullable(
            applicationFormDataMapper.toApplicationProviderDetailsFormData(providerDetails))
        .orElseGet(ApplicationFormData::new);
  }

  /**
   * Retrieves the provider details form data for a given provider ID as a Mono.
   *
   * @param id The ID of the provider.
   * @return A Mono wrapping an ApplicationFormData object containing the provider details form
   *     data.
   */
  public Mono<ApplicationFormData> getMonoProviderDetailsFormData(final String id) {
    return caabApiClient
        .getProviderDetails(id)
        .map(applicationFormDataMapper::toApplicationProviderDetailsFormData);
  }

  /**
   * Retrieves the correspondence address form data for a given ID.
   *
   * @param id The ID of the correspondence address.
   * @return An AddressFormData object containing the correspondence address form data.
   */
  public AddressFormData getCorrespondenceAddressFormData(final String id) {
    return caabApiClient
        .getCorrespondenceAddress(id)
        .map(addressFormDataMapper::toAddressFormData)
        .block();
  }

  public AddressFormData getCorrespondenceAddressFormData(final AddressDetail address) {
    return addressFormDataMapper.toAddressFormData(address);
  }

  public Mono<AddressFormData> getMonoCorrespondenceAddressFormData(final String id) {
    return caabApiClient.getCorrespondenceAddress(id).map(addressFormDataMapper::toAddressFormData);
  }

  /**
   * Retrieves linked cases associated with a specific application id. This method fetches a list of
   * linked cases, transforms them into a {@code ResultsDisplay<LinkedCaseResultRowDisplay>} format,
   * and returns the result.
   *
   * @param applicationId The unique identifier for the cases to be retrieved.
   * @return A {@code ResultsDisplay<LinkedCaseResultRowDisplay>} containing the linked cases.
   */
  public ResultsDisplay<LinkedCaseResultRowDisplay> getLinkedCases(final String applicationId) {
    return lookupService
        .getCommonValues(COMMON_VALUE_CASE_LINK_TYPE)
        .flatMapIterable(CommonLookupDetail::getContent)
        .collectMap(CommonLookupValueDetail::getCode, CommonLookupValueDetail::getDescription)
        .flatMap(
            lookup ->
                caabApiClient
                    .getLinkedCases(applicationId)
                    .flatMapIterable(Function.identity())
                    .map(detail -> resultDisplayMapper.toLinkedCaseResultRowDisplay(detail, lookup))
                    .collectList()
                    .map(ResultsDisplay::new))
        .block();
  }

  /**
   * Retrieves the default scope limitation details for a given proceeding. The scope limitation
   * details are fetched based on the category of law, matter type, proceeding code, level of
   * service, and application type. If the application type is emergency or substantive devolved
   * powers, the method sets the emergency and emergency scope default flags to true. Otherwise, it
   * sets the scope default flag to true.
   *
   * @param categoryOfLaw The category of law.
   * @param matterType The type of the matter.
   * @param proceedingCode The code of the proceeding.
   * @param levelOfService The level of service.
   * @param applicationType The type of the application.
   * @return A Mono of ScopeLimitationDetails containing the default scope limitation details.
   */
  public Mono<ScopeLimitationDetails> getDefaultScopeLimitation(
      final String categoryOfLaw,
      final String matterType,
      final String proceedingCode,
      final String levelOfService,
      final String applicationType) {

    final uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
        new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
            .categoryOfLaw(categoryOfLaw)
            .matterType(matterType)
            .proceedingCode(proceedingCode)
            .levelOfService(levelOfService);

    // Could be possible to amend this if app type is SUBDP,
    // it could include both the emergency and non-emergency scope limitations by default
    // left as is per PUI code.
    if (EMERGENCY_APPLICATION_TYPE_CODES.contains(applicationType)
        || APP_TYPE_SUBSTANTIVE_DEVOLVED_POWERS.equals(applicationType)) {
      criteria.emergency(true);
      criteria.emergencyScopeDefault(true);
    } else {
      criteria.scopeDefault(true);
    }

    return lookupService.getScopeLimitationDetails(criteria);
  }

  /**
   * Calculates the maximum cost limitation for a proceeding.
   *
   * @param categoryOfLaw The category of law.
   * @param matterType The type of the matter.
   * @param proceedingCode The code of the proceeding.
   * @param levelOfService The level of service.
   * @param applicationType The type of the application.
   * @param scopeLimitations The list of scope limitations.
   * @return The maximum cost limitation for the proceeding.
   */
  public BigDecimal getProceedingCostLimitation(
      final String categoryOfLaw,
      final String matterType,
      final String proceedingCode,
      final String levelOfService,
      final String applicationType,
      final List<ScopeLimitationDetail> scopeLimitations) {

    BigDecimal maxValue = BigDecimal.valueOf(0);
    final List<Float> costLimitations = new ArrayList<>();

    for (final ScopeLimitationDetail scopeLimitation : scopeLimitations) {
      final uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
          new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
              .categoryOfLaw(categoryOfLaw)
              .matterType(matterType)
              .proceedingCode(proceedingCode)
              .levelOfService(levelOfService)
              .scopeLimitations(scopeLimitation.getScopeLimitation().getId());

      if (EMERGENCY_APPLICATION_TYPE_CODES.contains(applicationType)) {
        criteria.emergency(true);
      }

      Optional.ofNullable(lookupService.getScopeLimitationDetails(criteria).block())
          .orElseThrow(
              () -> new CaabApplicationException("Failed to retrieve scope limitiation details"))
          .getContent()
          .stream()
          .findFirst()
          .map(uk.gov.laa.ccms.data.model.ScopeLimitationDetail::getCostLimitation)
          .ifPresent(costLimitation -> costLimitations.add(costLimitation.floatValue()));
    }

    if (!costLimitations.isEmpty()) {
      maxValue = BigDecimal.valueOf(costLimitations.stream().max(Float::compareTo).orElse(null));
    }

    return maxValue;
  }

  /**
   * Determines the proceeding stage based on various parameters.
   *
   * @param categoryOfLaw The category of law.
   * @param matterType The type of the matter.
   * @param proceedingCode The code of the proceeding.
   * @param levelOfService The level of service.
   * @param scopeLimitations The list of scope limitations.
   * @param isAmendment Flag indicating if it's an amendment.
   * @return The proceeding stage as an Integer.
   */
  public Integer getProceedingStage(
      final String categoryOfLaw,
      final String matterType,
      final String proceedingCode,
      final String levelOfService,
      final List<ScopeLimitationDetail> scopeLimitations,
      final boolean isAmendment) {

    // String existingStage = null;
    // todo - see GetDefaultCostLimitations in pui
    //    if (isAmendment) {
    //
    //      // for (ProceedingDetail caseProceeding : myCase.getProceedings()) {
    //      //   if (caseProceeding.getEbsId().equalsIgnoreCase(proceeding.getEbsId())) {
    //      //     existingStage = caseProceeding.getStage();
    //      //   }
    //      // }
    //      // see - getAmendmentProceedingStage
    //    }

    final List<List<Integer>> allStages = new ArrayList<>();
    final List<Integer> minStageList = new ArrayList<>();
    for (final ScopeLimitationDetail scopeLimitation : scopeLimitations) {
      final uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
          new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
              .categoryOfLaw(categoryOfLaw)
              .matterType(matterType)
              .proceedingCode(proceedingCode)
              .levelOfService(levelOfService)
              .scopeLimitations(scopeLimitation.getScopeLimitation().getId());

      final List<Integer> stageList =
          Optional.ofNullable(lookupService.getScopeLimitationDetails(criteria).block())
              .orElseThrow(
                  () -> new CaabApplicationException("Failed to retrieve scope limitation details"))
              .getContent()
              .stream()
              .map(uk.gov.laa.ccms.data.model.ScopeLimitationDetail::getStage)
              .toList();

      allStages.add(stageList);
      minStageList.add(getMinValue(stageList));

      // common Stages stuff
      final List<Integer> commonStages = getCommonStages(allStages);
      if (!commonStages.isEmpty()) {
        return getMinValue(commonStages);
      }
    }

    return getMinValue(minStageList);
  }

  /**
   * Finds the common stages across all scope limitations.
   *
   * @param allStages A list of lists, where each inner list represents the stages of a scope
   *     limitation.
   * @return A list of common stages across all scope limitations.
   */
  private List<Integer> getCommonStages(final List<List<Integer>> allStages) {
    return allStages.getFirst().stream()
        .filter(
            stage -> allStages.stream().allMatch(scopeLimStages -> scopeLimStages.contains(stage)))
        .collect(Collectors.toList());
  }

  /**
   * Finds the minimum value in a collection of integers.
   *
   * @param values A collection of integer values.
   * @return The minimum integer value in the collection. Returns null if the collection is empty.
   */
  private Integer getMinValue(final Collection<Integer> values) {
    return values.stream().min(Integer::compareTo).orElse(null);
  }

  /**
   * Updates the lead proceeding for a specific application. This method communicates with the CAAB
   * API client to update the lead proceeding.
   *
   * @param applicationId The id of the application for which the lead proceeding should be updated.
   * @param newLeadProceedingId The id of the new lead proceeding.
   * @param user The user performing the operation, identified by {@code UserDetail}.
   */
  public void makeLeadProceeding(
      final String applicationId, final Integer newLeadProceedingId, final UserDetail user) {

    final List<ProceedingDetail> proceedings = caabApiClient.getProceedings(applicationId).block();

    if (proceedings == null) {
      throw new CaabApplicationException(
          "No proceedings found for applicationId: " + applicationId);
    }

    // Find and update the current lead proceeding if it exists
    proceedings.stream()
        .filter(ProceedingDetail::getLeadProceedingInd)
        .findFirst()
        .ifPresent(
            proceeding -> {
              proceeding.setLeadProceedingInd(false);
              caabApiClient
                  .updateProceeding(proceeding.getId(), proceeding, user.getLoginId())
                  .block();
            });

    // Set the new lead proceeding
    final ProceedingDetail newLeadProceeding =
        proceedings.stream()
            .filter(proceeding -> proceeding.getId().equals(newLeadProceedingId))
            .findFirst()
            .orElseThrow(
                () ->
                    new CaabApplicationException(
                        "Error: New lead proceeding not found with id: " + newLeadProceedingId));

    newLeadProceeding.setLeadProceedingInd(true);
    final Mono<Void> updateProceedingMono =
        caabApiClient.updateProceeding(newLeadProceedingId, newLeadProceeding, user.getLoginId());

    // patch lead proceeding changed
    final ApplicationDetail patch =
        new ApplicationDetail().leadProceedingChanged(true).meritsReassessmentRequired(true);

    final Mono<Void> patchApplicationMono = patchApplication(applicationId, patch, user);
    Mono.zip(updateProceedingMono, patchApplicationMono).block();
  }

  /**
   * Removes a linked case from a primary case. This method communicates with the CAAB API client to
   * un-link a case identified by {@code linkedCaseId} from a primary case identified by {@code id}.
   *
   * @param linkedCaseId The ID of the linked case to be removed.
   * @param user The user performing the operation, identified by {@code UserDetail}.
   */
  public void removeLinkedCase(final String linkedCaseId, final UserDetail user) {
    caabApiClient.removeLinkedCase(linkedCaseId, user.getLoginId()).block();
  }

  /**
   * Updates a specific linked case with new data. This method maps the provided {@code data} to a
   * {@code LinkedCaseDetail} object and updates the linked case identified by {@code linkedCaseId}
   * in relation to the primary case identified by {@code id}.
   *
   * @param linkedCaseId The ID of the linked case to be updated.
   * @param data The new data for the linked case, encapsulated in {@code
   *     LinkedCaseResultRowDisplay}.
   * @param user The user performing the update, identified by {@code UserDetail}.
   */
  public void updateLinkedCase(
      final String linkedCaseId, final LinkedCaseResultRowDisplay data, final UserDetail user) {

    final LinkedCaseDetail linkedCase = resultDisplayMapper.toLinkedCase(data);
    caabApiClient.updateLinkedCase(linkedCaseId, linkedCase, user.getLoginId()).block();
  }

  /**
   * Adds a linked case to an application.
   *
   * @param applicationId The ID of the application to link the case to.
   * @param data The display data of the linked case.
   * @param user The user performing the operation.
   */
  public void addLinkedCase(
      final String applicationId, final LinkedCaseResultRowDisplay data, final UserDetail user) {

    final LinkedCaseDetail linkedCase = resultDisplayMapper.toLinkedCase(data);
    caabApiClient.addLinkedCase(applicationId, linkedCase, user.getLoginId()).block();
  }

  /**
   * Patches an application's correspondence address in the CAAB's Transient Data Store.
   *
   * @param id the ID associated with the application
   * @param addressFormData the details of the Application to amend
   * @param user the related User.
   */
  public void updateCorrespondenceAddress(
      final String id, final AddressFormData addressFormData, final UserDetail user) {

    final AddressDetail correspondenceAddress = addressFormDataMapper.toAddress(addressFormData);

    caabApiClient
        .putApplication(
            id, user.getLoginId(), correspondenceAddress, UPDATE_APPLICATION_CORRESPONDENCE_ADDRESS)
        .block();
  }

  /**
   * Patches an application's application type in the CAAB's Transient Data Store.
   *
   * @param id the ID associated with the application
   * @param applicationFormData the details of the Application to amend
   * @param user the related User.
   */
  public void updateApplicationType(
      final String id, final ApplicationFormData applicationFormData, final UserDetail user)
      throws ParseException {

    final ApplicationType applicationType =
        new ApplicationTypeBuilder()
            .applicationType(
                applicationFormData.getApplicationTypeCategory(),
                applicationFormData.isDelegatedFunctions())
            .devolvedPowers(
                applicationFormData.isDelegatedFunctions(),
                applicationFormData.getDelegatedFunctionUsedDate())
            .devolvedPowersContractFlag(applicationFormData.getDevolvedPowersContractFlag())
            .build();

    caabApiClient
        .putApplication(id, user.getLoginId(), applicationType, UPDATE_APPLICATION_APPLICATION_TYPE)
        .block();
  }

  /**
   * Patches an application's provider details in the CAAB's Transient Data Store.
   *
   * @param id the ID associated with the application
   * @param applicationFormData the details of the Application to amend
   * @param user the related User.
   */
  public void updateProviderDetails(
      final String id, final ApplicationFormData applicationFormData, final UserDetail user) {

    final BaseProvider provider =
        Optional.ofNullable(user.getProvider())
            .orElseThrow(() -> new CaabApplicationException("Error retrieving provider"));

    final Tuple2<List<ContactDetail>, List<ContactDetail>> lists =
        Mono.zip(
                providerService.getOfficeFeeEarners(
                    provider.getId(), applicationFormData.getOfficeId()),
                providerService.getContacts(provider.getId()))
            .block();

    final ContactDetail feeEarner =
        findContact(lists.getT1(), applicationFormData.getFeeEarnerId());

    final ContactDetail supervisor =
        findContact(lists.getT1(), applicationFormData.getSupervisorId());

    final ContactDetail contactName =
        lists.getT2().stream()
            .filter(
                contactDetail ->
                    contactDetail.getId().toString().equals(applicationFormData.getContactNameId()))
            .findFirst()
            .orElseThrow(() -> new CaabApplicationException("Error retrieving contact name"));

    final ApplicationProviderDetails providerDetails =
        new ApplicationProviderDetails()
            .provider(new IntDisplayValue().id(provider.getId()).displayValue(provider.getName()))
            .office(
                new IntDisplayValue()
                    .id(applicationFormData.getOfficeId())
                    .displayValue(applicationFormData.getOfficeName()))
            .feeEarner(
                feeEarner != null
                    ? new StringDisplayValue()
                        .id(feeEarner.getId().toString())
                        .displayValue(feeEarner.getName())
                    : null)
            .supervisor(
                supervisor != null
                    ? new StringDisplayValue()
                        .id(supervisor.getId().toString())
                        .displayValue(supervisor.getName())
                    : null)
            .providerContact(
                new StringDisplayValue()
                    .id(contactName.getId().toString())
                    .displayValue(contactName.getName()))
            .providerCaseReference(applicationFormData.getProviderCaseReference());

    caabApiClient
        .putApplication(id, user.getLoginId(), providerDetails, UPDATE_APPLICATION_PROVIDER_DETAILS)
        .block();
  }

  private static ContactDetail findContact(final List<ContactDetail> contacts, final Integer id) {
    return id == null
        ? null
        : contacts.stream().filter(contact -> id.equals(contact.getId())).findFirst().orElse(null);
  }

  /**
   * Fetches the opponents associated with a specific application id. This method communicates with
   * the CAAB API client to fetch the proceedings and transforms them into a {@code
   * AbstractOpponentFormData} format.
   *
   * @param applicationId The id of the application for which opponents should be retrieved.
   * @return List of AbstractOpponentFormData.
   */
  public List<AbstractOpponentFormData> getOpponents(final String applicationId) {
    // Get the list of opponents for the application.
    final List<OpponentDetail> opponentList =
        caabApiClient
            .getOpponents(applicationId)
            .blockOptional()
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve opponents"));

    // Transform the opponents to the form data model.
    return buildOpponentFormData(opponentList);
  }

  /**
   * Add a new OpponentDetail to an application based on the supplied form data.
   *
   * @param applicationId - the id of the application.
   * @param opponentFormData - the opponent form data.
   * @param userDetail - the user related user.
   */
  public void addOpponent(
      final String applicationId,
      final AbstractOpponentFormData opponentFormData,
      final UserDetail userDetail) {

    final OpponentDetail opponent = opponentMapper.toOpponent(opponentFormData);

    // Set the remaining flags on the opponent based on the application state.
    final ApplicationDetail application =
        Optional.ofNullable(this.getApplication(applicationId).block())
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve application"));

    opponent.setAppMode(application.getAppMode());
    opponent.setAmendment(application.getAmendment());
    opponent.setDeleteInd(true);

    caabApiClient.addOpponent(applicationId, opponent, userDetail.getLoginId()).block();
  }

  /**
   * Checks whether a shared organisation opponent is already attached to the application.
   *
   * @param applicationId the application id.
   * @param partyId the external organisation party id.
   * @return true when the organisation is already an opponent.
   */
  public boolean hasSharedOrganisationOpponent(final String applicationId, final String partyId) {
    if (!StringUtils.hasText(applicationId) || !StringUtils.hasText(partyId)) {
      return false;
    }

    final List<OpponentDetail> opponentList =
        caabApiClient
            .getOpponents(applicationId)
            .blockOptional()
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve opponents"));

    return opponentList.stream()
        .filter(OpponentUtil::isOrganisation)
        .filter(opponent -> Boolean.TRUE.equals(opponent.getSharedInd()))
        .anyMatch(
            opponent ->
                partyId.equals(opponent.getPartyId()) || partyId.equals(opponent.getEbsId()));
  }

  /**
   * Build an AbstractOpponentFormData for each of the provided OpponentDetails, preserving their
   * order. The countries lookup is fetched once for the whole list rather than per opponent.
   *
   * @param opponents - the opponents
   * @return AbstractOpponentFormData for each OpponentDetail
   */
  protected List<AbstractOpponentFormData> buildOpponentFormData(
      final List<OpponentDetail> opponents) {

    final List<CommonLookupValueDetail> countries = getCountriesLookup();

    return opponents.stream().map(opponent -> buildOpponentFormData(opponent, countries)).toList();
  }

  /**
   * Build an AbstractOpponentFormData for the provided OpponentDetail. Codes will be translated to
   * their display value depending on the type of opponent.
   *
   * @param opponent - the opponent
   * @return AbstractOpponentFormData for the OpponentDetail
   */
  protected AbstractOpponentFormData buildOpponentFormData(final OpponentDetail opponent) {
    return buildOpponentFormData(opponent, getCountriesLookup());
  }

  private List<CommonLookupValueDetail> getCountriesLookup() {
    return lookupService
        .getCountries()
        .blockOptional()
        .map(CommonLookupDetail::getContent)
        .orElse(Collections.emptyList());
  }

  /**
   * Build an AbstractOpponentFormData for the provided OpponentDetail, resolving its country code
   * against an already fetched countries lookup.
   *
   * @param opponent - the opponent
   * @param countries - the countries lookup
   * @return AbstractOpponentFormData for the OpponentDetail
   */
  private AbstractOpponentFormData buildOpponentFormData(
      final OpponentDetail opponent, final List<CommonLookupValueDetail> countries) {

    final boolean isOrganisation = OpponentUtil.isOrganisation(opponent);
    final boolean isEditable =
        isOrganisation || OPPONENT_TYPE_INDIVIDUAL.equals(opponent.getType());

    // Look up the organisation type display value, if this is an organisation
    final Mono<Optional<CommonLookupValueDetail>> organisationTypeLookupMono =
        isOrganisation
            ? lookupService.getCommonValue(
                COMMON_VALUE_ORGANISATION_TYPES, opponent.getOrganisationType())
            : Mono.just(Optional.empty());

    // Look up the relationship to case display value depending on opponent type.
    final Mono<Optional<RelationshipToCaseLookupValueDetail>> relationshipToCaseMono =
        isOrganisation
            ? lookupService.getOrganisationToCaseRelationship(opponent.getRelationshipToCase())
            : lookupService.getPersonToCaseRelationship(opponent.getRelationshipToCase());

    // Lookup the relationship to client title display values.
    final Mono<Optional<CommonLookupValueDetail>> relationshipToCommonLookupMono =
        lookupService.getCommonValue(
            COMMON_VALUE_RELATIONSHIP_TO_CLIENT, opponent.getRelationshipToClient());

    // Lookup the opponents title display values.
    final Mono<Optional<CommonLookupValueDetail>> titleCommonLookupMono =
        lookupService.getCommonValue(COMMON_VALUE_CONTACT_TITLE, opponent.getTitle());

    final Tuple4<
            Optional<CommonLookupValueDetail>,
            Optional<RelationshipToCaseLookupValueDetail>,
            Optional<CommonLookupValueDetail>,
            Optional<CommonLookupValueDetail>>
        combinedResult =
            Mono.zip(
                    organisationTypeLookupMono,
                    relationshipToCaseMono,
                    relationshipToCommonLookupMono,
                    titleCommonLookupMono)
                .blockOptional()
                .orElseThrow(() -> new CaabApplicationException("Failed to retrieve lookup data"));

    final String organisationTypeDisplayValue =
        combinedResult
            .getT1()
            .map(CommonLookupValueDetail::getDescription)
            .orElse(isOrganisation ? opponent.getOrganisationType() : null);

    final String relationshipToCaseDisplayValue =
        combinedResult
            .getT2()
            .map(RelationshipToCaseLookupValueDetail::getDescription)
            .orElse(opponent.getRelationshipToCase());

    final String relationshipToClientDisplayValue =
        combinedResult
            .getT3()
            .map(CommonLookupValueDetail::getDescription)
            .orElse(opponent.getRelationshipToClient());

    final CommonLookupValueDetail titleDisplayValue =
        combinedResult
            .getT4()
            .orElse(
                new CommonLookupValueDetail()
                    .code(opponent.getTitle())
                    .description(opponent.getTitle()));

    // Resolve the country display value against the already fetched countries lookup.
    final String countryCode =
        Optional.ofNullable(opponent.getAddress()).map(AddressDetail::getCountry).orElse(null);

    final String countryDisplayValue =
        StringUtils.hasText(countryCode)
            ? countries.stream()
                .filter(Objects::nonNull)
                .filter(country -> countryCode.equals(country.getCode()))
                .map(CommonLookupValueDetail::getDescription)
                .findFirst()
                .orElse(countryCode)
            : countryCode;

    // Build a name for the opponent depending on the opponent type.
    final String partyName = getPartyName(opponent, titleDisplayValue);

    return opponentMapper.toOpponentFormData(
        opponent,
        partyName,
        organisationTypeDisplayValue,
        relationshipToCaseDisplayValue,
        relationshipToClientDisplayValue,
        countryDisplayValue,
        isEditable);
  }

  /**
   * Prepares the proceeding summary for a specific application.
   *
   * @param id The ID of the application.
   * @param application The application details.
   * @param isAmendment Whether the application is an amendment.
   * @param user The user performing the operation.
   */
  public void prepareProceedingSummary(
      final String id,
      final ApplicationDetail application,
      final boolean isAmendment,
      final UserDetail user) {

    setCostLimitations(application, isAmendment);

    if (Boolean.FALSE.equals(isAmendment)
        && application.getCosts().getRequestedCostLimitation() == null) {
      application
          .getCosts()
          .setRequestedCostLimitation(application.getCosts().getDefaultCostLimitation());
    }

    caabApiClient.updateCostStructure(id, application.getCosts(), user.getLoginId()).block();
  }

  /**
   * Determines whether the given proceeding can be updated.
   *
   * @param caseContext the case context
   * @param editProceedingAllowed boolean representing whether the proceeding is editable
   * @param proceeding the draft proceeding
   * @param originalProceedingLookup the original proceeding lookup
   * @return true if the proceeding can be updated, false otherwise
   */
  public boolean isUpdateProceedingAllowed(
      final CaseContext caseContext,
      final boolean editProceedingAllowed,
      final ProceedingDetail proceeding,
      final Map<Integer, ProceedingDetail> originalProceedingLookup) {

    if (caseContext.isApplication()) {
      return true;
    } else {
      ProceedingDetail originalProceeding = originalProceedingLookup.get(proceeding.getId());
      ProceedingOutcomeDetail outcome =
          originalProceeding == null ? null : originalProceeding.getOutcome();

      return editProceedingAllowed
          && (originalProceeding == null
              || originalProceeding
                      .getAvailableFunctions()
                      .contains(UserRole.UPDATE_PROCEEDING.getCode())
                  && (outcome == null || outcome.getId() == null));
    }
  }

  /**
   * Constructs a map of draft proceeding ids and a boolean representing whether they can be
   * deleted.
   *
   * @param caseContext the case context
   * @param editProceedingAllowed boolean representing whether the proceeding is editable
   * @param proceedings the list of draft proceedings
   * @param originalProceedingLookup the original proceeding lookup
   * @return a map of draft proceeding ids and a boolean representing whether they can be deleted
   */
  public Map<Integer, Boolean> getDeleteProceedingAllowedLookup(
      final CaseContext caseContext,
      final boolean editProceedingAllowed,
      final List<ProceedingDetail> proceedings,
      final Map<Integer, ProceedingDetail> originalProceedingLookup) {
    return proceedings.stream()
        .map(
            proceeding ->
                new AbstractMap.SimpleEntry<>(
                    proceeding.getId(),
                    isDeleteProceedingAllowed(
                        caseContext, editProceedingAllowed, proceeding, originalProceedingLookup)))
        .collect(HashMap::new, (m, v) -> m.put(v.getKey(), v.getValue()), HashMap::putAll);
  }

  private boolean isDeleteProceedingAllowed(
      final CaseContext caseContext,
      final boolean editProceedingAllowed,
      final ProceedingDetail proceeding,
      final Map<Integer, ProceedingDetail> originalProceedingLookup) {
    // Is currently the lead proceeding
    if (Boolean.TRUE.equals(proceeding.getLeadProceedingInd())) {
      return false;
    }

    // Is an application (all proceedings are drafts)
    if (caseContext.isApplication()) {
      return true;
    }

    // Editing proceedings is not allowed (category of law is invalid)
    if (!editProceedingAllowed) {
      return false;
    }

    ProceedingDetail originalProceeding = originalProceedingLookup.get(proceeding.getId());

    // Newly added proceeding
    if (originalProceeding == null) {
      return true;
    }

    ProceedingOutcomeDetail outcome = originalProceeding.getOutcome();
    return originalProceeding.getAvailableFunctions().contains(UserRole.DELETE_PROCEEDING.getCode())
        && (outcome == null || outcome.getId() == null);
  }

  /**
   * Constructs a map of prior authorities ids and a boolean representing whether they can be
   * deleted.
   *
   * @param priorAuthorities the list of prior authorities
   * @return a map of prior authorities ids and a boolean representing whether they can be deleted.
   */
  public Map<Integer, Boolean> getDeletePriorAuthorityAllowedLookup(
      final List<PriorAuthorityDetail> priorAuthorities) {
    return priorAuthorities.stream()
        .map(
            priorAuthority ->
                new AbstractMap.SimpleEntry<>(
                    priorAuthority.getId(), isDeletePriorAuthorityAllowed(priorAuthority)))
        .collect(HashMap::new, (m, v) -> m.put(v.getKey(), v.getValue()), HashMap::putAll);
  }

  private boolean isDeletePriorAuthorityAllowed(final PriorAuthorityDetail priorAuthority) {
    return !PRIOR_AUTHORITY_STATUS_GRANT.equals(priorAuthority.getStatus());
  }

  /**
   * Constructs a map of draft proceeding ids and the corresponding original proceeding object, if
   * it exists.
   *
   * @param proceedings the list of draft proceedings
   * @param ebsCase the case from EBS
   * @return a map of draft proceeding ids and corresponding original proceeding object
   */
  public Map<Integer, ProceedingDetail> getOriginalProceedingLookup(
      final List<ProceedingDetail> proceedings, final ApplicationDetail ebsCase) {
    return proceedings.stream()
        .map(
            proceeding ->
                new AbstractMap.SimpleEntry<>(
                    proceeding.getId(), getOriginalProceeding(proceeding.getEbsId(), ebsCase)))
        .collect(HashMap::new, (m, v) -> m.put(v.getKey(), v.getValue()), HashMap::putAll);
  }

  private ProceedingDetail getOriginalProceeding(
      final String ebsId, final ApplicationDetail ebsCase) {
    if (ebsCase == null || ebsId == null) {
      return null;
    }
    return ebsCase.getProceedings().stream()
        .filter(proceeding -> ebsId.equals(proceeding.getEbsId()))
        .findFirst()
        .orElse(null);
  }

  private void setCostLimitations(final ApplicationDetail application, boolean isAmendment) {
    BigDecimal defaultCostLimitation = new BigDecimal("0.00");

    // Tolerate a costs-null draft (e.g. a quick amendment orphaned by a skipped cleanup).
    if (application.getCosts() == null) {
      application.setCosts(new CostStructureDetail());
    }

    final BigDecimal currentDefault = application.getCosts().getDefaultCostLimitation();
    final BigDecimal currentRequested = application.getCosts().getRequestedCostLimitation();

    final boolean costManuallyChanged =
        currentDefault != null
            && currentRequested != null
            && currentDefault.compareTo(currentRequested) != 0;
    final List<ProceedingDetail> proceedings =
        application.getProceedings() != null ? application.getProceedings() : List.of();
    for (final ProceedingDetail proceeding : proceedings) {
      if (proceeding.getCostLimitation() != null
          && defaultCostLimitation.compareTo(proceeding.getCostLimitation()) < 0) {
        defaultCostLimitation = proceeding.getCostLimitation();
      }
    }

    if (defaultCostLimitation.compareTo(BigDecimal.ZERO) == 0) {
      if (application.getCosts().getGrantedCostLimitation() != null
          && application.getCosts().getGrantedCostLimitation().compareTo(BigDecimal.ZERO) > 0) {
        defaultCostLimitation = application.getCosts().getGrantedCostLimitation();
      } else if (application.getCosts().getRequestedCostLimitation() != null
          && application.getCosts().getRequestedCostLimitation().compareTo(BigDecimal.ZERO) > 0) {
        defaultCostLimitation = application.getCosts().getRequestedCostLimitation();
      }
    }

    if (defaultCostLimitation.scale() < 2) {
      defaultCostLimitation = defaultCostLimitation.setScale(2, RoundingMode.HALF_UP);
    }

    application.getCosts().setDefaultCostLimitation(defaultCostLimitation);

    if (application.getCosts().getRequestedCostLimitation() != null
        && !isAmendment
        && !costManuallyChanged) {
      application.getCosts().setRequestedCostLimitation(defaultCostLimitation);
    } else if (application.getCosts().getRequestedCostLimitation() == null) {
      application.getCosts().setRequestedCostLimitation(defaultCostLimitation);
    }
  }

  /**
   * Computes and applies the default cost limitation (derived from the proceedings) onto the
   * application's costs, so the OPA prepop has it when the TDS draft does not.
   *
   * @param application the application to update
   */
  public void applyCostLimitations(final ApplicationDetail application) {
    if (application != null && application.getCosts() != null) {
      setCostLimitations(application, Boolean.TRUE.equals(application.getAmendment()));
    }
  }

  /**
   * Enriches an amendment draft's devolved-powers details that the TDS draft does not carry - the
   * delegated-functions date from the EBS case and the contract flag from the provider's contracts
   * - so the merits prepop has them.
   *
   * @param application the (draft) application to enrich
   * @param user the user, used for the EBS case lookup
   */
  public void enrichDevolvedPowersFromEbs(
      final ApplicationDetail application, final UserDetail user) {
    if (application == null
        || application.getApplicationType() == null
        || application.getCaseReferenceNumber() == null
        || user == null
        || user.getProvider() == null
        || user.getProvider().getId() == null) {
      return;
    }
    final ApplicationType appType = application.getApplicationType();

    // Copy only the delegated-functions date from EBS when the draft lacks it (preserving any
    // existing draft value); the contract flag is set from provider details below.
    if (appType.getDevolvedPowers() == null || appType.getDevolvedPowers().getDateUsed() == null) {
      final ApplicationDetail ebsCase =
          getCase(
              application.getCaseReferenceNumber(),
              user.getProvider().getId().longValue(),
              user.getLoginId());
      final DevolvedPowersDetail ebsDevolvedPowers =
          ebsCase != null && ebsCase.getApplicationType() != null
              ? ebsCase.getApplicationType().getDevolvedPowers()
              : null;
      if (ebsDevolvedPowers != null && ebsDevolvedPowers.getDateUsed() != null) {
        if (appType.getDevolvedPowers() == null) {
          appType.setDevolvedPowers(new DevolvedPowersDetail());
        }
        appType.getDevolvedPowers().setDateUsed(ebsDevolvedPowers.getDateUsed());
      }
    }

    // The contract flag is provider contract data (not case data); the rulebase needs it known even
    // for a no-delegated-functions case, so source it from the provider's contract details.
    if (appType.getDevolvedPowers() == null) {
      appType.setDevolvedPowers(new DevolvedPowersDetail());
    }
    if (!StringUtils.hasText(appType.getDevolvedPowers().getContractFlag())) {
      appType.getDevolvedPowers().setContractFlag(getContractualDevolvedPowers(application, user));
    }
  }

  /**
   * Resolves the provider's contractual devolved-powers flag for the application's category of law
   * from the provider contract details. Defaults to {@code "No"} when no matching contract (or no
   * contract data) is found, so the value is always known for the merits rulebase.
   *
   * @param application the application (provides category of law + office)
   * @param user the user (provides login id and user type)
   * @return the contractual devolved-powers flag, never blank
   */
  private String getContractualDevolvedPowers(
      final ApplicationDetail application, final UserDetail user) {
    final String categoryOfLawId =
        application.getCategoryOfLaw() != null ? application.getCategoryOfLaw().getId() : null;
    final ApplicationProviderDetails providerDetails = application.getProviderDetails();
    if (categoryOfLawId == null
        || providerDetails == null
        || providerDetails.getProvider() == null
        || providerDetails.getOffice() == null) {
      return "No";
    }
    return soaApiClient
        .getContractDetails(
            providerDetails.getProvider().getId(),
            providerDetails.getOffice().getId(),
            user.getLoginId(),
            user.getUserType())
        .blockOptional()
        .map(ContractDetails::getContracts)
        .map(
            contracts ->
                contracts.stream()
                    .filter(contract -> categoryOfLawId.equals(contract.getCategoryofLaw()))
                    .map(ContractDetail::getContractualDevolvedPowers)
                    .findFirst()
                    .orElse("No"))
        .orElse("No");
  }

  /**
   * Retrieves details for a given prior authority type.
   *
   * @param priorAuthorityType the type of the prior authority to retrieve details for.
   * @return the detail of the specified prior authority type or null if not found.
   */
  public PriorAuthorityTypeDetail getPriorAuthorityTypeDetail(final String priorAuthorityType) {
    return lookupService
        .getPriorAuthorityTypes(priorAuthorityType, null)
        .blockOptional()
        .orElseThrow(() -> new CaabApplicationException("Failed to retrieve PriorAuthority"))
        .getContent()
        .stream()
        .findFirst()
        .orElse(null);
  }

  /**
   * Adds a proceeding associated to a specific application.
   *
   * @param applicationId the ID of the application to which the proceeding is added
   * @param proceeding the proceeding to add
   * @param user the user details initiating the action
   */
  public void addProceeding(
      final String applicationId, final ProceedingDetail proceeding, final UserDetail user) {
    caabApiClient.addProceeding(applicationId, proceeding, user.getLoginId()).block();

    // amend application if the proceeding is a lead proceeding
    if (Boolean.TRUE.equals(proceeding.getLeadProceedingInd())) {
      final ApplicationDetail patch = new ApplicationDetail().leadProceedingChanged(true);
      patchApplication(applicationId, patch, user).block();
    }
  }

  /**
   * Updates a specified proceeding.
   *
   * @param proceeding the proceeding to update
   * @param user the user details initiating the update
   */
  public void updateProceeding(final ProceedingDetail proceeding, final UserDetail user) {
    caabApiClient.updateProceeding(proceeding.getId(), proceeding, user.getLoginId()).block();
  }

  /**
   * Deletes a specified proceeding.
   *
   * @param proceedingId the ID of the proceeding to delete
   * @param user the user details initiating the deletion
   */
  public void deleteProceeding(
      final String applicationId, final Integer proceedingId, final UserDetail user) {

    final Mono<Void> deleteProceedingMono =
        caabApiClient.deleteProceeding(proceedingId, user.getLoginId());

    // when a proceeding is deleted, merits reassessment required flag should be set to true
    final ApplicationDetail patch = new ApplicationDetail().meritsReassessmentRequired(true);

    final Mono<Void> patchApplicationMono = patchApplication(applicationId, patch, user);
    Mono.zip(deleteProceedingMono, patchApplicationMono).block();
  }

  /**
   * Retrieves scope limitations for a specified proceeding.
   *
   * @param proceedingId the ID of the proceeding
   * @return List of scope limitations associated with the proceeding
   */
  public List<ScopeLimitationDetail> getScopeLimitations(final Integer proceedingId) {
    return caabApiClient.getScopeLimitations(proceedingId).block();
  }

  /**
   * Retrieves scope limitations for a specified proceeding and patches EBS reference-only fields.
   *
   * @param application the application containing category and application type context
   * @param proceeding the proceeding containing matter type, proceeding type and level of service
   * @return List of scope limitations associated with the proceeding
   */
  public List<ScopeLimitationDetail> getScopeLimitations(
      final ApplicationDetail application, final ProceedingDetail proceeding) {
    final List<ScopeLimitationDetail> scopeLimitations = getScopeLimitations(proceeding.getId());
    patchScopeLimitationNonDefaultWordingRequirement(application, proceeding, scopeLimitations);
    return scopeLimitations;
  }

  private void patchScopeLimitationNonDefaultWordingRequirement(
      final ApplicationDetail application,
      final ProceedingDetail proceeding,
      final List<ScopeLimitationDetail> scopeLimitations) {
    Optional.ofNullable(scopeLimitations).orElseGet(Collections::emptyList).stream()
        .filter(scopeLimitation -> scopeLimitation.getScopeLimitation() != null)
        .filter(scopeLimitation -> scopeLimitation.getScopeLimitation().getId() != null)
        .forEach(
            scopeLimitation ->
                scopeLimitation.setNonDefaultWordingReqd(
                    getNonDefaultWordingRequired(application, proceeding, scopeLimitation)));
  }

  private Boolean getNonDefaultWordingRequired(
      final ApplicationDetail application,
      final ProceedingDetail proceeding,
      final ScopeLimitationDetail scopeLimitation) {
    final uk.gov.laa.ccms.data.model.ScopeLimitationDetail criteria =
        new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
            .categoryOfLaw(application.getCategoryOfLaw().getId())
            .matterType(proceeding.getMatterType().getId())
            .proceedingCode(proceeding.getProceedingType().getId())
            .levelOfService(proceeding.getLevelOfService().getId())
            .scopeLimitations(scopeLimitation.getScopeLimitation().getId());

    if (EMERGENCY_APPLICATION_TYPE_CODES.contains(application.getApplicationType().getId())) {
      criteria.emergency(true);
    }

    return Optional.ofNullable(lookupService.getScopeLimitationDetails(criteria).block())
        .map(ScopeLimitationDetails::getContent)
        .orElseGet(Collections::emptyList)
        .stream()
        .findFirst()
        .map(uk.gov.laa.ccms.data.model.ScopeLimitationDetail::getNonStandardWordingRequired)
        .orElse(Boolean.FALSE);
  }

  /**
   * Updates the cost structure for a specified application.
   *
   * @param applicationId the ID of the application to update
   * @param costStructure the new cost structure details
   * @param user the user details initiating the update
   */
  public void updateCostStructure(
      final String applicationId, final CostStructureDetail costStructure, final UserDetail user) {
    caabApiClient.updateCostStructure(applicationId, costStructure, user.getLoginId()).block();
  }

  /**
   * Adds a priorAuthority associated to a specific application.
   *
   * @param applicationId the ID of the application to which the priorAuthority is added
   * @param priorAuthority the priorAuthority to add
   * @param user the user details initiating the action
   */
  public void addPriorAuthority(
      final String applicationId,
      final PriorAuthorityDetail priorAuthority,
      final UserDetail user) {
    caabApiClient.addPriorAuthority(applicationId, priorAuthority, user.getLoginId()).block();
  }

  /**
   * Updates a specified priorAuthority.
   *
   * @param priorAuthority the priorAuthority to update
   * @param user the user details initiating the update
   */
  public void updatePriorAuthority(
      final PriorAuthorityDetail priorAuthority, final UserDetail user) {
    caabApiClient
        .updatePriorAuthority(priorAuthority.getId(), priorAuthority, user.getLoginId())
        .block();
  }

  /**
   * Deletes a specified priorAuthority.
   *
   * @param priorAuthorityId the ID of the priorAuthority to delete
   * @param user the user details initiating the deletion
   */
  public void deletePriorAuthority(final Integer priorAuthorityId, final UserDetail user) {
    caabApiClient.deletePriorAuthority(priorAuthorityId, user.getLoginId()).block();
  }

  /**
   * Creates a new case using the provided user, application, assessments, and evidence documents.
   *
   * @param user the user creating the case
   * @param application the application details for the case
   * @param meansAssessment the means assessment details for the case
   * @param meritsAssessment the merits assessment details for the case
   * @param caseDocs the list of evidence documents for the case
   * @return the {@link CaseTransactionResponse} for the created case
   */
  public CaseTransactionResponse createCase(
      final UserDetail user,
      final ApplicationDetail application,
      final AssessmentDetail meansAssessment,
      final AssessmentDetail meritsAssessment,
      final List<BaseEvidenceDocumentDetail> caseDocs) {

    final CaseMappingContext caseMappingContext =
        CaseMappingContext.builder()
            .tdsApplication(application)
            .meansAssessment(meansAssessment)
            .meritsAssessment(meritsAssessment)
            .caseDocs(caseDocs)
            .user(user)
            .build();

    final CaseDetail caseToSubmit = soaApplicationMapper.toCaseDetail(caseMappingContext);

    puiMetricService.incrementSubmitApplicationsCount(caseToSubmit.getCaseReferenceNumber());

    return soaApiClient.createCase(user.getLoginId(), user.getUserType(), caseToSubmit).block();
  }

  public Mono<TransactionStatus> getCaseStatus(final String transactionId) {
    log.debug("SOA Case Status to get using transaction Id: {}", transactionId);
    return ebsApiClient.getCaseStatus(transactionId);
  }

  /**
   * Checks whether the current category of law for the provided application is valid.
   *
   * @param application the application details
   * @param user the currently logged-in user
   * @return true if the category of law is valid, false otherwise
   */
  public boolean isCategoryOfLawValid(ApplicationDetail application, UserDetail user) {
    String categoryOfLaw = application.getCategoryOfLaw().getId();

    if (application.getApplicationType() != null
        && APP_TYPE_EXCEPTIONAL_CASE_FUNDING.equalsIgnoreCase(
            application.getApplicationType().getId())) {
      return lookupService
          .getCategoryOfLaw(categoryOfLaw)
          .map(Optional::isPresent)
          .blockOptional()
          .orElse(false);
    }

    ApplicationProviderDetails providerDetails = application.getProviderDetails();
    return soaApiClient
        .getContractDetails(
            providerDetails.getProvider().getId(),
            providerDetails.getOffice().getId(),
            user.getLoginId(),
            user.getUserType())
        .blockOptional()
        .map(
            contractDetails ->
                contractDetails.getContracts().stream()
                    .anyMatch(
                        contractDetail -> categoryOfLaw.equals(contractDetail.getCategoryofLaw())))
        .orElse(false);
  }

  public boolean isAmendment(ApplicationDetail ebsCase, BaseApplicationDetail tdsApplication) {
    return (ebsCase != null)
        && (tdsApplication != null)
        && Boolean.TRUE.equals(tdsApplication.getAmendment());
  }

  /**
   * Calculates the total requested costs for all counsel entries in a case.
   *
   * @param application The application detail containing cost entries.
   * @return The sum of all counsel requested costs, or zero if no costs exist.
   */
  public BigDecimal calculateCounselCosts(final ApplicationDetail application) {
    if (application.getCosts() == null || application.getCosts().getCostEntries() == null) {
      return BigDecimal.ZERO;
    }

    return application.getCosts().getCostEntries().stream()
        .distinct()
        .map(ce -> ce.getRequestedCosts() != null ? ce.getRequestedCosts() : BigDecimal.ZERO)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  /**
   * Calculates the main provider's allocation by subtracting counsel costs from the granted cost
   * limitation.
   *
   * @param application The application detail containing cost information.
   * @return The calculated main provider allocation.
   */
  public BigDecimal calculateMainProviderAllocation(final ApplicationDetail application) {
    BigDecimal grantedCostLimitation = BigDecimal.ZERO;
    if (application.getCosts() != null
        && application.getCosts().getGrantedCostLimitation() != null) {
      grantedCostLimitation = application.getCosts().getGrantedCostLimitation();
    }

    BigDecimal counselCosts = calculateCounselCosts(application);
    return grantedCostLimitation.subtract(counselCosts);
  }

  /**
   * Retrieves the current provider's billed amount from the case costs.
   *
   * @param application The application detail containing cost information.
   * @return The current provider billed amount, or null if not available.
   */
  public BigDecimal getCurrentProviderBilledAmount(final ApplicationDetail application) {
    if (application.getCosts() != null) {
      return application.getCosts().getCurrentProviderBilledAmount();
    }
    return null;
  }
}
