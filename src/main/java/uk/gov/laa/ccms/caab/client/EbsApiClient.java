package uk.gov.laa.ccms.caab.client;

import static uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_CASE_REFERENCE_NUMBER;
import static uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_HOME_OFFICE_REFERENCE;
import static uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_NATIONAL_INSURANCE_NUMBER;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Subscription;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.CaseSearchCriteria;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.bean.CounselSearchCriteria;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.model.user.EntraUserMapping;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AwardTypeLookupDetail;
import uk.gov.laa.ccms.data.model.CaseAssessmentDetails;
import uk.gov.laa.ccms.data.model.CaseDetail;
import uk.gov.laa.ccms.data.model.CaseDetails;
import uk.gov.laa.ccms.data.model.CaseReferenceSummary;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.CategoryOfLawLookupDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.ClientInvolvementTypeLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CounselLookupDetail;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.EvidenceDocumentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.FeeEarnerList;
import uk.gov.laa.ccms.data.model.InvoiceAssessmentDetails;
import uk.gov.laa.ccms.data.model.LevelOfServiceLookupDetail;
import uk.gov.laa.ccms.data.model.MatterTypeLookupDetail;
import uk.gov.laa.ccms.data.model.Notification;
import uk.gov.laa.ccms.data.model.NotificationSummary;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.OutcomeResultLookupDetail;
import uk.gov.laa.ccms.data.model.PriorAuthorityTypeDetails;
import uk.gov.laa.ccms.data.model.ProceedingDetail;
import uk.gov.laa.ccms.data.model.ProceedingDetails;
import uk.gov.laa.ccms.data.model.ProviderContactList;
import uk.gov.laa.ccms.data.model.ProviderDetail;
import uk.gov.laa.ccms.data.model.ProviderOfficeDetail;
import uk.gov.laa.ccms.data.model.ProviderRequestTypeLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetails;
import uk.gov.laa.ccms.data.model.StageEndLookupDetail;
import uk.gov.laa.ccms.data.model.StatementOfAccountDetails;
import uk.gov.laa.ccms.data.model.TaxRateLookupDetail;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.data.model.UserDetails;

/**
 * Client class responsible for interacting with the ebs-api microservice to retrieve various data
 * entities.
 */
@Service
@Slf4j
public class EbsApiClient extends BaseApiClient {

  private static final String ENTRA_MAPPING_URI = "/users/entra-mapping?entra-email={entraEmail}";

  private final EbsApiClientErrorHandler ebsApiClientErrorHandler;
  private final WebClient ebsApiWebClient;

  protected EbsApiClient(
      WebClient ebsApiWebClient, EbsApiClientErrorHandler ebsApiClientErrorHandler) {
    super(ebsApiWebClient);
    this.ebsApiClientErrorHandler = ebsApiClientErrorHandler;
    this.ebsApiWebClient = ebsApiWebClient;
  }

