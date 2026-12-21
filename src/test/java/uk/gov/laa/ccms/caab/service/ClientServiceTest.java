package uk.gov.laa.ccms.caab.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.ClientActionConstants.ACTION_CREATE;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildClientDetail;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataBasicDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataContactDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataMonitoringDetails;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient;
import uk.gov.laa.ccms.data.model.BaseClient;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.CaseDetail;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.ClientSummary;
import uk.gov.laa.ccms.data.model.SubmittedApplicationDetails;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientDetailDetails;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

@ExtendWith(MockitoExtension.class)
public class ClientServiceTest {
  @Mock private SoaApiClient soaApiClient;
  @Mock private EbsApiClient ebsApiClient;

  @Mock private ClientDetailMapper clientDetailMapper;

  @InjectMocks private ClientService clientService;

  @Test
  void getClient_returnsClientDetails_Successful() {
    String clientReferenceNumber = "CLIENT123";

    when(ebsApiClient.getClient(clientReferenceNumber)).thenReturn(Mono.just(buildClientDetail()));

    StepVerifier.create(clientService.getClient(clientReferenceNumber))
        .expectNextMatches(clientDetail -> "12345".equals(clientDetail.getClientReferenceNumber()))
        .verifyComplete();
  }

  @Test
  void getClients_ReturnsClientDetails_Successful() {
    ClientSearchCriteria clientSearchCriteria = new ClientSearchCriteria();
    String firstName = "John";
    String lastName = "Doe";

    int page = 0;
    int size = 10;

    clientSearchCriteria.setForename(firstName);
    clientSearchCriteria.setSurname(lastName);

    ClientDetails mockClientDetails = new ClientDetails();

    when(ebsApiClient.getClients(clientSearchCriteria, page, size))
        .thenReturn(Mono.just(mockClientDetails));

    Mono<ClientDetails> clientDetailsMono =
        clientService.getClients(clientSearchCriteria, page, size);

    StepVerifier.create(clientDetailsMono)
        .expectNextMatches(clientDetails -> clientDetails == mockClientDetails)
        .verifyComplete();
  }

  @Test
  void getClientStatus_ReturnsClientStatus_Successful() {
    String transactionId = "TRANS123";

    TransactionStatus mockClientStatus = new TransactionStatus();

    when(ebsApiClient.getClientStatus(transactionId)).thenReturn(Mono.just(mockClientStatus));

    Mono<TransactionStatus> clientStatusMono = clientService.getClientStatus(transactionId);

    StepVerifier.create(clientStatusMono)
        .expectNextMatches(clientStatus -> clientStatus == mockClientStatus)
        .verifyComplete();
  }

  @Test
  void postClient_ReturnsTransactionId_Successful() {
    ClientDetail clientDetail = new ClientDetail();
    ClientDetailDetails clientDetailDetails = new ClientDetailDetails();
    clientDetail.setDetails(clientDetailDetails);

    ClientFormDataBasicDetails basicDetails = new ClientFormDataBasicDetails();
    ClientFormDataContactDetails contactDetails = new ClientFormDataContactDetails();
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    ClientFormDataMonitoringDetails monitoringDetails = new ClientFormDataMonitoringDetails();
    ClientFlowFormData clientFlowFormData = new ClientFlowFormData(ACTION_CREATE);
    clientFlowFormData.setBasicDetails(basicDetails);
    clientFlowFormData.setContactDetails(contactDetails);
    clientFlowFormData.setAddressDetails(addressDetails);
    clientFlowFormData.setMonitoringDetails(monitoringDetails);

    String loginId = "user1";
    String userType = "userType";

    ClientTransactionResponse mockClientCreated = new ClientTransactionResponse();
    UserDetail userDetail = new UserDetail();
    userDetail.setLoginId(loginId);
    userDetail.setUserType(userType);

    when(clientDetailMapper.toClientDetail(any())).thenReturn(clientDetail);

    when(soaApiClient.postClient(clientDetailDetails, loginId, userType))
        .thenReturn(Mono.just(mockClientCreated));

    Mono<ClientTransactionResponse> clientCreatedMono =
        clientService.createClient(clientFlowFormData, userDetail);

    StepVerifier.create(clientCreatedMono)
        .expectNextMatches(clientCreated -> clientCreated == mockClientCreated)
        .verifyComplete();
  }

