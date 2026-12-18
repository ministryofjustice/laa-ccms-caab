package uk.gov.laa.ccms.caab.controller.client;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.ClientActionConstants.ACTION_EDIT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EDIT_CLIENT_ADDRESS_FLOW;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;

import java.util.List;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalBinderAdvice;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.AddressSearchValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientAddressDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.FindAddressValidator;
import uk.gov.laa.ccms.caab.client.OrdinanceSurveyApiClient;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.mapper.AddressFormDataMapper;
import uk.gov.laa.ccms.caab.mapper.ClientAddressResultDisplayMapper;
import uk.gov.laa.ccms.caab.model.AddressResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;
import uk.gov.laa.ccms.caab.model.os.DeliveryPointAddress;
import uk.gov.laa.ccms.caab.model.os.OrdinanceSurveyResponse;
import uk.gov.laa.ccms.caab.model.os.OrdinanceSurveyResult;
import uk.gov.laa.ccms.caab.service.AddressService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.springboot.dialect.GovUkDialect;
import uk.gov.laa.springboot.dialect.MojCustomDialect;

@ExtendWith(MockitoExtension.class)
class EditClientAddressDetailsJourneyTest {

  @Mock private OrdinanceSurveyApiClient ordinanceSurveyApiClient;
  @Mock private LookupService lookupService;

  private MockMvc mockMvc;
  private MockHttpSession session;
  private ClientFlowFormData clientFlowFormData;
  private ClientFormDataAddressDetails committedAddress;
  private String addressUrl;

  @ParameterizedTest
  @CsvSource({"application, ''", "application, /civil", "amendments, ''", "amendments, /civil"})
  void staleResultsGetAndPostRecoverBeforeAndAfterApplyingSelection(
      final String caseContext, final String contextPath) throws Exception {
    setupJourney(caseContext, contextPath);
    searchForAddress();
    final AddressLookupFlowData<?> flow = addressFlow();
    final Object draft = flow.getAddressDetails();
    final AddressResultRowDisplay selectedAddress = flow.getSearchResults().getContent().getFirst();

    mockMvc
        .perform(post(addressUrl + "/search").param("uprn", selectedAddress.getUprn()))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl(addressUrl));
    assertNull(flow.getSearchResults());
    assertSame(selectedAddress, flow.getSelectedAddress());

    assertStaleRequestsPreserveFlow(flow, draft, selectedAddress);
    mockMvc
        .perform(get(addressUrl))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/client-address-details"))
        .andExpect(model().attribute("addressDetails", draft))
        .andExpect(content().string(containsString("value=\"10,Example Street\"")))
        .andExpect(content().string(containsString("action=\"" + addressUrl + "\"")));
    assertNull(flow.getSelectedAddress());
    final ClientFormDataAddressDetails populatedDraft =
        assertInstanceOf(ClientFormDataAddressDetails.class, flow.getAddressDetails());
    assertEquals("10", populatedDraft.getHouseNameNumber());
    assertEquals("10,Example Street", populatedDraft.getAddressLine1());
    assertEquals("Swansea", populatedDraft.getCityTown());
    assertEquals("SA5 8AB", populatedDraft.getPostcode());
    assertEquals("GBR", populatedDraft.getCountry());

