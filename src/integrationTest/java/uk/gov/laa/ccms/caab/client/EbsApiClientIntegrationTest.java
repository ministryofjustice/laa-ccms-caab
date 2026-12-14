package uk.gov.laa.ccms.caab.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.AbstractIntegrationTest;
import uk.gov.laa.ccms.caab.bean.CaseSearchCriteria;
import uk.gov.laa.ccms.caab.bean.CounselSearchCriteria;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.bean.billing.BillPoaRow;
import uk.gov.laa.ccms.caab.service.BillingService;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupValueDetail;
import uk.gov.laa.ccms.data.model.BaseClient;
import uk.gov.laa.ccms.data.model.BaseOffice;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.BaseUser;
import uk.gov.laa.ccms.data.model.CaseDetails;
import uk.gov.laa.ccms.data.model.CaseReferenceSummary;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.CaseStatusLookupValueDetail;
import uk.gov.laa.ccms.data.model.CaseSummary;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.CounselLookupDetail;
import uk.gov.laa.ccms.data.model.CounselLookupValueDetail;
import uk.gov.laa.ccms.data.model.FeeEarnerList;
import uk.gov.laa.ccms.data.model.NameDetail;
import uk.gov.laa.ccms.data.model.NotificationInfo;
import uk.gov.laa.ccms.data.model.NotificationSummary;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.OfficeDetail;
import uk.gov.laa.ccms.data.model.ProceedingDetail;
import uk.gov.laa.ccms.data.model.ProceedingDetails;
import uk.gov.laa.ccms.data.model.ProviderContactList;
import uk.gov.laa.ccms.data.model.ProviderDetail;
import uk.gov.laa.ccms.data.model.ProviderOfficeDetail;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.data.model.UserDetails;

public class EbsApiClientIntegrationTest extends AbstractIntegrationTest {

  @RegisterExtension
  protected static WireMockExtension wiremock =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  public static void properties(final DynamicPropertyRegistry registry) {
    registry.add("laa.ccms.ebs-api.port", wiremock::getPort);
  }

  @Autowired private EbsApiClient ebsApiClient;
  @Autowired private BillingService billingService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  private static final String USER_ERROR_MESSAGE = "Failed to retrieve User with user id: %s";
  private static final String CASE_REFERENCE_MESSAGE = "Failed to retrieve case reference";