  @Test
  void updateClient_ReturnsTransactionId_Successful() {
    ClientDetail clientDetail = new ClientDetail();
    ClientDetailDetails clientDetailDetails = new ClientDetailDetails();
    clientDetail.setDetails(clientDetailDetails);

    ClientFormDataBasicDetails basicDetails = new ClientFormDataBasicDetails();
    ClientFormDataContactDetails contactDetails = new ClientFormDataContactDetails();
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    ClientFormDataMonitoringDetails monitoringDetails = new ClientFormDataMonitoringDetails();
    ClientFlowFormData clientFlowFormData = new ClientFlowFormData(ACTION_CREATE);
    clientFlowFormData.setBasicDetails(basicDetails);
    clientFlowFormData.setContactDetails(contactDetails);
    clientFlowFormData.setAddressDetails(addressDetails);
    clientFlowFormData.setMonitoringDetails(monitoringDetails);

    String loginId = "user1";
    String userType = "userType";
    String clientReferenceNumber = "1234";

    ClientTransactionResponse mockClientUpdated = new ClientTransactionResponse();
    UserDetail userDetail = new UserDetail();
    userDetail.setLoginId(loginId);
    userDetail.setUserType(userType);

    when(clientDetailMapper.toClientDetail(any())).thenReturn(clientDetail);

    when(soaApiClient.putClient(clientReferenceNumber, clientDetailDetails, loginId, userType))
        .thenReturn(Mono.just(mockClientUpdated));

    Mono<ClientTransactionResponse> clientUpdatedMono =
        clientService.updateClient(clientReferenceNumber, clientFlowFormData, userDetail);

    StepVerifier.create(clientUpdatedMono)
        .expectNextMatches(clientUpdated -> clientUpdated == mockClientUpdated)
        .verifyComplete();
  }

  @Test
  void getClientReferenceForCaseReturnsTheClientOfTheCase() {
    UserDetail user = new UserDetail().loginId("login").provider(new BaseProvider().id(123));
    CaseDetail caseDetail =
        new CaseDetail()
            .applicationDetails(
                new SubmittedApplicationDetails()
                    .client(new BaseClient().clientReferenceNumber("67337240")));
    when(ebsApiClient.getCase("300000000001", 123L, "login")).thenReturn(Mono.just(caseDetail));

    assertEquals(
        Optional.of("67337240"), clientService.getClientReferenceForCase("300000000001", user));
  }

  @Test
  void getClientReferenceForCaseIsEmptyWhenTheProviderHasNoSuchCase() {
    UserDetail user = new UserDetail().loginId("login").provider(new BaseProvider().id(123));
    when(ebsApiClient.getCase("300000000001", 123L, "login"))
        .thenReturn(Mono.error(new EbsApiClientException("Not found", HttpStatus.NOT_FOUND)));

    assertEquals(Optional.empty(), clientService.getClientReferenceForCase("300000000001", user));
  }

