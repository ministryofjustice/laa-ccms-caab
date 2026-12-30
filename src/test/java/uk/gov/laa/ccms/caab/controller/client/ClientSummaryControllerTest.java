package uk.gov.laa.ccms.caab.controller.client;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CONTACT_TITLE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CORRESPONDENCE_LANGUAGE;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_CORRESPONDENCE_METHOD;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DISABILITY;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_ETHNIC_ORIGIN;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_GENDER;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_MARITAL_STATUS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import java.util.List;
import java.util.Optional;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataBasicDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataContactDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataMonitoringDetails;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientAddressDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientBasicDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientContactDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientEqualOpportunitiesMonitoringDetailsValidator;
import uk.gov.laa.ccms.caab.logging.LogCapture;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient.MatchedOn;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

@ExtendWith(MockitoExtension.class)
public class ClientSummaryControllerTest {

  @Mock private ClientService clientService;

  @Mock private LookupService lookupService;

  @Mock private ClientBasicDetailsValidator basicValidator;

  @Mock private ClientContactDetailsValidator contactValidator;

  @Mock private ClientEqualOpportunitiesMonitoringDetailsValidator opportunitiesValidator;

  @Mock private ClientDetailMapper clientDetailsMapper;

  private ClientSummaryController clientSummaryController;

  private final LocalValidatorFactoryBean beanValidator = new LocalValidatorFactoryBean();

  private MockMvc mockMvc;

  private CommonLookupValueDetail titleLookupValueDetail;
  private CommonLookupValueDetail countryLookupValueDetail;
  private CommonLookupValueDetail genderLookupValueDetail;
  private CommonLookupValueDetail maritalStatusLookupValueDetail;
  private CommonLookupValueDetail ethnicityLookupValueDetail;
  private CommonLookupValueDetail disabilityLookupValueDetail;
  private CommonLookupValueDetail correspondenceMethodLookupValueDetail;
  private CommonLookupValueDetail correspondenceLanguageLookupValueDetail;

  private ClientFlowFormData clientFlowFormData;

  private static final UserDetail userDetails =
      new UserDetail().userId(1).userType("testUserType").loginId("testLoginId");

  @BeforeEach
  public void setup() {
    beanValidator.afterPropertiesSet();
    clientSummaryController =
        new ClientSummaryController(
            lookupService,
            clientService,
            clientDetailsMapper,
            new ClientAddressDetailsValidator(),
            beanValidator);
    mockMvc = MockMvcBuilders.standaloneSetup(clientSummaryController).build();

    clientFlowFormData = new ClientFlowFormData("create");
    clientFlowFormData.setBasicDetails(new ClientFormDataBasicDetails());
    clientFlowFormData.setContactDetails(new ClientFormDataContactDetails());
    final ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    addressDetails.setCountry("GBR");
    addressDetails.setPostcode("SA5 8AB");
    addressDetails.setAddressLine1("10 Example Street");
    addressDetails.setCityTown("Swansea");
    clientFlowFormData.setAddressDetails(addressDetails);
    clientFlowFormData.setMonitoringDetails(new ClientFormDataMonitoringDetails());

    titleLookupValueDetail = new CommonLookupValueDetail();
    countryLookupValueDetail = new CommonLookupValueDetail();
    genderLookupValueDetail = new CommonLookupValueDetail();
    maritalStatusLookupValueDetail = new CommonLookupValueDetail();
    ethnicityLookupValueDetail = new CommonLookupValueDetail();
    disabilityLookupValueDetail = new CommonLookupValueDetail();
    correspondenceMethodLookupValueDetail = new CommonLookupValueDetail();
    correspondenceLanguageLookupValueDetail = new CommonLookupValueDetail();
  }

  @AfterEach
  void closeValidator() {
    beanValidator.close();
  }

  @Test
  @DisplayName("Client summary lists existing records the new client may duplicate")
  void clientDetailsSummaryAddsPossibleDuplicates() throws Exception {
    when(lookupService.getClientLookups(any())).thenReturn(List.of());
    when(lookupService.addCommonLookupsToModel(anyList(), any(Model.class)))
        .thenReturn(Mono.empty());
    List<PossibleDuplicateClient> duplicates =
        List.of(
            new PossibleDuplicateClient(
                "12345", "John", "Smith", null, "SW1A 1AA", MatchedOn.NATIONAL_INSURANCE_NUMBER));
    when(clientService.findPossibleDuplicates(clientFlowFormData)).thenReturn(duplicates);

    mockMvc
        .perform(
            get("/application/client/details/summary")
                .flashAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().isOk())
        .andExpect(model().attribute("possibleDuplicateClients", duplicates));
  }