  @Test
  void retainedInvoiceTotalsUseTheConfiguredDataClientAndRawGlobalValues() {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(
                okJson(
                    """
                    {"caseReference":"300000123","billingIncidentId":555,"assessmentId":501,
                     "billingProviderId":"20","instances":[
                       {"id":1,"entityName":"global","attributes":[
                         {"id":1,"name":"BILL_SUBMITTED_TOTAL_AMT","responseValue":"718.00"},
                         {"id":2,"name":"BILL_SUBMITTED_TOTAL_VAT","responseValue":"107.70"}
                       ]}]}
                    """)));
    final BillPoaRow row =
        new BillPoaRow("Counsel POA", "Authorised", null, null, BigDecimal.TEN, false, 555L);
    final BillPoaRow result =
        billingService
            .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
            .getContent()
            .getFirst();
    assertThat(result.amount()).isEqualByComparingTo("718.00");
    assertThat(result.grandTotal()).isEqualByComparingTo("825.70");
    wiremock.verify(1, getRequestedFor(urlPathEqualTo("/cases/300000123/invoices/555/assessment")));
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 404, 408, 409, 422, 429, 500, 503, 520, 529})
  void unavailableRetainedTotalsKeepTheKnownNet(final int status) {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment").willReturn(aResponse().withStatus(status)));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{",
        """
        [{"caseReference":"300000123","billingIncidentId":555},
         {"caseReference":"300000123","billingIncidentId":555}]
        """,
        """
        {"caseReference":"300000123","billingIncidentId":555,"instances":[
          {"entityName":"global","attributes":[
            {"name":"BILL_SUBMITTED_TOTAL_AMT","responseValue":{"amount":"100"}}
          ]}
        ]}
        """
      })
  void undecodableRetainedTotalsKeepTheOriginalRow(final String body) {
    wiremock.stubFor(get("/cases/300000123/invoices/555/assessment").willReturn(okJson(body)));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @ParameterizedTest
  @ValueSource(strings = {"text/plain", "application/octet-stream", ""})
  void unsupportedRetainedTotalsMediaTypeKeepsTheOriginalRow(final String contentType) {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", contentType)
                    .withBody("{\"caseReference\":\"300000123\",\"billingIncidentId\":555}")));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @ParameterizedTest
  @ValueSource(ints = {401, 403})
  void retainedTotalsDoNotHideAuthorizationFailures(final int status) {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{not-an-assessment")));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThatThrownBy(
            () ->
                billingService
                    .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                    .getContent()
                    .getFirst())
        .isInstanceOfSatisfying(
            EbsApiClientException.class,
            error -> assertThat(error.getHttpStatus().value()).isEqualTo(status));
  }

  @Test
  void unknownClientStatusKeepsTheOriginalRow() {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment").willReturn(aResponse().withStatus(499)));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @Test
  void interruptedResponseBodyKeepsTheOriginalRow() {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(aResponse().withFault(Fault.MALFORMED_RESPONSE_CHUNK)));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @Test
  void assessmentExceedingConfiguredCodecLimitKeepsTheOriginalRow() {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(
                okJson(
                    "{\"caseReference\":\"300000123\",\"billingIncidentId\":555,"
                        + "\"instances\":[{\"entityName\":\"global\",\"attributes\":["
                        + ("{\"name\":\"ignored\",\"responseValue\":\"" + "x".repeat(1024) + "\"},")
                            .repeat(17000)
                        + "{\"name\":\"last\",\"responseValue\":\"0\"}]}]}")));
    StepVerifier.create(ebsApiClient.getInvoiceAssessment("300000123", 555L))
        .expectErrorSatisfies(
            error -> assertThat(error).hasCauseInstanceOf(DataBufferLimitException.class))
        .verify();
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    assertThat(
            billingService
                .withRetainedTotals("300000123", new PageImpl<>(List.of(row)))
                .getContent()
                .getFirst())
        .isSameAs(row);
  }

  @ParameterizedTest
  @ValueSource(ints = {401, 403})
  void stalledAuthorizationBodyDoesNotBecomeAPageDeadlineFallback(final int status) {
    wiremock.stubFor(
        get("/cases/300000123/invoices/555/assessment")
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\":\"unauthorized\"}")
                    .withChunkedDribbleDelay(20, 10000)));
    final BillPoaRow row =
        new BillPoaRow("Bill", "Submitted", null, null, BigDecimal.TEN, false, 555L);
    final Page<BillPoaRow> page = new PageImpl<>(java.util.List.of(row));
    assertThatThrownBy(() -> billingService.withRetainedTotals("300000123", page))
        .isInstanceOfSatisfying(
            EbsApiClientException.class,
            error -> assertThat(error.getHttpStatus().value()).isEqualTo(status));
  }

  @Test
  public void testGetUser_returnData() throws Exception {
    final UserDetail expectedUserDetail = buildUserDetail();
    final String userJson = objectMapper.writeValueAsString(expectedUserDetail);

    wiremock.stubFor(
        get("/users/%s".formatted(expectedUserDetail.getUserId())).willReturn(okJson(userJson)));

    final Mono<UserDetail> userDetailsMono = ebsApiClient.getUser(expectedUserDetail.getUserId());

    final UserDetail userDetails = userDetailsMono.block();

    assertEquals(userJson, objectMapper.writeValueAsString(userDetails));
  }

  @Test
  @DisplayName("An email address with a plus is sent as the address, not as a space")
  public void entraMappingEncodesAPlusInTheAddress() {
    final String address = "a.user+tag@justice.gov.uk";
    wiremock.stubFor(
        get(urlPathEqualTo("/users/entra-mapping"))
            .willReturn(okJson("{\"ccms_login_id\":\"A-USER\"}")));

    StepVerifier.create(ebsApiClient.getEntraUserMapping(address))
        .expectNextMatches(mapping -> "A-USER".equals(mapping.getCcmsLoginId()))
        .verifyComplete();

    wiremock.verify(
        getRequestedFor(urlPathEqualTo("/users/entra-mapping"))
            .withQueryParam("entra-email", equalTo(address)));
  }

  @Test
  @DisplayName("An unmapped address is empty even when the 404 carries a body")
  public void entraMappingIsEmptyForANotFoundWithABody() {
    wiremock.stubFor(
        get(urlPathEqualTo("/users/entra-mapping"))
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\":\"no mapping\"}")));

    StepVerifier.create(ebsApiClient.getEntraUserMapping("nobody@justice.gov.uk")).verifyComplete();
  }

  @Test
  @DisplayName("An unmapped address is empty even when the 404 body is not JSON")
  public void entraMappingIsEmptyForANotFoundWithAnHtmlBody() {
    wiremock.stubFor(
        get(urlPathEqualTo("/users/entra-mapping"))
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "text/html")
                    .withBody("<html><body>Not found</body></html>")));

    StepVerifier.create(ebsApiClient.getEntraUserMapping("nobody@justice.gov.uk")).verifyComplete();
  }

  @Test
  public void testGetUser_notFound() {
    final Integer userId = 1;
    final String expectedMessage = USER_ERROR_MESSAGE.formatted(userId);

    wiremock.stubFor(get("/users/%s".formatted(userId)).willReturn(notFound()));

    final Mono<UserDetail> userDetailsMono = ebsApiClient.getUser(userId);

    StepVerifier.create(userDetailsMono)
        .expectErrorMatches(
            throwable ->
                throwable instanceof EbsApiClientException
                    && throwable.getMessage().equals(expectedMessage))
        .verify();
  }

  @Test
  public void testGetCommonValues_returnData() throws Exception {
    final CommonLookupDetail expectedCommonValues = buildCommonLookupDetail();
    final String commonValuesJson = objectMapper.writeValueAsString(expectedCommonValues);

    final String type = "testType";
    final String code = "testCode";
    final String descr = "testDescr";
    final String sort = "testSort";

    wiremock.stubFor(
        get(urlPathMatching("/lookup/common.*"))
            .withQueryParam("type", equalTo(type))
            .withQueryParam("code", equalTo(code))
            .withQueryParam("description", equalTo(descr))
            .withQueryParam("sort", equalTo(sort))
            .willReturn(okJson(commonValuesJson)));

    final Mono<CommonLookupDetail> commonValuesMono =
        ebsApiClient.getCommonValues(type, code, descr, sort);

    final CommonLookupDetail commonValues = commonValuesMono.block();

    assertEquals(commonValuesJson, objectMapper.writeValueAsString(commonValues));
  }

  @Test
  public void testGetCaseStatusValues_returnData() throws Exception {
    final String caseStatusValuesJson =
        objectMapper.writeValueAsString(buildCaseStatusLookupDetail());

    final Boolean copyAllowed = true;

    wiremock.stubFor(
        get(urlPathMatching("/lookup/case-status.*"))
            .withQueryParam("copy-allowed", equalTo(copyAllowed.toString()))
            .willReturn(okJson(caseStatusValuesJson)));

    final Mono<CaseStatusLookupDetail> lookupDetailMono =
        ebsApiClient.getCaseStatusValues(copyAllowed);

    final CaseStatusLookupDetail response = lookupDetailMono.block();

    assertEquals(caseStatusValuesJson, objectMapper.writeValueAsString(response));
  }

  @Test
  public void testGetProvider() throws Exception {
    final ProviderDetail provider = buildProviderDetail();
    final String providerJson = objectMapper.writeValueAsString(provider);

    wiremock.stubFor(
        get("/providers/%s".formatted(provider.getId())).willReturn(okJson(providerJson)));

    final ProviderDetail result = ebsApiClient.getProvider(provider.getId()).block();

    assertNotNull(result);
    assertEquals(providerJson, objectMapper.writeValueAsString(result));
  }

  @Test
  void getProviderOfficeReadsTheFirmAndTheOffice() {
    wiremock.stubFor(
        get("/providers/123/offices/456")
            .willReturn(
                okJson(
                    "{\"provider_id\":123,\"provider_name\":\"A firm\",\"office\":"
                        + "{\"id\":456,\"name\":\"An office\","
                        + "\"fee_earners\":[{\"id\":1,\"name\":\"a fee earner\"}]}}")));

    final ProviderOfficeDetail result = ebsApiClient.getProviderOffice(123, 456).block();

    assertNotNull(result);
    assertEquals(123, result.getProviderId());
    assertEquals("A firm", result.getProviderName());
    assertEquals(
        new OfficeDetail()
            .id(456)
            .name("An office")
            .addFeeEarnersItem(new ContactDetail().id(1).name("a fee earner")),
        result.getOffice());
  }

  @Test
  void getProviderOfficeErrorsForAnotherFirmsOffice() {
    wiremock.stubFor(get("/providers/123/offices/456").willReturn(notFound()));

    assertThrows(
        EbsApiClientException.class, () -> ebsApiClient.getProviderOffice(123, 456).block());
  }

  @Test
  void getProviderFeeEarnersReadsTheFeeEarnersField() {
    wiremock.stubFor(
        get("/providers/123/fee-earners")
            .willReturn(okJson("{\"fee_earners\":[{\"id\":1,\"name\":\"a fee earner\"}]}")));

    final FeeEarnerList result = ebsApiClient.getProviderFeeEarners(123).block();

    assertNotNull(result);
    assertEquals(List.of(new ContactDetail().id(1).name("a fee earner")), result.getFeeEarners());
  }

  @Test
  void getProviderOfficeFeeEarnersSendsTheOffice() {
    wiremock.stubFor(
        get(urlPathEqualTo("/providers/123/fee-earners"))
            .withQueryParam("office-id", equalTo("456"))
            .willReturn(okJson("{\"fee_earners\":[{\"id\":1,\"name\":\"a fee earner\"}]}")));

    final FeeEarnerList result = ebsApiClient.getProviderOfficeFeeEarners(123, 456).block();

    assertNotNull(result);
    assertEquals(List.of(new ContactDetail().id(1).name("a fee earner")), result.getFeeEarners());
  }

  @Test
  void getProviderContactsReadsTheContactsField() {
    wiremock.stubFor(
        get("/providers/123/contacts")
            .willReturn(okJson("{\"contacts\":[{\"id\":401,\"name\":\"a contact\"}]}")));

    final ProviderContactList result = ebsApiClient.getProviderContacts(123).block();

    assertNotNull(result);
    assertEquals(List.of(new ContactDetail().id(401).name("a contact")), result.getContacts());
  }

  @Test
  void proceedingSelectionSendsScopeContextAndUsesTheScopedQuery() {
    final ProceedingDetail criteria =
        new ProceedingDetail()
            .categoryOfLawCode("CON")
            .matterType("NIGDS")
            .amendmentOnly(Boolean.FALSE)
            .enabled(Boolean.TRUE);

    wiremock.stubFor(
        get(urlPathEqualTo("/proceedings"))
            .withQueryParam("category-of-law", equalTo("CON"))
            .withQueryParam("matter-type", equalTo("NIGDS"))
            .withQueryParam("amendment-only", equalTo("false"))
            .withQueryParam("enabled", equalTo("true"))
            .withQueryParam("lar-scope-flag", equalTo("false"))
            .withQueryParam("application-type", equalTo("ECF"))
            .withQueryParam("lead", equalTo("true"))
            .withQueryParam("size", equalTo("1000"))
            .willReturn(okJson("{\"content\":[]}")));

    final ProceedingDetails result =
        ebsApiClient.getProceedings(criteria, Boolean.FALSE, "ECF", Boolean.TRUE).block();

    assertNotNull(result);
    assertThat(result.getContent()).isEmpty();
    wiremock.verify(
        1,
        getRequestedFor(urlPathEqualTo("/proceedings"))
            .withQueryParam("lar-scope-flag", equalTo("false"))
            .withQueryParam("application-type", equalTo("ECF"))
            .withQueryParam("lead", equalTo("true"))
            .withQueryParam("size", equalTo("1000")));
  }

  @Test
  void matterTypeAvailabilityRequestsOneScopedProceeding() {
    final ProceedingDetail criteria =
        new ProceedingDetail()
            .categoryOfLawCode("CON")
            .matterType("NIGDS")
            .amendmentOnly(Boolean.FALSE)
            .enabled(Boolean.TRUE);

    wiremock.stubFor(
        get(urlPathEqualTo("/proceedings"))
            .withQueryParam("category-of-law", equalTo("CON"))
            .withQueryParam("matter-type", equalTo("NIGDS"))
            .withQueryParam("amendment-only", equalTo("false"))
            .withQueryParam("enabled", equalTo("true"))
            .withQueryParam("lar-scope-flag", equalTo("false"))
            .withQueryParam("application-type", equalTo("ECF"))
            .withQueryParam("lead", equalTo("true"))
            .withQueryParam("size", equalTo("1"))
            .willReturn(okJson("{\"content\":[]}")));

    final ProceedingDetails result =
        ebsApiClient.getProceedings(criteria, Boolean.FALSE, "ECF", Boolean.TRUE, 1).block();

    assertNotNull(result);
    assertThat(result.getContent()).isEmpty();
    wiremock.verify(
        1,
        getRequestedFor(urlPathEqualTo("/proceedings"))
            .withQueryParam("category-of-law", equalTo("CON"))
            .withQueryParam("matter-type", equalTo("NIGDS"))
            .withQueryParam("amendment-only", equalTo("false"))
            .withQueryParam("enabled", equalTo("true"))
            .withQueryParam("lar-scope-flag", equalTo("false"))
            .withQueryParam("application-type", equalTo("ECF"))
            .withQueryParam("lead", equalTo("true"))
            .withQueryParam("size", equalTo("1")));
  }

  @Test
  public void testGetAmendmentTypes_returnData() throws Exception {
    final AmendmentTypeLookupDetail expectedAmendmentTypes = buildAmendmentTypeLookupDetail();
    final String amendmentTypesJson = objectMapper.writeValueAsString(expectedAmendmentTypes);
    final String applicationType = "testApplicationType";

    wiremock.stubFor(
        get(urlPathEqualTo("/lookup/amendment-types"))
            .withQueryParam("application-type", equalTo(applicationType))
            .willReturn(okJson(amendmentTypesJson)));

    final Mono<AmendmentTypeLookupDetail> amendmentTypesMono =
        ebsApiClient.getAmendmentTypes(applicationType);

    final AmendmentTypeLookupDetail amendmentTypes = amendmentTypesMono.block();

    assertEquals(amendmentTypesJson, objectMapper.writeValueAsString(amendmentTypes));
  }

  @Test
  public void testCounselLookup_returnData() throws Exception {

    CounselSearchCriteria criteria = new CounselSearchCriteria();
    criteria.setName("TEST COUNSEL XYZ");

    String expectedJson = buildCounselLookupDetails();

    MappingBuilder mb = get(urlPathEqualTo("/lookup/counsels"));

    Map<String, String> queryParams =
        new LinkedHashMap<>() {
          {
            put("name", criteria.getName());
            put("company", criteria.getCompany());
            put("legal_aid_supplier_number", criteria.getLaaCounselReference());
            put("category", criteria.getCategory());
          }
        };

    queryParams.entrySet().stream()
        .filter(e -> e.getValue() != null)
        .forEach(e -> mb.withQueryParam(e.getKey(), equalTo(e.getValue())));

    wiremock.stubFor(mb.willReturn(okJson(expectedJson)));

    Mono<CounselLookupDetail> counselLookupDetail = ebsApiClient.getCounselDetails(criteria);
    CounselLookupDetail response = counselLookupDetail.block();

    assertNotNull(response);
    assertEquals(1, response.getContent().size());
    assertEquals(expectedJson, objectMapper.writeValueAsString(response));
  }

  private String buildCounselLookupDetails() throws JsonProcessingException {
    return objectMapper.writeValueAsString(
        new CounselLookupDetail()
            .number(0)
            .size(10)
            .totalPages(1)
            .totalElements(1)
            .content(
                List.of(
                    new CounselLookupValueDetail()
                        .name("TEST COUNSEL XYZ")
                        .company("TEST COUNSEL XYZ")
                        .legalAidSupplierNumber("1001T")
                        .category("TestCategory")
                        .county(null))));
  }

  @Test
  void testGetUsers_returnsData() throws JsonProcessingException {
    final String username = "user1";
    final Integer providerId = 123;
    final BaseUser user = new BaseUser().username(username).userId(123);
    final UserDetails userDetails = new UserDetails().addContentItem(user);

    final String userDetailsJson = objectMapper.writeValueAsString(userDetails);
    wiremock.stubFor(
        get("/users?size=1000&provider-id=%s".formatted(providerId))
            .willReturn(okJson(userDetailsJson)));
    final UserDetails result = ebsApiClient.getUsers(providerId).block();

    assertNotNull(result);
    assertEquals(userDetailsJson, objectMapper.writeValueAsString(result));
  }

  @Test
  void testGetUsersByLoginId_returnsData() throws JsonProcessingException {
    final Integer providerId = 123;
    final String loginId = "user@example.com";
    final UserDetails userDetails =
        new UserDetails().addContentItem(new BaseUser().loginId(loginId).userId(123));

    final String userDetailsJson = objectMapper.writeValueAsString(userDetails);
    wiremock.stubFor(
        get("/users?size=1&provider-id=123&login-id=user@example.com")
            .willReturn(okJson(userDetailsJson)));

    final UserDetails result =
        ebsApiClient.getUserByProviderAndLoginId(providerId, loginId).block();

    assertNotNull(result);
    assertEquals(userDetailsJson, objectMapper.writeValueAsString(result));
  }

  @Test
  void testGetUsersByLoginId_failureDoesNotExposeLoginId() {
    final String loginId = "user@example.com";
    final String expectedMessage = "Failed to retrieve provider user by login ID";
    wiremock.stubFor(
        get("/users?size=1&provider-id=123&login-id=user@example.com")
            .willReturn(serverError().withBody("Rejected login-id=user@example.com")));

    Logger logger = (Logger) LoggerFactory.getLogger(EbsApiClientErrorHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      StepVerifier.create(ebsApiClient.getUserByProviderAndLoginId(123, loginId))
          .expectErrorSatisfies(
              error -> {
                EbsApiClientException exception = (EbsApiClientException) error;
                assertEquals(expectedMessage, exception.getMessage());
                assertEquals(
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    exception.getHttpStatus());
                assertNull(exception.getCause());
                assertFalse(exception.toString().contains(loginId));
              })
          .verify();
      assertEquals(1, appender.list.size());
      ILoggingEvent event = appender.list.getFirst();
      assertEquals(expectedMessage + " (HTTP 500)", event.getFormattedMessage());
      assertFalse(event.getFormattedMessage().contains(loginId));
      assertNull(event.getThrowableProxy());
    } finally {
      logger.detachAppender(appender);
      appender.stop();
    }
  }

  @Test
  public void testGetUsers_notFound() {
    final Integer providerId = 123;
    final String expectedMessage = "Failed to retrieve Users with parameters: size, provider-id";
    wiremock.stubFor(
        get("/users?size=1000&provider-id=%s".formatted(providerId)).willReturn(notFound()));
    final Mono<UserDetails> userDetailsMono = ebsApiClient.getUsers(providerId);

    StepVerifier.create(userDetailsMono)
        .expectErrorMatches(
            throwable ->
                throwable instanceof EbsApiClientException
                    && throwable.getMessage().equals(expectedMessage))
        .verify();
  }

  @Test
  public void testGetUserNotificationSummary_returnData() throws Exception {
    final String loginId = "user1";
    final Integer userId = 1;
    final NotificationSummary expectedNotificationsummary = buildUserNotificationSummary();
    final String notificationSummaryJson =
        objectMapper.writeValueAsString(expectedNotificationsummary);

    wiremock.stubFor(
        get("/users/%s/notifications/summary".formatted(userId))
            .willReturn(okJson(notificationSummaryJson)));

    final Mono<NotificationSummary> userNotificationSummary =
        ebsApiClient.getUserNotificationSummary(userId);

    final NotificationSummary userDetails = userNotificationSummary.block();

    assertEquals(notificationSummaryJson, objectMapper.writeValueAsString(userDetails));
  }

  @Test
  public void testGetUserNotificationSummary_notFound() {
    final Integer userId = 1;
    final String loginId = "user1";
    final String expectedMessage = USER_ERROR_MESSAGE.formatted(userId);

    wiremock.stubFor(
        get("/users/%s/notifications/summary".formatted(userId)).willReturn(notFound()));

    final Mono<NotificationSummary> notificationSummary =
        ebsApiClient.getUserNotificationSummary(userId);

    StepVerifier.create(notificationSummary)
        .expectErrorMatches(
            throwable ->
                throwable instanceof EbsApiClientException
                    && throwable.getMessage().equals(expectedMessage))
        .verify();
  }

  @Test
  public void testGetNotifications_returnsData() throws JsonProcessingException {
    Notifications notifications = buildNotifications();
    String notificationsJson = objectMapper.writeValueAsString(notifications);

    NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setAssignedToUserId("testUserId");

    criteria.setLoginId("testUserId");
    criteria.setUserType("testUserType");
    int page = 10;
    int size = 10;

    wiremock.stubFor(
        get(String.format(
                "/notifications?provider-id=20&assigned-to-user-id=%s&include-closed=%s&page=%s&size=%s",
                criteria.getAssignedToUserId(), criteria.isIncludeClosed(), page, size))
            .willReturn(okJson(notificationsJson)));
    Mono<Notifications> notificationsMono = ebsApiClient.getNotifications(criteria, 20, page, size);
    Notifications response = notificationsMono.block();
    assertEquals(notifications, response);
  }

  @Test
  public void testGetNotifications_forExactCaseWithoutDates() throws JsonProcessingException {
    Notifications notifications = buildNotifications();
    String notificationsJson = objectMapper.writeValueAsString(notifications);
    NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setOriginatesFromCase(true);
    criteria.setCaseReference("300000000001");
    criteria.setAssignedToUserId("case_login");
    criteria.setIncludeClosed(true);
    criteria.setSort("dateAssigned,asc");

    wiremock.stubFor(
        get(urlPathEqualTo("/notifications"))
            .withQueryParam("provider-id", equalTo("20"))
            .withQueryParam("case-reference-number", equalTo("300000000001"))
            .withQueryParam("exact-case-reference", equalTo("true"))
            .withQueryParam("assigned-to-user-id", equalTo("case_login"))
            .withQueryParam("include-closed", equalTo("true"))
            .withQueryParam("date-from", absent())
            .withQueryParam("date-to", absent())
            .withQueryParam("page", equalTo("0"))
            .withQueryParam("size", equalTo("10"))
            .withQueryParam("sort", equalTo("dateAssigned,asc"))
            .willReturn(okJson(notificationsJson)));

    Notifications response = ebsApiClient.getNotifications(criteria, 20, 0, 10).block();

    assertEquals(notifications, response);
  }

  @Test
  public void testGetNotifications_forExactCaseWithHistoricalDates()
      throws JsonProcessingException {
    Notifications notifications = buildNotifications();
    NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setOriginatesFromCase(true);
    criteria.setCaseReference("300000000001");
    criteria.setIncludeClosed(true);
    criteria.setNotificationFromDate("2018-01-01");
    criteria.setNotificationToDate("2021-01-01");

    wiremock.stubFor(
        get(urlPathEqualTo("/notifications"))
            .withQueryParam("case-reference-number", equalTo("300000000001"))
            .withQueryParam("exact-case-reference", equalTo("true"))
            .withQueryParam("date-from", equalTo("2018-01-01"))
            .withQueryParam("date-to", equalTo("2021-01-01"))
            .willReturn(okJson(objectMapper.writeValueAsString(notifications))));

    assertEquals(notifications, ebsApiClient.getNotifications(criteria, 20, 0, 10).block());
  }

  @Test
  public void testPostAllocateCaseReference_createsNewReference() throws JsonProcessingException {
    // Given
    CaseReferenceSummary expected = new CaseReferenceSummary().caseReferenceNumber("1234567890");
    String caseReferenceJson = objectMapper.writeValueAsString(expected);

    wiremock.stubFor(post("/case-reference").willReturn(okJson(caseReferenceJson)));

    // When
    Mono<CaseReferenceSummary> caseReferenceSummaryMono =
        ebsApiClient.postAllocateNextCaseReference();
    CaseReferenceSummary response = caseReferenceSummaryMono.block();

    // Then
    assertEquals(expected, response);
  }

  @Test
  public void testPostAllocateCaseReference_handlesError() throws JsonProcessingException {
    // Given
    CaseReferenceSummary expected = new CaseReferenceSummary().caseReferenceNumber("1234567890");
    final String expectedMessage = CASE_REFERENCE_MESSAGE.formatted();

    wiremock.stubFor(post("/case-reference").willReturn(serverError()));

    // When
    Mono<CaseReferenceSummary> caseReferenceSummaryMono =
        ebsApiClient.postAllocateNextCaseReference();

    // Then
    StepVerifier.create(caseReferenceSummaryMono)
        .expectErrorMatches(
            throwable ->
                throwable instanceof EbsApiClientException
                    && throwable.getMessage().equals(expectedMessage))
        .verify();
  }

  @Test
  public void testGetCases_returnData() throws Exception {
    int page = 0;
    int size = 20;
    int providerId = 2000;

    CaseSearchCriteria searchCriteria = buildCaseSearchCriteria();
    CaseDetails caseDetails = buildCaseDetails();
    String caseDetailsJson = objectMapper.writeValueAsString(caseDetails);

    wiremock.stubFor(
        get(String.format(
                "/cases?provider-id=%s&case-reference-number=%s&provider-case-reference=%s&case-status=%s&fee-earner-id=%s&office-id=%s&client-surname=%s&page=%s&size=%s",
                providerId,
                searchCriteria.getCaseReference(),
                searchCriteria.getProviderCaseReference(),
                searchCriteria.getStatus(),
                searchCriteria.getFeeEarnerId(),
                searchCriteria.getOfficeId(),
                searchCriteria.getClientSurname(),
                page,
                size))
            .willReturn(okJson(caseDetailsJson)));

    CaseDetails response = ebsApiClient.getCases(searchCriteria, providerId, page, size).block();

    assertNotNull(response);
    assertEquals(1, response.getContent().size());
    assertEquals(caseDetailsJson, objectMapper.writeValueAsString(response));
  }

  @Test
  @DisplayName("Get client status should return data")
  public void testGetClientStatus_returnData() throws JsonProcessingException {
    // Given
    TransactionStatus expected =
        new TransactionStatus().submissionStatus("Success").referenceNumber("123");
    String transactionDetailsJson = objectMapper.writeValueAsString(expected);
    String transactionId = "1234567890";
    wiremock.stubFor(
        get("/clients/status/%s".formatted(transactionId))
            .willReturn(okJson(transactionDetailsJson)));
    // When
    TransactionStatus response = ebsApiClient.getClientStatus(transactionId).block();
    // Then
    assertNotNull(response);
    assertEquals(expected, response);
  }

  @Test
  @DisplayName("Get client should return data")
  public void testGetClient_returnData() throws JsonProcessingException {
    // Given
    ClientDetail expected =
        new ClientDetail()
            .clientReferenceNumber("12345")
            .name(new NameDetail().firstName("John").surname("Doe"))
            .vulnerableClient(true);
    wiremock.stubFor(
        get("/clients/12345").willReturn(okJson(objectMapper.writeValueAsString(expected))));
    // When
    ClientDetail response = ebsApiClient.getClient("12345").block();
    // Then
    assertEquals(expected, response);
  }

  @Test
  @DisplayName("Get client should error when the client is not found")
  public void testGetClient_notFound() {
    wiremock.stubFor(get("/clients/12345").willReturn(notFound()));

    StepVerifier.create(ebsApiClient.getClient("12345"))
        .expectErrorMatches(
            throwable ->
                throwable instanceof EbsApiClientException
                    && throwable
                        .getMessage()
                        .equals("Failed to retrieve Client with reference number: 12345"))
        .verify();
  }

  // You may need to build the AmendmentTypeLookupDetail for the test
  private AmendmentTypeLookupDetail buildAmendmentTypeLookupDetail() {
    final AmendmentTypeLookupDetail detail = new AmendmentTypeLookupDetail();
    detail.setContent(new ArrayList<>());

    detail
        .getContent()
        .add(
            new AmendmentTypeLookupValueDetail()
                .applicationTypeCode("DP")
                .applicationTypeDescription("Del. Functions")
                .costLimitCap("1350.00")
                .devolvedPowersIndicator("Y")
                .defaultLarScopeFlag("Y"));

    detail
        .getContent()
        .add(
            new AmendmentTypeLookupValueDetail()
                .applicationTypeCode("ECF")
                .applicationTypeDescription("ECF")
                .defaultLarScopeFlag("Y"));

    return detail;
  }

  private CaseStatusLookupDetail buildCaseStatusLookupDetail() {
    return new CaseStatusLookupDetail()
        .addContentItem(
            new CaseStatusLookupValueDetail()
                .code("CODE1")
                .description("Description 1")
                .copyAllowed(Boolean.FALSE))
        .addContentItem(
            new CaseStatusLookupValueDetail()
                .code("CODE2")
                .description("Description 2")
                .copyAllowed(Boolean.TRUE));
  }

  private CommonLookupDetail buildCommonLookupDetail() {
    return new CommonLookupDetail()
        .addContentItem(new CommonLookupValueDetail().code("CODE1").description("Description 1"))
        .addContentItem(new CommonLookupValueDetail().code("CODE2").description("Description 2"))
        // Add details in the excluded list
        .addContentItem(new CommonLookupValueDetail().code("DP").description("Description DP"))
        .addContentItem(new CommonLookupValueDetail().code("ECF").description("Description ECF"));
  }

  private UserDetail buildUserDetail() {
    return new UserDetail()
        .userId(1)
        .userType("testUserType")
        .loginId("user1")
        .addFirmsItem(new BaseProvider().id(1).name("testProvider"))
        .provider(new BaseProvider().id(2).addOfficesItem(new BaseOffice().id(1).name("Office 1")))
        .addFunctionsItem("testFunction");
  }

  private ProviderDetail buildProviderDetail() {
    return new ProviderDetail()
        .id(123)
        .name("provider1")
        .addOfficesItem(
            new OfficeDetail()
                .id(10)
                .name("Office 1")
                .addFeeEarnersItem(new ContactDetail().id(1).name("FeeEarner1")));
  }

  private NotificationSummary buildUserNotificationSummary() {
    return new NotificationSummary().notifications(5).overdueActions(3).standardActions(7);
  }

  private Notifications buildNotifications() {
    return new Notifications()
        .addContentItem(
            new NotificationInfo()
                .notificationType("N")
                .user(
                    new UserDetail()
                        .username("testUserName")
                        .userType("testUserType")
                        .loginId("testUserName")));
  }

  private CaseDetails buildCaseDetails() {
    return new CaseDetails()
        .addContentItem(
            new CaseSummary()
                .caseReferenceNumber("caseref1")
                .providerCaseReferenceNumber("provcaseref")
                .caseStatusDisplay("app")
                .client(new BaseClient().firstName("firstname").surname("thesurname"))
                .feeEarnerName("feeEarner")
                .categoryOfLaw("CAT1"));
  }

  private CaseSearchCriteria buildCaseSearchCriteria() {
    CaseSearchCriteria searchCriteria = new CaseSearchCriteria();
    searchCriteria.setCaseReference("123");
    searchCriteria.setProviderCaseReference("456");
    searchCriteria.setStatus("caseStat");
    searchCriteria.setFeeEarnerId(678);
    searchCriteria.setOfficeId(345);
    searchCriteria.setClientSurname("clientSurname");
    return searchCriteria;
  }
}
