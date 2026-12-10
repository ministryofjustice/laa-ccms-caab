package uk.gov.laa.ccms.caab.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.util.SoaModelUtils.createContractDetail;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.FeeEarnerList;
import uk.gov.laa.ccms.data.model.ProviderContactList;
import uk.gov.laa.ccms.data.model.ProviderDetail;
import uk.gov.laa.ccms.data.model.ProviderOfficeDetail;
import uk.gov.laa.ccms.soa.gateway.model.ContractDetails;

@ExtendWith(MockitoExtension.class)
public class ProviderServiceTest {
  @Mock private SoaApiClient soaApiClient;

  @Mock private EbsApiClient ebsApiClient;

  @InjectMocks private ProviderService providerService;

  @Test
  void getCategoryOfLawCodes_returnData() {

    Integer providerFirmId = 123;
    Integer officeId = 345;
    String loginId = "user1";
    String userType = "userType";

    ContractDetails contractDetails =
        new ContractDetails()
            .addContractsItem(createContractDetail("CAT1", true, true))
            .addContractsItem(createContractDetail("CAT2", true, true));

    when(soaApiClient.getContractDetails(providerFirmId, officeId, loginId, userType))
        .thenReturn(Mono.just(contractDetails));

    List<String> response =
        providerService.getCategoryOfLawCodes(
            providerFirmId, officeId, loginId, userType, Boolean.TRUE);

    assertNotNull(response);
    assertEquals(2, response.size());
    assertEquals("CAT1", response.getFirst());
    assertEquals("CAT2", response.get(1));
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "null, true, true, CAT2, true, true, true",
        "CAT1, null, true, CAT2, true, true, true",
        "CAT1, false, null, CAT2, false, true, false",
        "CAT1, false, false, CAT2, false, true, false"
      },
      nullValues = {"null"})
  void getCategoryOfLawCodes_filtersCorrectly(
      String cat1,
      Boolean newMatters1,
      Boolean remAuth1,
      String cat2,
      Boolean newMatters2,
      Boolean remAuth2,
      Boolean initialApp) {

    Integer providerFirmId = 123;
    Integer officeId = 345;
    String loginId = "user1";
    String userType = "userType";

    ContractDetails contractDetails =
        new ContractDetails()
            .addContractsItem(createContractDetail(cat1, newMatters1, remAuth1))
            .addContractsItem(createContractDetail(cat2, newMatters2, remAuth2));

    when(soaApiClient.getContractDetails(providerFirmId, officeId, loginId, userType))
        .thenReturn(Mono.just(contractDetails));

    List<String> response =
        providerService.getCategoryOfLawCodes(
            providerFirmId, officeId, loginId, userType, initialApp);

    assertNotNull(response);
    assertEquals(1, response.size());
    assertEquals(cat2, response.getFirst());
  }

  @Test
  void getProvider_returnsData() {
    Integer providerId = 123;
    ProviderDetail providerDetail = new ProviderDetail();

    when(ebsApiClient.getProvider(providerId)).thenReturn(Mono.just(providerDetail));

    Mono<ProviderDetail> providerMono = providerService.getProvider(providerId);

    StepVerifier.create(providerMono).expectNext(providerDetail).verifyComplete();
  }

  @Test
  void getFeeEarners_returnsTheListedFeeEarners() {
    List<ContactDetail> feeEarners = List.of(new ContactDetail().id(1).name("a fee earner"));
    when(ebsApiClient.getProviderFeeEarners(123))
        .thenReturn(Mono.just(new FeeEarnerList().feeEarners(feeEarners)));

    StepVerifier.create(providerService.getFeeEarners(123)).expectNext(feeEarners).verifyComplete();
  }

  @Test
  void getFeeEarners_treatsAMissingListAsEmpty() {
    when(ebsApiClient.getProviderFeeEarners(123))
        .thenReturn(Mono.just(new FeeEarnerList().feeEarners(null)));

    StepVerifier.create(providerService.getFeeEarners(123)).expectNext(List.of()).verifyComplete();
  }

  @Test
  void getOfficeFeeEarners_returnsTheOfficesFeeEarners() {
    ContactDetail feeEarner = new ContactDetail().id(2).name("a fee earner");
    when(ebsApiClient.getProviderOfficeFeeEarners(123, 1))
        .thenReturn(Mono.just(new FeeEarnerList().addFeeEarnersItem(feeEarner)));

    StepVerifier.create(providerService.getOfficeFeeEarners(123, 1))
        .expectNext(List.of(feeEarner))
        .verifyComplete();
  }

  @Test
  void getOfficeFeeEarners_withNoOfficeIsEmptyWithoutACall() {
    StepVerifier.create(providerService.getOfficeFeeEarners(123, null))
        .expectNext(List.of())
        .verifyComplete();

    verifyNoInteractions(ebsApiClient);
  }

  @Test
  void getContacts_returnsTheProvidersContacts() {
    ContactDetail contact = new ContactDetail().id(401).name("a contact");
    when(ebsApiClient.getProviderContacts(123))
        .thenReturn(Mono.just(new ProviderContactList().addContactsItem(contact)));

    StepVerifier.create(providerService.getContacts(123))
        .expectNext(List.of(contact))
        .verifyComplete();
  }

  @Test
  void getContacts_treatsAMissingListAsEmpty() {
    when(ebsApiClient.getProviderContacts(123))
        .thenReturn(Mono.just(new ProviderContactList().contacts(null)));

    StepVerifier.create(providerService.getContacts(123)).expectNext(List.of()).verifyComplete();
  }

  @Test
  void getProviderOffice_returnsTheOffice() {
    ProviderOfficeDetail office = new ProviderOfficeDetail().providerId(123);
    when(ebsApiClient.getProviderOffice(123, 456)).thenReturn(Mono.just(office));

    StepVerifier.create(providerService.getProviderOffice(123, 456))
        .expectNext(office)
        .verifyComplete();
  }
}