  @Test
  @DisplayName("Test client details summary without correspondence language")
  void testClientDetailsSummary_Get() throws Exception {

    when(lookupService.getClientLookups(any()))
        .thenReturn(
            List.of(
                Pair.of(COMMON_VALUE_CONTACT_TITLE, Mono.just(Optional.of(titleLookupValueDetail))),
                Pair.of(COMMON_VALUE_GENDER, Mono.just(Optional.of(genderLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_MARITAL_STATUS,
                    Mono.just(Optional.of(maritalStatusLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_ETHNIC_ORIGIN, Mono.just(Optional.of(ethnicityLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_DISABILITY, Mono.just(Optional.of(disabilityLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_CORRESPONDENCE_METHOD,
                    Mono.just(Optional.of(correspondenceMethodLookupValueDetail)))));

    when(lookupService.addCommonLookupsToModel(anyList(), any(Model.class)))
        .thenReturn(Mono.empty());

    mockMvc
        .perform(
            get("/application/client/details/summary")
                .flashAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/client-summary-details"));

    verify(lookupService, times(1)).getClientLookups(any());
    verify(lookupService, times(1)).addCommonLookupsToModel(anyList(), any(Model.class));
    verify(lookupService, never()).getCommonValue(eq(COMMON_VALUE_CORRESPONDENCE_LANGUAGE), any());
  }

  @Test
  @DisplayName("Test client details summary with correspondence language")
  void testClientDetailsSummary_Get_withCorrespondenceLanguage() throws Exception {
    final String testLanguage = "TEST";
    clientFlowFormData.getContactDetails().setCorrespondenceLanguage(testLanguage);

    when(lookupService.getClientLookups(any()))
        .thenReturn(
            List.of(
                Pair.of(COMMON_VALUE_CONTACT_TITLE, Mono.just(Optional.of(titleLookupValueDetail))),
                Pair.of(COMMON_VALUE_GENDER, Mono.just(Optional.of(genderLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_MARITAL_STATUS,
                    Mono.just(Optional.of(maritalStatusLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_ETHNIC_ORIGIN, Mono.just(Optional.of(ethnicityLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_DISABILITY, Mono.just(Optional.of(disabilityLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_CORRESPONDENCE_METHOD,
                    Mono.just(Optional.of(correspondenceMethodLookupValueDetail))),
                Pair.of(
                    COMMON_VALUE_CORRESPONDENCE_LANGUAGE,
                    Mono.just(Optional.of(correspondenceLanguageLookupValueDetail)))));

    when(lookupService.addCommonLookupsToModel(anyList(), any(Model.class)))
        .thenReturn(Mono.empty());

    mockMvc
        .perform(
            get("/application/client/details/summary")
                .flashAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/client-summary-details"));

    verify(lookupService, times(1)).getClientLookups(any());
    verify(lookupService, times(1)).addCommonLookupsToModel(anyList(), any(Model.class));
  }

  @ParameterizedTest
  @CsvSource({"false, UNKNOWN", "true, NONE"})
  void submissionLogsHowTheAddressWasCapturedButNotTheAddress(
      final boolean noFixedAbode, final String expectedSource) throws Exception {
    if (noFixedAbode) {
      final ClientFormDataAddressDetails noAddress = new ClientFormDataAddressDetails();
      noAddress.setNoFixedAbode(true);
      clientFlowFormData.setAddressDetails(noAddress);
    }
    when(clientService.createClient(any(), any()))
        .thenReturn(Mono.just(new ClientTransactionResponse().transactionId("tx-1")));

    try (LogCapture log = new LogCapture(ClientSummaryController.class)) {
      mockMvc
          .perform(
              post("/application/client/details/summary")
                  .sessionAttr(USER_DETAILS, userDetails)
                  .flashAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
          .andExpect(status().is3xxRedirection());

      assertThat(
          log.text(),
          containsString(
              "Client create submitted with address source "
                  + expectedSource
                  + " (transaction tx-1)"));
      assertThat(log.text(), not(containsString("10 Example Street")));
    }
  }

  @Test
  void testClientDetailsSummary_Post() throws Exception {
    when(clientService.createClient(any(), any()))
        .thenReturn(Mono.just(new ClientTransactionResponse()));

    mockMvc
        .perform(
            post("/application/client/details/summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .flashAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create"));

    verify(clientService).createClient(any(), any());
  }

  @Test
  @DisplayName("Client details summary GET ignores request parameters")
  void testClientDetailsSummary_GetIgnoresRequestParameters() throws Exception {
    when(lookupService.getClientLookups(any())).thenReturn(List.of());
    when(lookupService.addCommonLookupsToModel(anyList(), any(Model.class)))
        .thenReturn(Mono.empty());

    mockMvc
        .perform(
            get("/application/client/details/summary")
                .param("basicDetails.dateOfBirth", "17/06/2000")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().isOk());

    assertNull(clientFlowFormData.getBasicDetails().getDateOfBirth());
  }

  @Test
  @DisplayName("Client details summary POST ignores request parameters")
  void testClientDetailsSummary_PostIgnoresRequestParameters() throws Exception {
    when(clientService.createClient(any(), any()))
        .thenReturn(Mono.just(new ClientTransactionResponse()));

    mockMvc
        .perform(
            post("/application/client/details/summary")
                .param("basicDetails.dateOfBirth", "17/06/2000")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().is3xxRedirection());

    assertNull(clientFlowFormData.getBasicDetails().getDateOfBirth());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void submissionWithoutBasicDetailsReturnsToBasicDetails(final boolean hasSavedAddress)
      throws Exception {
    clientFlowFormData.setContactDetails(null);
    clientFlowFormData.setBasicDetails(null);
    if (!hasSavedAddress) {
      clientFlowFormData.setAddressDetails(null);
    }

    mockMvc
        .perform(
            post("/application/client/details/summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(SUBMISSION_RESULT, "previous-result")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "previous-transaction"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/basic"))
        .andExpect(flash().attributeCount(0))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "previous-result"))
        .andExpect(request().sessionAttribute(SUBMISSION_TRANSACTION_ID, "previous-transaction"));

    verify(clientService, never()).createClient(any(), any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "missing",
        "size",
        "characters",
        "doubleSpaces",
        "postcode",
        "country",
        "countryMarkup",
        "buildingMarkup",
        "addressLine1",
        "cityTown",
        "staleVulnerable",
        "noFixedAbodeWithAddress"
      })
  void submissionRejectsMissingOrInvalidSavedAddresses(final String invalidAddress)
      throws Exception {
    final ClientFormDataAddressDetails savedAddress = clientFlowFormData.getAddressDetails();
    switch (invalidAddress) {
      case "missing" -> clientFlowFormData.setAddressDetails(null);
      case "size" -> savedAddress.setHouseNameNumber("A".repeat(36));
      case "characters" -> savedAddress.setCityTown("Invalid@Town");
      case "doubleSpaces" -> savedAddress.setAddressLine1("Example  Street");
      case "postcode" -> savedAddress.setPostcode("invalid");
      case "country" -> savedAddress.setCountry(null);
      case "countryMarkup" -> savedAddress.setCountry("<x>");
      case "buildingMarkup" -> savedAddress.setHouseNameNumber("<x>");
      case "addressLine1" -> savedAddress.setAddressLine1(null);
      case "cityTown" -> savedAddress.setCityTown(null);
      case "staleVulnerable" -> {
        savedAddress.setVulnerableClient(true);
        savedAddress.setCityTown(null);
      }
      case "noFixedAbodeWithAddress" -> savedAddress.setNoFixedAbode(true);
      default -> throw new IllegalArgumentException(invalidAddress);
    }
    final ClientFormDataAddressDetails original = new ClientFormDataAddressDetails();
    BeanUtils.copyProperties(savedAddress, original);

    mockMvc
        .perform(
            post("/application/client/details/summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(SUBMISSION_RESULT, "previous-result")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "previous-transaction")
                .param("addressDetails.cityTown", "Forged town"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"))
        .andExpect(flash().attribute("addressSubmissionError", true))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "previous-result"))
        .andExpect(request().sessionAttribute(SUBMISSION_TRANSACTION_ID, "previous-transaction"));

    verify(clientService, never()).createClient(any(), any());
    assertEquals(original, savedAddress);
    assertEquals(original.getVulnerableClient(), savedAddress.getVulnerableClient());
    assertSame(
        "missing".equals(invalidAddress) ? null : savedAddress,
        clientFlowFormData.getAddressDetails());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UK",
        "international",
        "internationalWithoutPostcode",
        "vulnerable",
        "noFixedAbode"
      })
  void submissionPreservesValidAddressAndExemptionRules(final String addressType) throws Exception {
    if ("international".equals(addressType) || "internationalWithoutPostcode".equals(addressType)) {
      clientFlowFormData.getAddressDetails().setCountry("FRA");
      clientFlowFormData
          .getAddressDetails()
          .setPostcode("international".equals(addressType) ? "75001" : null);
    } else if ("vulnerable".equals(addressType) || "noFixedAbode".equals(addressType)) {
      clientFlowFormData.setAddressDetails(new ClientFormDataAddressDetails());
      clientFlowFormData.getBasicDetails().setVulnerableClient("vulnerable".equals(addressType));
      clientFlowFormData.getAddressDetails().setNoFixedAbode("noFixedAbode".equals(addressType));
    }
    when(clientService.createClient(clientFlowFormData, userDetails))
        .thenReturn(Mono.just(new ClientTransactionResponse().transactionId("new-transaction")));

    mockMvc
        .perform(
            post("/application/client/details/summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(SUBMISSION_RESULT, "previous-result"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create"))
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_RESULT))
        .andExpect(request().sessionAttribute(SUBMISSION_TRANSACTION_ID, "new-transaction"));

    verify(clientService).createClient(clientFlowFormData, userDetails);
  }
}
