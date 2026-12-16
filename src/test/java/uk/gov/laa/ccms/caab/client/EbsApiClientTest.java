package uk.gov.laa.ccms.caab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriBuilder;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.advice.GlobalExceptionHandler;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.model.user.EntraUserMapping;
import uk.gov.laa.ccms.data.model.AmendmentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AwardTypeLookupDetail;
import uk.gov.laa.ccms.data.model.BaseUser;
import uk.gov.laa.ccms.data.model.CaseAssessmentDetails;
import uk.gov.laa.ccms.data.model.CaseReferenceSummary;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.CategoryOfLawLookupDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.ClientInvolvementTypeLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.EvidenceDocumentTypeLookupDetail;
import uk.gov.laa.ccms.data.model.FeeEarnerList;
import uk.gov.laa.ccms.data.model.InvoiceAssessmentDetails;
import uk.gov.laa.ccms.data.model.LevelOfServiceLookupDetail;
import uk.gov.laa.ccms.data.model.MatterTypeLookupDetail;
import uk.gov.laa.ccms.data.model.Notification;
import uk.gov.laa.ccms.data.model.NotificationSummary;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.OfficeDetail;
import uk.gov.laa.ccms.data.model.OutcomeResultLookupDetail;
import uk.gov.laa.ccms.data.model.PriorAuthorityTypeDetails;
import uk.gov.laa.ccms.data.model.ProceedingDetail;
import uk.gov.laa.ccms.data.model.ProceedingDetails;
import uk.gov.laa.ccms.data.model.ProviderDetail;
import uk.gov.laa.ccms.data.model.ProviderOfficeDetail;
import uk.gov.laa.ccms.data.model.ProviderRequestTypeLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetails;
import uk.gov.laa.ccms.data.model.StageEndLookupDetail;
import uk.gov.laa.ccms.data.model.TaxRateLookupDetail;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.data.model.UserDetails;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"unchecked", "rawtypes"})
public class EbsApiClientTest {

  @Mock private WebClient webClientMock;
  @Mock private WebClient.RequestHeadersSpec requestHeadersMock;
  @Mock private WebClient.RequestHeadersUriSpec requestHeadersUriMock;
  @Mock private WebClient.RequestBodyUriSpec requestBodyUriMock;
  @Mock private WebClient.RequestBodySpec requestBodySpec;
  @Mock private WebClient.ResponseSpec responseMock;

  @Mock private EbsApiClientErrorHandler apiClientErrorHandler;

  @InjectMocks private EbsApiClient ebsApiClient;

  ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

  @Nested
  @ExtendWith(OutputCaptureExtension.class)
  class SelectedInvoiceAssessment {
    @ParameterizedTest
    @ValueSource(strings = {"{broken", "{\"assessmentId\":\"retained-field-value\"}"})
    void malformedJsonIsAnErrorWithoutLoggingRetainedData(
        final String body, final CapturedOutput output) {
      StepVerifier.create(client(HttpStatus.OK, body).getInvoiceAssessment("300000123", 555L))
          .expectErrorSatisfies(
              error ->
                  logSanitizedError(error, org.springframework.core.codec.DecodingException.class))
          .verify();
      assertThat(output)
          .contains("Exception caught by GlobalExceptionHandler")
          .doesNotContain("retained-field-value", "300000123");
    }

    @Test
    void preservesTransportFailuresWithoutLoggingRetainedData(final CapturedOutput output) {
      final WebClientRequestException failure =
          new WebClientRequestException(
              new IOException("retained-field-value"),
              HttpMethod.GET,
              URI.create("http://data.example/cases/300000123/invoices/555/assessment"),
              HttpHeaders.EMPTY);
      final EbsApiClient client =
          new EbsApiClient(
              WebClient.builder()
                  .baseUrl("http://data.example")
                  .exchangeFunction(request -> Mono.error(failure))
                  .build(),
              new EbsApiClientErrorHandler());
      StepVerifier.create(client.getInvoiceAssessment("300000123", 555L))
          .expectErrorSatisfies(error -> logSanitizedError(error, WebClientRequestException.class))
          .verify();
      assertThat(output)
          .contains("Exception caught by GlobalExceptionHandler")
          .doesNotContain("retained-field-value", "300000123");
    }

    private void logSanitizedError(
        final Throwable error, final Class<? extends Throwable> causeType) {
      assertThat(error)
          .isInstanceOfSatisfying(
              EbsApiClientException.class,
              failure -> {
                assertThat(failure)
                    .hasMessage("Failed to retrieve retained invoice assessment")
                    .isInstanceOf(InvoiceAssessmentReadException.class)
                    .hasCauseInstanceOf(causeType);
                new GlobalExceptionHandler()
                    .handleException(new ExtendedModelMap(), new MockHttpSession(), failure);
              });
    }

    @ParameterizedTest
    @CsvSource({"read", "limit", "unexpected"})
    void preservesSuccessfulResponseBodyFailures(final String failureType) {
      final Throwable failure =
          switch (failureType) {
            case "read" -> new IOException("Response body interrupted");
            case "limit" -> new DataBufferLimitException("Response too large");
            default -> new IllegalStateException("Unexpected failure");
          };
      final EbsApiClient client =
          new EbsApiClient(
              WebClient.builder()
                  .exchangeFunction(
                      request ->
                          Mono.just(
                              ClientResponse.create(HttpStatus.OK)
                                  .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                                  .body(Flux.error(failure))
                                  .build()))
                  .build(),
              new EbsApiClientErrorHandler());

      StepVerifier.create(client.getInvoiceAssessment("300000123", 555L))
          .expectErrorMatches(
              error ->
                  error instanceof EbsApiClientException apiError
                      && apiError.getHttpStatus() == null
                      && apiError.getCause() == failure)
          .verify();
    }

    @ParameterizedTest
    @CsvSource({"401", "403"})
    void stalledAuthorizationBodyIsCancelledWithoutDelayingTheError(final int code) {
      final AtomicBoolean cancelled = new AtomicBoolean();
      final EbsApiClient client =
          new EbsApiClient(
              WebClient.builder()
                  .exchangeFunction(
                      request ->
                          Mono.just(
                              ClientResponse.create(HttpStatus.valueOf(code))
                                  .body(
                                      Flux.<DataBuffer>never()
                                          .doOnCancel(() -> cancelled.set(true)))
                                  .build()))
                  .build(),
              new EbsApiClientErrorHandler());

      StepVerifier.withVirtualTime(() -> client.getInvoiceAssessment("300000123", 555L))
          .expectErrorMatches(
              error ->
                  error instanceof EbsApiClientException apiError
                      && apiError.hasHttpStatus(HttpStatus.valueOf(code)))
          .verify(Duration.ofSeconds(2));
      assertTrue(cancelled.get());
    }

    private EbsApiClient client(final HttpStatusCode status, final String body) {
      return new EbsApiClient(
          WebClient.builder()
              .baseUrl("http://data.example")
              .exchangeFunction(
                  request -> {
                    assertEquals(
                        "/cases/300000123/invoices/555/assessment", request.url().getPath());
                    return Mono.just(
                        ClientResponse.create(status)
                            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                            .body(body)
                            .build());
                  })
              .build(),
          new EbsApiClientErrorHandler());
    }

    @Test
    void decodesRetainedIdentityAndRawValuesWhileIgnoringUnneededMetadata() {
      final InvoiceAssessmentDetails response =
          client(
                  HttpStatus.OK,
                  """
                  {"caseReference":"300000123","billingIncidentId":555,"assessmentId":501,
                   "billingProviderId":"20","instances":[
                     {"id":1,"entityName":"global","label":"global","attributes":[
                       {"id":2,"name":"BILL_SUBMITTED_TOTAL_AMT","responseValue":"718.00",
                        "responseText":"not the raw value","extendedValue":"ignored","userEntered":false}
                     ]},
                     {"id":3,"entityName":null,"attributes":null}
                   ]}
                  """)
              .getInvoiceAssessment("300000123", 555L)
              .block();
      assertEquals("300000123", response.getCaseReference());
      assertEquals(555L, response.getBillingIncidentId());
      assertEquals("20", response.getBillingProviderId().orElse(null));
      assertEquals(
          "718.00",
          response.getInstances().get(0).getAttributes().get(0).getResponseValue().orElse(null));
      assertEquals(null, response.getInstances().get(1).getEntityName().orElse(null));
      assertEquals(null, response.getInstances().get(1).getAttributes());
    }