  @Test
  void getClientReferenceForCasePropagatesFailuresOtherThanNotFound() {
    UserDetail user = new UserDetail().loginId("login").provider(new BaseProvider().id(123));
    EbsApiClientException outage =
        new EbsApiClientException("Unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    when(ebsApiClient.getCase("300000000001", 123L, "login")).thenReturn(Mono.error(outage));

    assertSame(
        outage,
        assertThrows(
            EbsApiClientException.class,
            () -> clientService.getClientReferenceForCase("300000000001", user)));
  }

  private static ClientFlowFormData registration(
      String firstName, String surname, String nino, String homeOffice, String postcode) {
    ClientFormDataBasicDetails basic = new ClientFormDataBasicDetails();
    basic.setFirstName(firstName);
    basic.setSurname(surname);
    basic.setSurnameAtBirth("Smith");
    basic.setDateOfBirth("01/02/1990");
    basic.setNationalInsuranceNumber(nino);
    basic.setHomeOfficeNumber(homeOffice);
    ClientFormDataAddressDetails address = new ClientFormDataAddressDetails();
    address.setPostcode(postcode);
    ClientFlowFormData form = new ClientFlowFormData("create");
    form.setBasicDetails(basic);
    form.setAddressDetails(address);
    return form;
  }

  private static ClientSummary existingClient() {
    return new ClientSummary()
        .clientReferenceNumber("12345")
        .firstName("JOHN")
        .surname("Jones")
        .surnameAtBirth("Smith")
        .dateOfBirth(LocalDate.of(1990, 2, 1))
        .nationalInsuranceNumber("AB123456C")
        .homeOfficeReference("HO 123")
        .postalCode("SW1A 1AA");
  }

  private void existingClients(ClientSummary... clients) {
    when(ebsApiClient.getClients(any(), eq(0), eq(200)))
        .thenReturn(Mono.just(new ClientDetails().content(List.of(clients))));
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "null",
      value = {
        "John, Jones, ab 12 34 56 c, null, null, NATIONAL_INSURANCE_NUMBER",
        "john, Jones, null, ho123, null, HOME_OFFICE_REFERENCE",
        "John, Smith, null, null, sw1a1aa, POSTCODE",
        "John, Jones, ZZ999999Z, null, SW1A 1AA, POSTCODE"
      })
  void findPossibleDuplicatesFlagsTheSharedIdentifier(
      String firstName,
      String surname,
      String nino,
      String homeOffice,
      String postcode,
      PossibleDuplicateClient.MatchedOn expected) {
    existingClients(existingClient());

    List<PossibleDuplicateClient> matches =
        clientService.findPossibleDuplicates(
            registration(firstName, surname, nino, homeOffice, postcode));

    assertEquals(1, matches.size());
    assertEquals("12345", matches.getFirst().clientReferenceNumber());
    assertEquals(expected, matches.getFirst().matchedOn());
  }

  @Test
  void findPossibleDuplicatesSearchesBothSurnamesWithTheDateOfBirth() {
    existingClients();

    clientService.findPossibleDuplicates(registration("John", "Jones", "AB123456C", null, null));

    for (String surname : List.of("SMITH", "JONES")) {
      verify(ebsApiClient)
          .getClients(
              argThat(
                  criteria ->
                      criteria != null
                          && "John".equals(criteria.getForename())
                          && surname.equals(criteria.getSurname())
                          && "01/02/1990".equals(criteria.getDateOfBirth())),
              eq(0),
              eq(200));
    }
  }

  @Test
  void findPossibleDuplicatesFindsAClientSharingOnlyTheCurrentSurname() {
    when(ebsApiClient.getClients(
            argThat(c -> c != null && "SMITH".equals(c.getSurname())), eq(0), eq(200)))
        .thenReturn(Mono.just(new ClientDetails().content(List.of())));
    when(ebsApiClient.getClients(
            argThat(c -> c != null && "JONES".equals(c.getSurname())), eq(0), eq(200)))
        .thenReturn(
            Mono.just(
                new ClientDetails().content(List.of(existingClient().surnameAtBirth("Brown")))));

    List<PossibleDuplicateClient> matches =
        clientService.findPossibleDuplicates(
            registration("John", "Jones", "AB123456C", null, null));

    assertEquals(List.of("12345"), matches.stream().map(m -> m.clientReferenceNumber()).toList());
  }

  @Test
  void findPossibleDuplicatesListsAClientFoundByBothSurnamesOnce() {
    existingClients(existingClient());

    assertEquals(
        1,
        clientService
            .findPossibleDuplicates(registration("John", "Jones", "AB123456C", null, null))
            .size());
  }

  @Test
  void findPossibleDuplicatesReturnsNothingWhenTheLookupStalls() {
    ReflectionTestUtils.setField(clientService, "possibleDuplicateTimeout", Duration.ofMillis(50));
    when(ebsApiClient.getClients(any(), eq(0), eq(200))).thenReturn(Mono.never());

    assertEquals(
        List.of(),
        clientService.findPossibleDuplicates(
            registration("John", "Jones", "AB123456C", null, null)));
  }

  @Test
  void findPossibleDuplicatesIgnoresClientsSharingNoIdentifier() {
    existingClients(existingClient());

    assertEquals(
        List.of(),
        clientService.findPossibleDuplicates(
            registration("John", "Jones", "ZZ999999Z", "HO999", "LS1 1AA")));
  }

  @Test
  void findPossibleDuplicatesIgnoresClientsWithADifferentNameOrDateOfBirth() {
    existingClients(
        existingClient().firstName("Johnny"),
        existingClient().dateOfBirth(LocalDate.of(1990, 2, 2)),
        existingClient().surname("Brown").surnameAtBirth("Smithson"));

    assertEquals(
        List.of(),
        clientService.findPossibleDuplicates(
            registration("John", "Jones", "AB123456C", null, null)));
  }

  @Test
  void findPossibleDuplicatesIgnoresThePostcodeOfAClientWithNoFixedAbode() {
    existingClients(existingClient());
    ClientFlowFormData form = registration("John", "Jones", "ZZ999999Z", null, "SW1A 1AA");
    form.getAddressDetails().setNoFixedAbode(true);

    assertEquals(List.of(), clientService.findPossibleDuplicates(form));
  }

  @Test
  void findPossibleDuplicatesReturnsNothingWhenTheLookupFails() {
    when(ebsApiClient.getClients(any(), eq(0), eq(200)))
        .thenReturn(Mono.error(new EbsApiClientException("Unavailable")));

    assertEquals(
        List.of(),
        clientService.findPossibleDuplicates(
            registration("John", "Jones", "AB123456C", null, null)));
  }

  @Test
  void findPossibleDuplicatesSkipsTheLookupWithoutAnIdentifierToMatchOn() {
    ClientFlowFormData noFixedAbode = registration("John", "Jones", " ", null, "SW1A 1AA");
    noFixedAbode.getAddressDetails().setNoFixedAbode(true);

    assertEquals(
        List.of(),
        clientService.findPossibleDuplicates(registration("John", "Jones", null, null, null)));
    assertEquals(List.of(), clientService.findPossibleDuplicates(noFixedAbode));
    verify(ebsApiClient, never()).getClients(any(), any(), any());
  }

  @Test
  void findPossibleDuplicatesSkipsTheLookupWithoutBasicDetails() {
    assertEquals(List.of(), clientService.findPossibleDuplicates(new ClientFlowFormData("create")));
    verify(ebsApiClient, never()).getClients(any(), any(), any());
  }
}
