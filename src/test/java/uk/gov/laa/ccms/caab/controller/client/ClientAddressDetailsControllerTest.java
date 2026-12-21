package uk.gov.laa.ccms.caab.controller.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.ClientActionConstants.ACTION_CREATE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CREATE_CLIENT_ADDRESS_FLOW;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalBinderAdvice;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.AddressSearchFormData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.ClientFormDataBasicDetails;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientAddressDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.FindAddressValidator;
import uk.gov.laa.ccms.caab.config.CreateClientRegistrationInterceptor;
import uk.gov.laa.ccms.caab.mapper.ClientAddressResultDisplayMapper;
import uk.gov.laa.ccms.caab.model.AddressResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;
import uk.gov.laa.ccms.caab.service.AddressService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;

@ExtendWith(MockitoExtension.class)
public class ClientAddressDetailsControllerTest {

  @Mock private LookupService lookupService;

  @Mock private ClientAddressDetailsValidator clientAddressDetailsValidator;

  @Mock private FindAddressValidator findAddressValidator;

  @Mock private AddressService addressService;

  private final LocalValidatorFactoryBean beanValidator = new LocalValidatorFactoryBean();

  private MockMvc mockMvc;

  private CommonLookupDetail countryLookupDetail;

  private ClientFlowFormData clientFlowFormData;

  private ClientFormDataAddressDetails addressDetails;

  private ClientFormDataBasicDetails basicDetails;

  @BeforeEach
  public void setup() {
    beanValidator.afterPropertiesSet();
    mockMvc =
        standaloneSetup(
                new ClientAddressDetailsController(
                    addressService,
                    lookupService,
                    clientAddressDetailsValidator,
                    findAddressValidator,
                    beanValidator))
            .setValidator(beanValidator)
            .setControllerAdvice(new GlobalBinderAdvice(new BaselineTextValidator()))
            .build();

    basicDetails = new ClientFormDataBasicDetails();
    basicDetails.setVulnerableClient(false);
    clientFlowFormData = new ClientFlowFormData(ACTION_CREATE);
    clientFlowFormData.setBasicDetails(new ClientFormDataBasicDetails());

    addressDetails = new ClientFormDataAddressDetails();

    countryLookupDetail = new CommonLookupDetail();
    countryLookupDetail.addContentItem(new CommonLookupValueDetail());
  }

  @AfterEach
  void closeValidator() {
    beanValidator.close();
  }

  @Test
  void testClientDetailsAddress() throws Exception {
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    this.mockMvc
        .perform(
            get("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(
                    CREATE_CLIENT_ADDRESS_FLOW,
                    new AddressLookupFlowData<>(
                        CreateClientRegistrationInterceptor.owner(clientFlowFormData)))
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"))
        .andExpect(model().attributeExists("countries"));
  }

  @Test
  void testClientDetailsAddressPostFindAddress_NoAddresses() throws Exception {
    addressDetails.setPostcode("SW1A 1AA");
    when(addressService.getAddresses(anyString()))
        .thenReturn(new ResultsDisplay<AddressResultRowDisplay>());

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "find_address")
                .param("postcode", "SW1A 1AA")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address/search"));
  }