    assertStaleRequestsPreserveFlow(flow, populatedDraft, null);
    mockMvc.perform(get(addressUrl)).andExpect(status().isOk());
    assertSame(populatedDraft, flow.getAddressDetails());
    assertEquals("10,Example Street", populatedDraft.getAddressLine1());
    assertCommittedAddressUnchanged();
    verify(ordinanceSurveyApiClient, times(1)).getAddresses("SA5 8AB");
    verifyNoMoreInteractions(ordinanceSurveyApiClient);
  }

  @ParameterizedTest
  @CsvSource({"application, ''", "application, /civil", "amendments, ''", "amendments, /civil"})
  void missingFlowGetAndPostRecoverToAnIndependentAddressDraft(
      final String caseContext, final String contextPath) throws Exception {
    setupJourney(caseContext, contextPath);
    for (final HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      mockMvc
          .perform(request(method, addressUrl + "/search").param("uprn", "1001"))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl(addressUrl));
      assertNull(session.getAttribute(EDIT_CLIENT_ADDRESS_FLOW));
      assertCommittedAddressUnchanged();
    }

    mockMvc
        .perform(get(addressUrl))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/client-address-details"))
        .andExpect(content().string(containsString("value=\"Saved street\"")));
    assertNotSame(committedAddress, addressFlow().getAddressDetails());
    assertEquals(committedAddress, addressFlow().getAddressDetails());
    mockMvc.perform(get(addressUrl)).andExpect(status().isOk());
    assertCommittedAddressUnchanged();
    verifyNoInteractions(ordinanceSurveyApiClient);
  }

  @ParameterizedTest
  @CsvSource({
    "application, '', missing-results",
    "application, /civil, missing-results",
    "amendments, '', missing-results",
    "amendments, /civil, missing-results",
    "application, '', missing-content",
    "application, /civil, missing-content",
    "amendments, '', missing-content",
    "amendments, /civil, missing-content",
    "application, '', empty-content",
    "application, /civil, empty-content",
    "amendments, '', empty-content",
    "amendments, /civil, empty-content"
  })
  void unusableResultsGetAndPostPreserveTheDraftAndSearchTerms(
      final String caseContext, final String contextPath, final String resultState)
      throws Exception {
    setupJourney(caseContext, contextPath);
    final ClientFormDataAddressDetails draft = new ClientFormDataAddressDetails();
    draft.setVulnerableClient(false);
    draft.setAddressLine1("Uncommitted draft street");
    draft.setPostcode("sa58ab");
    draft.setHouseNameNumber("10");
    final AddressLookupFlowData<ClientFormDataAddressDetails> flow =
        new AddressLookupFlowData<>("edit-client");
    flow.beginSearch("sa58ab", "10");
    flow.setAddressDetails(draft);
    switch (resultState) {
      case "missing-results" -> flow.setSearchResults(null);
      case "missing-content" -> flow.setSearchResults(new ResultsDisplay<>());
      case "empty-content" -> flow.setSearchResults(new ResultsDisplay<>(List.of()));
      default -> throw new IllegalArgumentException(resultState);
    }
    session.setAttribute(EDIT_CLIENT_ADDRESS_FLOW, flow);

    assertStaleRequestsPreserveFlow(flow, draft, null);
    mockMvc
        .perform(get(addressUrl))
        .andExpect(status().isOk())
        .andExpect(model().attribute("addressDetails", draft))
        .andExpect(content().string(containsString("value=\"Uncommitted draft street\"")))
        .andExpect(content().string(containsString("value=\"sa58ab\"")));
    assertSame(draft, flow.getAddressDetails());
    assertCommittedAddressUnchanged();
    verifyNoInteractions(ordinanceSurveyApiClient);
  }

  @ParameterizedTest
  @CsvSource({
    "application, '', '', required.uprn, Please select an address",
    "application, /civil, '', required.uprn, Please select an address",
    "amendments, '', '', required.uprn, Please select an address",
    "amendments, /civil, '', required.uprn, Please select an address",
    "application, '', stale-uprn, invalid.uprn, Please select an address from the results",
    "application, /civil, stale-uprn, invalid.uprn, Please select an address from the results",
    "amendments, '', stale-uprn, invalid.uprn, Please select an address from the results",
    "amendments, /civil, stale-uprn, invalid.uprn, Please select an address from the results"
  })
  void invalidSelectionWithAvailableResultsRendersAccessibleErrors(
      final String caseContext,
      final String contextPath,
      final String uprn,
      final String errorCode,
      final String message)
      throws Exception {
    setupJourney(caseContext, contextPath);
    searchForAddress();
    final AddressLookupFlowData<?> flow = addressFlow();
    final Object draft = flow.getAddressDetails();
    final ResultsDisplay<AddressResultRowDisplay> results = flow.getSearchResults();
    final long revision = flow.getRevision();

    mockMvc
        .perform(post(addressUrl + "/search").param("uprn", uprn))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/client-address-search-results"))
        .andExpect(model().attributeHasFieldErrorCode("addressSearch", "uprn", errorCode))
        .andExpect(content().string(containsString("href=\"#uprn\"")))
        .andExpect(content().string(containsString("id=\"uprn-error\"")))
        .andExpect(content().string(containsString("tabindex=\"-1\"")))
        .andExpect(content().string(containsString("govuk-form-group--error")))
        .andExpect(content().string(containsString("aria-describedby=\"address-hint uprn-error\"")))
        .andExpect(content().string(containsString(message)))
        .andExpect(content().string(containsString("10 Example Street, Swansea, SA5 8AB")))
        .andExpect(content().string(containsString("action=\"" + addressUrl + "/search\"")));
    assertSame(draft, flow.getAddressDetails());
    assertSame(results, flow.getSearchResults());
    assertNull(flow.getSelectedAddress());
    assertEquals(revision, flow.getRevision());
    assertCommittedAddressUnchanged();
    verify(ordinanceSurveyApiClient, times(1)).getAddresses("SA5 8AB");
    verifyNoMoreInteractions(ordinanceSurveyApiClient);
  }

  private void setupJourney(final String caseContext, final String contextPath) {
    addressUrl = contextPath + "/" + caseContext + "/sections/client/details/address";
    session = new MockHttpSession();
    clientFlowFormData = new ClientFlowFormData(ACTION_EDIT);
    committedAddress = savedAddress();
    clientFlowFormData.setAddressDetails(committedAddress);
    session.setAttribute(CLIENT_FLOW_FORM_DATA, clientFlowFormData);
    final AddressService addressService =
        new AddressService(
            ordinanceSurveyApiClient,
            Mappers.getMapper(ClientAddressResultDisplayMapper.class),
            Mappers.getMapper(AddressFormDataMapper.class));
    mockMvc =
        standaloneSetup(
                new EditClientAddressDetailsController(
                    addressService,
                    lookupService,
                    new ClientAddressDetailsValidator(),
                    new FindAddressValidator()),
                new EditClientAddressDetailsSearchController(
                    addressService, new AddressSearchValidator()))
            .defaultRequest(
                get(contextPath + "/")
                    .contextPath(contextPath)
                    .session(session)
                    .flashAttr("caseContext", CaseContext.fromPathValue(caseContext)))
            .setConversionService(getConversionService())
            .setControllerAdvice(new GlobalBinderAdvice(new BaselineTextValidator()))
            .setViewResolvers(templateViewResolver())
            .build();
    when(lookupService.getCountries())
        .thenReturn(
            Mono.just(
                new CommonLookupDetail()
                    .addContentItem(
                        new CommonLookupValueDetail().code("GBR").description("United Kingdom"))));
  }

  private void searchForAddress() throws Exception {
    mockMvc.perform(get(addressUrl)).andExpect(status().isOk());
    final DeliveryPointAddress address = new DeliveryPointAddress();
    address.setUprn("1001");
    address.setBuildingNumber("10");
    address.setThoroughfareName("Example Street");
    address.setPostTown("Swansea");
    address.setPostcode("SA5 8AB");
    address.setAddress("10 Example Street, Swansea, SA5 8AB");
    final OrdinanceSurveyResult result = new OrdinanceSurveyResult();
    result.setDeliveryPointAddress(address);
    final OrdinanceSurveyResponse response = new OrdinanceSurveyResponse();
    response.setResults(List.of(result));
    when(ordinanceSurveyApiClient.getAddresses("SA5 8AB")).thenReturn(Mono.just(response));
    mockMvc
        .perform(
            post(addressUrl)
                .param("action", "find_address")
                .param("country", "GBR")
                .param("postcode", "sa58ab")
                .param("houseNameNumber", "10")
                .param("addressLine1", "Uncommitted draft street")
                .param("vulnerableClient", "false")
                .param("noFixedAbode", "false"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl(addressUrl + "/search"));
    mockMvc
        .perform(get(addressUrl + "/search"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("10 Example Street, Swansea, SA5 8AB")));
  }

  private void assertStaleRequestsPreserveFlow(
      final AddressLookupFlowData<?> flow,
      final Object draft,
      final AddressResultRowDisplay selectedAddress)
      throws Exception {
    final long revision = flow.getRevision();
    final ResultsDisplay<AddressResultRowDisplay> results = flow.getSearchResults();
    for (final HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST)) {
      mockMvc
          .perform(request(method, addressUrl + "/search").param("uprn", "1001"))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl(addressUrl));
      assertSame(flow, session.getAttribute(EDIT_CLIENT_ADDRESS_FLOW));
      assertSame(draft, flow.getAddressDetails());
      assertSame(selectedAddress, flow.getSelectedAddress());
      assertSame(results, flow.getSearchResults());
      assertEquals("sa58ab", flow.getOriginalPostcode());
      assertEquals("10", flow.getOriginalBuildingSearch());
      assertEquals("SA5 8AB", flow.getNormalizedPostcode());
      assertEquals(revision, flow.getRevision());
      assertCommittedAddressUnchanged();
    }
  }

  private AddressLookupFlowData<?> addressFlow() {
    return assertInstanceOf(
        AddressLookupFlowData.class, session.getAttribute(EDIT_CLIENT_ADDRESS_FLOW));
  }

  private void assertCommittedAddressUnchanged() {
    assertSame(committedAddress, clientFlowFormData.getAddressDetails());
    assertEquals(savedAddress(), committedAddress);
  }

  private ClientFormDataAddressDetails savedAddress() {
    final ClientFormDataAddressDetails address = new ClientFormDataAddressDetails();
    address.setVulnerableClient(false);
    address.setClientFlowFormAction(ACTION_EDIT);
    address.setCountry("GBR");
    address.setHouseNameNumber("20");
    address.setPostcode("SW1A 1AA");
    address.setAddressLine1("Saved street");
    address.setAddressLine2("Saved district");
    address.setCityTown("Saved town");
    address.setCounty("Saved county");
    return address;
  }

  private ThymeleafViewResolver templateViewResolver() {
    final GenericWebApplicationContext applicationContext =
        new GenericWebApplicationContext(new MockServletContext());
    applicationContext.refresh();
    final SpringResourceTemplateResolver templateResolver = new SpringResourceTemplateResolver();
    templateResolver.setApplicationContext(applicationContext);
    templateResolver.setPrefix("classpath:/templates/");
    templateResolver.setSuffix(".html");
    templateResolver.setTemplateMode(TemplateMode.HTML);
    templateResolver.setCharacterEncoding("UTF-8");
    final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    messageSource.setBasename("messages");
    messageSource.setDefaultEncoding("UTF-8");
    final SpringTemplateEngine templateEngine = new SpringTemplateEngine();
    templateEngine.setTemplateResolver(templateResolver);
    templateEngine.setTemplateEngineMessageSource(messageSource);
    templateEngine.addDialect(new GovUkDialect());
    templateEngine.addDialect(new MojCustomDialect());
    final ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(templateEngine);
    viewResolver.setCharacterEncoding("UTF-8");
    final UserDetail user = new UserDetail();
    user.setFunctions(List.of());
    viewResolver.addStaticVariable("user", user);
    viewResolver.addStaticVariable("cspNonce", "test-nonce");
    viewResolver.addStaticVariable("researchPanelLink", "/research");
    return viewResolver;
  }
}