    @Test
    void decodesFullRawValuesAndDistinctInstancesWithoutTruncation() {
      final String extended = "Retained long description ".repeat(250);
      final var response =
          client(
                  HttpStatus.OK,
                  """
          {"caseReference":"300000123","billingIncidentId":555,"assessmentId":501,
           "billingProviderId":"20","instances":[
             {"id":1,"entityName":"GLOBAL","label":"repeated","attributes":[
               {"id":10,"name":"BILL_DESCRIPTION","responseType":"text",
                "responseValue":"Stored value","responseText":"Text fallback",
                "extendedValue":"%s","userEntered":false}]},
             {"id":2,"entityName":null,"label":"repeated","attributes":[
               {"id":11,"name":null,"responseType":null,"responseValue":null,
                "responseText":"Text only","extendedValue":"Extended fallback","userEntered":null}]}
           ]}
          """
                      .formatted(extended))
              .getInvoiceAssessment("300000123", 555L)
              .block();
      assertThat(response.getCaseReference()).isEqualTo("300000123");
      assertThat(response.getBillingIncidentId()).isEqualTo(555L);
      assertThat(response.getAssessmentId()).isEqualTo(501L);
      assertThat(response.getBillingProviderId().orElse(null)).isEqualTo("20");
      assertThat(response.getInstances()).extracting(i -> i.getId()).containsExactly(1L, 2L);
      assertThat(response.getInstances())
          .allSatisfy(i -> assertThat(i.getLabel().orElse(null)).isEqualTo("repeated"));
      final var raw = response.getInstances().getFirst().getAttributes().getFirst();
      assertThat(raw.getId()).isEqualTo(10L);
      assertThat(raw.getName().orElse(null)).isEqualTo("BILL_DESCRIPTION");
      assertThat(raw.getResponseType().orElse(null)).isEqualTo("text");
      assertThat(raw.getResponseValue().orElse(null)).isEqualTo("Stored value");
      assertThat(raw.getResponseText().orElse(null)).isEqualTo("Text fallback");
      assertThat(raw.getExtendedValue().orElse(null)).isEqualTo(extended);
      assertThat(raw.getUserEntered().orElse(null)).isFalse();
      final var nullable = response.getInstances().get(1);
      assertThat(nullable.getEntityName().orElse(null)).isNull();
      final var attribute = nullable.getAttributes().getFirst();
      assertThat(attribute.getId()).isEqualTo(11L);
      assertThat(attribute.getName().orElse(null)).isNull();
      assertThat(attribute.getResponseType().orElse(null)).isNull();
      assertThat(attribute.getResponseValue().orElse(null)).isNull();
      assertThat(attribute.getResponseText().orElse(null)).isEqualTo("Text only");
      assertThat(attribute.getExtendedValue().orElse(null)).isEqualTo("Extended fallback");
      assertThat(attribute.getUserEntered().orElse(null)).isNull();
    }

    @Test
    void notFoundIsEmpty() {
      StepVerifier.create(client(HttpStatus.NOT_FOUND, "").getInvoiceAssessment("300000123", 555L))
          .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 500, 503})
    void preservesHttpErrorClassification(final int code) {
      StepVerifier.create(
              client(HttpStatus.valueOf(code), "not an assessment")
                  .getInvoiceAssessment("300000123", 555L))
          .expectErrorMatches(
              error ->
                  error instanceof EbsApiClientException apiError
                      && apiError.hasHttpStatus(HttpStatus.valueOf(code)))
          .verify();
    }

    @ParameterizedTest
    @CsvSource({"520", "529"})
    void classifiesUnknownServerStatusesAsUpstreamFailures(final int code) {
      StepVerifier.create(
              client(HttpStatusCode.valueOf(code), "not an assessment")
                  .getInvoiceAssessment("300000123", 555L))
          .expectErrorMatches(
              error ->
                  error instanceof EbsApiClientException apiError
                      && apiError.hasHttpStatus(HttpStatus.BAD_GATEWAY))
          .verify();
    }

