package uk.gov.laa.ccms.caab.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.model.BaseClientDetail;
import uk.gov.laa.ccms.caab.util.ReflectionUtils;
import uk.gov.laa.ccms.data.model.BaseClient;
import uk.gov.laa.ccms.data.model.CaseDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.ClientDetails;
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