  /**
   * Retrieves user details based on the login ID.
   *
   * @param userId The user ID of the user.
   * @return A Mono containing the UserDetail or an error handler if an error occurs.
   */
  public Mono<UserDetail> getUser(final Integer userId) {
    return webClient
        .get()
        .uri("/users/{userId}", userId)
        .retrieve()
        .bodyToMono(UserDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "User", "user id", userId.toString()));
  }

  /**
   * Retrieves user details based on the login ID.
   *
   * @param loginId The login ID of the user.
   * @return A Mono containing the UserDetail or an error handler if an error occurs.
   */
  public Mono<UserDetail> getUserByLoginId(final String loginId) {
    return webClient
        .get()
        .uri(uriBuilder -> uriBuilder.path("/users/lookup").queryParam("login-id", loginId).build())
        .retrieve()
        .bodyToMono(UserDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "User", "login id", loginId));
  }

  /**
   * Retrieves the CCMS user mapped to an EntraID email address.
   *
   * <p>Internal users authenticate as themselves in EntraID, so the identity on the token is an
   * organisational email address rather than a CCMS username. EBS holds the correspondence between
   * the two in its {@code XXCCMS_ENTRA_ID_USERS} table, which is what this reads. The legacy PUI
   * resolves an internal user the same way.
   *
   * @param entraEmail the email address of the authenticated EntraID user.
   * @return a Mono containing the EntraUserMapping, empty if the email address has no mapping, or
   *     an error handler if an error occurs.
   */
  public Mono<EntraUserMapping> getEntraUserMapping(final String entraEmail) {
    return webClient
        .get()
        // A template variable, so the address is encoded as a value: a '+' in it is legal in a
        // query and would otherwise reach the API as a space, looking up a different identity.
        .uri(ENTRA_MAPPING_URI, entraEmail)
        .retrieve()
        .bodyToMono(EntraUserMapping.class)
        // An unmapped address is an expected outcome, not a call failure. Recovered from the
        // error rather than handled by status, so the 404 body is never decoded - one carrying
        // JSON would otherwise become a mapping with null fields, and HTML a decoding failure.
        .onErrorResume(WebClientResponseException.NotFound.class, notFound -> Mono.empty())
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Entra user mapping", "entra email", entraEmail));
  }

  /**
   * Retrieves a summary of notification counts for a user based on their login ID.
   *
   * @param userId the userId ID of the user whose notification summary is to be retrieved
   * @return a Mono emitting the NotificationSummary for the specified user
   */
  public Mono<NotificationSummary> getUserNotificationSummary(final Integer userId) {
    return webClient
        .get()
        .uri("/users/{userId}/notifications/summary", userId)
        .retrieve()
        .bodyToMono(NotificationSummary.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "User", "user id", userId.toString()));
  }

  /**
   * Retrieves details for a specific provider.
   *
   * @param providerId The ID of the provider.
   * @return A Mono containing the ProviderDetail or an error handler if an error occurs.
   */
  public Mono<ProviderDetail> getProvider(final Integer providerId) {

    return webClient
        .get()
        .uri("/providers/{providerId}", String.valueOf(providerId))
        .retrieve()
        .bodyToMono(ProviderDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider", "id", String.valueOf(providerId)));
  }

  /**
   * Retrieves one office of a provider firm, with the firm's id and name and the office's fee
   * earners, without loading the firm's other offices.
   *
   * @param providerId The ID of the provider.
   * @param officeId The ID of the office.
   * @return A Mono containing the office; it errors if the office is not the firm's.
   */
  public Mono<ProviderOfficeDetail> getProviderOffice(
      final Integer providerId, final Integer officeId) {
    return webClient
        .get()
        .uri(
            "/providers/{providerId}/offices/{officeId}",
            String.valueOf(providerId),
            String.valueOf(officeId))
        .retrieve()
        .bodyToMono(ProviderOfficeDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider office", "id", String.valueOf(officeId)));
  }

  /**
   * Retrieves every fee earner of a provider firm, without the rest of the provider.
   *
   * @param providerId The ID of the provider.
   * @return A Mono containing the provider's fee earners, ordered by name.
   */
  public Mono<FeeEarnerList> getProviderFeeEarners(final Integer providerId) {
    return webClient
        .get()
        .uri("/providers/{providerId}/fee-earners", String.valueOf(providerId))
        .retrieve()
        .bodyToMono(FeeEarnerList.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider fee earners", "id", String.valueOf(providerId)));
  }

  /**
   * Retrieves the fee earners at one office of a provider firm.
   *
   * @param providerId The ID of the provider.
   * @param officeId The ID of the office.
   * @return A Mono containing the office's fee earners, ordered by name.
   */
  public Mono<FeeEarnerList> getProviderOfficeFeeEarners(
      final Integer providerId, final Integer officeId) {
    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/providers/{providerId}/fee-earners")
                    .queryParam("office-id", officeId)
                    .build(providerId))
        .retrieve()
        .bodyToMono(FeeEarnerList.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider office fee earners", "id", String.valueOf(officeId)));
  }

  /**
   * Retrieves the contacts of a provider firm.
   *
   * @param providerId The ID of the provider.
   * @return A Mono containing the provider's contacts, ordered by name.
   */
  public Mono<ProviderContactList> getProviderContacts(final Integer providerId) {
    return webClient
        .get()
        .uri("/providers/{providerId}/contacts", String.valueOf(providerId))
        .retrieve()
        .bodyToMono(ProviderContactList.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider contacts", "id", String.valueOf(providerId)));
  }

  /**
   * Retrieves common lookup values based on the type, code, description and sort criteria.
   *
   * @param type The type of the common lookup values. Can be null.
   * @param code The code of the common lookup values. Can be null.
   * @param description The description of the common lookup values. Can be null.
   * @param sort The sort criteria for the common lookup values. Can be null.
   * @return A Mono containing the CommonLookupDetail or an error handler if an error occurs.
   */
  public Mono<CommonLookupDetail> getCommonValues(
      final String type, final String code, final String description, final String sort) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(type).ifPresent(param -> queryParams.add("type", param));
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(description).ifPresent(param -> queryParams.add("description", param));
    Optional.ofNullable(sort).ifPresent(param -> queryParams.add("sort", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/common").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CommonLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Common values", queryParams));
  }

  /**
   * Retrieves common lookup values based on the type, code, and description.
   *
   * @param type The type of the common lookup values. Can be null.
   * @param code The code of the common lookup values. Can be null.
   * @param description The description for the common lookup values. Can be null.
   * @return A Mono containing the CommonLookupDetail or an error handler if an error occurs.
   */
  public Mono<CommonLookupDetail> getCommonValues(
      final String type, final String code, final String description) {
    return this.getCommonValues(type, code, description, null);
  }

  /**
   * Retrieves common lookup values based on the supplied type and code.
   *
   * @param type The type of the common lookup values. Can be null.
   * @param code The code of the common lookup values. Can be null.
   * @return A Mono containing the CommonLookupDetail or an error handler if an error occurs.
   */
  public Mono<CommonLookupDetail> getCommonValues(final String type, final String code) {
    return this.getCommonValues(type, code, null);
  }

  /**
   * Retrieves common lookup values based on the supplied type.
   *
   * @param type The type of the common lookup values. Can be null.
   * @return A Mono containing the CommonLookupDetail or an error handler if an error occurs.
   */
  public Mono<CommonLookupDetail> getCommonValues(final String type) {
    return this.getCommonValues(type, null);
  }

  /**
   * Retrieves the matter type lookup values.
   *
   * @return A Mono containing the Matter types or an error handler if an error occurs.
   */
  public Mono<MatterTypeLookupDetail> getMatterTypes(final String categoryOfLaw) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(categoryOfLaw)
        .ifPresent(param -> queryParams.add("category-of-law", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/matter-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(MatterTypeLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Matter types", queryParams));
  }

  /**
   * Retrieves the person to case relationships lookup values.
   *
   * @return A Mono containing the RelationshipToCaseLookupDetail or an error handler if an error
   *     occurs.
   */
  public Mono<RelationshipToCaseLookupDetail> getPersonRelationshipsToCaseValues() {
    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/person-to-case-relationships").build())
        .retrieve()
        .bodyToMono(RelationshipToCaseLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Person relationship to case", null));
  }

  /**
   * Retrieves the organisation to case relationships lookup values, optionally filtered on code and
   * description value.
   *
   * @param code - the relationship code.
   * @param description - the relationship description value.
   * @return A Mono containing the RelationshipToCaseLookupDetail or an error handler if an error
   *     occurs.
   */
  public Mono<RelationshipToCaseLookupDetail> getOrganisationToCaseRelationshipValues(
      final String code, final String description) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(description).ifPresent(param -> queryParams.add("description", param));

    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/lookup/organisation-to-case-relationships")
                    .queryParams(queryParams)
                    .build())
        .retrieve()
        .bodyToMono(RelationshipToCaseLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Organisation relationship to case", queryParams));
  }

  /**
   * Retrieves the case status lookup details based on the provided copyAllowed flag.
   *
   * @param copyAllowed A boolean flag indicating whether copying is allowed.
   * @return A Mono containing the CaseStatusLookupDetail or an error handler if an error occurs.
   */
  public Mono<CaseStatusLookupDetail> getCaseStatusValues(final Boolean copyAllowed) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(copyAllowed)
        .ifPresent(param -> queryParams.add("copy-allowed", String.valueOf(param)));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/case-status").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CaseStatusLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Case status", queryParams));
  }

  /**
   * Retrieves amendment type lookup details based on the provided application type.
   *
   * @param applicationType The application type to retrieve amendment types for.
   * @return A Mono containing the AmendmentTypeLookupDetail or an error handler if an error occurs.
   */
  public Mono<AmendmentTypeLookupDetail> getAmendmentTypes(final String applicationType) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(applicationType)
        .ifPresent(param -> queryParams.add("application-type", param));
    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/amendment-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(AmendmentTypeLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(e, "Amendment types", queryParams));
  }

  /**
   * Retrieves country lookup details.
   *
   * @return A Mono containing the CommonLookupDetail or an error handler if an error occurs.
   */
  public Mono<CommonLookupDetail> getCountries() {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/countries").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CommonLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Countries", queryParams));
  }

  /**
   * Retrieves prior authority types by code and valueRequired flag.
   *
   * @param code - the prior authority type code
   * @param valueRequired - the value required flag
   * @return A Mono containing the PriorAuthorityTypeDetails or an error handler if an error occurs.
   */
  public Mono<PriorAuthorityTypeDetails> getPriorAuthorityTypes(
      final String code, final Boolean valueRequired) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(valueRequired)
        .ifPresent(param -> queryParams.add("value-required", String.valueOf(valueRequired)));
    return webClient
        .get()
        .uri(builder -> builder.path("/prior-authority-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(PriorAuthorityTypeDetails.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Prior authority types", queryParams));
  }

  /**
   * Retrieve the list of users for a given Provider.
   *
   * @param providerId the provider id.
   * @return A Mono containing the UserDetail or an error handler if an error occurs.
   */
  public Mono<UserDetails> getUsers(final int providerId) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(providerId)
        .ifPresent(param -> queryParams.add("provider-id", String.valueOf(param)));
    return getUsers(queryParams, false);
  }

  /**
   * Retrieve a specific user for a given provider.
   *
   * @param providerId the provider id
   * @param loginId the user's login id
   * @return a Mono containing at most one matching user
   */
  public Mono<UserDetails> getUserByProviderAndLoginId(final int providerId, final String loginId) {
    Assert.hasText(loginId, "loginId must not be blank");
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    addQueryParam(queryParams, "size", 1);
    addQueryParam(queryParams, "provider-id", providerId);
    addQueryParam(queryParams, "login-id", loginId);
    return getUsers(queryParams, true);
  }

  private Mono<UserDetails> getUsers(
      MultiValueMap<String, String> queryParams, boolean targetedLookup) {
    return webClient
        .get()
        .uri(builder -> builder.path("/users").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(UserDetails.class)
        .onErrorResume(
            e ->
                targetedLookup
                    ? ebsApiClientErrorHandler.handleTargetedUserRetrieveError(e)
                    : ebsApiClientErrorHandler.handleApiRetrieveError(e, "Users", queryParams));
  }

  /**
   * Retrieves proceeding detail for the supplied proceeding code.
   *
   * @param proceedingCode - the proceeding code.
   * @return A Mono containing the ProceedingDetail or an error handler if an error occurs.
   */
  public Mono<ProceedingDetail> getProceeding(final String proceedingCode) {
    return webClient
        .get()
        .uri("/proceedings/{proceeding-code}", proceedingCode)
        .retrieve()
        .bodyToMono(ProceedingDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Proceedings", "proceeding code", proceedingCode));
  }

  /**
   * Retrieves proceeding details.
   *
   * @return A Mono containing the ProceedingDetails or an error handler if an error occurs.
   */
  public Mono<ProceedingDetails> getProceedings(
      final ProceedingDetail searchCriteria,
      final Boolean larScopeFlag,
      final String applicationType,
      final Boolean isLead) {
    return getProceedings(searchCriteria, larScopeFlag, applicationType, isLead, null);
  }

  /**
   * Retrieves proceeding details with an optional page size.
   *
   * @param searchCriteria The proceeding search criteria.
   * @param larScopeFlag The Legal Aid Representation scope flag.
   * @param applicationType The application type.
   * @param isLead Whether to use the scoped proceeding query.
   * @param pageSize The requested result page size, or null to use the default.
   * @return A Mono containing the proceeding details.
   */
  public Mono<ProceedingDetails> getProceedings(
      final ProceedingDetail searchCriteria,
      final Boolean larScopeFlag,
      final String applicationType,
      final Boolean isLead,
      final Integer pageSize) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(pageSize).ifPresent(size -> addQueryParam(queryParams, "size", size));
    Optional.ofNullable(searchCriteria.getCategoryOfLawCode())
        .ifPresent(code -> queryParams.add("category-of-law", code));
    Optional.ofNullable(searchCriteria.getMatterType())
        .ifPresent(type -> queryParams.add("matter-type", type));
    Optional.ofNullable(searchCriteria.getAmendmentOnly())
        .ifPresent(param -> queryParams.add("amendment-only", String.valueOf(param)));
    Optional.ofNullable(searchCriteria.getEnabled())
        .ifPresent(param -> queryParams.add("enabled", String.valueOf(param)));
    Optional.ofNullable(larScopeFlag)
        .ifPresent(param -> queryParams.add("lar-scope-flag", String.valueOf(param)));
    Optional.ofNullable(applicationType)
        .ifPresent(type -> queryParams.add("application-type", type));
    Optional.ofNullable(isLead).ifPresent(param -> queryParams.add("lead", String.valueOf(param)));

    return webClient
        .get()
        .uri(builder -> builder.path("/proceedings").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(ProceedingDetails.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Proceedings", queryParams));
  }

  /**
   * Retrieves Client involvement types.
   *
   * @return A Mono containing the ClientInvolvementTypeLookupDetail or an error handler if an error
   *     occurs.
   */
  public Mono<ClientInvolvementTypeLookupDetail> getClientInvolvementTypes(
      final String proceedingCode) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(proceedingCode).ifPresent(code -> queryParams.add("proceeding-code", code));
    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/lookup/proceeding-client-involvement-types")
                    .queryParams(queryParams)
                    .build())
        .retrieve()
        .bodyToMono(ClientInvolvementTypeLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Client involvement types", queryParams));
  }

  /**
   * Retrieves Proceeding level of service types.
   *
   * @return A Mono containing the LevelOfServiceLookupDetail or an error handler if an error
   *     occurs.
   */
  public Mono<LevelOfServiceLookupDetail> getLevelOfServiceTypes(
      final String proceedingCode, final String categoryOfLaw, final String matterType) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(proceedingCode)
        .ifPresent(param -> queryParams.add("proceeding-code", param));
    Optional.ofNullable(categoryOfLaw)
        .ifPresent(param -> queryParams.add("category-of-law", param));
    Optional.ofNullable(matterType).ifPresent(param -> queryParams.add("matter-type", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/level-of-service").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(LevelOfServiceLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Level of service", queryParams));
  }

  /**
   * Retrieves scope limitation details which match the provided example ScopeLimitationDetail.
   *
   * @param scopeLimitationDetail - the scope limitation search criteria.
   * @return A Mono containing the ScopeLimitationDetails or an error handler if an error occurs.
   */
  public Mono<ScopeLimitationDetails> getScopeLimitations(
      final ScopeLimitationDetail scopeLimitationDetail) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(scopeLimitationDetail.getScopeLimitations())
        .ifPresent(scopeLimitations -> queryParams.add("scope-limitations", scopeLimitations));
    Optional.ofNullable(scopeLimitationDetail.getCategoryOfLaw())
        .ifPresent(categoryOfLaw -> queryParams.add("category-of-law", categoryOfLaw));
    Optional.ofNullable(scopeLimitationDetail.getMatterType())
        .ifPresent(matterType -> queryParams.add("matter-type", matterType));
    Optional.ofNullable(scopeLimitationDetail.getProceedingCode())
        .ifPresent(proceedingCode -> queryParams.add("proceeding-code", proceedingCode));
    Optional.ofNullable(scopeLimitationDetail.getLevelOfService())
        .ifPresent(levelOfService -> queryParams.add("level-of-service", levelOfService));
    Optional.ofNullable(scopeLimitationDetail.getDefaultWording())
        .ifPresent(defaultWording -> queryParams.add("default-wording", defaultWording));
    Optional.ofNullable(scopeLimitationDetail.getStage())
        .ifPresent(stage -> queryParams.add("stage", String.valueOf(stage)));
    Optional.ofNullable(scopeLimitationDetail.getCostLimitation())
        .ifPresent(param -> queryParams.add("cost-limitation", String.valueOf(param)));
    Optional.ofNullable(scopeLimitationDetail.getEmergencyCostLimitation())
        .ifPresent(param -> queryParams.add("emergency-cost-limitation", String.valueOf(param)));
    Optional.ofNullable(scopeLimitationDetail.getNonStandardWordingRequired())
        .ifPresent(param -> queryParams.add("non-standard-wording", String.valueOf(param)));
    Optional.ofNullable(scopeLimitationDetail.getEmergencyScopeDefault())
        .ifPresent(param -> queryParams.add("emergency-scope-default", String.valueOf(param)));
    Optional.ofNullable(scopeLimitationDetail.getEmergency())
        .ifPresent(param -> queryParams.add("emergency", String.valueOf(param)));
    Optional.ofNullable(scopeLimitationDetail.getDefaultCode())
        .ifPresent(defaultCode -> queryParams.add("default-code", String.valueOf(defaultCode)));
    Optional.ofNullable(scopeLimitationDetail.getScopeDefault())
        .ifPresent(scopeDefault -> queryParams.add("scope-default", String.valueOf(scopeDefault)));

    return webClient
        .get()
        .uri(builder -> builder.path("/scope-limitations").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(ScopeLimitationDetails.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Scope limitations", queryParams));
  }

  /**
   * Retrieves outcome result lookup detail based on the provided proceedingCode and outcomeResult
   * values.
   *
   * @param proceedingCode - the proceeding code.
   * @param outcomeResult - the outcome result value.
   * @return A Mono containing the ProceedingDetail or an error handler if an error occurs.
   */
  public Mono<OutcomeResultLookupDetail> getOutcomeResults(
      final String proceedingCode, final String outcomeResult) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(proceedingCode)
        .ifPresent(param -> queryParams.add("proceeding-code", param));
    Optional.ofNullable(outcomeResult).ifPresent(param -> queryParams.add("outcome-result", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/outcome-results").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(OutcomeResultLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(e, "Outcome results", queryParams));
  }

  /**
   * Retrieves stage end lookup detail based on the provided proceedingCode and stageEnd values.
   *
   * @param proceedingCode - the proceeding code.
   * @param stageEnd - the stage end value.
   * @return A Mono containing the StageEndLookupDetail or an error handler if an error occurs.
   */
  public Mono<StageEndLookupDetail> getStageEnds(
      final String proceedingCode, final String stageEnd) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(proceedingCode)
        .ifPresent(param -> queryParams.add("proceeding-code", param));
    Optional.ofNullable(stageEnd).ifPresent(param -> queryParams.add("stage-end", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/stage-ends").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(StageEndLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Stage ends", queryParams));
  }

  /**
   * Retrieves award type lookup detail based on the provided code and award type values.
   *
   * @param code - the award type code.
   * @param awardType - the award type value.
   * @return A Mono containing the AwardTypeLookupDetail or an error handler if an error occurs.
   */
  public Mono<AwardTypeLookupDetail> getAwardTypes(final String code, final String awardType) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(awardType).ifPresent(param -> queryParams.add("award-type", param));
    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/award-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(AwardTypeLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Award types", queryParams));
  }

  /**
   * Retrieves the tax (VAT) rate lookup values, mapping each rate code to its percentage.
   *
   * @return A Mono containing the TaxRateLookupDetail or an error handler if an error occurs.
   */
  public Mono<TaxRateLookupDetail> getTaxRates() {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/tax-rates").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(TaxRateLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Tax rates", queryParams));
  }

  /**
   * Retrieves category of law lookup detail based on the provided code, matter type description,
   * and copy cost limit values.
   *
   * @param code - the category of law code.
   * @param matterTypeDescription - the matter type description value.
   * @param copyCostLimit - the copy cost limit flag.
   * @return A Mono containing the CategoryOfLawLookupDetail or an error handler if an error occurs.
   */
  public Mono<CategoryOfLawLookupDetail> getCategoriesOfLaw(
      final String code, final String matterTypeDescription, final Boolean copyCostLimit) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(matterTypeDescription)
        .ifPresent(param -> queryParams.add("matter-type-description", param));
    Optional.ofNullable(copyCostLimit)
        .ifPresent(param -> queryParams.add("copy-cost-limit", String.valueOf(param)));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/categories-of-law").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CategoryOfLawLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Categories of law", queryParams));
  }

  /**
   * Retrieves person to case relationship lookup detail based on the provided code and description
   * values.
   *
   * @param code - the relationship code.
   * @param description - the relationship description value.
   * @return A Mono containing RelationshipToCaseLookupDetail or error handler if an error occurs.
   */
  public Mono<RelationshipToCaseLookupDetail> getPersonToCaseRelationships(
      final String code, final String description) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));
    Optional.ofNullable(description).ifPresent(param -> queryParams.add("description", param));
    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/lookup/person-to-case-relationships")
                    .queryParams(queryParams)
                    .build())
        .retrieve()
        .bodyToMono(RelationshipToCaseLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Person to case relationships", queryParams));
  }

  /**
   * Retrieves evidence document type lookup detail based on the provided type and code values.
   *
   * @param type - the subset of evidence document types to retrieve.
   * @param code - the evidence document type code.
   * @return A Mono containing EvidenceDocumentTypeLookupDetail or error handler if an error occurs.
   */
  public Mono<EvidenceDocumentTypeLookupDetail> getEvidenceDocumentTypes(
      final String type, final String code) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(type).ifPresent(param -> queryParams.add("type", param));
    Optional.ofNullable(code).ifPresent(param -> queryParams.add("code", param));

    return webClient
        .get()
        .uri(
            builder ->
                builder.path("/lookup/evidence-document-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(EvidenceDocumentTypeLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Evidence document types", queryParams));
  }

  /**
   * Retrieves assessment summary attributes based on the provided summary type.
   *
   * @param summaryType the type of the summary to retrieve attributes for
   * @return a Mono emitting the assessment summary attributes
   */
  public Mono<AssessmentSummaryEntityLookupDetail> getAssessmentSummaryAttributes(
      final String summaryType) {

    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(summaryType).ifPresent(param -> queryParams.add("summary-type", param));

    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/lookup/assessment-summary-attributes")
                    .queryParams(queryParams)
                    .build())
        .retrieve()
        .bodyToMono(AssessmentSummaryEntityLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Assessment summary attributes", queryParams));
  }

  /**
   * Retrieves declaration details based on the provided type and bill type. Constructs a query with
   * the given parameters and sends a GET request to the API.
   *
   * <p>Neither filter is sent when it is blank: a blank narrows nothing, so it is left off rather
   * than asked for as an empty value.
   *
   * @param type the type of declaration to retrieve, may be null or blank
   * @param billType the bill type to filter the declarations, may be null or blank
   * @return a Mono emitting the {@link DeclarationLookupDetail} or handling errors
   */
  public Mono<DeclarationLookupDetail> getDeclarations(final String type, final String billType) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    Optional.ofNullable(type)
        .filter(param -> !param.isBlank())
        .ifPresent(param -> queryParams.add("type", param));
    // The API binds this as "bill-type"; sent under any other name it is silently ignored and
    // every bill type's declarations come back.
    Optional.ofNullable(billType)
        .filter(param -> !param.isBlank())
        .ifPresent(param -> queryParams.add("bill-type", param));

    return webClient
        .get()
        .uri(builder -> builder.path("/lookup/declarations").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(DeclarationLookupDetail.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Declarations", queryParams));
  }

  /**
   * Retrieves declaration details based on the provided type and bill type. Constructs a query with
   * the given parameters and sends a GET request to the API.
   *
   * @param type the type of provider requests to retrieve
   * @param isCaseRelated the case related filter, may be null to retrieve all
   * @return a Mono emitting the {@link ProviderRequestTypeLookupDetail} or handling errors
   */
  public Mono<ProviderRequestTypeLookupDetail> getProviderRequestTypes(
      final Boolean isCaseRelated, final String type) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();

    Optional.ofNullable(isCaseRelated)
        .ifPresent(param -> queryParams.add("is-case-related", String.valueOf(param)));
    Optional.ofNullable(type).ifPresent(param -> queryParams.add("type", param));

    return webClient
        .get()
        .uri(
            builder ->
                builder.path("/lookup/provider-request-types").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(ProviderRequestTypeLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Provider request types", queryParams));
  }

  /**
   * Allocates the next available case reference by sending a POST request to the external case
   * reference service.
   *
   * @return a {@link Mono} emitting the {@link CaseReferenceSummary} containing the details of the
   *     next allocated case reference
   */
  public Mono<CaseReferenceSummary> postAllocateNextCaseReference() {
    return webClient
        .post()
        .uri("/case-reference")
        .retrieve()
        .bodyToMono(CaseReferenceSummary.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "case reference", null));
  }

  /**
   * Retrieves a list of notifications based on the specified search criteria, pagination, and
   * sorting options.
   *
   * @param criteria the criteria used to filter the notifications, such as case reference, client
   *     surname, assigned user ID, or other relevant attributes
   * @param page the page number to retrieve in the paginated result set
   * @param pageSize the number of notifications to retrieve per page
   * @return a {@code Mono<Notifications>} containing the retrieved notifications that match the
   *     search criteria
   */
  public Mono<Notifications> getNotifications(
      final NotificationSearchCriteria criteria,
      final int providerId,
      final Integer page,
      final Integer pageSize) {
    final MultiValueMap<String, String> queryParams =
        buildQueryParams(criteria, providerId, page, pageSize);

    if (log.isDebugEnabled()) {
      log.debug("Searching notifications with query parameters: {}", redact(queryParams));
    }

    return webClient
        .get()
        .uri(builder -> builder.path("/notifications").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(Notifications.class)
        .doOnNext(
            notifications ->
                log.debug(
                    "Notification search matched {} notifications",
                    Optional.ofNullable(notifications.getTotalElements()).orElse(0)))
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Notifications", queryParams));
  }

  /**
   * Retrieves a notification from the API based on the provided notification ID and provider ID.
   *
   * @param notificationId the unique identifier of the notification to retrieve
   * @param providerId the identifier of the provider associated with the notification
   * @return a Mono emitting the {@link Notification} object if the retrieval is successful or an
   *     error if it fails
   */
  public Mono<Notification> getNotification(
      final String notificationId, final int userId, final int providerId) {
    final MultiValueMap<String, String> queryParams = buildQueryParams(userId, providerId);

    return webClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/notifications/{notificationId}")
                    .queryParams(queryParams)
                    .build(notificationId))
        .retrieve()
        .bodyToMono(Notification.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Notifications", queryParams));
  }

  /**
   * Retrieves case details based on the specified search criteria, provider ID, pagination
   * parameters, and returns the results as a Mono of CaseDetails.
   *
   * @param caseSearchCriteria the criteria used to filter the cases
   * @param providerId the ID of the provider to retrieve cases for
   * @param page the page number to retrieve
   * @param size the number of items per page; can be null to use default
   * @return a Mono containing the retrieved case details
   */
  public Mono<CaseDetails> getCases(
      final CaseSearchCriteria caseSearchCriteria,
      final int providerId,
      final int page,
      final Integer size) {
    final MultiValueMap<String, String> queryParams =
        buildQueryParams(caseSearchCriteria, providerId, page, size);

    return webClient
        .get()
        .uri(builder -> builder.path("/cases").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CaseDetails.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Cases", queryParams));
  }

  /**
   * Fetches the transaction status for a client transaction.
   *
   * @param transactionId The transaction id for the client transaction in EBS.
   * @return A Mono wrapping the TransactionStatus.
   */
  public Mono<TransactionStatus> getClientStatus(final String transactionId) {
    return webClient
        .get()
        .uri("/clients/status/{transactionId}", transactionId)
        .retrieve()
        .onStatus(HttpStatusCode::is4xxClientError, response -> Mono.empty())
        .bodyToMono(TransactionStatus.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "client transaction status", "transaction id", transactionId));
  }

  /**
   * Searches and retrieves client details based on provided search criteria.
   *
   * @param clientSearchCriteria The search criteria to use when fetching clients.
   * @param page The page number for pagination.
   * @param size The size or number of records per page.
   * @return A Mono wrapping the ClientDetails.
   */
  public Mono<ClientDetails> getClients(
      final ClientSearchCriteria clientSearchCriteria, final Integer page, final Integer size) {

    final MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
    Optional.ofNullable(clientSearchCriteria.getForename())
        .ifPresent(forename -> queryParams.add("first-name", forename));
    Optional.ofNullable(clientSearchCriteria.getSurname())
        .ifPresent(surname -> queryParams.add("surname", surname));
    Optional.ofNullable(clientSearchCriteria.getFormattedDateOfBirth())
        .ifPresent(dateOfBirth -> queryParams.add("date-of-birth", dateOfBirth));
    Optional.ofNullable(
            clientSearchCriteria.getUniqueIdentifier(UNIQUE_IDENTIFIER_HOME_OFFICE_REFERENCE))
        .ifPresent(
            homeOfficeReference -> queryParams.add("home-office-reference", homeOfficeReference));
    Optional.ofNullable(
            clientSearchCriteria.getUniqueIdentifier(UNIQUE_IDENTIFIER_NATIONAL_INSURANCE_NUMBER))
        .ifPresent(
            nationalInsuranceNumber ->
                queryParams.add("national-insurance_number", nationalInsuranceNumber));
    Optional.ofNullable(
            clientSearchCriteria.getUniqueIdentifier(UNIQUE_IDENTIFIER_CASE_REFERENCE_NUMBER))
        .ifPresent(
            caseReferenceNumber -> queryParams.add("case-reference-number", caseReferenceNumber));
    Optional.ofNullable(page).ifPresent(param -> queryParams.add("page", String.valueOf(param)));
    Optional.ofNullable(size).ifPresent(param -> queryParams.add("size", String.valueOf(param)));

    return webClient
        .get()
        .uri(builder -> builder.path("/clients").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(ClientDetails.class)
        .onErrorResume(
            e -> ebsApiClientErrorHandler.handleApiRetrieveError(e, "Clients", queryParams));
  }

  /**
   * Fetches the full details held against a single client.
   *
   * @param clientReferenceNumber The client's reference number.
   * @return A Mono wrapping the ClientDetail.
   */
  public Mono<ClientDetail> getClient(final String clientReferenceNumber) {
    return webClient
        .get()
        .uri("/clients/{clientReferenceNumber}", clientReferenceNumber)
        .retrieve()
        .bodyToMono(ClientDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Client", "reference number", clientReferenceNumber));
  }

  /**
   * Retrieves the full detail of a single case based on the provided case reference, provider ID,
   * and provider username.
   *
   * @param caseReferenceNumber The reference number for the case to fetch.
   * @param providerId The provider ID who owns this case.
   * @param userLoginId The login id of the logged in user.
   * @return A {@link Mono} wrapping the {@link CaseDetail}.
   */
  public Mono<CaseDetail> getCase(
      final String caseReferenceNumber, final long providerId, final String userLoginId) {
    final MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
    queryParams.add("provider-id", String.valueOf(providerId));
    queryParams.add("user-name", userLoginId);
    return ebsApiWebClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/cases/{case-reference-number}")
                    .queryParams(queryParams)
                    .build(caseReferenceNumber))
        .retrieve()
        .onStatus(
            code -> code.value() == HttpStatus.NOT_FOUND.value(),
            response ->
                ebsApiClientErrorHandler.handleNotFoundError(
                    response, "Case detail", "case reference", caseReferenceNumber))
        .bodyToMono(CaseDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Case detail", "case reference", caseReferenceNumber));
  }

  /**
   * Retrieves the stored OPA assessment attributes for a case from EBS. This is the prior
   * assessment prepopulation data (the graph of entities, instances and attributes) that a
   * reassessment or amendment reuses - it is not carried on the {@code getCase} payload.
   *
   * @param caseReferenceNumber the case to fetch the assessment data for
   * @param assessmentType the assessment type, e.g. {@code MEANS} or {@code MERITS}
   * @return a {@link Mono} wrapping the {@link CaseAssessmentDetails}
   */
  public Mono<CaseAssessmentDetails> getCaseAssessment(
      final String caseReferenceNumber, final String assessmentType) {
    final MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
    queryParams.add("case-reference-number", caseReferenceNumber);
    queryParams.add("assessment-type", assessmentType);
    return ebsApiWebClient
        .get()
        .uri(builder -> builder.path("/cases/assessments").queryParams(queryParams).build())
        .retrieve()
        .bodyToMono(CaseAssessmentDetails.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(e, "Case assessment", queryParams));
  }

  /**
   * Fetches the transaction status for a case transaction.
   *
   * @param transactionId The transaction id for the case transaction in EBS.
   * @return A Mono wrapping the TransactionStatus.
   */
  public Mono<TransactionStatus> getCaseStatus(final String transactionId) {
    return webClient
        .get()
        .uri("/cases/status/{transactionId}", transactionId)
        .retrieve()
        .onStatus(HttpStatusCode::is4xxClientError, response -> Mono.empty())
        .bodyToMono(TransactionStatus.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "case transaction status", "transaction id", transactionId));
  }

  /**
   * Retrieves the counsel lookup details based on the counsel search criteria.
   *
   * @return A {@link Mono} wrapping the {@link CounselLookupDetail}.
   */
  public Mono<CounselLookupDetail> getCounselDetails(CounselSearchCriteria criteria) {

    MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();

    queryParams.add("name", criteria.getName());
    queryParams.add("company", criteria.getCompany());
    queryParams.add("legal_aid_supplier_number", criteria.getLaaCounselReference());
    queryParams.add("category", criteria.getCategory());

    return ebsApiWebClient
        .get()
        .uri(uriBuilder -> uriBuilder.path("/lookup/counsels").queryParams(queryParams).build())
        .retrieve()
        .onStatus(
            HttpStatusCode::is4xxClientError,
            response ->
                response
                    .bodyToMono(String.class)
                    .flatMap(
                        body ->
                            Mono.error(
                                ebsApiClientErrorHandler.createException(
                                    body, HttpStatus.resolve(response.statusCode().value())))))
        .bodyToMono(CounselLookupDetail.class)
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(e, "Counsel details", queryParams));
  }

  /**
   * Retrieves the statement of account rows held against a case, one per billing provider.
   *
   * @param caseReferenceNumber the case to fetch the statement of account for.
   * @param billingProviderPartyId the billing provider to restrict the rows to. When null, every
   *     statement held against the case is returned.
   * @return A Mono wrapping the StatementOfAccountDetails.
   */
  public Mono<StatementOfAccountDetails> getStatementOfAccount(
      final String caseReferenceNumber, final Long billingProviderPartyId) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();
    addQueryParam(queryParams, "case-reference-number", caseReferenceNumber);
    addQueryParam(queryParams, "billing-provider-party-id", billingProviderPartyId);
    // The view has no natural order; sort so the rows are stable between requests.
    addQueryParam(queryParams, "sort", "billingProviderPartyId");

    return ebsApiWebClient
        .get()
        .uri(builder -> builder.path("/statementofaccount").queryParams(queryParams).build())
        .exchangeToMono(
            response -> {
              if (HttpStatus.NOT_FOUND.equals(response.statusCode())) {
                return response.releaseBody().then(Mono.empty());
              }
              if (response.statusCode().isError()) {
                return response.createException().flatMap(Mono::error);
              }
              return response.bodyToMono(StatementOfAccountDetails.class);
            })
        .onErrorResume(
            e ->
                ebsApiClientErrorHandler.handleApiRetrieveError(
                    e, "Statement of account", queryParams));
  }

  /**
   * Retrieves retained entered and calculated data for one invoice, not the latest case assessment.
   */
  public Mono<InvoiceAssessmentDetails> getInvoiceAssessment(
      final String caseReferenceNumber, final Long billingId) {
    return ebsApiWebClient
        .get()
        .uri(
            builder ->
                builder
                    .path("/cases/{caseReference}/invoices/{billingId}/assessment")
                    .build(caseReferenceNumber, billingId))
        .retrieve()
        .onStatus(HttpStatusCode::isError, response -> Mono.empty())
        .toEntityFlux(InvoiceAssessmentDetails.class)
        .flatMap(
            response -> {
              if (HttpStatus.NOT_FOUND.equals(response.getStatusCode())) {
                cancelInvoiceAssessmentBody(response.getBody());
                return Mono.empty();
              }
              if (response.getStatusCode().isError()) {
                // Cancel the body immediately: a stalled error body must not hide its status.
                cancelInvoiceAssessmentBody(response.getBody());
                return Mono.error(
                    WebClientResponseException.create(
                        response.getStatusCode().value(),
                        "Retained invoice assessment request failed",
                        response.getHeaders(),
                        new byte[0],
                        null));
              }
              return response
                  .getBody()
                  .take(2)
                  .collectList()
                  .flatMap(
                      assessments ->
                          assessments.size() > 1
                              ? Mono.error(
                                  new DecodingException("Multiple retained invoice assessments"))
                              : Mono.justOrEmpty(assessments.stream().findFirst()));
            })
        .onErrorMap(
            WebClientResponseException.class,
            error ->
                error.getStatusCode().is2xxSuccessful() && error.getCause() != null
                    ? error.getCause()
                    : error)
        .onErrorResume(ebsApiClientErrorHandler::handleInvoiceAssessmentRetrieveError);
  }

  private void cancelInvoiceAssessmentBody(final Flux<InvoiceAssessmentDetails> body) {
    body.subscribe(
        new BaseSubscriber<>() {
          @Override
          protected void hookOnSubscribe(final Subscription subscription) {
            cancel();
          }
        });
  }

  /** Query parameters which identify a person or a case, and so must not be written to logs. */
  private static final Set<String> SENSITIVE_QUERY_PARAMS =
      Set.of(
          "client-surname",
          "assigned-to-user-id",
          "fee-earner-id",
          "case-reference-number",
          "provider-case-reference");

  /**
   * Replace the values of any personally identifying query parameters, so that a search can be
   * diagnosed from which filters were applied without their values reaching the logs.
   *
   * @param queryParams the query parameters to redact.
   * @return the query parameters, with sensitive values replaced by a marker.
   */
  private static Map<String, String> redact(final MultiValueMap<String, String> queryParams) {
    Map<String, String> redacted = new LinkedHashMap<>();
    queryParams.forEach(
        (key, values) ->
            redacted.put(
                key,
                SENSITIVE_QUERY_PARAMS.contains(key) ? "[redacted]" : String.join(",", values)));
    return redacted;
  }

  private static MultiValueMap<String, String> buildQueryParams(
      final int userId, final int providerId) {
    final MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
    addQueryParam(queryParams, "user-id", userId);
    addQueryParam(queryParams, "provider-id", providerId);
    return queryParams;
  }

  private static MultiValueMap<String, String> buildQueryParams(
      final NotificationSearchCriteria criteria,
      final int providerId,
      final Integer page,
      final Integer pageSize) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();

    addQueryParam(queryParams, "provider-id", providerId);
    addQueryParam(queryParams, "case-reference-number", criteria.getCaseReference());
    if (criteria.isOriginatesFromCase() && StringUtils.hasText(criteria.getCaseReference())) {
      addQueryParam(queryParams, "exact-case-reference", true);
    }
    addQueryParam(queryParams, "provider-case-reference", criteria.getProviderCaseReference());
    addQueryParam(queryParams, "assigned-to-user-id", criteria.getAssignedToUserId());
    addQueryParam(queryParams, "client-surname", criteria.getClientSurname());
    addQueryParam(queryParams, "fee-earner-id", criteria.getFeeEarnerId());
    addQueryParam(queryParams, "include-closed", criteria.isIncludeClosed());
    addQueryParam(queryParams, "notification-type", criteria.getNotificationType());
    addQueryParam(queryParams, "date-from", criteria.getNotificationFromDate());
    addQueryParam(queryParams, "date-to", criteria.getNotificationToDate());
    addQueryParam(queryParams, "page", page);
    addQueryParam(queryParams, "size", pageSize);
    addQueryParam(queryParams, "sort", criteria.getSort());
    return queryParams;
  }

  private static MultiValueMap<String, String> buildQueryParams(
      final CaseSearchCriteria criteria,
      final int providerId,
      final Integer page,
      final Integer pageSize) {
    final MultiValueMap<String, String> queryParams = createDefaultQueryParams();

    addQueryParam(queryParams, "provider-id", providerId);
    addQueryParam(queryParams, "case-reference-number", criteria.getCaseReference());
    addQueryParam(queryParams, "provider-case-reference", criteria.getProviderCaseReference());
    addQueryParam(queryParams, "case-status", criteria.getStatus());
    addQueryParam(queryParams, "fee-earner-id", criteria.getFeeEarnerId());
    addQueryParam(queryParams, "office-id", criteria.getOfficeId());
    addQueryParam(queryParams, "client-surname", criteria.getClientSurname());
    addQueryParam(queryParams, "page", page);
    addQueryParam(queryParams, "size", pageSize);
    return queryParams;
  }
}