    @Test
    void preservesTransportFailuresForPerRowRecovery() {
      final WebClientRequestException failure =
          new WebClientRequestException(
              new IOException("connection closed"),
              HttpMethod.GET,
              URI.create("http://data.example"),
              HttpHeaders.EMPTY);
      final EbsApiClient client =
          new EbsApiClient(
              WebClient.builder().exchangeFunction(request -> Mono.error(failure)).build(),
              new EbsApiClientErrorHandler());
      StepVerifier.create(client.getInvoiceAssessment("300000123", 555L))
          .expectErrorMatches(
              error -> error instanceof EbsApiClientException && error.getCause() == failure)
          .verify();
    }
  }

  @Nested
  @DisplayName("getUser() Tests")
  class GetUserTests {

    @Test
    @DisplayName("Should return data")
    void getUser_returnData() {

      final Integer userId = 12345;
      final String loginId = "foo";
      final String expectedUri = "/users/{userId}";

      final UserDetail mockUser = new UserDetail();
      mockUser.setUserId(userId);
      mockUser.setLoginId(loginId);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, userId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(UserDetail.class)).thenReturn(Mono.just(mockUser));

      final Mono<UserDetail> userDetailsMono = ebsApiClient.getUser(userId);

      StepVerifier.create(userDetailsMono)
          .expectNextMatches(user -> user.getLoginId().equals(loginId))
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return not found")
    void getUser_notFound() {
      final Integer userId = 1;
      final String expectedUri = "/users/{userId}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, userId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(UserDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("User"), eq("user id"), eq(userId.toString())))
          .thenReturn(Mono.empty());

      final Mono<UserDetail> userDetailsMono = ebsApiClient.getUser(userId);

      StepVerifier.create(userDetailsMono).verifyComplete();
    }
  }

  @Nested
  @DisplayName("getUserNotificationSummary() Tests")
  class GetUserNotificationSummaryTests {

    @Test
    @DisplayName("Should return not found")
    void getUserNotificationSummary_returnsData() {
      final Integer userId = 1;
      final String loginId = "user1";
      final String expectedUri = "/users/{userId}/notifications/summary";

      final NotificationSummary mockNotificationSummary = new NotificationSummary();
      mockNotificationSummary.setNotifications(1);
      mockNotificationSummary.setStandardActions(3);
      mockNotificationSummary.setOverdueActions(2);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, userId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(NotificationSummary.class))
          .thenReturn(Mono.just(mockNotificationSummary));

      final Mono<NotificationSummary> notificationSummary =
          ebsApiClient.getUserNotificationSummary(userId);

      StepVerifier.create(notificationSummary)
          .expectNextMatches(
              summary ->
                  summary.getNotifications().equals(1)
                      && summary.getStandardActions().equals(3)
                      && summary.getOverdueActions().equals(2))
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return data")
    void getUserNotificationSummary_NotFound() {
      final Integer userId = 12345;
      final String expectedUri = "/users/{userId}/notifications/summary";

      final NotificationSummary mockNotificationSummary = new NotificationSummary();
      mockNotificationSummary.setNotifications(1);
      mockNotificationSummary.setStandardActions(3);
      mockNotificationSummary.setOverdueActions(2);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, userId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(NotificationSummary.class))
          .thenReturn(Mono.just(mockNotificationSummary));

      final Mono<NotificationSummary> notificationSummary =
          ebsApiClient.getUserNotificationSummary(userId);

      StepVerifier.create(notificationSummary)
          .expectNextMatches(
              summary ->
                  summary.getNotifications().equals(1)
                      && summary.getStandardActions().equals(3)
                      && summary.getOverdueActions().equals(2))
          .verifyComplete();
    }
  }

  @Nested
  @DisplayName("getNotification() Tests")
  class GetNotificationTests {

    @Test
    @DisplayName("Should return successfully")
    void getNotification_successful() {
      // Given
      String notificationId = "123";
      int userId = 876;
      int providerId = 456;
      String expectedUri =
          "/notifications/%s?user-id=%s&provider-id=%s"
              .formatted(notificationId, userId, providerId);
      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      Notification notificationInfo =
          new Notification().notificationId("123").providerFirmId("456");
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notification.class)).thenReturn(Mono.just(notificationInfo));
      // When
      Mono<Notification> notificationMono =
          ebsApiClient.getNotification(notificationId, userId, providerId);
      // Then
      StepVerifier.create(notificationMono)
          .expectNextMatches(notification -> notification == notificationInfo)
          .verifyComplete();
      Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }

    @Test
    @DisplayName("Should handle error")
    void getNotification_handlesError() {
      // Given
      String notificationId = "123";
      int userId = 876;
      int providerId = 456;
      String expectedUri =
          "/notifications/%s?user-id=%s&provider-id=%s"
              .formatted(notificationId, userId, providerId);
      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notification.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));
      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Notifications"), any()))
          .thenReturn(Mono.empty());
      // When
      Mono<Notification> notificationMono =
          ebsApiClient.getNotification(notificationId, userId, providerId);
      // Then
      StepVerifier.create(notificationMono).verifyComplete();
      Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getNotifications() Tests")
  class GetNotificationsTests {

    @Test
    @DisplayName("Should return successfully")
    void getNotifications_successful() {
      NotificationSearchCriteria criteria = new NotificationSearchCriteria();
      criteria.setAssignedToUserId("testUserId");

      criteria.setLoginId("testUserId");
      criteria.setUserType("testUserType");
      int page = 10;
      int size = 10;
      String expectedUri =
          String.format(
              "/notifications?provider-id=1&assigned-to-user-id=%s&include-closed=%s&page=%s&size=%s",
              criteria.getAssignedToUserId(), criteria.isIncludeClosed(), page, size);

      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);

      Notifications notificationsObj = new Notifications();

      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notifications.class)).thenReturn(Mono.just(notificationsObj));
      Mono<Notifications> notificationsMono =
          ebsApiClient.getNotifications(criteria, 1, page, size);

      StepVerifier.create(notificationsMono)
          .expectNextMatches(notifications -> notifications == notificationsObj)
          .verifyComplete();
      Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }

    @Test
    @DisplayName("Should omit the assignee parameter when it is null, to search all assignees")
    void getNotifications_omitsNullAssignee() {
      NotificationSearchCriteria criteria = new NotificationSearchCriteria();
      criteria.setAssignedToUserId(null);
      criteria.setLoginId("testUserId");
      criteria.setUserType("testUserType");
      int page = 10;
      int size = 10;
      String expectedUri =
          String.format(
              "/notifications?provider-id=1&include-closed=%s&page=%s&size=%s",
              criteria.isIncludeClosed(), page, size);

      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notifications.class)).thenReturn(Mono.just(new Notifications()));

      StepVerifier.create(ebsApiClient.getNotifications(criteria, 1, page, size))
          .expectNextCount(1)
          .verifyComplete();

      URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }

    @Test
    @DisplayName("Should request an exact case reference for a case-originated search")
    void getNotifications_usesExactCaseReferenceForCaseSearch() {
      NotificationSearchCriteria criteria = new NotificationSearchCriteria();
      criteria.setCaseReference("300000000001");
      criteria.setOriginatesFromCase(true);
      criteria.setAssignedToUserId("case_login");
      criteria.setIncludeClosed(true);
      criteria.setSort("dateAssigned,asc");

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notifications.class)).thenReturn(Mono.just(new Notifications()));

      StepVerifier.create(ebsApiClient.getNotifications(criteria, 1, 0, 10))
          .expectNextCount(1)
          .verifyComplete();

      URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals(
          "/notifications?provider-id=1&case-reference-number=300000000001"
              + "&exact-case-reference=true&assigned-to-user-id=case_login"
              + "&include-closed=true&page=0&size=10&sort=dateAssigned,asc",
          actualUri.toString());
    }

    @Test
    @DisplayName("Should retain partial case-reference matching for a general search")
    void getNotifications_omitsExactCaseReferenceForGeneralSearch() {
      NotificationSearchCriteria criteria = new NotificationSearchCriteria();
      criteria.setCaseReference("300000");

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notifications.class)).thenReturn(Mono.just(new Notifications()));

      StepVerifier.create(ebsApiClient.getNotifications(criteria, 1, 0, 10))
          .expectNextCount(1)
          .verifyComplete();

      URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals(
          "/notifications?provider-id=1&case-reference-number=300000"
              + "&include-closed=false&page=0&size=10",
          actualUri.toString());
    }

    @Test
    @DisplayName("Should handle error")
    void getNotifications_handlesError() {

      NotificationSearchCriteria criteria = new NotificationSearchCriteria();
      criteria.setAssignedToUserId("testUserId");
      criteria.setLoginId("testUserId");
      criteria.setUserType("testUserType");
      int page = 10;
      int size = 10;
      String expectedUri =
          String.format(
              "/notifications?provider-id=1&assigned-to-user-id=%s&include-closed=%s&page=%s&size=%s",
              criteria.getAssignedToUserId(), criteria.isIncludeClosed(), page, size);

      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(Notifications.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Notifications"), any()))
          .thenReturn(Mono.empty());

      Mono<Notifications> notificationsMono =
          ebsApiClient.getNotifications(criteria, 1, page, size);

      StepVerifier.create(notificationsMono).verifyComplete();
      Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getCommonValues() Tests")
  class GetCommonValuesTests {

    @Nested
    @DisplayName("getCommonValues(type,code,descr,sort)")
    class TypeCodeDescrSort {

      @Test
      @DisplayName("Should return data")
      void getCommonValues_returnsData() {
        final String type = "type1";
        final String code = "code1";
        final String descr = "desc1";
        final String sort = "sort1";
        final CommonLookupDetail commonValues = new CommonLookupDetail();

        final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
            ArgumentCaptor.forClass(Function.class);

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class)).thenReturn(Mono.just(commonValues));

        final Mono<CommonLookupDetail> commonValuesMono =
            ebsApiClient.getCommonValues(type, code, descr, sort);

        StepVerifier.create(commonValuesMono).expectNext(commonValues).verifyComplete();

        final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
        final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

        // Assert the URI
        assertEquals(
            "/lookup/common?size=1000&type=%s&code=%s&description=%s&sort=%s"
                .formatted(type, code, descr, sort),
            actualUri.toString());
      }

      @Test
      @DisplayName("Should return not found")
      void getCommonValues_notFound() {
        final String type = "type1";
        final String code = "code1";
        final String descr = "desc1";
        final String sort = "sort1";

        final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
            ArgumentCaptor.forClass(Function.class);

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class))
            .thenReturn(
                Mono.error(
                    new WebClientResponseException(
                        HttpStatus.NOT_FOUND.value(), "", null, null, null)));

        when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Common values"), any()))
            .thenReturn(Mono.empty());

        final Mono<CommonLookupDetail> commonValuesMono =
            ebsApiClient.getCommonValues(type, code, descr, sort);

        StepVerifier.create(commonValuesMono).verifyComplete();

        final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
        final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

        // Assert the URI
        assertEquals(
            "/lookup/common?size=1000&type=%s&code=%s&description=%s&sort=%s"
                .formatted(type, code, descr, sort),
            actualUri.toString());
      }
    }

    @Nested
    @DisplayName("getCommonValues(type,code,descr)")
    class TypeCodeDescr {

      @Test
      @DisplayName("Should return success")
      void getCommonValues_withTypeCodeDescription_success() {
        final String type = "type1";
        final String code = "code1";
        final String description = "desc1";
        final CommonLookupDetail mockDetail = new CommonLookupDetail(); // Assume this is populated

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class)).thenReturn(Mono.just(mockDetail));

        final Mono<CommonLookupDetail> result =
            ebsApiClient.getCommonValues(type, code, description);

        StepVerifier.create(result).expectNext(mockDetail).verifyComplete();

        verify(responseMock).bodyToMono(CommonLookupDetail.class);
      }

      @Test
      @DisplayName("Should handle error")
      void getCommonValues_withTypeCodeDescription_errorHandling() {
        final String type = "type1";
        final String code = "code1";
        final String description = "desc1";

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class))
            .thenReturn(Mono.error(new RuntimeException("Error")));

        final Mono<CommonLookupDetail> result =
            ebsApiClient.getCommonValues(type, code, description);

        StepVerifier.create(result).expectError(RuntimeException.class).verify();

        verify(responseMock).bodyToMono(CommonLookupDetail.class);
      }
    }

    @Nested
    @DisplayName("getCommonValues(type,code)")
    class TypeCode {
      @Test
      @DisplayName("Should return success")
      void getCommonValues_withTypeCode_success() {
        final String type = "type1";
        final String code = "code1";
        final CommonLookupDetail mockDetail = new CommonLookupDetail(); // Assume this is populated

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class)).thenReturn(Mono.just(mockDetail));

        final Mono<CommonLookupDetail> result = ebsApiClient.getCommonValues(type, code);

        StepVerifier.create(result).expectNext(mockDetail).verifyComplete();

        verify(responseMock).bodyToMono(CommonLookupDetail.class);
      }
    }

    @Nested
    @DisplayName("getCommonValues(type)")
    class Type {

      @Test
      @DisplayName("Should return success")
      void getCommonValues_withType_success() {
        final String type = "type1";
        final CommonLookupDetail mockDetail = new CommonLookupDetail(); // Assume this is populated

        when(webClientMock.get()).thenReturn(requestHeadersUriMock);
        when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
        when(requestHeadersMock.retrieve()).thenReturn(responseMock);
        when(responseMock.bodyToMono(CommonLookupDetail.class)).thenReturn(Mono.just(mockDetail));

        final Mono<CommonLookupDetail> result = ebsApiClient.getCommonValues(type);

        StepVerifier.create(result).expectNext(mockDetail).verifyComplete();

        verify(responseMock).bodyToMono(CommonLookupDetail.class);
      }
    }
  }

  @Nested
  @DisplayName("getCaseStatusValues() Tests")
  class GetCaseStatusValuesTests {

    @Test
    @DisplayName("Should return data")
    void getCaseStatusValuesCopyAllowed_returnsData() {
      final CaseStatusLookupDetail caseStatusLookupDetail = new CaseStatusLookupDetail();

      final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
          ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(CaseStatusLookupDetail.class))
          .thenReturn(Mono.just(caseStatusLookupDetail));

      final Mono<CaseStatusLookupDetail> lookupDetailMono = ebsApiClient.getCaseStatusValues(true);

      StepVerifier.create(lookupDetailMono).expectNext(caseStatusLookupDetail).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals("/lookup/case-status?size=1000&copy-allowed=true", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getProvider() Tests")
  class GetProviderTests {

    @Test
    @DisplayName("Should return data")
    void getProvider_returnsData() {
      final Integer providerId = 123;
      final ProviderDetail providerDetail = new ProviderDetail();

      final String expectedUri = "/providers/{providerId}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, String.valueOf(providerId)))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProviderDetail.class)).thenReturn(Mono.just(providerDetail));

      final Mono<ProviderDetail> providerDetailMono = ebsApiClient.getProvider(providerId);

      StepVerifier.create(providerDetailMono).expectNext(providerDetail).verifyComplete();
    }

    @Test
    @DisplayName("Should return the provider's fee earners")
    void getProviderFeeEarners_returnsData() {
      final FeeEarnerList feeEarners =
          new FeeEarnerList().addFeeEarnersItem(new ContactDetail().id(1).name("a fee earner"));

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri("/providers/{providerId}/fee-earners", "123"))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(FeeEarnerList.class)).thenReturn(Mono.just(feeEarners));

      StepVerifier.create(ebsApiClient.getProviderFeeEarners(123))
          .expectNext(feeEarners)
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return one office of the provider")
    void getProviderOffice_returnsData() {
      final ProviderOfficeDetail office =
          new ProviderOfficeDetail().providerId(123).office(new OfficeDetail().id(456));

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri("/providers/{providerId}/offices/{officeId}", "123", "456"))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProviderOfficeDetail.class)).thenReturn(Mono.just(office));

      StepVerifier.create(ebsApiClient.getProviderOffice(123, 456))
          .expectNext(office)
          .verifyComplete();
    }
  }

  @Nested
  @DisplayName("getPersonRelationshipsToCaseValues() Tests")
  class GetPersonRelationshipsToCaseValuesTests {

    @Test
    @DisplayName("Should return data")
    void getPersonRelationshipsToCaseValues_returnsData() {
      final RelationshipToCaseLookupDetail relationshipToCaseLookupDetail =
          new RelationshipToCaseLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(RelationshipToCaseLookupDetail.class))
          .thenReturn(Mono.just(relationshipToCaseLookupDetail));

      final Mono<RelationshipToCaseLookupDetail> relationshipToCaseLookupDetailMono =
          ebsApiClient.getPersonRelationshipsToCaseValues();

      StepVerifier.create(relationshipToCaseLookupDetailMono)
          .expectNext(relationshipToCaseLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals("/lookup/person-to-case-relationships", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getPersonRelationshipsToCaseValues() Tests")
  class GetOrganisationToCaseRelationshipValuesTests {

    @Test
    @DisplayName("Should return data")
    void getOrganisationRelationshipsToCaseValues_returnsData() {
      final RelationshipToCaseLookupDetail relationshipToCaseLookupDetail =
          new RelationshipToCaseLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(RelationshipToCaseLookupDetail.class))
          .thenReturn(Mono.just(relationshipToCaseLookupDetail));

      final Mono<RelationshipToCaseLookupDetail> relationshipToCaseLookupDetailMono =
          ebsApiClient.getOrganisationToCaseRelationshipValues(null, null);

      StepVerifier.create(relationshipToCaseLookupDetailMono)
          .expectNext(relationshipToCaseLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals("/lookup/organisation-to-case-relationships?size=1000", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getAmendmentTypes() Tests")
  class GetAmendmentTypesTests {

    @Test
    @DisplayName("Should return data")
    void getAmendmentTypes_returnsData() {
      final String applicationType = "appType1";
      final AmendmentTypeLookupDetail amendmentTypeLookupDetail = new AmendmentTypeLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(AmendmentTypeLookupDetail.class))
          .thenReturn(Mono.just(amendmentTypeLookupDetail));

      final Mono<AmendmentTypeLookupDetail> amendmentTypesMono =
          ebsApiClient.getAmendmentTypes(applicationType);

      StepVerifier.create(amendmentTypesMono)
          .expectNext(amendmentTypeLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/lookup/amendment-types?size=1000&application-type=appType1", actualUri.toString());
    }

    @Test
    @DisplayName("Should return not found")
    void getAmendmentTypes_notFound() {
      final String applicationType = "appType1";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(AmendmentTypeLookupDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Amendment types"), any()))
          .thenReturn(Mono.empty());

      final Mono<AmendmentTypeLookupDetail> amendmentTypesMono =
          ebsApiClient.getAmendmentTypes(applicationType);

      StepVerifier.create(amendmentTypesMono).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/lookup/amendment-types?size=1000&application-type=appType1", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getCountries() Tests")
  class GetCountriesTests {

    @Test
    @DisplayName("Should return data")
    void getCountries_returnsData() {
      final CommonLookupDetail commonValues = new CommonLookupDetail();
      // Set up your mock commonValues

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(CommonLookupDetail.class)).thenReturn(Mono.just(commonValues));

      final Mono<CommonLookupDetail> countriesMono = ebsApiClient.getCountries();

      StepVerifier.create(countriesMono).expectNext(commonValues).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals("/lookup/countries?size=1000", actualUri.toString());
    }

    @Test
    @DisplayName("Should return not found")
    void getCountries_notFound() {
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(CommonLookupDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Countries"), any()))
          .thenReturn(Mono.empty());

      final Mono<CommonLookupDetail> countriesMono = ebsApiClient.getCountries();

      StepVerifier.create(countriesMono).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals("/lookup/countries?size=1000", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getProceeding() Tests")
  class GetProceedingTests {

    @Test
    @DisplayName("Should return data")
    void getProceeding_returnsData() {
      final String proceedingCode = "PROC1";
      final ProceedingDetail proceedingDetail = new ProceedingDetail();

      final String expectedUri = "/proceedings/{proceeding-code}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, proceedingCode)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProceedingDetail.class)).thenReturn(Mono.just(proceedingDetail));

      final Mono<ProceedingDetail> proceedingDetailMono =
          ebsApiClient.getProceeding(proceedingCode);

      StepVerifier.create(proceedingDetailMono).expectNext(proceedingDetail).verifyComplete();
    }
  }

  @Nested
  @DisplayName("getUsers() Tests")
  class GetUsersTests {

    @Test
    @DisplayName("Should return data")
    void getUsersForProvider_returnsData() {
      // Mock some objects
      final String username = "user1";
      final String expectedUri = "/users?size=1000&provider-id=123";
      final Integer providerId = 123;
      final BaseUser mockUser = new BaseUser().username(username).userId(123);
      final UserDetails mockDetails = new UserDetails().addContentItem(mockUser);

      // Stubs
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(UserDetails.class)).thenReturn(Mono.just(mockDetails));

      // Call the method
      final Mono<UserDetails> userDetailsMono = ebsApiClient.getUsers(providerId);

      // Assertions
      StepVerifier.create(userDetailsMono).expectNext(mockDetails).verifyComplete();
      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }

    @Test
    @DisplayName("Should request one user by provider and login ID")
    void getUserForProviderAndLoginId_returnsData() {
      final String expectedUri = "/users?size=1&provider-id=123&login-id=user@example.com";
      final Integer providerId = 123;
      final String loginId = "user@example.com";
      final UserDetails mockDetails =
          new UserDetails().addContentItem(new BaseUser().loginId(loginId));

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(UserDetails.class)).thenReturn(Mono.just(mockDetails));

      StepVerifier.create(ebsApiClient.getUserByProviderAndLoginId(providerId, loginId))
          .expectNext(mockDetails)
          .verifyComplete();

      final URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }

    @Test
    @DisplayName("Should reject a blank login ID")
    void getUserForProviderAndBlankLoginId_throwsException() {
      assertThrows(
          IllegalArgumentException.class, () -> ebsApiClient.getUserByProviderAndLoginId(123, " "));
    }

    @Test
    @DisplayName("Should return not found")
    void getUsersForProvider_notFound() {
      final Integer providerId = 123;

      final String expectedUri = "/users?size=1000&provider-id=123";

      // Stubs
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(UserDetails.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), any(), any()))
          .thenReturn(Mono.empty());

      final Mono<UserDetails> userDetailsMono = ebsApiClient.getUsers(providerId);
      StepVerifier.create(userDetailsMono).verifyComplete();
      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());
      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getScopeLimitations() Tests")
  class GetScopeLimitationsTests {

    @Test
    @DisplayName("Should return data")
    void getScopeLimitations_returnsData() {
      final ScopeLimitationDetail scopeLimitationDetail =
          new ScopeLimitationDetail()
              .scopeLimitations("scopeLimitations")
              .categoryOfLaw("categoryOfLaw")
              .matterType("matterType")
              .proceedingCode("proceedingCode")
              .levelOfService("levelOfService")
              .defaultWording("defaultWording")
              .stage(1)
              .costLimitation(BigDecimal.TEN)
              .emergencyCostLimitation(BigDecimal.TEN)
              .nonStandardWordingRequired(Boolean.TRUE)
              .emergencyScopeDefault(Boolean.TRUE)
              .emergency(Boolean.TRUE)
              .defaultCode(Boolean.TRUE)
              .scopeDefault(Boolean.TRUE);

      final ScopeLimitationDetails expectedResponse = new ScopeLimitationDetails();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ScopeLimitationDetails.class))
          .thenReturn(Mono.just(expectedResponse));

      final Mono<ScopeLimitationDetails> resultsMono =
          ebsApiClient.getScopeLimitations(scopeLimitationDetail);

      StepVerifier.create(resultsMono).expectNext(expectedResponse).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      final String expectedUri =
          String.format(
              "/scope-limitations?size=1000&scope-limitations=%s&category-of-law=%s&matter-type=%s&proceeding-code=%s&level-of-service=%s&default-wording=%s&stage=%s&cost-limitation=%s&emergency-cost-limitation=%s&non-standard-wording=%s&emergency-scope-default=%s&emergency=%s&default-code=%s&scope-default=%s",
              scopeLimitationDetail.getScopeLimitations(),
              scopeLimitationDetail.getCategoryOfLaw(),
              scopeLimitationDetail.getMatterType(),
              scopeLimitationDetail.getProceedingCode(),
              scopeLimitationDetail.getLevelOfService(),
              scopeLimitationDetail.getDefaultWording(),
              scopeLimitationDetail.getStage(),
              scopeLimitationDetail.getCostLimitation(),
              scopeLimitationDetail.getEmergencyCostLimitation(),
              scopeLimitationDetail.getNonStandardWordingRequired(),
              scopeLimitationDetail.getEmergencyScopeDefault(),
              scopeLimitationDetail.getEmergency(),
              scopeLimitationDetail.getDefaultCode(),
              scopeLimitationDetail.getScopeDefault());

      // Assert the URI
      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getPriorAuthorityTypes() Tests")
  class GetPriorAuthorityTypesTests {

    @Test
    @DisplayName("Should return data")
    void getPriorAuthorityTypes_returnsData() {
      final String code = "code1";
      final Boolean valueRequired = Boolean.TRUE;

      final PriorAuthorityTypeDetails priorAuthorityTypeDetails = new PriorAuthorityTypeDetails();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(PriorAuthorityTypeDetails.class))
          .thenReturn(Mono.just(priorAuthorityTypeDetails));

      final Mono<PriorAuthorityTypeDetails> priorAuthorityTypeDetailsMono =
          ebsApiClient.getPriorAuthorityTypes(code, valueRequired);

      StepVerifier.create(priorAuthorityTypeDetailsMono)
          .expectNext(priorAuthorityTypeDetails)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/prior-authority-types?size=1000&code=%s&value-required=%s"
              .formatted(code, valueRequired),
          actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getOutcomeResults() Tests")
  class GetOutcomeResults {

    @Test
    @DisplayName("Should return data")
    void getOutcomeResults_returnsData() {
      final String proceedingCode = "code1";
      final String outcomeResult = "or1";

      final OutcomeResultLookupDetail outcomeResultLookupDetail = new OutcomeResultLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(OutcomeResultLookupDetail.class))
          .thenReturn(Mono.just(outcomeResultLookupDetail));

      final Mono<OutcomeResultLookupDetail> outcomeResultLookupDetailMono =
          ebsApiClient.getOutcomeResults(proceedingCode, outcomeResult);

      StepVerifier.create(outcomeResultLookupDetailMono)
          .expectNext(outcomeResultLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/lookup/outcome-results?size=1000&proceeding-code=%s&outcome-result=%s"
              .formatted(proceedingCode, outcomeResult),
          actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getStageEnds() Tests")
  class GetStageEndsTests {

    @Test
    void getStageEnds_returnsData() {
      final String proceedingCode = "code1";
      final String stageEnd = "stageEnd1";

      final StageEndLookupDetail stageEndLookupDetail = new StageEndLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(StageEndLookupDetail.class))
          .thenReturn(Mono.just(stageEndLookupDetail));

      final Mono<StageEndLookupDetail> stageEndLookupDetailMono =
          ebsApiClient.getStageEnds(proceedingCode, stageEnd);

      StepVerifier.create(stageEndLookupDetailMono)
          .expectNext(stageEndLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/lookup/stage-ends?size=1000&proceeding-code=%s&stage-end=%s"
              .formatted(proceedingCode, stageEnd),
          actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getAwardTypes() Tests")
  class GetAwardTypesTests {

    @Test
    @DisplayName("Should return data")
    void getAwardTypes_returnsData() {
      final String code = "code1";
      final String awardType = "type1";

      final AwardTypeLookupDetail awardTypeLookupDetail = new AwardTypeLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(AwardTypeLookupDetail.class))
          .thenReturn(Mono.just(awardTypeLookupDetail));

      final Mono<AwardTypeLookupDetail> awardTypeLookupDetailMono =
          ebsApiClient.getAwardTypes(code, awardType);

      StepVerifier.create(awardTypeLookupDetailMono)
          .expectNext(awardTypeLookupDetail)
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      // Assert the URI
      assertEquals(
          "/lookup/award-types?size=1000&code=code1&award-type=type1", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getTaxRates() Tests")
  class GetTaxRatesTests {

    @Test
    void getTaxRates_returnsData() {
      final TaxRateLookupDetail taxRateLookupDetail = new TaxRateLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(TaxRateLookupDetail.class))
          .thenReturn(Mono.just(taxRateLookupDetail));

      final Mono<TaxRateLookupDetail> result = ebsApiClient.getTaxRates();

      StepVerifier.create(result).expectNext(taxRateLookupDetail).verifyComplete();

      final URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals("/lookup/tax-rates?size=1000", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getCategoriesOfLaw() Tests")
  class GetCategoriesOfLawTests {

    @Test
    @DisplayName("Should return success")
    void getCategoriesOfLaw_success() {
      final String code = "code";
      final String matterTypeDescription = "description";
      final Boolean copyCostLimit = true;
      final CategoryOfLawLookupDetail lookupDetail = new CategoryOfLawLookupDetail(); // Populate
      // this as needed

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(CategoryOfLawLookupDetail.class))
          .thenReturn(Mono.just(lookupDetail));

      final Mono<CategoryOfLawLookupDetail> result =
          ebsApiClient.getCategoriesOfLaw(code, matterTypeDescription, copyCostLimit);

      StepVerifier.create(result).expectNext(lookupDetail).verifyComplete();

      verify(responseMock).bodyToMono(CategoryOfLawLookupDetail.class);
    }

    @Test
    @DisplayName("Should handle error")
    void getCategoriesOfLaw_errorHandling() {
      final String code = "error_code";
      final String matterTypeDescription = "error_description";
      final Boolean copyCostLimit = false;

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(CategoryOfLawLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Error")));

      final Mono<CategoryOfLawLookupDetail> result =
          ebsApiClient.getCategoriesOfLaw(code, matterTypeDescription, copyCostLimit);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();

      verify(responseMock).bodyToMono(CategoryOfLawLookupDetail.class);
    }
  }

  @Nested
  @DisplayName("getPersonToCaseRelationshipsTests() Tests")
  class GetPersonToCaseRelationshipsTests {

    @Test
    @DisplayName("Should return success")
    void getPersonToCaseRelationships_success() {
      final String code = "rel_code";
      final String description = "rel_description";
      final RelationshipToCaseLookupDetail lookupDetail = new RelationshipToCaseLookupDetail(); //
      // Populate this as needed

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(RelationshipToCaseLookupDetail.class))
          .thenReturn(Mono.just(lookupDetail));

      final Mono<RelationshipToCaseLookupDetail> result =
          ebsApiClient.getPersonToCaseRelationships(code, description);

      StepVerifier.create(result).expectNext(lookupDetail).verifyComplete();

      verify(responseMock).bodyToMono(RelationshipToCaseLookupDetail.class);
    }

    @Test
    @DisplayName("Should handle error")
    void getPersonToCaseRelationships_errorHandling() {
      final String code = "error_rel_code";
      final String description = "error_rel_description";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(RelationshipToCaseLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Error")));

      final Mono<RelationshipToCaseLookupDetail> result =
          ebsApiClient.getPersonToCaseRelationships(code, description);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();

      verify(responseMock).bodyToMono(RelationshipToCaseLookupDetail.class);
    }
  }

  @Nested
  @DisplayName("getProceedings() Tests")
  class GetProceedingsTests {

    @Test
    @DisplayName("Should return success")
    void getProceedings_success() {
      final ProceedingDetail searchCriteria = new ProceedingDetail();
      searchCriteria.setCategoryOfLawCode("FAM");
      searchCriteria.setMatterType("DOM");
      searchCriteria.setAmendmentOnly(true);
      final Boolean larScopeFlag = true;
      final String applicationType = "NEW";
      final Boolean isLead = true;

      final ProceedingDetails mockDetails = new ProceedingDetails();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProceedingDetails.class)).thenReturn(Mono.just(mockDetails));

      final Mono<ProceedingDetails> result =
          ebsApiClient.getProceedings(searchCriteria, larScopeFlag, applicationType, isLead);

      StepVerifier.create(result)
          .expectNextMatches(details -> details.equals(mockDetails))
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return error")
    void getProceedings_error() {
      final ProceedingDetail searchCriteria = new ProceedingDetail();
      final Boolean larScopeFlag = false;
      final String applicationType = "MOD";
      final Boolean isLead = false;

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProceedingDetails.class))
          .thenReturn(Mono.error(new RuntimeException("Unexpected error")));

      final Mono<ProceedingDetails> result =
          ebsApiClient.getProceedings(searchCriteria, larScopeFlag, applicationType, isLead);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();
    }
  }

  @Nested
  @DisplayName("getClientInvolvementTypes() Tests")
  class GetClientInvolvementTypesTests {

    @Test
    @DisplayName("Should return success")
    void getClientInvolvementTypes_success() {
      final String proceedingCode = "PROC123";
      final ClientInvolvementTypeLookupDetail mockDetail =
          new ClientInvolvementTypeLookupDetail(); // Assume this is populated

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientInvolvementTypeLookupDetail.class))
          .thenReturn(Mono.just(mockDetail));

      final Mono<ClientInvolvementTypeLookupDetail> result =
          ebsApiClient.getClientInvolvementTypes(proceedingCode);

      StepVerifier.create(result)
          .expectNextMatches(detail -> detail.equals(mockDetail))
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return error")
    void getClientInvolvementTypes_error() {
      final String proceedingCode = "PROC123";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientInvolvementTypeLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Unexpected error")));

      final Mono<ClientInvolvementTypeLookupDetail> result =
          ebsApiClient.getClientInvolvementTypes(proceedingCode);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();
    }
  }

  @Nested
  @DisplayName("getLevelOfServiceTypes() Tests")
  class GetLevelOfServiceTypesTests {

    @Test
    @DisplayName("Should return success")
    void getLevelOfServiceTypes_success() {
      final String proceedingCode = "PROC123";
      final String categoryOfLaw = "FAM";
      final String matterType = "DOM";
      final LevelOfServiceLookupDetail mockDetail = new LevelOfServiceLookupDetail(); // Assume
      // this is populated

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(LevelOfServiceLookupDetail.class))
          .thenReturn(Mono.just(mockDetail));

      final Mono<LevelOfServiceLookupDetail> result =
          ebsApiClient.getLevelOfServiceTypes(proceedingCode, categoryOfLaw, matterType);

      StepVerifier.create(result)
          .expectNextMatches(detail -> detail.equals(mockDetail))
          .verifyComplete();
    }

    @Test
    @DisplayName("Should return error")
    void getLevelOfServiceTypes_error() {
      final String proceedingCode = "PROC404";
      final String categoryOfLaw = "UNK";
      final String matterType = "UNKNOWN";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(LevelOfServiceLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Unexpected error")));

      final Mono<LevelOfServiceLookupDetail> result =
          ebsApiClient.getLevelOfServiceTypes(proceedingCode, categoryOfLaw, matterType);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();
    }
  }

  @Nested
  @DisplayName("getEvidenceDocumentTypes() Tests")
  class GetEvidenceDocumentTypesTests {

    @Test
    @DisplayName("Should return data")
    void getEvidenceDocumentTypes_returnsData() {
      final String type = "type1";
      final String code = "code1";
      final EvidenceDocumentTypeLookupDetail mockDetail = new EvidenceDocumentTypeLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(EvidenceDocumentTypeLookupDetail.class))
          .thenReturn(Mono.just(mockDetail));

      final Mono<EvidenceDocumentTypeLookupDetail> result =
          ebsApiClient.getEvidenceDocumentTypes(type, code);

      StepVerifier.create(result)
          .expectNextMatches(detail -> detail.equals(mockDetail))
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(
          "/lookup/evidence-document-types?size=1000&type=type1&code=code1", actualUri.toString());
    }

    @Test
    @DisplayName("Should return not found")
    void getEvidenceDocumentTypes_notFound() {
      final String type = "type1";
      final String code = "code1";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(EvidenceDocumentTypeLookupDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("Evidence document types"), any()))
          .thenReturn(Mono.empty());

      final Mono<EvidenceDocumentTypeLookupDetail> result =
          ebsApiClient.getEvidenceDocumentTypes(type, code);

      StepVerifier.create(result).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(
          "/lookup/evidence-document-types?size=1000&type=type1&code=code1", actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getAssessmentSummaryAttributes() Tests")
  class GetAssessmentSummaryAttributesTests {

    @Test
    @DisplayName("Should return data")
    void getAssessmentSummaryAttributes_returnsData() {
      final String summaryType = "summary1";
      final AssessmentSummaryEntityLookupDetail mockDetail =
          new AssessmentSummaryEntityLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(AssessmentSummaryEntityLookupDetail.class))
          .thenReturn(Mono.just(mockDetail));

      final Mono<AssessmentSummaryEntityLookupDetail> result =
          ebsApiClient.getAssessmentSummaryAttributes(summaryType);

      StepVerifier.create(result)
          .expectNextMatches(detail -> detail.equals(mockDetail))
          .verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(
          "/lookup/assessment-summary-attributes?size=1000&summary-type=summary1",
          actualUri.toString());
    }

    @Test
    @DisplayName("Should return not found")
    void getAssessmentSummaryAttributes_notFound() {
      final String summaryType = "summary1";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(AssessmentSummaryEntityLookupDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("Assessment summary attributes"), any()))
          .thenReturn(Mono.empty());

      final Mono<AssessmentSummaryEntityLookupDetail> result =
          ebsApiClient.getAssessmentSummaryAttributes(summaryType);

      StepVerifier.create(result).verifyComplete();

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(
          "/lookup/assessment-summary-attributes?size=1000&summary-type=summary1",
          actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getMatterTypes(categoryOfLaw) Tests")
  class GetMatterTypesTests {

    @Test
    @DisplayName("Should handle success")
    void getMatterTypes_withCategoryOfLaw_success() {
      final String categoryOfLaw = "LAW1";
      final MatterTypeLookupDetail mockDetail = new MatterTypeLookupDetail(); // Assume this is
      // populated

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(MatterTypeLookupDetail.class)).thenReturn(Mono.just(mockDetail));

      final Mono<MatterTypeLookupDetail> result = ebsApiClient.getMatterTypes(categoryOfLaw);

      StepVerifier.create(result).expectNext(mockDetail).verifyComplete();

      verify(responseMock).bodyToMono(MatterTypeLookupDetail.class);
    }

    @Test
    @DisplayName("Should handle error")
    void getMatterTypes_withCategoryOfLaw_errorHandling() {
      final String categoryOfLaw = "LAW1";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(MatterTypeLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Error")));

      final Mono<MatterTypeLookupDetail> result = ebsApiClient.getMatterTypes(categoryOfLaw);

      StepVerifier.create(result).expectError(RuntimeException.class).verify();

      verify(responseMock).bodyToMono(MatterTypeLookupDetail.class);
    }
  }

  @Nested
  @DisplayName("getDeclarations() Tests")
  class GetDeclarationsTests {

    @ParameterizedTest
    @CsvSource({
      "DECLARATION_TYPE, BILL_TYPE, /lookup/declarations?size=1000&type=DECLARATION_TYPE&bill-type=BILL_TYPE",
      "DECLARATION_TYPE, , /lookup/declarations?size=1000&type=DECLARATION_TYPE",
      // A blank filter is left off rather than sent as an empty value.
      "DECLARATION_TYPE, '', /lookup/declarations?size=1000&type=DECLARATION_TYPE",
      "DECLARATION_TYPE, '   ', /lookup/declarations?size=1000&type=DECLARATION_TYPE",
      "'', BILL_TYPE, /lookup/declarations?size=1000&bill-type=BILL_TYPE",
      "'   ', BILL_TYPE, /lookup/declarations?size=1000&bill-type=BILL_TYPE",
      "'', '', /lookup/declarations?size=1000",
      ", BILL_TYPE, /lookup/declarations?size=1000&bill-type=BILL_TYPE",
      ", , /lookup/declarations?size=1000"
    })
    @DisplayName("getDeclarations parameterized test")
    void testGetDeclarations(final String type, final String billType, final String expectedUri) {
      final DeclarationLookupDetail mockDeclarationDetail = new DeclarationLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(DeclarationLookupDetail.class))
          .thenReturn(Mono.just(mockDeclarationDetail));

      final Mono<DeclarationLookupDetail> result = ebsApiClient.getDeclarations(type, billType);

      StepVerifier.create(result).expectNext(mockDeclarationDetail).verifyComplete();

      final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
          ArgumentCaptor.forClass(Function.class);
      verify(requestHeadersUriMock).uri(uriCaptor.capture());

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(expectedUri, actualUri.toString());
    }

    @ParameterizedTest
    @CsvSource({
      "DECLARATION_TYPE, BILL_TYPE, /lookup/declarations?size=1000&type=DECLARATION_TYPE&bill-type=BILL_TYPE",
      "DECLARATION_TYPE, , /lookup/declarations?size=1000&type=DECLARATION_TYPE"
    })
    @DisplayName("getDeclarations handles errors in a parameterized test")
    void testGetDeclarations_handlesError(
        final String type, final String billType, final String expectedUri) {
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(DeclarationLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Error")));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Declarations"), any()))
          .thenReturn(Mono.empty());

      final Mono<DeclarationLookupDetail> result = ebsApiClient.getDeclarations(type, billType);

      StepVerifier.create(result).verifyComplete();

      final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
          ArgumentCaptor.forClass(Function.class);
      verify(requestHeadersUriMock).uri(uriCaptor.capture());

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getProviderRequestTypes() Tests")
  class GetProviderRequestTypesTests {

    @ParameterizedTest
    @CsvSource({
      "true, type1, /lookup/provider-request-types?size=1000&is-case-related=true&type=type1",
      "true, , /lookup/provider-request-types?size=1000&is-case-related=true",
      ", type1, /lookup/provider-request-types?size=1000&type=type1",
      ", , /lookup/provider-request-types?size=1000"
    })
    @DisplayName("Should match URI")
    void testGetProviderRequestTypes(
        final Boolean isCaseRelated, final String type, final String expectedUri) {
      final ProviderRequestTypeLookupDetail mockDetail = new ProviderRequestTypeLookupDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProviderRequestTypeLookupDetail.class))
          .thenReturn(Mono.just(mockDetail));

      final Mono<ProviderRequestTypeLookupDetail> result =
          ebsApiClient.getProviderRequestTypes(isCaseRelated, type);

      StepVerifier.create(result).expectNext(mockDetail).verifyComplete();

      final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
          ArgumentCaptor.forClass(Function.class);
      verify(requestHeadersUriMock).uri(uriCaptor.capture());

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(expectedUri, actualUri.toString());
    }

    @ParameterizedTest
    @CsvSource({
      "true, type1, /lookup/provider-request-types?size=1000&is-case-related=true&type=type1",
      "true, , /lookup/provider-request-types?size=1000&is-case-related=true"
    })
    @DisplayName("Should handle error")
    void testGetProviderRequestTypes_handlesError(
        final Boolean isCaseRelated, final String type, final String expectedUri) {
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(any(Function.class))).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ProviderRequestTypeLookupDetail.class))
          .thenReturn(Mono.error(new RuntimeException("Error")));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("Provider request types"), any()))
          .thenReturn(Mono.empty());

      final Mono<ProviderRequestTypeLookupDetail> result =
          ebsApiClient.getProviderRequestTypes(isCaseRelated, type);

      StepVerifier.create(result).verifyComplete();

      final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
          ArgumentCaptor.forClass(Function.class);
      verify(requestHeadersUriMock).uri(uriCaptor.capture());

      final Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      final URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      assertEquals(expectedUri, actualUri.toString());
    }
  }

  @Nested
  @DisplayName("postAllocateNextCaseReference() Tests")
  class PostAllocateNextCaseReferenceTests {

    @Test
    @DisplayName("Should create case reference")
    void testPostAllocateNextCaseReference_createsCaseReference() {
      when(webClientMock.post()).thenReturn(requestBodyUriMock);
      when(requestBodyUriMock.uri("/case-reference")).thenReturn(requestBodySpec);
      when(requestBodySpec.retrieve()).thenReturn(responseMock);
      CaseReferenceSummary caseReferenceSummary =
          new CaseReferenceSummary().caseReferenceNumber("123");
      when(responseMock.bodyToMono(CaseReferenceSummary.class))
          .thenReturn(Mono.just(caseReferenceSummary));

      final Mono<CaseReferenceSummary> result = ebsApiClient.postAllocateNextCaseReference();

      StepVerifier.create(result).expectNext(caseReferenceSummary).verifyComplete();

      verify(responseMock).bodyToMono(CaseReferenceSummary.class);
    }

    @Test
    @DisplayName("Should handle errors")
    void testPostAllocateNextCaseReference_handlesError() {
      when(webClientMock.post()).thenReturn(requestBodyUriMock);
      when(requestBodyUriMock.uri("/case-reference")).thenReturn(requestBodySpec);
      when(requestBodySpec.retrieve()).thenReturn(responseMock);
      CaseReferenceSummary caseReferenceSummary =
          new CaseReferenceSummary().caseReferenceNumber("123");
      when(responseMock.bodyToMono(CaseReferenceSummary.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(any(), eq("case reference"), any()))
          .thenReturn(Mono.empty());

      final Mono<CaseReferenceSummary> result = ebsApiClient.postAllocateNextCaseReference();

      StepVerifier.create(result).verifyComplete();

      verify(responseMock).bodyToMono(CaseReferenceSummary.class);
    }
  }

  @Nested
  @DisplayName("getClientStatus() Tests")
  class GetClientStatusTests {

    @Test
    @DisplayName("Should return successfully")
    void getClientStatus_Successful() {
      String transactionId = "123";
      String expectedUri = "/clients/status/{transactionId}";

      TransactionStatus mockTransactionStatus = new TransactionStatus();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, transactionId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.onStatus(any(), any())).thenReturn(responseMock);
      when(responseMock.bodyToMono(TransactionStatus.class))
          .thenReturn(Mono.just(mockTransactionStatus));

      Mono<TransactionStatus> transactionStatusMono = ebsApiClient.getClientStatus(transactionId);

      StepVerifier.create(transactionStatusMono)
          .expectNextMatches(transactionStatus -> transactionStatus == mockTransactionStatus)
          .verifyComplete();
    }

    @Test
    @DisplayName("Should handle error")
    void getClientStatus_Error() {
      String transactionId = "123";
      String expectedUri = "/clients/status/{transactionId}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, transactionId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.onStatus(any(), any())).thenReturn(responseMock);
      when(responseMock.bodyToMono(TransactionStatus.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("client transaction status"), eq("transaction id"), eq(transactionId)))
          .thenReturn(Mono.empty());

      Mono<TransactionStatus> transactionStatusMono = ebsApiClient.getClientStatus(transactionId);

      StepVerifier.create(transactionStatusMono).verifyComplete();
    }
  }

  @Nested
  @DisplayName("getClient() Tests")
  class GetClientTests {

    @Test
    @DisplayName("Should return successfully")
    void getClient_Successful() {
      String clientReferenceNumber = "123";
      String expectedUri = "/clients/{clientReferenceNumber}";

      ClientDetail mockClientDetail = new ClientDetail();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, clientReferenceNumber))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientDetail.class)).thenReturn(Mono.just(mockClientDetail));

      Mono<ClientDetail> clientDetailMono = ebsApiClient.getClient(clientReferenceNumber);

      StepVerifier.create(clientDetailMono)
          .expectNextMatches(clientDetail -> clientDetail == mockClientDetail)
          .verifyComplete();
    }

    @Test
    @DisplayName("Should handle error")
    void getClient_Error() {
      String clientReferenceNumber = "123";
      String expectedUri = "/clients/{clientReferenceNumber}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, clientReferenceNumber))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientDetail.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("Client"), eq("reference number"), eq(clientReferenceNumber)))
          .thenReturn(Mono.empty());

      Mono<ClientDetail> clientDetailMono = ebsApiClient.getClient(clientReferenceNumber);

      StepVerifier.create(clientDetailMono).verifyComplete();
    }
  }

  @Nested
  @DisplayName("getClients() Tests")
  class GetClientsTests {

    @ParameterizedTest
    @CsvSource({"1/1/2000", "01/01/2000"})
    @DisplayName("Should return successfully")
    void getClients_Successful(String dobInput) {
      String expectedUri =
          "/clients?first-name=John&surname=Doe&date-of-birth=2000-01-01&page=0&size=10";

      ClientSearchCriteria clientSearchCriteria = new ClientSearchCriteria();
      String firstName = "John";
      String lastName = "Doe";

      int page = 0;
      int size = 10;

      clientSearchCriteria.setForename(firstName);
      clientSearchCriteria.setSurname(lastName);
      clientSearchCriteria.setDateOfBirth(dobInput);
      ClientDetails mockClientDetails = new ClientDetails();

      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientDetails.class)).thenReturn(Mono.just(mockClientDetails));

      Mono<ClientDetails> clientDetailsMono =
          ebsApiClient.getClients(clientSearchCriteria, page, size);

      StepVerifier.create(clientDetailsMono)
          .expectNextMatches(clientDetails -> clientDetails == mockClientDetails)
          .verifyComplete();

      Function<UriBuilder, URI> uriFunction = uriCaptor.getValue();
      URI actualUri = uriFunction.apply(UriComponentsBuilder.newInstance());

      verify(webClientMock).get();
      verify(requestHeadersUriMock).uri(uriCaptor.capture());
      verify(requestHeadersMock).retrieve();
      verify(responseMock).bodyToMono(ClientDetails.class);

      assertEquals(expectedUri, actualUri.toString());
    }

    @ParameterizedTest
    @CsvSource({"1, AB123456C", "2, HO12345", "3, 300000000001"})
    @DisplayName("Should search by name and date of birth only, as identifiers flag results")
    void getClients_doesNotFilterByUniqueIdentifier(
        Integer identifierType, String identifierValue) {
      ClientSearchCriteria clientSearchCriteria = new ClientSearchCriteria();
      clientSearchCriteria.setForename("John");
      clientSearchCriteria.setSurname("Doe");
      clientSearchCriteria.setDateOfBirth("01/01/2000");
      clientSearchCriteria.setUniqueIdentifierType(identifierType);
      clientSearchCriteria.setUniqueIdentifierValue(identifierValue);

      ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor = ArgumentCaptor.forClass(Function.class);

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(ClientDetails.class)).thenReturn(Mono.just(new ClientDetails()));

      StepVerifier.create(ebsApiClient.getClients(clientSearchCriteria, 0, 10))
          .expectNextCount(1)
          .verifyComplete();

      URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
      assertEquals(
          "/clients?first-name=John&surname=Doe&date-of-birth=2000-01-01&page=0&size=10",
          actualUri.toString());
    }
  }

  @Nested
  @DisplayName("getCaseStatus() Tests")
  class GetCaseStatusTests {

    @Test
    @DisplayName("Should return successfully")
    void getClientStatus_Successful() {
      String transactionId = "123";
      String expectedUri = "/cases/status/{transactionId}";

      TransactionStatus mockTransactionStatus = new TransactionStatus();

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, transactionId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.onStatus(any(), any())).thenReturn(responseMock);
      when(responseMock.bodyToMono(TransactionStatus.class))
          .thenReturn(Mono.just(mockTransactionStatus));

      Mono<TransactionStatus> transactionStatusMono = ebsApiClient.getCaseStatus(transactionId);

      StepVerifier.create(transactionStatusMono)
          .expectNextMatches(transactionStatus -> transactionStatus == mockTransactionStatus)
          .verifyComplete();
    }

    @Test
    @DisplayName("Should handle error")
    void getClientStatus_Error() {
      String transactionId = "123";
      String expectedUri = "/cases/status/{transactionId}";

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(expectedUri, transactionId)).thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.onStatus(any(), any())).thenReturn(responseMock);
      when(responseMock.bodyToMono(TransactionStatus.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.NOT_FOUND.value(), "", null, null, null)));

      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("case transaction status"), eq("transaction id"), eq(transactionId)))
          .thenReturn(Mono.empty());

      Mono<TransactionStatus> transactionStatusMono = ebsApiClient.getCaseStatus(transactionId);

      StepVerifier.create(transactionStatusMono).verifyComplete();
    }
  }

  @Test
  @DisplayName("getCaseAssessment() builds the correct URI and returns the assessment data")
  void getCaseAssessment_returnsData() {
    final CaseAssessmentDetails assessmentData = new CaseAssessmentDetails();

    final ArgumentCaptor<Function<UriBuilder, URI>> uriCaptor =
        ArgumentCaptor.forClass(Function.class);

    when(webClientMock.get()).thenReturn(requestHeadersUriMock);
    when(requestHeadersUriMock.uri(uriCaptor.capture())).thenReturn(requestHeadersMock);
    when(requestHeadersMock.retrieve()).thenReturn(responseMock);
    when(responseMock.bodyToMono(CaseAssessmentDetails.class))
        .thenReturn(Mono.just(assessmentData));

    final Mono<CaseAssessmentDetails> result =
        ebsApiClient.getCaseAssessment("300001513022", "MEANS");

    StepVerifier.create(result).expectNext(assessmentData).verifyComplete();

    final URI actualUri = uriCaptor.getValue().apply(UriComponentsBuilder.newInstance());
    assertEquals(
        "/cases/assessments?case-reference-number=300001513022&assessment-type=MEANS",
        actualUri.toString());
  }

  @Nested
  @DisplayName("getEntraUserMapping() Tests")
  class GetEntraUserMappingTests {

    private static final String ENTRA_EMAIL = "a.user@justice.gov.uk";

    @Test
    @DisplayName("Should return the mapped CCMS user")
    void getEntraUserMapping_returnsData() {
      final EntraUserMapping mapping = new EntraUserMapping();
      mapping.setCcmsLoginId("CCMSUSER");

      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri("/users/entra-mapping?entra-email={entraEmail}", ENTRA_EMAIL))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(EntraUserMapping.class)).thenReturn(Mono.just(mapping));

      StepVerifier.create(ebsApiClient.getEntraUserMapping(ENTRA_EMAIL))
          .expectNextMatches(result -> result == mapping)
          .verifyComplete();
    }

    @Test
    @DisplayName("Should treat an unmapped email address as an empty result rather than an error")
    void getEntraUserMapping_treatsNotFoundAsEmpty() {
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(anyString(), any(Object[].class)))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(EntraUserMapping.class))
          .thenReturn(
              Mono.error(
                  WebClientResponseException.create(
                      HttpStatus.NOT_FOUND.value(), "Not Found", null, null, null)));

      StepVerifier.create(ebsApiClient.getEntraUserMapping(ENTRA_EMAIL)).verifyComplete();

      // Only a 404 is swallowed; getEntraUserMapping_handlesError covers a 500 still surfacing.
      verifyNoMoreInteractions(apiClientErrorHandler);
    }

    @Test
    @DisplayName("Should handle error")
    void getEntraUserMapping_handlesError() {
      when(webClientMock.get()).thenReturn(requestHeadersUriMock);
      when(requestHeadersUriMock.uri(anyString(), any(Object[].class)))
          .thenReturn(requestHeadersMock);
      when(requestHeadersMock.retrieve()).thenReturn(responseMock);
      when(responseMock.bodyToMono(EntraUserMapping.class))
          .thenReturn(
              Mono.error(
                  new WebClientResponseException(
                      HttpStatus.INTERNAL_SERVER_ERROR.value(), "", null, null, null)));
      when(apiClientErrorHandler.handleApiRetrieveError(
              any(), eq("Entra user mapping"), eq("entra email"), eq(ENTRA_EMAIL)))
          .thenReturn(Mono.empty());

      StepVerifier.create(ebsApiClient.getEntraUserMapping(ENTRA_EMAIL)).verifyComplete();

      verify(apiClientErrorHandler)
          .handleApiRetrieveError(
              any(), eq("Entra user mapping"), eq("entra email"), eq(ENTRA_EMAIL));
    }
  }
}
