package uk.gov.laa.ccms.caab.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataBasicDetails;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.model.BaseClientDetail;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient;
import uk.gov.laa.ccms.caab.util.DateUtils;
import uk.gov.laa.ccms.caab.util.ReflectionUtils;
import uk.gov.laa.ccms.data.model.BaseClient;
import uk.gov.laa.ccms.data.model.CaseDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.ClientSummary;
import uk.gov.laa.ccms.data.model.SubmittedApplicationDetails;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

/** Service class to handle Clients. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ClientService {
  private final SoaApiClient soaApiClient;

  private final CaabApiClient caabApiClient;

  private final ClientDetailMapper clientDetailsMapper;
  private static final int POSSIBLE_DUPLICATE_SEARCH_SIZE = 200;

  private Duration possibleDuplicateTimeout = Duration.ofSeconds(5);

  private final EbsApiClient ebsApiClient;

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
    log.debug("Searching EBS clients");
    return ebsApiClient.getClients(clientSearchCriteria, page, size);
  }

  /**
   * Finds existing clients who may be the person being registered. A client matches when the first
   * name, a surname (current or at birth) and the date of birth are the same and so is the NI
   * number, the Home Office reference or the postcode. Both surnames are searched, and nothing is
   * looked up without an identifier to match on. A failed or slow lookup returns no matches, so it
   * never stops a registration.
   *
   * @param clientFlowFormData the details entered for the new client
   * @return the possible existing records, or an empty list
   */
  public List<PossibleDuplicateClient> findPossibleDuplicates(
      final ClientFlowFormData clientFlowFormData) {
    final ClientFormDataBasicDetails basic = clientFlowFormData.getBasicDetails();
    if (basic == null
        || !StringUtils.hasText(basic.getFirstName())
        || !StringUtils.hasText(basic.getSurnameAtBirth())
        || !StringUtils.hasText(basic.getDateOfBirth())) {
      return List.of();
    }
    final LocalDate dateOfBirth;
    try {
      dateOfBirth = DateUtils.convertToLocalDate(basic.getDateOfBirth());
    } catch (DateTimeParseException e) {
      return List.of();
    }

    final String postcode =
        Optional.ofNullable(clientFlowFormData.getAddressDetails())
            .filter(address -> !Boolean.TRUE.equals(address.getNoFixedAbode()))
            .map(ClientFormDataAddressDetails::getPostcode)
            .orElse(null);
    if (!StringUtils.hasText(basic.getNationalInsuranceNumber())
        && !StringUtils.hasText(basic.getHomeOfficeNumber())
        && !StringUtils.hasText(postcode)) {
      return List.of();
    }

    final Set<String> surnames = normalisedValues(basic.getSurname(), basic.getSurnameAtBirth());
    final List<ClientSummary> candidates;
    try {
      candidates =
          Flux.fromIterable(surnames)
              .flatMap(
                  surname -> {
                    final ClientSearchCriteria criteria = new ClientSearchCriteria();
                    criteria.setForename(basic.getFirstName().trim());
                    criteria.setSurname(surname);
                    criteria.setDateOfBirth(basic.getDateOfBirth());
                    return ebsApiClient.getClients(criteria, 0, POSSIBLE_DUPLICATE_SEARCH_SIZE);
                  })
              .flatMapIterable(
                  details ->
                      details.getContent() == null
                          ? List.<ClientSummary>of()
                          : details.getContent())
              .collectList()
              .timeout(possibleDuplicateTimeout)
              .block();
    } catch (RuntimeException e) {
      log.warn("Possible duplicate client check failed: {}", e.getClass().getSimpleName());
      return List.of();
    }
    if (candidates == null) {
      return List.of();
    }

    final Set<String> seen = new HashSet<>();
    return candidates.stream()
        .filter(client -> seen.add(client.getClientReferenceNumber()))
        .filter(client -> basic.getFirstName().trim().equalsIgnoreCase(trim(client.getFirstName())))
        .filter(client -> dateOfBirth.equals(client.getDateOfBirth()))
        .filter(
            client ->
                normalisedValues(client.getSurname(), client.getSurnameAtBirth()).stream()
                    .anyMatch(surnames::contains))
        .map(
            client ->
                matchedOn(basic, postcode, client)
                    .map(
                        matchedOn ->
                            new PossibleDuplicateClient(
                                client.getClientReferenceNumber(),
                                client.getFirstName(),
                                client.getSurname(),
                                client.getDateOfBirth(),
                                client.getPostalCode(),
                                matchedOn)))
        .flatMap(Optional::stream)
        .toList();
  }

  private static Optional<PossibleDuplicateClient.MatchedOn> matchedOn(
      final ClientFormDataBasicDetails basic, final String postcode, final ClientSummary client) {
    if (sameIdentifier(basic.getNationalInsuranceNumber(), client.getNationalInsuranceNumber())) {
      return Optional.of(PossibleDuplicateClient.MatchedOn.NATIONAL_INSURANCE_NUMBER);
    }
    if (sameIdentifier(basic.getHomeOfficeNumber(), client.getHomeOfficeReference())) {
      return Optional.of(PossibleDuplicateClient.MatchedOn.HOME_OFFICE_REFERENCE);
    }
    if (sameIdentifier(postcode, client.getPostalCode())) {
      return Optional.of(PossibleDuplicateClient.MatchedOn.POSTCODE);
    }
    return Optional.empty();
  }

  private static boolean sameIdentifier(final String entered, final String existing) {
    final String normalised = normalise(entered);
    return normalised != null && normalised.equals(normalise(existing));
  }

  private static Set<String> normalisedValues(final String... values) {
    return Stream.of(values)
        .map(ClientService::trim)
        .filter(StringUtils::hasText)
        .map(String::toUpperCase)
        .collect(Collectors.toSet());
  }

  private static String normalise(final String value) {
    return StringUtils.hasText(value) ? value.replaceAll("\\s", "").toUpperCase() : null;
  }

  private static String trim(final String value) {
    return value == null ? null : value.trim();
  }

  /**
   * Finds the client a case belongs to, so client search results can be flagged against a searched
   * LAA case reference. Only the provider's own cases can be looked up.
   *
   * @param caseReference the LAA case reference searched for
   * @param user the logged-in user
   * @return the client reference of the case, or empty when the provider has no such case
   */
  public Optional<String> getClientReferenceForCase(
      final String caseReference, final UserDetail user) {
    try {
      return Optional.ofNullable(
              ebsApiClient
                  .getCase(caseReference, user.getProvider().getId(), user.getLoginId())
                  .block())
          .map(CaseDetail::getApplicationDetails)
          .map(SubmittedApplicationDetails::getClient)
          .map(BaseClient::getClientReferenceNumber);
    } catch (EbsApiClientException e) {
      if (e.hasHttpStatus(HttpStatus.NOT_FOUND)) {
        return Optional.empty();
      }
      throw e;
    }
  }

  /**
   * Fetches detailed client information based on a given client reference number.
   *
   * @param clientReferenceNumber The client's reference number.
   * @return A Mono wrapping the ClientDetail.
   */
  public Mono<ClientDetail> getClient(final String clientReferenceNumber) {
    log.debug("EBS Client to get using reference: {}", clientReferenceNumber);
    return ebsApiClient.getClient(clientReferenceNumber);
  }

  /**
   * Fetches the transaction status for a client transaction.
   *
   * @param transactionId The transaction id for the client transaction in soa.
   * @return A Mono wrapping the TransactionStatus.
   */
  public Mono<TransactionStatus> getClientStatus(final String transactionId) {
    log.debug("EBS Client Status to get using transaction Id: {}", transactionId);
    return ebsApiClient.getClientStatus(transactionId);
  }

  /**
   * Creates a client based on a given client details.
   *
   * @param clientFlowFormData The client's details.
   * @param user The user.
   * @return A Mono wrapping the ClientCreated transaction id.
   */
  public Mono<ClientTransactionResponse> createClient(
      final ClientFlowFormData clientFlowFormData, final UserDetail user) {

    ReflectionUtils.nullifyStrings(clientFlowFormData.getBasicDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getContactDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getAddressDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getMonitoringDetails());
    return soaApiClient.postClient(
        clientDetailsMapper.toClientDetail(clientFlowFormData).getDetails(),
        user.getLoginId(),
        user.getUserType());
  }

  /**
   * Updates a client based on a given client details.
   *
   * @param clientFlowFormData The client's details
   * @param user The user.
   * @return A Mono wrapping the ClientCreated transaction id.
   */
  public Mono<ClientTransactionResponse> updateClient(
      final String clientReferenceNumber,
      final ClientFlowFormData clientFlowFormData,
      final UserDetail user) {

    ReflectionUtils.nullifyStrings(clientFlowFormData.getBasicDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getContactDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getAddressDetails());
    ReflectionUtils.nullifyStrings(clientFlowFormData.getMonitoringDetails());
    return soaApiClient.putClient(
        clientReferenceNumber,
        clientDetailsMapper.toClientDetail(clientFlowFormData).getDetails(),
        user.getLoginId(),
        user.getUserType());
  }

  /**
   * Updates the client details stored against all applications with the client ref in the TDS.
   *
   * @param clientReferenceNumber The client's reference id
   * @param user The user.
   * @param baseClient The client details to update.
   * @return A Mono wrapping the ClientCreated transaction id.
   */
  public Mono<Void> updateClientNames(
      final String clientReferenceNumber,
      final UserDetail user,
      final BaseClientDetail baseClient) {

    return caabApiClient.updateClient(clientReferenceNumber, user.getLoginId(), baseClient);
  }
}