  @Test
  void testClientDetailsAddressPostFindAddress_WithAddresses() throws Exception {
    addressDetails.setPostcode("SW1A 1AA");
    ResultsDisplay<AddressResultRowDisplay> addressResults = new ResultsDisplay<>();
    addressResults.setContent(new ArrayList<>());
    addressResults.getContent().add(new AddressResultRowDisplay());

    when(addressService.getAddresses(any())).thenReturn(addressResults);

    when(addressService.filterByHouseNumber(any(), any())).thenReturn(addressResults);

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "find_address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address/search"));
  }

  @Test
  void testClientDetailsAddressPostNext() throws Exception {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow = newManualAddressFlow();

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"sa58ab", "   s a 5 8 a b   "})
  void testClientDetailsAddressPostNextNormalizesManualUkPostcode(final String postcode)
      throws Exception {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    addressDetails.setCountry("GBR");
    addressDetails.setAddressLine1("Address line 1");
    addressDetails.setCityTown("Town");
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow = newManualAddressFlow();

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .param("postcode", postcode)
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .flashAttr("addressDetails", addressDetails))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));

    assertEquals("SA5 8AB", clientFlowFormData.getAddressDetails().getPostcode());
  }

  @Test
  void testClientDetailsAddressPostNextPreservesSearchedPostcode() throws Exception {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    addressDetails.setCountry("TAMPERED");
    addressDetails.setPostcode("TAMPERED");
    addressDetails.setAddressLine1("Posted address");
    addressDetails.setCityTown("Posted town");
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.setSource(AddressLookupFlowData.Source.SEARCHED);
    AddressResultRowDisplay selected = new AddressResultRowDisplay();
    selected.setUprn("123");
    selected.setPostcode("sa58ab");
    selected.setCountry("GBR");
    selected.setHouseNameNumber("10");
    selected.setAddressLine1("Canonical line 1");
    selected.setAddressLine2("Canonical line 2");
    selected.setCityTown("Canonical town");
    selected.setCounty("Canonical county");
    addressFlow.setSelectedAddress(selected);
    addressFlow.confirmSelectedAddress();
    stubAddressMapping();

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .flashAttr("addressDetails", addressDetails))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));

    assertEquals("GBR", clientFlowFormData.getAddressDetails().getCountry());
    assertEquals("10", clientFlowFormData.getAddressDetails().getHouseNameNumber());
    assertEquals("sa58ab", clientFlowFormData.getAddressDetails().getPostcode());
    assertEquals("Canonical line 1", clientFlowFormData.getAddressDetails().getAddressLine1());
    assertEquals("Canonical line 2", clientFlowFormData.getAddressDetails().getAddressLine2());
    assertEquals("Canonical town", clientFlowFormData.getAddressDetails().getCityTown());
    assertEquals("Canonical county", clientFlowFormData.getAddressDetails().getCounty());
  }

  @ParameterizedTest
  @CsvSource({
    "houseNameNumber, 35, true",
    "houseNameNumber, 36, false",
    "addressLine1, 70, true",
    "addressLine1, 71, true",
    "addressLine2, 35, true",
    "addressLine2, 36, true",
    "cityTown, 35, true",
    "cityTown, 36, false",
    "county, 35, true",
    "county, 36, false",
    "postcode, 15, true",
    "postcode, 16, false"
  })
  void lookupNextRechecksBeanSizeConstraintsAfterMapping(String field, int length, boolean valid)
      throws Exception {
    // Application validation is mocked here to isolate the Bean Validation size boundaries.
    AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
    selectedAddress.setUprn("123");
    selectedAddress.setHouseNameNumber("10");
    selectedAddress.setAddressLine1("Example Street");
    selectedAddress.setCityTown("Swansea");
    selectedAddress.setPostcode("SA5 8AB");
    selectedAddress.setCountry("GBR");
    new BeanWrapperImpl(selectedAddress).setPropertyValue(field, "A".repeat(length));
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.setSelectedAddress(selectedAddress);
    addressFlow.confirmSelectedAddress();
    stubAddressMapping();
    if (!valid) {
      when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));
    }

    var result =
        mockMvc.perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .param("noFixedAbode", "false"));

    if (valid) {
      result
          .andExpect(model().hasNoErrors())
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));
      assertSame(clientFlowFormData.getAddressDetails(), addressFlow.getAddressDetails());
    } else {
      result
          .andExpect(status().isOk())
          .andExpect(view().name("application/client/address-client-details"))
          .andExpect(model().attributeHasFieldErrorCode("addressDetails", field, "Size"))
          .andExpect(model().attribute("selectedAddress", selectedAddress))
          .andExpect(model().attribute("addressFlow", addressFlow))
          .andExpect(
              model().attribute("manualEntryUrl", "/application/client/details/address/manual"));
      assertNull(clientFlowFormData.getAddressDetails());
    }

    assertEquals(
        "A".repeat(length),
        new BeanWrapperImpl(addressFlow.getAddressDetails()).getPropertyValue(field));
    assertSame(selectedAddress, addressFlow.getSelectedAddress());
    assertEquals(
        valid
            ? AddressLookupFlowData.Step.EXISTING_ADDRESS
            : AddressLookupFlowData.Step.CONFIRMED_ADDRESS,
        addressFlow.getStep());
    assertEquals(AddressLookupFlowData.Source.SEARCHED, addressFlow.getSource());
    verify(clientAddressDetailsValidator).validateForAddressComponent(any(), any());
    verifyNoInteractions(findAddressValidator);
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "country|<null>|required.country",
        "country|''|required.country",
        "addressLine1|<null>|required.addressLine1",
        "addressLine1|''|required.addressLine1",
        "cityTown|<null>|required.cityTown",
        "cityTown|''|required.cityTown",
        "postcode|<null>|required.postcode",
        "postcode|''|required.postcode",
        "postcode|not-a-postcode|invalid.format",
        "postcode|AAAAAAAAAAAAAAA|invalid.format",
        "addressLine1|Example@Street|invalid.addressLine1",
        "addressLine2|Example@District|invalid.addressLine2",
        "cityTown|Example@Town|invalid.cityTown",
        "county|Example@County|invalid.county",
        "addressLine1|Example  Street|invalid.addressLine1",
        "addressLine2|Example  District|invalid.addressLine2",
        "cityTown|Example  Town|invalid.cityTown",
        "county|Example  County|invalid.county"
      },
      delimiter = '|',
      nullValues = "<null>")
  void lookupNextAppliesApplicationRulesWithoutChangingTheSavedAddress(
      final String field, final String invalidValue, final String errorCode) throws Exception {
    useRealAddressValidator();
    final ClientFormDataAddressDetails savedAddress = new ClientFormDataAddressDetails();
    savedAddress.setAddressLine1("Previously saved address");
    clientFlowFormData.setAddressDetails(savedAddress);
    final AddressLookupFlowData<ClientFormDataAddressDetails> flow = newConfirmedAddressFlow();
    new BeanWrapperImpl(flow.getSelectedAddress()).setPropertyValue(field, invalidValue);
    stubAddressMapping();
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                .param("noFixedAbode", "false"))
        .andExpect(status().isOk())
        .andExpect(model().attributeHasFieldErrorCode("addressDetails", field, errorCode));

    assertSame(savedAddress, clientFlowFormData.getAddressDetails());
    assertEquals("Previously saved address", savedAddress.getAddressLine1());
    assertNull(savedAddress.getCityTown());
    assertNotSame(savedAddress, flow.getAddressDetails());
    assertEquals(
        invalidValue, new BeanWrapperImpl(flow.getAddressDetails()).getPropertyValue(field));
  }

  @Test
  void lookupNextReportsBothSizeAndApplicationErrors() throws Exception {
    useRealAddressValidator();
    final AddressLookupFlowData<ClientFormDataAddressDetails> flow = newConfirmedAddressFlow();
    flow.getSelectedAddress().setCityTown("@".repeat(36));
    stubAddressMapping();
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    final var result =
        mockMvc
            .perform(
                post("/application/client/details/address")
                    .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                    .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                    .param("noFixedAbode", "false"))
            .andExpect(status().isOk())
            .andReturn();
    final BindingResult errors =
        (BindingResult)
            result
                .getModelAndView()
                .getModel()
                .get(BindingResult.MODEL_KEY_PREFIX + "addressDetails");
    assertEquals(
        List.of("Size", "invalid.cityTown"),
        errors.getFieldErrors("cityTown").stream().map(FieldError::getCode).sorted().toList());
    assertNull(clientFlowFormData.getAddressDetails());
  }

  @Test
  void lookupNextSavesOnlyAfterBothRealValidatorsPass() throws Exception {
    useRealAddressValidator();
    final AddressLookupFlowData<ClientFormDataAddressDetails> flow = newConfirmedAddressFlow();
    flow.getSelectedAddress().setHouseNameNumber("A".repeat(35));
    flow.getSelectedAddress().setCityTown("A".repeat(35));
    flow.getSelectedAddress().setAddressLine1("A".repeat(71));
    flow.getSelectedAddress().setAddressLine2("A".repeat(36));
    stubAddressMapping();

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                .param("noFixedAbode", "false"))
        .andExpect(status().is3xxRedirection())
        .andExpect(model().hasNoErrors());
    assertSame(flow.getAddressDetails(), clientFlowFormData.getAddressDetails());
    assertEquals("A".repeat(35), clientFlowFormData.getAddressDetails().getCityTown());
  }

  @Test
  void clientCannotSavePostedAddressFieldsWithoutEnteringManualMode() throws Exception {
    ClientFormDataAddressDetails postedAddress = new ClientFormDataAddressDetails();
    postedAddress.setCountry("GBR");
    postedAddress.setPostcode("SA5 8AB");
    postedAddress.setAddressLine1("Forged address");
    postedAddress.setCityTown("Town");
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .flashAttr("addressDetails", postedAddress))
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"));

    assertNull(clientFlowFormData.getAddressDetails());
  }

  @ParameterizedTest
  @CsvSource({"true, false", "false, true"})
  void exemptClientCanContinueWithoutValidatingTheSelectedLookupAddress(
      boolean vulnerable, boolean noFixedAbode) throws Exception {
    clientFlowFormData.getBasicDetails().setVulnerableClient(vulnerable);
    AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
    selectedAddress.setUprn("123");
    selectedAddress.setHouseNameNumber("A".repeat(36));
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.setSelectedAddress(selectedAddress);
    addressFlow.confirmSelectedAddress();

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .param("noFixedAbode", Boolean.toString(noFixedAbode)))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));

    assertNull(clientFlowFormData.getAddressDetails().getHouseNameNumber());
    assertNull(addressFlow.getSelectedAddress());
    assertEquals(AddressLookupFlowData.Step.SEARCH, addressFlow.getStep());
    verifyNoInteractions(addressService, clientAddressDetailsValidator, findAddressValidator);
  }

  @Test
  void vulnerableClientCannotStartAddressLookup() throws Exception {
    ClientFormDataBasicDetails trustedBasicDetails = new ClientFormDataBasicDetails();
    trustedBasicDetails.setVulnerableClient(true);
    clientFlowFormData.setBasicDetails(trustedBasicDetails);
    ClientFormDataAddressDetails submittedAddress = new ClientFormDataAddressDetails();
    submittedAddress.setPostcode("SA5 8AB");
    submittedAddress.setAddressLine1("Do not accept");

    mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "find_address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .flashAttr("addressDetails", submittedAddress))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"));

    assertNull(clientFlowFormData.getAddressDetails().getAddressLine1());
    org.mockito.Mockito.verifyNoInteractions(addressService);
  }

  @ParameterizedTest
  @CsvSource({
    "false, true, next",
    "true, false, next",
    "false, true, find_address",
    "true, false, find_address",
    "false, true,",
    "true, false,"
  })
  void exemptManualSubmissionClearsInvalidFieldsAndRestoresTrustedMetadata(
      boolean vulnerable, boolean noFixedAbode, String action) throws Exception {
    clientFlowFormData.getBasicDetails().setVulnerableClient(vulnerable);
    var flow =
        new AddressLookupFlowData<ClientFormDataAddressDetails>(
            CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    flow.enterManualEntry(new ClientFormDataAddressDetails());
    var request =
        post("/application/client/details/address")
            .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
            .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
            .param("noFixedAbode", Boolean.toString(noFixedAbode))
            .param("vulnerableClient", "not-a-boolean")
            .param("clientFlowFormAction", "<x>")
            .param("addressSearch", "<x>")
            .param("country", "<x>")
            .param("houseNameNumber", "A".repeat(36))
            .param("postcode", "A".repeat(16))
            .param("addressLine1", "<discarded>")
            .param("addressLine2", "<discarded>")
            .param("cityTown", "A".repeat(36))
            .param("county", "A".repeat(36));
    if (action != null) {
      request.param("action", action);
    }
    mockMvc
        .perform(request)
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"))
        .andExpect(model().hasNoErrors());

    var saved = clientFlowFormData.getAddressDetails();
    assertSame(saved, flow.getAddressDetails());
    assertEquals(noFixedAbode, saved.getNoFixedAbode());
    assertEquals(vulnerable, saved.getVulnerableClient());
    assertEquals(ACTION_CREATE, saved.getClientFlowFormAction());
    assertNull(saved.getCountry());
    assertNull(saved.getHouseNameNumber());
    assertNull(saved.getPostcode());
    assertNull(saved.getAddressLine1());
    assertNull(saved.getAddressLine2());
    assertNull(saved.getCityTown());
    assertNull(saved.getCounty());
    assertNull(saved.getAddressSearch());
    assertEquals(AddressLookupFlowData.Step.SEARCH, flow.getStep());
    verifyNoInteractions(
        addressService, lookupService, clientAddressDetailsValidator, findAddressValidator);
  }

  @ParameterizedTest
  @CsvSource({"next, not-a-boolean", "find_address, not-a-boolean", "next, ''", "find_address, ''"})
  void exemptSubmissionRetainsBindingErrorsAndThePreviouslySavedAddress(
      final String action, final String noFixedAbode) throws Exception {
    clientFlowFormData.getBasicDetails().setVulnerableClient(true);
    final ClientFormDataAddressDetails savedAddress = validAddress();
    clientFlowFormData.setAddressDetails(savedAddress);
    final var flow = newManualAddressFlow();
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                .param("action", action)
                .param("noFixedAbode", noFixedAbode)
                .param("country", "<discarded>")
                .param("cityTown", "A".repeat(36)))
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"))
        .andExpect(model().attributeErrorCount("addressDetails", 1))
        .andExpect(
            model().attributeHasFieldErrorCode("addressDetails", "noFixedAbode", "typeMismatch"));

    assertSame(savedAddress, clientFlowFormData.getAddressDetails());
    assertEquals(validAddress(), savedAddress);
    assertNotSame(savedAddress, flow.getAddressDetails());
    assertNull(flow.getAddressDetails().getCountry());
    assertNull(flow.getAddressDetails().getCityTown());
    verifyNoInteractions(addressService, clientAddressDetailsValidator, findAddressValidator);
  }

  @ParameterizedTest
  @CsvSource({
    "country, <x>, invalid.character",
    "houseNameNumber, <x>, invalid.character",
    "cityTown, overlong, Size",
    "addressLine1, Invalid@Street, invalid.addressLine1"
  })
  void invalidManualAddressPreservesPreviouslySavedValidData(
      final String field, final String invalidValue, final String errorCode) throws Exception {
    useRealAddressValidator();
    final ClientFormDataAddressDetails savedAddress = validAddress();
    clientFlowFormData.setAddressDetails(savedAddress);
    final var flow = newManualAddressFlow();
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                .flashAttr("addressDetails", validAddress())
                .param(field, "overlong".equals(invalidValue) ? "A".repeat(36) : invalidValue))
        .andExpect(status().isOk())
        .andExpect(model().attributeHasFieldErrorCode("addressDetails", field, errorCode));

    assertSame(savedAddress, clientFlowFormData.getAddressDetails());
    assertEquals(validAddress(), savedAddress);
    assertNotSame(savedAddress, flow.getAddressDetails());
  }

  @ParameterizedTest
  @CsvSource({
    "country, <x>, invalid.character",
    "houseNameNumber, <x>, invalid.character",
    "cityTown, overlong, Size",
    "addressLine1, Invalid@Street, invalid.addressLine1"
  })
  void invalidMappedLookupPreservesPreviouslySavedValidData(
      final String field, final String invalidValue, final String errorCode) throws Exception {
    useRealAddressValidator();
    final ClientFormDataAddressDetails savedAddress = validAddress();
    clientFlowFormData.setAddressDetails(savedAddress);
    final var flow = newConfirmedAddressFlow();
    new BeanWrapperImpl(flow.getSelectedAddress())
        .setPropertyValue(field, "overlong".equals(invalidValue) ? "A".repeat(36) : invalidValue);
    stubAddressMapping();
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow))
        .andExpect(status().isOk())
        .andExpect(model().attributeHasFieldErrorCode("addressDetails", field, errorCode));

    assertSame(savedAddress, clientFlowFormData.getAddressDetails());
    assertEquals(validAddress(), savedAddress);
    assertNotSame(savedAddress, flow.getAddressDetails());
  }

  @Test
  void validCanonicalLookupReplacesInvalidPostedLookupFields() throws Exception {
    useRealAddressValidator();
    final ClientFormDataAddressDetails savedAddress = validAddress();
    clientFlowFormData.setAddressDetails(savedAddress);
    final var flow = newConfirmedAddressFlow();
    flow.getSelectedAddress().setHouseNameNumber("10");
    flow.getSelectedAddress().setAddressLine2("Example District");
    flow.getSelectedAddress().setCounty("Example County");
    stubAddressMapping();

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, flow)
                .param("noFixedAbode", "false")
                .param("vulnerableClient", "true")
                .param("clientFlowFormAction", "<x>")
                .param("country", "<x>")
                .param("houseNameNumber", "<x>".repeat(12))
                .param("postcode", "<x>".repeat(6))
                .param("addressLine1", "<x>")
                .param("addressLine2", "<x>")
                .param("cityTown", "<x>".repeat(12))
                .param("county", "<x>".repeat(12)))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/equal-opportunities-monitoring"))
        .andExpect(model().hasNoErrors());

    final ClientFormDataAddressDetails saved = clientFlowFormData.getAddressDetails();
    assertSame(flow.getAddressDetails(), saved);
    assertNotSame(savedAddress, saved);
    assertEquals(ACTION_CREATE, saved.getClientFlowFormAction());
    assertEquals(false, saved.getVulnerableClient());
    assertEquals("GBR", saved.getCountry());
    assertEquals("10", saved.getHouseNameNumber());
    assertEquals("SA5 8AB", saved.getPostcode());
    assertEquals("10 Example Street", saved.getAddressLine1());
    assertEquals("Example District", saved.getAddressLine2());
    assertEquals("Swansea", saved.getCityTown());
    assertEquals("Example County", saved.getCounty());
  }

  @Test
  void findAddressRejectsBuildingMarkupBeforeCallingTheLookup() throws Exception {
    final ClientFormDataAddressDetails savedAddress = validAddress();
    clientFlowFormData.setAddressDetails(savedAddress);
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .param("action", "find_address")
                .param("postcode", "SA5 8AB")
                .param("houseNameNumber", "<x>"))
        .andExpect(status().isOk())
        .andExpect(
            model()
                .attributeHasFieldErrorCode(
                    "addressDetails",
                    "houseNameNumber",
                    BaselineTextValidator.INVALID_CHARACTER_CODE));

    assertSame(savedAddress, clientFlowFormData.getAddressDetails());
    assertEquals(validAddress(), savedAddress);
    verifyNoInteractions(addressService);
  }

  @Test
  void clientNextCannotBypassTheResultsSubmission() throws Exception {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
    selectedAddress.setUprn("123");
    addressFlow.setSelectedAddress(selectedAddress);
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow)
                .flashAttr("addressDetails", new ClientFormDataAddressDetails()))
        .andExpect(status().isOk())
        .andExpect(model().attributeHasErrors("addressDetails"))
        .andExpect(view().name("application/client/address-client-details"));

    assertNull(clientFlowFormData.getAddressDetails());
  }

  @Test
  void clientConfirmationEndpointsAreRemoved() throws Exception {
    mockMvc
        .perform(get("/application/client/details/address/confirm"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(post("/application/client/details/address/confirm"))
        .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @EnumSource(
      value = AddressLookupFlowData.Step.class,
      names = {"SELECTED_ADDRESS", "CONFIRMED_ADDRESS", "MANUAL_ENTRY"})
  void searchAgainRestoresOriginalTermsInAFreshForm(AddressLookupFlowData.Step initialStep)
      throws Exception {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.beginSearch("sw1a1aa", " 12 ");
    addressDetails.setPostcode("SA5 8AB");
    addressDetails.setHouseNameNumber("12 Example House");
    addressDetails.setCountry("GBR");
    addressDetails.setAddressLine1("Example Street");
    addressDetails.setAddressLine2("Example District");
    addressDetails.setCityTown("Example Town");
    addressDetails.setCounty("Example County");
    addressDetails.setAddressSearch(new AddressSearchFormData());
    clientFlowFormData.setAddressDetails(addressDetails);
    clientFlowFormData.getBasicDetails().setVulnerableClient(false);
    addressFlow.setAddressDetails(addressDetails);
    AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
    selectedAddress.setUprn("123");
    ResultsDisplay<AddressResultRowDisplay> results = new ResultsDisplay<>();
    results.setContent(List.of(selectedAddress));
    addressFlow.setSearchResults(results);
    if (initialStep == AddressLookupFlowData.Step.MANUAL_ENTRY) {
      addressFlow.enterManualEntry(addressDetails);
    } else {
      addressFlow.setSelectedAddress(selectedAddress);
      if (initialStep == AddressLookupFlowData.Step.CONFIRMED_ADDRESS) {
        addressFlow.confirmSelectedAddress();
      }
    }
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(CLIENT_FLOW_FORM_DATA, clientFlowFormData);
    session.setAttribute(CREATE_CLIENT_ADDRESS_FLOW, addressFlow);
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(get("/application/client/details/address/search-again").session(session))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));

    ClientFormDataAddressDetails searchDetails = addressFlow.getAddressDetails();
    assertNotSame(addressDetails, searchDetails);
    assertEquals("sw1a1aa", searchDetails.getPostcode());
    assertEquals(" 12 ", searchDetails.getHouseNameNumber());
    assertNull(searchDetails.getCountry());
    assertNull(searchDetails.getAddressLine1());
    assertNull(searchDetails.getAddressLine2());
    assertNull(searchDetails.getCityTown());
    assertNull(searchDetails.getCounty());
    assertNull(searchDetails.getAddressSearch());
    assertEquals(AddressLookupFlowData.Step.SEARCH, addressFlow.getStep());
    assertEquals(AddressLookupFlowData.Source.UNKNOWN, addressFlow.getSource());
    assertNull(addressFlow.getSearchResults());
    assertNull(addressFlow.getSelectedAddress());
    assertEquals("sw1a1aa", addressFlow.getOriginalPostcode());
    assertEquals(" 12 ", addressFlow.getOriginalBuildingSearch());

    mockMvc
        .perform(get("/application/client/details/address").session(session))
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"))
        .andExpect(model().attribute("addressDetails", searchDetails));

    assertEquals(false, searchDetails.getVulnerableClient());
    assertEquals(ACTION_CREATE, searchDetails.getClientFlowFormAction());
    assertSame(addressDetails, clientFlowFormData.getAddressDetails());
    assertEquals("SA5 8AB", addressDetails.getPostcode());
    assertEquals("12 Example House", addressDetails.getHouseNameNumber());
    assertEquals("Example Street", addressDetails.getAddressLine1());
    verifyNoInteractions(addressService);
  }

  @Test
  void searchAgainWithoutAPreviousQueryStartsWithBlankSearchFields() throws Exception {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressDetails.setPostcode("SA5 8AB");
    addressDetails.setHouseNameNumber("12 Example House");
    addressFlow.enterManualEntry(addressDetails);
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(CLIENT_FLOW_FORM_DATA, clientFlowFormData);
    session.setAttribute(CREATE_CLIENT_ADDRESS_FLOW, addressFlow);
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(get("/application/client/details/address/search-again").session(session))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));

    ClientFormDataAddressDetails searchDetails = addressFlow.getAddressDetails();
    assertNotSame(addressDetails, searchDetails);
    assertNull(searchDetails.getPostcode());
    assertNull(searchDetails.getHouseNameNumber());
    mockMvc
        .perform(get("/application/client/details/address").session(session))
        .andExpect(status().isOk())
        .andExpect(model().attribute("addressDetails", searchDetails));
    verifyNoInteractions(addressService);
  }

  @ParameterizedTest
  @NullAndEmptySource
  void searchAgainPreservesAnOmittedBuildingTerm(String buildingSearch) throws Exception {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.beginSearch("SW1A 1AA", buildingSearch);
    addressDetails.setHouseNameNumber("12 Example House");
    addressFlow.enterManualEntry(addressDetails);

    mockMvc
        .perform(
            get("/application/client/details/address/search-again")
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, addressFlow))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));

    assertEquals("SW1A 1AA", addressFlow.getAddressDetails().getPostcode());
    assertEquals(buildingSearch, addressFlow.getAddressDetails().getHouseNameNumber());
    verifyNoInteractions(addressService);
  }

  @Test
  void revisedSearchTermsAreUsedForTheNextLookupAndReturnToSearch() throws Exception {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.beginSearch("SW1A 1AA", "10");
    addressFlow.setAddressDetails(addressDetails);
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(CLIENT_FLOW_FORM_DATA, clientFlowFormData);
    session.setAttribute(CREATE_CLIENT_ADDRESS_FLOW, addressFlow);
    ResultsDisplay<AddressResultRowDisplay> results = new ResultsDisplay<>();
    results.setContent(List.of(new AddressResultRowDisplay()));
    ResultsDisplay<AddressResultRowDisplay> filteredResults = new ResultsDisplay<>();
    when(addressService.getAddresses("sa58ab")).thenReturn(results);
    when(addressService.filterByHouseNumber("15", results)).thenReturn(filteredResults);
    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    mockMvc
        .perform(get("/application/client/details/address/search-again").session(session))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));
    mockMvc
        .perform(
            post("/application/client/details/address")
                .session(session)
                .param("action", "find_address")
                .param("postcode", "sa58ab")
                .param("houseNameNumber", "15"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address/search"));

    verify(addressService).getAddresses("sa58ab");
    verify(addressService).filterByHouseNumber("15", results);
    assertEquals("sa58ab", addressFlow.getOriginalPostcode());
    assertEquals("15", addressFlow.getOriginalBuildingSearch());
    assertSame(filteredResults, addressFlow.getSearchResults());

    mockMvc
        .perform(get("/application/client/details/address/search-again").session(session))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));
    ClientFormDataAddressDetails searchDetails = addressFlow.getAddressDetails();
    assertEquals("sa58ab", searchDetails.getPostcode());
    assertEquals("15", searchDetails.getHouseNameNumber());
    mockMvc
        .perform(get("/application/client/details/address").session(session))
        .andExpect(status().isOk())
        .andExpect(model().attribute("addressDetails", searchDetails));
  }

  @Test
  void clientAddressTransitionsRedirectWhenTheFlowHasExpired() throws Exception {
    mockMvc
        .perform(get("/application/client/details/address/search-again"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));
    mockMvc
        .perform(
            get("/application/client/details/address/manual")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details/address"));
  }

  @Test
  void testClientDetailsAddressPostValidationError() throws Exception {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();

    doAnswer(
            invocation -> {
              Errors errors = (Errors) invocation.getArguments()[1];
              errors.rejectValue("country", "required.country", "Please complete 'Country'.");
              return null;
            })
        .when(clientAddressDetailsValidator)
        .validateForAddressComponent(any(), any());

    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "next")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .sessionAttr(CREATE_CLIENT_ADDRESS_FLOW, newManualAddressFlow())
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"))
        .andExpect(model().attributeExists("countries"));
  }

  @Test
  void testClientDetailsAddressPostSearchError() throws Exception {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();

    doAnswer(
            invocation -> {
              Errors errors = (Errors) invocation.getArguments()[1];
              errors.rejectValue("country", "required.country", "Please complete 'Country'.");
              return null;
            })
        .when(findAddressValidator)
        .validate(any(), any());

    when(lookupService.getCountries()).thenReturn(Mono.just(countryLookupDetail));

    this.mockMvc
        .perform(
            post("/application/client/details/address")
                .param("action", "find_address")
                .sessionAttr(CLIENT_FLOW_FORM_DATA, clientFlowFormData)
                .flashAttr("addressDetails", addressDetails))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/client/address-client-details"))
        .andExpect(model().attributeExists("countries"));
  }

  private ClientFormDataAddressDetails validAddress() {
    final ClientFormDataAddressDetails address = new ClientFormDataAddressDetails();
    address.setCountry("GBR");
    address.setPostcode("SA5 8AB");
    address.setAddressLine1("Previously saved street");
    address.setCityTown("Swansea");
    address.setClientFlowFormAction(ACTION_CREATE);
    return address;
  }

  private AddressLookupFlowData<ClientFormDataAddressDetails> newManualAddressFlow() {
    AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    addressFlow.enterManualEntry(new ClientFormDataAddressDetails());
    return addressFlow;
  }

  private void useRealAddressValidator() {
    mockMvc =
        standaloneSetup(
                new ClientAddressDetailsController(
                    addressService,
                    lookupService,
                    new ClientAddressDetailsValidator(),
                    findAddressValidator,
                    beanValidator))
            .setValidator(beanValidator)
            .setControllerAdvice(new GlobalBinderAdvice(new BaselineTextValidator()))
            .build();
  }

  private AddressLookupFlowData<ClientFormDataAddressDetails> newConfirmedAddressFlow() {
    final AddressResultRowDisplay selected = new AddressResultRowDisplay();
    selected.setUprn("123");
    selected.setCountry("GBR");
    selected.setPostcode("SA5 8AB");
    selected.setAddressLine1("10 Example Street");
    selected.setCityTown("Swansea");
    final AddressLookupFlowData<ClientFormDataAddressDetails> flow =
        new AddressLookupFlowData<>(CreateClientRegistrationInterceptor.owner(clientFlowFormData));
    flow.setSelectedAddress(selected);
    flow.confirmSelectedAddress();
    return flow;
  }

  private void stubAddressMapping() {
    final ClientAddressResultDisplayMapper mapper =
        Mappers.getMapper(ClientAddressResultDisplayMapper.class);
    doAnswer(
            invocation -> {
              mapper.updateClientFormDataAddressDetails(
                  invocation.getArgument(0), invocation.getArgument(1));
              return null;
            })
        .when(addressService)
        .updateClientFormDataAddressDetails(any(), any());
  }
}
