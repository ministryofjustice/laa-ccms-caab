package uk.gov.laa.ccms.caab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.testutil.RetainedInvoiceFixture.retained;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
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
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.codec.DecodingException;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.thymeleaf.context.IContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import reactor.test.scheduler.VirtualTimeScheduler;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.bean.billing.BillPoaRow;
import uk.gov.laa.ccms.caab.bean.billing.SoaFigureColumn;
import uk.gov.laa.ccms.caab.bean.billing.StatementOfAccountDisplay;
import uk.gov.laa.ccms.caab.bean.billing.pdf.BillLine;
import uk.gov.laa.ccms.caab.bean.billing.pdf.TopSectionData;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClient;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClient;
import uk.gov.laa.ccms.caab.client.SoaApiClientException;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.BillCreate;
import uk.gov.laa.ccms.caab.model.Bills;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.IntDisplayValue;
import uk.gov.laa.ccms.caab.model.PaymentOnAccountDetail;
import uk.gov.laa.ccms.caab.model.PaymentOnAccountDetails;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.InvoiceAssessmentAttribute;
import uk.gov.laa.ccms.data.model.InvoiceAssessmentDetails;
import uk.gov.laa.ccms.data.model.InvoiceAssessmentInstance;
import uk.gov.laa.ccms.data.model.StatementOfAccountBills;
import uk.gov.laa.ccms.data.model.StatementOfAccountCostLimitation;
import uk.gov.laa.ccms.data.model.StatementOfAccountDetail;
import uk.gov.laa.ccms.data.model.StatementOfAccountDetails;
import uk.gov.laa.ccms.data.model.StatementOfAccountInvoice;
import uk.gov.laa.ccms.data.model.StatementOfAccountInvoiceList;
import uk.gov.laa.ccms.data.model.StatementOfAccountPoa;
import uk.gov.laa.ccms.data.model.TaxRateLookupDetail;
import uk.gov.laa.ccms.data.model.TaxRateLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.InvoiceDataResponse;
import uk.gov.laa.ccms.soa.gateway.model.InvoiceDetail;
import uk.gov.laa.ccms.soa.gateway.model.InvoiceResponse;
import uk.gov.laa.ccms.soa.gateway.model.OpaAttribute;
import uk.gov.laa.ccms.soa.gateway.model.OpaEntity;
import uk.gov.laa.ccms.soa.gateway.model.OpaInstance;

@ExtendWith(MockitoExtension.class)
@DisplayName("Billing service tests")
class BillingServiceTest {

  private static final String CASE_REF = "300000123456";

  @Mock EbsApiClient ebsApiClient;

  @Mock CaabApiClient caabApiClient;

  @Mock LookupService lookupService;

  @Mock SoaApiClient soaApiClient;

  @Mock uk.gov.laa.ccms.caab.mapper.SoaApplicationMapper soaApplicationMapper;

  @Mock AssessmentService assessmentService;

  @Mock ClientService clientService;

  @Spy
  private HistoricalBillingAssessmentValidator historicalBillingAssessmentValidator =
      new HistoricalBillingAssessmentValidator();

  @InjectMocks BillingService billingService;

  @BeforeEach
  void noDraftsByDefault() {
    // Unless a test says otherwise, the provider has no draft bill or payments on account.
    lenient().when(caabApiClient.getBill(any(), any())).thenReturn(Mono.empty());
    lenient()
        .when(caabApiClient.getPaymentsOnAccount(any(), any()))
        .thenReturn(Mono.just(new PaymentOnAccountDetails()));
    // Tax rates are only fetched when a draft POA exists; default to none.
    lenient().when(lookupService.getTaxRates()).thenReturn(Mono.just(new TaxRateLookupDetail()));
  }

  @Nested
  @ExtendWith(OutputCaptureExtension.class)
  class RetainedTotals {
    @Test
    void pageDeadlineKeepsOutOfOrderResultsCancelsWorkAndNeverStartsQueuedRows(
        final CapturedOutput output) {
      final List<BillPoaRow> rows =
          LongStream.rangeClosed(1, 8).mapToObj(id -> row("Bill", id)).toList();
      final AtomicInteger active = new AtomicInteger();
      final AtomicInteger maximum = new AtomicInteger();
      final List<Long> started = new ArrayList<>();
      final List<Long> cancelled = new ArrayList<>();
      when(ebsApiClient.getInvoiceAssessment(eq(CASE_REF), any()))
          .thenAnswer(
              invocation -> {
                final Long id = invocation.getArgument(1);
                return Mono.defer(
                    () -> {
                      started.add(id);
                      maximum.accumulateAndGet(active.incrementAndGet(), Math::max);
                      final Mono<InvoiceAssessmentDetails> result =
                          id == 2L
                              ? Mono.delay(Duration.ofSeconds(1))
                                  .map(
                                      ignored ->
                                          assessment(CASE_REF, id, List.of(global("100", "20"))))
                              : Mono.never();
                      return result
                          .doOnSuccess(ignored -> active.decrementAndGet())
                          .doOnCancel(
                              () -> {
                                cancelled.add(id);
                                active.decrementAndGet();
                              });
                    });
              });

      StepVerifier.withVirtualTime(() -> billingService.retainedTotalsForPage(CASE_REF, rows))
          .then(() -> assertThat(started).containsExactly(1L, 2L, 3L, 4L))
          .thenAwait(Duration.ofSeconds(1))
          .then(() -> assertThat(started).containsExactly(1L, 2L, 3L, 4L, 5L))
          .thenAwait(Duration.ofSeconds(4).minusNanos(1))
          .then(() -> assertThat(cancelled).isEmpty())
          .thenAwait(Duration.ofNanos(1))
          .assertNext(
              result -> {
                assertThat(result).hasSize(8);
                assertThat(result.get(1).grandTotal()).isEqualByComparingTo("120");
                for (int i = 0; i < rows.size(); i++) {
                  if (i != 1) {
                    assertThat(result.get(i)).isSameAs(rows.get(i));
                  }
                }
              })
          .verifyComplete();
      assertThat(maximum).hasValue(4);
      assertThat(cancelled).containsExactlyInAnyOrder(1L, 3L, 4L, 5L);
      assertThat(started).doesNotContain(6L, 7L, 8L);
      assertThat(pageDiagnostics(output))
          .singleElement()
          .satisfies(
              message ->
                  assertThat(message)
                      .contains(
                          "WARN",
                          "rows=8 eligible=8 attempted=5 completed=1 unavailable=0 unfinished=7",
                          "elapsedMs=")
                      .doesNotContain(CASE_REF, "billing incident", "responseValue"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "missing", "partial", "failed"})
    void pageDiagnosticsCountLookupOutcomesIndependentlyForEachSubscription(
        final String scenario, final CapturedOutput output) {
      final Mono<InvoiceAssessmentDetails> response =
          switch (scenario) {
            case "success" ->
                Mono.just(assessment(CASE_REF, 555L, List.of(global("1234.56", "0"))));
            case "partial" ->
                Mono.just(assessment(CASE_REF, 555L, List.of(global("1234.56", null))));
            case "missing" -> Mono.empty();
            case "failed" ->
                Mono.error(
                    new EbsApiClientException("Unavailable", HttpStatus.SERVICE_UNAVAILABLE));
            default -> throw new AssertionError(scenario);
          };
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(response);
      final List<BillPoaRow> rows =
          List.of(
              row("Bill", 555L),
              new BillPoaRow("Bill", "Draft", null, null, BigDecimal.TEN, true),
              row("Bill", null),
              row("Bill", 0L));
      final Mono<List<BillPoaRow>> result = billingService.retainedTotalsForPage(CASE_REF, rows);
      for (int subscription = 0; subscription < 2; subscription++) {
        StepVerifier.create(result)
            .assertNext(page -> assertThat(page).hasSize(4))
            .verifyComplete();
      }

      final boolean available = scenario.equals("success");
      assertThat(pageDiagnostics(output))
          .hasSize(2)
          .allSatisfy(
              message ->
                  assertThat(message)
                      .contains(
                          available ? "INFO" : "WARN",
                          "rows=4 eligible=1 attempted=1 completed=1 unavailable="
                              + (available ? 0 : 1)
                              + " unfinished=0",
                          "elapsedMs=")
                      .doesNotContain(CASE_REF, "1234.56", "billing incident", "responseValue"));
    }

    private List<String> pageDiagnostics(final CapturedOutput output) {
      return output
          .getOut()
          .lines()
          .filter(line -> line.contains("Retained totals page enrichment:"))
          .toList();
    }

    @Test
    void pageReconstructsDuplicateInvoiceIdsByPositionNotCompletionOrder() {
      final BillPoaRow first = row("Bill", 555L);
      final BillPoaRow second = row("POA", 555L);
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(
              Mono.delay(Duration.ofSeconds(2))
                  .map(ignored -> assessment(CASE_REF, 555L, List.of(global("100", "20")))))
          .thenReturn(
              Mono.delay(Duration.ofSeconds(1))
                  .map(ignored -> assessment(CASE_REF, 555L, List.of(global("200", "40")))));

      StepVerifier.withVirtualTime(
              () -> billingService.retainedTotalsForPage(CASE_REF, List.of(first, second)))
          .thenAwait(Duration.ofSeconds(2))
          .assertNext(
              result -> {
                assertThat(result.get(0).type()).isEqualTo(first.type());
                assertThat(result.get(0).grandTotal()).isEqualByComparingTo("120");
                assertThat(result.get(1).type()).isEqualTo(second.type());
                assertThat(result.get(1).grandTotal()).isEqualByComparingTo("240");
              })
          .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void pagePropagatesObservedClientErrorsAndCancelsOtherWork(final int status) {
      final AtomicBoolean cancelled = new AtomicBoolean();
      final EbsApiClientException failure =
          new EbsApiClientException("Unavailable", HttpStatus.valueOf(status));
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 444L))
          .thenReturn(Mono.<InvoiceAssessmentDetails>never().doOnCancel(() -> cancelled.set(true)));
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(Mono.delay(Duration.ofSeconds(1)).then(Mono.error(failure)));
      StepVerifier.withVirtualTime(
              () ->
                  billingService.retainedTotalsForPage(
                      CASE_REF, List.of(row("Bill", 444L), row("Bill", 555L))))
          .thenAwait(Duration.ofSeconds(1))
          .expectErrorMatches(error -> error == failure)
          .verify();
      assertThat(cancelled).isTrue();
    }

    @Test
    void pagePropagatesProgrammingErrors() {
      final IllegalStateException failure = new IllegalStateException("broken invariant");
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenThrow(failure);
      StepVerifier.create(
              billingService.retainedTotalsForPage(CASE_REF, List.of(row("Bill", 555L))))
          .expectErrorMatches(error -> error == failure)
          .verify();
    }

    @Test
    void pageDoesNotReadDraftsInvalidIdsOrEmptyPagesAndKeepsOriginalObjects() {
      final List<BillPoaRow> rows =
          List.of(
              new BillPoaRow("Bill", "Draft", null, null, BigDecimal.TEN, true),
              row("Bill", null),
              row("Bill", 0L),
              row("Bill", -1L));
      StepVerifier.create(billingService.retainedTotalsForPage(CASE_REF, rows))
          .assertNext(
              result -> {
                for (int i = 0; i < rows.size(); i++) {
                  assertThat(result.get(i)).isSameAs(rows.get(i));
                }
              })
          .verifyComplete();
      StepVerifier.create(billingService.retainedTotalsForPage(CASE_REF, List.of()))
          .assertNext(result -> assertThat(result).isEmpty())
          .verifyComplete();
      verifyNoInteractions(ebsApiClient);
    }

    @Test
    void pageBoundaryPreservesMetadataAndReadsOnlyVisibleRows() {
      final BillPoaRow original = row("Bill", 555L);
      returns(global("100", "20"));
      final Page<BillPoaRow> page = new PageImpl<>(List.of(original), PageRequest.of(2, 1), 20);
      final Page<BillPoaRow> result = billingService.withRetainedTotals(CASE_REF, page);
      assertThat(result.getPageable()).isEqualTo(page.getPageable());
      assertThat(result.getTotalElements()).isEqualTo(20);
      assertThat(result.getContent().getFirst().grandTotal()).isEqualByComparingTo("120");
      verify(ebsApiClient).getInvoiceAssessment(CASE_REF, 555L);
    }

    private BillPoaRow row(final String type, final Long id) {
      return new BillPoaRow(type, "Rejected", null, null, new BigDecimal("90"), false, id)
          .withCopyable();
    }

    private InvoiceAssessmentInstance global(final String net, final String vat) {
      return instance(
          1001L,
          "global",
          List.of(
              attribute(1L, "BILL_SUBMITTED_TOTAL_AMT", net),
              attribute(2L, "BILL_SUBMITTED_TOTAL_VAT", vat)));
    }

    private InvoiceAssessmentAttribute attribute(
        final Long id, final String name, final String value) {
      return new InvoiceAssessmentAttribute().id(id).name(name).responseValue(value);
    }

    private InvoiceAssessmentInstance instance(
        final Long id, final String name, final List<InvoiceAssessmentAttribute> attributes) {
      return new InvoiceAssessmentInstance().id(id).entityName(name).attributes(attributes);
    }

    private InvoiceAssessmentDetails assessment(
        final String caseReference,
        final Long id,
        final List<InvoiceAssessmentInstance> instances) {
      return new InvoiceAssessmentDetails()
          .caseReference(caseReference)
          .billingIncidentId(id)
          .assessmentId(501L)
          .billingProviderId("20")
          .instances(instances);
    }

    private BillPoaRow enrich(final String caseReference, final BillPoaRow row) {
      return billingService
          .withRetainedTotals(caseReference, new PageImpl<>(List.of(row)))
          .getContent()
          .getFirst();
    }

    private void returns(final InvoiceAssessmentInstance... instances) {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(Mono.just(assessment(CASE_REF, 555L, Arrays.asList(instances))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bill", "POA", "Counsel Bill", "Counsel POA"})
    void usesRetainedNetAndVatWithoutChangingIdentityOrActions(final String type) {
      returns(global("718.00", "107.70"));
      final BillPoaRow original = row(type, 555L);
      final BillPoaRow result = enrich(CASE_REF, original);
      assertThat(result.amount()).isEqualByComparingTo("718.00");
      assertThat(result.grandTotal()).isEqualByComparingTo("825.70");
      assertThat(result)
          .isEqualTo(original.withTotals(new BigDecimal("718.00"), new BigDecimal("825.70")));
      assertThat(result.withCopyable().grandTotal()).isEqualByComparingTo("825.70");
      verifyNoInteractions(soaApiClient, assessmentService);
    }

    @ParameterizedTest
    @CsvSource(
        value = {
          "0|0|0|0",
          "100.25|0|100.25|100.25",
          "100|NULL|100|NULL",
          "1,200.00|240.00|1200.00|1440.00",
          "1,234,567.89|1,000.11|1234567.89|1235568.00",
          "12,00.00|20|90|NULL",
          "1,,200.00|20|90|NULL",
          "1234,567.00|20|90|NULL",
          "100|2,0|100|NULL",
          "NULL|20|90|NULL",
          "invalid|20|90|NULL",
          "100|invalid|100|NULL"
        },
        delimiter = '|',
        nullValues = "NULL")
    void preservesKnownValuesWithoutInventingMissingTotals(
        final String net, final String vat, final String expectedNet, final String expectedGrand) {
      returns(global(net, vat));
      final BillPoaRow result = enrich(CASE_REF, row("Bill", 555L));
      assertThat(result.amount()).isEqualByComparingTo(expectedNet);
      if (expectedGrand == null) {
        assertThat(result.grandTotal()).isNull();
      } else {
        assertThat(result.grandTotal()).isEqualByComparingTo(expectedGrand);
      }
    }

    @Test
    void doesNotReadDraftsOrMissingOrInvalidIds() {
      final BillPoaRow draft =
          new BillPoaRow("Bill", "Draft", null, null, BigDecimal.TEN, true, 555L);
      assertThat(enrich(CASE_REF, draft)).isSameAs(draft);
      enrich(CASE_REF, row("POA", null));
      enrich(CASE_REF, row("POA", 0L));
      verifyNoInteractions(ebsApiClient);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {"missing", "line-only", "duplicate-global", "duplicate-net", "null-instances"})
    void refusesMissingOrAmbiguousGlobalNet(final String scenario) {
      final InvoiceAssessmentInstance valid = global("100", "20");
      switch (scenario) {
        case "missing" -> returns();
        case "line-only" -> returns(instance(2L, "DISB_BILL_LINE", valid.getAttributes()));
        case "duplicate-global" -> returns(valid, valid);
        case "duplicate-net" ->
            returns(
                instance(
                    1L,
                    "global",
                    List.of(
                        valid.getAttributes().get(0),
                        valid.getAttributes().get(0),
                        valid.getAttributes().get(1))));
        case "null-instances" ->
            when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
                .thenReturn(Mono.just(assessment(CASE_REF, 555L, null)));
        default -> throw new AssertionError(scenario);
      }
      assertThat(enrich(CASE_REF, row("Bill", 555L))).isEqualTo(row("Bill", 555L));
    }

    @Test
    void ignoresLineTotalsAndNormalisesGlobalAttributeNames() {
      final InvoiceAssessmentInstance values = global("100", "20");
      returns(
          instance(2L, "DISB_BILL_LINE", global("999", "999").getAttributes()),
          instance(
              1L,
              " GLOBAL ",
              List.of(
                  attribute(1L, " bill_submitted_total_amt ", " 100 "),
                  values.getAttributes().get(1))));
      assertThat(enrich(CASE_REF, row("POA", 555L)).grandTotal()).isEqualByComparingTo("120");
    }

    @Test
    void duplicateVatKeepsRetainedNetWithoutInventingGrandTotal() {
      final InvoiceAssessmentInstance values = global("100", "20");
      returns(
          instance(
              1L,
              "global",
              List.of(
                  values.getAttributes().get(0),
                  values.getAttributes().get(1),
                  values.getAttributes().get(1))));
      final BillPoaRow result = enrich(CASE_REF, row("Bill", 555L));
      assertThat(result.amount()).isEqualByComparingTo("100");
      assertThat(result.grandTotal()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"case", "invoice"})
    void rejectsMismatchedIdentity(final String mismatch) {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(
              Mono.just(
                  assessment(
                      mismatch.equals("case") ? "other" : CASE_REF,
                      mismatch.equals("invoice") ? 777L : 555L,
                      List.of(global("100", "20")))));
      assertThat(enrich(CASE_REF, row("Bill", 555L))).isEqualTo(row("Bill", 555L));
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 408, 409, 422, 429, 500, 503})
    void missingOrFailedAssessmentDoesNotPreventTheNextRowFromLoading(final int status) {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 444L)).thenReturn(Mono.empty());
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 333L))
          .thenReturn(
              Mono.error(new EbsApiClientException("Unavailable", HttpStatus.valueOf(status))));
      returns(global("100", "20"));
      assertThat(enrich(CASE_REF, row("Bill", 444L)).grandTotal()).isNull();
      assertThat(enrich(CASE_REF, row("Bill", 333L)).grandTotal()).isNull();
      assertThat(enrich(CASE_REF, row("Bill", 555L)).grandTotal()).isEqualByComparingTo("120");
    }

    @Test
    void decodingFailureKeepsTheOriginalRowAndAllowsTheNextRowToLoad() {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 444L))
          .thenReturn(
              Mono.error(
                  new EbsApiClientException(
                      "Invalid assessment", new DecodingException("Invalid JSON"))));
      returns(global("100", "20"));
      final BillPoaRow original = row("Bill", 444L);

      assertThat(enrich(CASE_REF, original)).isSameAs(original);
      assertThat(enrich(CASE_REF, row("POA", 555L)).grandTotal()).isEqualByComparingTo("120");
      verifyNoInteractions(soaApiClient, assessmentService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"read", "limit"})
    void readOrBufferFailureKeepsTheOriginalRowAndAllowsTheNextRowToLoad(final String failureType) {
      final Throwable cause =
          failureType.equals("read")
              ? new IOException("Response body interrupted")
              : new DataBufferLimitException("Response too large");
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 444L))
          .thenReturn(Mono.error(new EbsApiClientException("Read failed", cause)));
      returns(global("100", "20"));
      final BillPoaRow original = row("Bill", 444L);

      assertThat(enrich(CASE_REF, original)).isSameAs(original);
      assertThat(enrich(CASE_REF, row("POA", 555L)).grandTotal()).isEqualByComparingTo("120");
    }

    @Test
    void stalledAssessmentIsCancelledAndDoesNotPreventTheNextRowFromLoading() {
      final VirtualTimeScheduler clock = VirtualTimeScheduler.getOrSet();
      try {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AtomicBoolean cancelledBeforeDeadline = new AtomicBoolean();
        final AtomicBoolean cancelledAtDeadline = new AtomicBoolean();
        when(ebsApiClient.getInvoiceAssessment(CASE_REF, 444L))
            .thenReturn(
                Mono.create(
                    sink -> {
                      sink.onCancel(() -> cancelled.set(true));
                      // The page deadline is subscribed before this source callback runs.
                      clock.advanceTimeBy(Duration.ofSeconds(5).minusNanos(1));
                      cancelledBeforeDeadline.set(cancelled.get());
                      clock.advanceTimeBy(Duration.ofNanos(1));
                      cancelledAtDeadline.set(cancelled.get());
                    }));
        returns(global("100", "20"));
        final BillPoaRow original = row("Bill", 444L);

        assertTimeoutPreemptively(
            Duration.ofSeconds(10),
            () -> {
              assertThat(enrich(CASE_REF, original)).isSameAs(original);
              assertThat(cancelledBeforeDeadline).isFalse();
              assertThat(cancelledAtDeadline).isTrue();
              assertThat(enrich(CASE_REF, row("POA", 555L)).grandTotal())
                  .isEqualByComparingTo("120");
            });
        verifyNoInteractions(soaApiClient, assessmentService);
      } finally {
        VirtualTimeScheduler.reset();
      }
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void propagatesClientErrors(final int status) {
      for (final Throwable cause :
          List.of(
              new DecodingException("Invalid error response"),
              new IOException("Response body interrupted"),
              new DataBufferLimitException("Response too large"))) {
        final EbsApiClientException failure =
            new EbsApiClientException("Rejected", HttpStatus.valueOf(status));
        failure.initCause(cause);
        when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(Mono.error(failure));
        assertThatThrownBy(() -> enrich(CASE_REF, row("Bill", 555L))).isSameAs(failure);
      }
    }

    @Test
    void transportFailuresKeepTheKnownNetButProgrammingErrorsPropagate() {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(
              Mono.error(
                  new EbsApiClientException(
                      "Network failure",
                      new WebClientRequestException(
                          new IOException("connection closed"),
                          HttpMethod.GET,
                          URI.create("http://data.example"),
                          HttpHeaders.EMPTY))));
      final BillPoaRow original = row("Bill", 555L);
      assertThat(enrich(CASE_REF, original)).isEqualTo(original);
      final IllegalStateException failure = new IllegalStateException("Unexpected failure");
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(Mono.error(failure));
      assertThatThrownBy(() -> enrich(CASE_REF, original)).isSameAs(failure);
      final EbsApiClientException wrappedFailure =
          new EbsApiClientException("Unexpected failure", failure);
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(Mono.error(wrappedFailure));
      assertThatThrownBy(() -> enrich(CASE_REF, original)).isSameAs(wrappedFailure);
    }
  }

  private StatementOfAccountDetail statement(
      String entityType, Long firmId, BigDecimal billsAuthorised) {
    return new StatementOfAccountDetail()
        .entityType(entityType)
        .firmId(firmId)
        .bills(new StatementOfAccountBills().amountAuthorised(billsAuthorised));
  }

  private StatementOfAccountInvoiceList invoiceList(final StatementOfAccountInvoice... invoices) {
    final StatementOfAccountInvoiceList list = new StatementOfAccountInvoiceList();
    for (final StatementOfAccountInvoice invoice : invoices) {
      list.addInvoiceItem(invoice);
    }
    return list;
  }

  @Test
  @DisplayName("Buckets statements into provider, counsel and prior solicitor columns")
  void bucketsStatements() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails()
                    .provider(new IntDisplayValue().id(10).displayValue("Current Firm")));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, new BigDecimal("100"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("Bill")
                                .invoiceStatus("Authorised")
                                .invoiceAmount(new BigDecimal("100")),
                            new StatementOfAccountInvoice()
                                .invoiceType("Bill")
                                .invoiceStatus("Draft"))))
            .addContentItem(statement("Counsel", 55L, new BigDecimal("20")))
            .addContentItem(statement("Provider", 99L, new BigDecimal("30")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.isUserBelongsToCurrentProvider()).isTrue();
    assertThat(display.getProviderFirmName()).isEqualTo("Current Firm");
    assertThat(display.getProvider().getBillsAuthorised()).isEqualByComparingTo("100");
    assertThat(display.getCounsel().getBillsAuthorised()).isEqualByComparingTo("20");
    assertThat(display.getPriorSolicitor().getBillsAuthorised()).isEqualByComparingTo("30");
    // EBS has no case-wide totals block, so the total column is the sum of the three columns.
    assertThat(display.getTotal().getBillsAuthorised()).isEqualByComparingTo("150");
    // The EBS draft invoice is stripped; only the authorised bill remains.
    assertThat(display.getBillsAndPoa()).hasSize(1);
    assertThat(display.getBillsAndPoa().get(0).status()).isEqualTo("Authorised");
  }

  @Test
  @DisplayName("When user does not belong to the case provider, only their statement is requested")
  void userNotOnCaseProvider() {
    UserDetail user =
        new UserDetail()
            .loginId("user1")
            .userType("EXTERNAL")
            .provider(new BaseProvider().id(77).name("Other Firm"));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Provider", 77L, new BigDecimal("50")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, 77L)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.isUserBelongsToCurrentProvider()).isFalse();
    assertThat(display.getProviderFirmName()).isEqualTo("Other Firm");
    assertThat(display.getProvider().getBillsAuthorised()).isEqualByComparingTo("50");
    assertThat(display.getCounsel().getBillsAuthorised()).isNull();
    assertThat(display.getPriorSolicitor().getBillsAuthorised()).isNull();
    assertThat(display.getTotal().getBillsAuthorised()).isEqualByComparingTo("50");
  }

  @Test
  @DisplayName("Returns an empty display when the statement of account response is null")
  void nullResponse() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase = new ApplicationDetail().caseReferenceNumber(CASE_REF);

    when(ebsApiClient.getStatementOfAccount(CASE_REF, 10L)).thenReturn(Mono.empty());

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider()).isNull();
    assertThat(display.getBillsAndPoa()).isNull();
  }

  @Test
  @DisplayName("Returns current provider statement when user belongs to the case provider")
  void getCurrentProviderStatementForCaseProvider() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetail providerStatement = statement("Provider", 10L, new BigDecimal("100"));
    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Counsel", 55L, new BigDecimal("20")))
            .addContentItem(providerStatement)
            .addContentItem(statement("Provider", 99L, new BigDecimal("30")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDetail result =
        billingService.getCurrentProviderStatement(CASE_REF, ebsCase, user);

    assertThat(result).isSameAs(providerStatement);
    verify(ebsApiClient).getStatementOfAccount(CASE_REF, null);
  }

  @Test
  @DisplayName(
      "Returns first statement when user is not on case provider and request is scoped to their firm")
  void getCurrentProviderStatementForNonCaseProviderUser() {
    UserDetail user =
        new UserDetail()
            .loginId("user1")
            .userType("EXTERNAL")
            .provider(new BaseProvider().id(77).name("Other Firm"));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetail userFirmStatement = statement("Provider", 77L, new BigDecimal("50"));
    StatementOfAccountDetails response =
        new StatementOfAccountDetails().addContentItem(userFirmStatement);

    when(ebsApiClient.getStatementOfAccount(CASE_REF, 77L)).thenReturn(Mono.just(response));

    StatementOfAccountDetail result =
        billingService.getCurrentProviderStatement(CASE_REF, ebsCase, user);

    assertThat(result).isSameAs(userFirmStatement);
    verify(ebsApiClient).getStatementOfAccount(CASE_REF, 77L);
  }

  @Test
  @DisplayName("Returns null when user has no provider and is not the case provider")
  void getCurrentProviderStatementReturnsNullWithoutProviderContext() {
    UserDetail user = new UserDetail().loginId("user1").userType("EXTERNAL");
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetail result =
        billingService.getCurrentProviderStatement(CASE_REF, ebsCase, user);

    assertThat(result).isNull();
    verifyNoInteractions(ebsApiClient);
  }

  @Test
  @DisplayName(
      "Fetches and shows nothing when the user has no provider and is not the case provider")
  void userWithoutProvider() {
    // With no provider there is nothing to scope the query to. Querying unrestricted would return
    // every firm's statement and invoices, so no query is made and nothing is shown — another
    // firm's billing data must never be exposed.
    UserDetail user = new UserDetail().loginId("user1").userType("EXTERNAL");
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.isUserBelongsToCurrentProvider()).isFalse();
    assertThat(display.getProvider()).isNull();
    assertThat(display.getBillsAndPoa()).isNull();
    verifyNoInteractions(ebsApiClient);
    verifyNoInteractions(caabApiClient);
  }

  @Test
  @DisplayName("Shows zeros, not blanks, when the case has no statement for the provider")
  void noProviderStatement() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Counsel", 55L, new BigDecimal("20")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider().getBillsAuthorised()).isEqualByComparingTo("0");
    assertThat(display.getProvider().getUndertaking()).isEqualByComparingTo("0");
    // No prior solicitor statements were summed, so the prior solicitor column stays blank.
    assertThat(display.getPriorSolicitor().getBillsAuthorised()).isNull();
  }

  @Test
  @DisplayName("Orders submitted invoices by date submitted (newest first), tie-broken by id")
  void ordersSubmittedInvoicesByDateDescending() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, new BigDecimal("100"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .billingIncidentId(9L)
                                .invoiceType("Older")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2020, 1, 15, 0, 0)),
                            new StatementOfAccountInvoice()
                                .billingIncidentId(2L)
                                .invoiceType("NewerB")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2021, 2, 10, 0, 0)),
                            new StatementOfAccountInvoice()
                                .billingIncidentId(1L)
                                .invoiceType("NewerA")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2021, 2, 10, 0, 0)))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    // The 2021 rows come first; the equal-dated pair is ordered by ascending billing incident id.
    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::type)
        .containsExactly("NewerA", "NewerB", "Older");
  }

  @Test
  @DisplayName("Shows EBS dates as stored, including British Summer Time midnights")
  void showsStoredEbsDates() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, null)
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("POA")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2018, 6, 5, 0, 0))
                                .dateAuthorised(LocalDateTime.of(2018, 6, 8, 2, 8)),
                            new StatementOfAccountInvoice()
                                .invoiceType("POA")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2017, 11, 20, 0, 0))
                                .dateAuthorised(LocalDateTime.of(2017, 11, 27, 20, 21)))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::dateSubmitted, BillPoaRow::dateAuthorised)
        .containsExactly(
            tuple(LocalDateTime.of(2018, 6, 5, 0, 0), LocalDateTime.of(2018, 6, 8, 2, 8)),
            tuple(LocalDateTime.of(2017, 11, 20, 0, 0), LocalDateTime.of(2017, 11, 27, 20, 21)));
  }

  @Test
  @DisplayName("Pins the provider's drafts to the top, ahead of every firm's submitted invoices")
  void draftsPinnedFirst() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Counsel", 55L, new BigDecimal("20"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("Counsel Bill")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2023, 1, 10, 0, 0)))))
            .addContentItem(
                statement("Provider", 10L, new BigDecimal("100"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("Bill")
                                .invoiceStatus("Authorised")
                                .dateSubmitted(LocalDateTime.of(2022, 1, 10, 0, 0)))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
    when(caabApiClient.getBill(CASE_REF, "10"))
        .thenReturn(Mono.just(new Bills().amount(new BigDecimal("300"))));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    // The draft heads the table; the submitted invoices follow, newest first regardless of firm.
    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::type, BillPoaRow::status)
        .containsExactly(
            tuple("Bill", "Draft"),
            tuple("Counsel Bill", "Authorised"),
            tuple("Bill", "Authorised"));
  }

  @Test
  @DisplayName("An absent undertaking shows as zero, as the legacy PUI does")
  void absentUndertakingShowsAsZero() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    // EBS returns no undertaking and no cost limitation for this firm.
    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Provider", 10L, new BigDecimal("100")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider().getUndertaking()).isEqualByComparingTo("0");
    assertThat(display.getProvider().getPoaRecouped()).isEqualByComparingTo("0");
    // The cost limitation block is optional on a statement, so it stays blank.
    assertThat(display.getProvider().getCertificateCostLimitation()).isNull();
  }

  @Test
  @DisplayName("Sums the counsel cost ceiling and remaining from the counsel statements")
  void derivesCounselCostCeiling() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, BigDecimal.ZERO)
                    .costLimitation(costLimitation("9999", "9999")))
            .addContentItem(
                statement("Counsel", 55L, BigDecimal.ZERO)
                    .costLimitation(costLimitation("1000", "600")))
            .addContentItem(
                statement("COUNSEL", 56L, BigDecimal.ZERO)
                    .costLimitation(costLimitation("500", "500")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getCounselCostCeiling()).isEqualByComparingTo("1500");
    assertThat(display.getCounselCostCeilingRemaining()).isEqualByComparingTo("1100");
  }

  @Test
  @DisplayName("Only the case provider's statement carries the undertaking")
  void undertakingBelongsToCaseProviderOnly() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    // EBS repeats the case's undertaking on every firm's statement.
    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, BigDecimal.ZERO)
                    .undertakingAmount(new BigDecimal("800")))
            .addContentItem(
                statement("Counsel", 55L, BigDecimal.ZERO).undertakingAmount(new BigDecimal("800")))
            .addContentItem(
                statement("Provider", 99L, BigDecimal.ZERO)
                    .undertakingAmount(new BigDecimal("800")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider().getUndertaking()).isEqualByComparingTo("800");
    assertThat(display.getCounsel().getUndertaking()).isEqualByComparingTo("0");
    assertThat(display.getPriorSolicitor().getUndertaking()).isEqualByComparingTo("0");
    assertThat(display.getTotal().getUndertaking()).isEqualByComparingTo("800");
  }

  @Test
  @DisplayName("A firm outside the case's provider is not shown the case's undertaking")
  void outsideFirmNotShownUndertaking() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(77));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Counsel", 77L, BigDecimal.ZERO)
                    .undertakingAmount(new BigDecimal("800")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, 77L)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider().getUndertaking()).isEqualByComparingTo("0");
    assertThat(display.getTotal().getUndertaking()).isEqualByComparingTo("0");
  }

  private StatementOfAccountCostLimitation costLimitation(
      final String certificateAmount, final String remainingAmount) {
    return new StatementOfAccountCostLimitation()
        .certificateAmount(new BigDecimal(certificateAmount))
        .remainingAmount(new BigDecimal(remainingAmount));
  }

  @Test
  @DisplayName("Counsel cost ceiling is zero when the case carries no counsel cost limits")
  void counselCostCeilingZeroWhenNoCounselCosts() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Provider", 10L, new BigDecimal("100")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getCounselCostCeiling()).isEqualByComparingTo("0");
    assertThat(display.getCounselCostCeilingRemaining()).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("POA authorised is what is left to recoup, as the legacy PUI shows")
  void poaAuthorisedIsTheUnrecoupedBalance() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, BigDecimal.ZERO)
                    .poa(
                        new StatementOfAccountPoa()
                            .amountRecouped(new BigDecimal("300"))
                            .amountUnRecouped(new BigDecimal("200"))
                            .amountAuthorised(new BigDecimal("500"))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getProvider().getPoaRecouped()).isEqualByComparingTo("300");
    // The view totals recouped and un-recouped; EBS reported only what is left.
    assertThat(display.getProvider().getPoaAuthorised()).isEqualByComparingTo("200");
  }

  @Test
  @DisplayName("Total certificate cost limitation is the sum of the rows, as the legacy PUI shows")
  void totalCertificateCostLimitationIsTheRowSum() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)))
            .costs(new CostStructureDetail().grantedCostLimitation(new BigDecimal("2250")));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, BigDecimal.ZERO)
                    .costLimitation(
                        new StatementOfAccountCostLimitation()
                            .certificateAmount(new BigDecimal("1500"))))
            .addContentItem(
                statement("Counsel", 55L, BigDecimal.ZERO)
                    .costLimitation(
                        new StatementOfAccountCostLimitation()
                            .certificateAmount(new BigDecimal("650"))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    // The case's granted limit is 2250, but EBS summed the statement rows and so does this.
    assertThat(display.getTotal().getCertificateCostLimitation()).isEqualByComparingTo("2150");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Counsel", "Provider"})
  @DisplayName("A firm outside the case's provider is not shown the counsel cost ceiling")
  void outsideFirmNotShownCeiling(final String entityType) {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(77));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement(entityType, 77L, BigDecimal.ZERO)
                    .costLimitation(costLimitation("1000", "600")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, 77L)).thenReturn(Mono.just(response));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getCounselCostCeiling()).isNull();
    assertThat(display.getCounselCostCeilingRemaining()).isNull();
  }

  @Test
  @DisplayName("Adds the provider's draft bill and draft payments on account as draft rows")
  void addsDraftBillAndPoaRows() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, new BigDecimal("100"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("Bill")
                                .invoiceStatus("Authorised"))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
    // Draft POA of net 200 whose VAT code "STD" resolves to 20% grosses up to 240.00; draft bill
    // 300.
    when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
        .thenReturn(
            Mono.just(
                new PaymentOnAccountDetails()
                    .addContentItem(
                        new PaymentOnAccountDetail()
                            .actualNetCost(new BigDecimal("200"))
                            .vatRate("STD"))));
    when(caabApiClient.getBill(CASE_REF, "10"))
        .thenReturn(Mono.just(new Bills().amount(new BigDecimal("300"))));
    when(lookupService.getTaxRates())
        .thenReturn(
            Mono.just(
                new TaxRateLookupDetail()
                    .addContentItem(new TaxRateLookupValueDetail().code("STD").taxRate("20"))));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.isDraftPoaExists()).isTrue();
    assertThat(display.isDraftBillExists()).isTrue();
    // The drafts head the table (POA then bill), then the submitted invoice.
    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::type, BillPoaRow::status)
        .containsExactly(
            tuple("POA", "Draft"), tuple("Bill", "Draft"), tuple("Bill", "Authorised"));
    assertThat(display.getBillsAndPoa().get(0).amount()).isEqualByComparingTo("240.00");
    assertThat(display.getBillsAndPoa().get(1).amount()).isEqualByComparingTo("300");
  }

  @Test
  @DisplayName("A draft POA with no net cost yet shows no amount, not zero")
  void draftPoaWithoutNetCostHasNoAmount() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null))
        .thenReturn(
            Mono.just(
                new StatementOfAccountDetails().addContentItem(statement("Provider", 10L, null))));
    when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
        .thenReturn(
            Mono.just(
                new PaymentOnAccountDetails()
                    .addContentItem(
                        new PaymentOnAccountDetail().lscCaseReference(CASE_REF).providerId("10"))));
    when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.empty());
    when(lookupService.getTaxRates())
        .thenReturn(
            Mono.just(
                new TaxRateLookupDetail()
                    .addContentItem(new TaxRateLookupValueDetail().code("STD").taxRate("20"))));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::type, BillPoaRow::status)
        .containsExactly(tuple("POA", "Draft"));
    assertThat(display.getBillsAndPoa().getFirst().amount()).isNull();
  }

  @Test
  @DisplayName("An unknown VAT code contributes no VAT; a load failure leaves the POA net only")
  void poaVatFallbacks() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails().addContentItem(statement("Provider", 10L, null));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
    when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
        .thenReturn(
            Mono.just(
                new PaymentOnAccountDetails()
                    .addContentItem(
                        new PaymentOnAccountDetail()
                            .actualNetCost(new BigDecimal("200"))
                            .vatRate("UNKNOWN"))));
    // The tax-rate lookup succeeds but has no matching code, so no VAT is applied.
    when(lookupService.getTaxRates())
        .thenReturn(
            Mono.just(
                new TaxRateLookupDetail()
                    .addContentItem(new TaxRateLookupValueDetail().code("STD").taxRate("20"))));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.getBillsAndPoa())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.type()).isEqualTo("POA");
              assertThat(row.amount()).isEqualByComparingTo("200.00");
            });
  }

  @Test
  @DisplayName("A draft fetch failure does not break the statement of account")
  void draftFetchFailureIsTolerated() {
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(
                statement("Provider", 10L, new BigDecimal("100"))
                    .invoiceList(
                        invoiceList(
                            new StatementOfAccountInvoice()
                                .invoiceType("Bill")
                                .invoiceStatus("Authorised"))));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
    // The draft store is unavailable (e.g. a 500 from the CAAB API).
    when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
        .thenReturn(Mono.error(new RuntimeException("boom")));
    when(caabApiClient.getBill(CASE_REF, "10"))
        .thenReturn(Mono.error(new RuntimeException("boom")));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    // The EBS statement still renders; the drafts are simply absent.
    assertThat(display.getProvider().getBillsAuthorised()).isEqualByComparingTo("100");
    assertThat(display.getBillsAndPoa())
        .extracting(BillPoaRow::status)
        .containsExactly("Authorised");
    assertThat(display.isDraftPoaExists()).isFalse();
    assertThat(display.isDraftBillExists()).isFalse();
  }

  @Test
  @DisplayName("A draft bill with no amount yet is still shown and hides Create Bill")
  void draftBillWithoutAmountStillShown() {
    // An in-progress draft may not have an amount entered yet. The CAAB API returns it (a 404 would
    // mean no draft), so it must be shown with a blank amount, mirroring the legacy PUI.
    UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));
    ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    StatementOfAccountDetails response =
        new StatementOfAccountDetails()
            .addContentItem(statement("Provider", 10L, new BigDecimal("100")));

    when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
    when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.just(new Bills()));

    StatementOfAccountDisplay display =
        billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);

    assertThat(display.isDraftBillExists()).isTrue();
    assertThat(display.getBillsAndPoa())
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.type()).isEqualTo("Bill");
              assertThat(row.status()).isEqualTo("Draft");
              assertThat(row.amount()).isNull();
            });
  }

  @Nested
  @DisplayName("Draft payment on account maintenance")
  class DraftPaymentOnAccount {

    private final UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));

    @Test
    @DisplayName("Creates a draft POA carrying only the case and provider when there is none")
    void createsDraftWhenAbsent() {
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(Mono.just(new PaymentOnAccountDetails()))
          .thenReturn(
              Mono.just(
                  new PaymentOnAccountDetails()
                      .addContentItem(new PaymentOnAccountDetail().id(7))));
      when(caabApiClient.createPaymentOnAccount(any(), eq("user1"))).thenReturn(Mono.just("7"));

      PaymentOnAccountDetail created =
          billingService.createDraftPaymentOnAccountIfAbsent(CASE_REF, "10", user);

      assertThat(created.getId()).isEqualTo(7);

      ArgumentCaptor<PaymentOnAccountDetail> captor =
          ArgumentCaptor.forClass(PaymentOnAccountDetail.class);
      verify(caabApiClient).createPaymentOnAccount(captor.capture(), eq("user1"));
      // Every other field is filled in by the OPA interview, as the legacy PUI does.
      assertThat(captor.getValue().getLscCaseReference()).isEqualTo(CASE_REF);
      assertThat(captor.getValue().getProviderId()).isEqualTo("10");
      assertThat(captor.getValue().getActualNetCost()).isNull();
    }

    @Test
    @DisplayName("Re-entering the POA screen edits the existing draft rather than adding another")
    void isIdempotentWhenDraftExists() {
      PaymentOnAccountDetail existing = new PaymentOnAccountDetail().id(3);
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(Mono.just(new PaymentOnAccountDetails().addContentItem(existing)));

      assertThat(billingService.createDraftPaymentOnAccountIfAbsent(CASE_REF, "10", user))
          .isSameAs(existing);

      verify(caabApiClient, never()).createPaymentOnAccount(any(), any());
    }

    @Test
    @DisplayName("Deletes every draft POA the provider holds for the case")
    void deletesDrafts() {
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(
              Mono.just(
                  new PaymentOnAccountDetails()
                      .addContentItem(new PaymentOnAccountDetail().id(3))
                      .addContentItem(new PaymentOnAccountDetail().id(4))));
      when(caabApiClient.removePaymentOnAccount(any(), any())).thenReturn(Mono.empty());

      billingService.deleteDraftPaymentsOnAccount(CASE_REF, "10", user);

      verify(caabApiClient).removePaymentOnAccount(3L, "user1");
      verify(caabApiClient).removePaymentOnAccount(4L, "user1");
    }
  }

  @Nested
  @DisplayName("Copying a rejected bill")
  class CopyRejectedBill {

    private final UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));

    private final ApplicationDetail ebsCase =
        new ApplicationDetail()
            .caseReferenceNumber(CASE_REF)
            .providerDetails(
                new ApplicationProviderDetails().provider(new IntDisplayValue().id(10)));

    private StatementOfAccountDisplay displayWith(final boolean draftBillExists) {
      StatementOfAccountDetails response =
          new StatementOfAccountDetails()
              .addContentItem(
                  statement("Provider", 10L, new BigDecimal("100"))
                      .invoiceList(
                          invoiceList(
                              new StatementOfAccountInvoice()
                                  .invoiceType("Bill")
                                  .invoiceStatus("Rejected")
                                  .billingIncidentId(111L),
                              // EBS omits the billing incident id on some invoices, as it does for
                              // the authorised bill on a real case.
                              new StatementOfAccountInvoice()
                                  .invoiceType("Bill")
                                  .invoiceStatus("Authorised"),
                              // EBS returns specific bill types, not a bare "Bill" - these are the
                              // shapes a real case carries, and both are bills for copy purposes.
                              new StatementOfAccountInvoice()
                                  .invoiceType("Counsel Bill")
                                  .invoiceStatus("Rejected")
                                  .billingIncidentId(222L),
                              new StatementOfAccountInvoice()
                                  .invoiceType("Counsel Bill")
                                  .invoiceStatus("Authorised"),
                              // A rejected bill EBS gives no id for cannot be addressed, so it
                              // cannot be copied.
                              new StatementOfAccountInvoice()
                                  .invoiceType("Counsel Bill")
                                  .invoiceStatus("Rejected"),
                              new StatementOfAccountInvoice()
                                  .invoiceType("POA")
                                  .invoiceStatus("Rejected")
                                  .billingIncidentId(333L),
                              new StatementOfAccountInvoice()
                                  .invoiceType("Counsel POA")
                                  .invoiceStatus("Rejected")
                                  .billingIncidentId(444L))));

      when(ebsApiClient.getStatementOfAccount(CASE_REF, null)).thenReturn(Mono.just(response));
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(Mono.just(new PaymentOnAccountDetails()));
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(draftBillExists ? Mono.just(new Bills()) : Mono.empty());

      return billingService.getStatementOfAccountDisplay(CASE_REF, ebsCase, user);
    }

    @Test
    @DisplayName("Offers the copy action against every rejected bill type, and nothing else")
    void offersCopyOnRejectedBillOnly() {
      StatementOfAccountDisplay display = displayWith(false);

      assertThat(display.getBillsAndPoa())
          .extracting(
              BillPoaRow::type,
              BillPoaRow::status,
              BillPoaRow::billingIncidentId,
              BillPoaRow::copyable)
          .containsExactlyInAnyOrder(
              tuple("Bill", "Rejected", 111L, true),
              tuple("Bill", "Authorised", null, false),
              // A specific bill type is still a bill: the legacy PUI tests that the type does not
              // contain "POA" rather than that it equals "Bill".
              tuple("Counsel Bill", "Rejected", 222L, true),
              tuple("Counsel Bill", "Authorised", null, false),
              // Rejected, and a bill, but EBS gave no id to address it by - so it cannot be copied
              // and the action is withheld rather than offered as a link that could only fail.
              tuple("Counsel Bill", "Rejected", null, false),
              // A rejected POA carries no action at all, matching the legacy PUI - including the
              // typed variants, which the same "contains POA" test excludes.
              tuple("POA", "Rejected", 333L, false),
              tuple("Counsel POA", "Rejected", 444L, false));
    }

    @Test
    @DisplayName("Withholds the copy action while a draft bill is already in progress")
    void withholdsCopyWhileDraftBillExists() {
      StatementOfAccountDisplay display = displayWith(true);

      assertThat(display.getBillsAndPoa()).noneMatch(BillPoaRow::copyable);
    }
  }

  @Nested
  @DisplayName("Draft bill maintenance")
  class DraftBill {

    private final UserDetail user =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));

    @Test
    @DisplayName("Creates a draft bill carrying only the case and provider when there is none")
    void createsDraftWhenAbsent() {
      Bills created = new Bills().lscCaseReferenceNumber(CASE_REF).providerId("10");
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(Mono.empty())
          .thenReturn(Mono.just(created));
      when(caabApiClient.createBill(any(), eq("user1"))).thenReturn(Mono.empty());

      assertThat(billingService.createDraftBillIfAbsent(CASE_REF, "10", user)).isSameAs(created);

      ArgumentCaptor<BillCreate> captor = ArgumentCaptor.forClass(BillCreate.class);
      verify(caabApiClient).createBill(captor.capture(), eq("user1"));
      // Every other field is filled in by the OPA interview, as the legacy PUI does.
      assertThat(captor.getValue().getLscCaseReference()).isEqualTo(CASE_REF);
      assertThat(captor.getValue().getProviderId()).isEqualTo("10");
      assertThat(captor.getValue().getAmount()).isNull();
    }

    @Test
    @DisplayName("Falls back to a draft carrying both identifiers when the read back finds nothing")
    void fallbackDraftCarriesCaseAndProvider() {
      // The read back should find what was just created; callers rely on a draft always knowing
      // its case and provider, so the fallback must not drop either.
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.empty());
      when(caabApiClient.createBill(any(), eq("user1"))).thenReturn(Mono.empty());

      Bills result = billingService.createDraftBillIfAbsent(CASE_REF, "10", user);

      assertThat(result.getLscCaseReferenceNumber()).isEqualTo(CASE_REF);
      assertThat(result.getProviderId()).isEqualTo("10");
    }

    @Test
    @DisplayName("Re-entering the bill screen edits the existing draft rather than adding another")
    void isIdempotentWhenDraftExists() {
      Bills existing = new Bills().lscCaseReferenceNumber(CASE_REF);
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.just(existing));

      assertThat(billingService.createDraftBillIfAbsent(CASE_REF, "10", user)).isSameAs(existing);

      verify(caabApiClient, never()).createBill(any(), any());
    }
  }

  @Nested
  @DisplayName("Read-only historical invoice data")
  class HistoricalInvoiceData {

    private final UserDetail historicalUser =
        new UserDetail().loginId("user1").userType("EXTERNAL").provider(new BaseProvider().id(10));

    private OpaAttribute value(final String name, final String value) {
      return new OpaAttribute().attribute(name).responseType("number").responseValue(value);
    }

    private InvoiceDataResponse invoice(final String amount) {
      return new InvoiceDataResponse()
          .opaResponse(
              List.of(
                  new OpaEntity()
                      .entityName("gLoBaL")
                      .instances(
                          List.of(
                              new OpaInstance()
                                  .instanceLabel(CASE_REF)
                                  .attributes(
                                      List.of(
                                          value("bill_submitted_total_amt", amount),
                                          value("bill_submitted_total_vat", "0.00"))))),
                  new OpaEntity()
                      .entityName("profit_cost_bill_line")
                      .instances(
                          List.of(
                              new OpaInstance()
                                  .instanceLabel("historic-line")
                                  .attributes(
                                      List.of(
                                          value("profit_cost_date", "01-01-2026")
                                              .responseType("date"),
                                          value("profit_cost_net_claim_inc_uplft", amount),
                                          value("profit_cost_vat", "0.00"),
                                          value("profit_cost_total_claim", amount)))))));
    }

    private void source(final InvoiceDataResponse invoice) {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L))
          .thenReturn(Mono.just(retained(CASE_REF, 555L, invoice)));
    }

    private void assertReadOnly() {
      verify(ebsApiClient).getInvoiceAssessment(CASE_REF, 555L);
      verifyNoInteractions(
          caabApiClient,
          soaApiClient,
          lookupService,
          assessmentService,
          soaApplicationMapper,
          clientService);
    }

    @Test
    void mapsCanonicalNamesAndPreservesSourceAndInstances() {
      final InvoiceDataResponse source = invoice("120.00");
      final OpaInstance firstLine = source.getOpaResponse().get(1).getInstances().getFirst();
      source
          .getOpaResponse()
          .get(1)
          .setInstances(
              List.of(
                  firstLine,
                  new OpaInstance()
                      .instanceLabel("second-line")
                      .attributes(firstLine.getAttributes())));
      source
          .getOpaResponse()
          .getFirst()
          .getInstances()
          .getFirst()
          .getAttributes()
          .getFirst()
          .setResponseValue("240.00");
      source(source);

      final AssessmentDetail result =
          billingService.getSubmittedAssessment(CASE_REF, 555L).orElseThrow();
      assertThat(result.getEntityTypes())
          .extracting(type -> type.getName())
          .containsExactly("GLOBAL", "PROFIT_COST_BILL_LINE");
      assertThat(result.getEntityTypes().get(1).getEntities())
          .extracting(entity -> entity.getName())
          .containsExactly("historic-line", "second-line");
      assertThat(result.getEntityTypes().get(1).getEntities().getFirst().getAttributes())
          .extracting(attribute -> attribute.getName())
          .contains("PROFIT_COST_DATE", "PROFIT_COST_TOTAL_CLAIM");
      assertThat(
              result
                  .getEntityTypes()
                  .get(1)
                  .getEntities()
                  .getFirst()
                  .getAttributes()
                  .getFirst()
                  .getType())
          .isEqualTo("date");
      assertThat(source.getOpaResponse().getFirst().getEntityName()).isEqualTo("gLoBaL");
      assertThat(firstLine.getAttributes().getFirst().getAttribute()).isEqualTo("profit_cost_date");
      assertReadOnly();
    }

    @Test
    void prefersResponseValueAndUsesTextOnlyWhenValueIsNull() {
      final InvoiceDataResponse source = invoice("120.00");
      source
          .getOpaResponse()
          .getFirst()
          .getInstances()
          .getFirst()
          .getAttributes()
          .getFirst()
          .responseText("999.00");
      source
          .getOpaResponse()
          .get(1)
          .getInstances()
          .getFirst()
          .getAttributes()
          .get(3)
          .responseValue(null)
          .responseText("120.00");
      source(source);

      final AssessmentDetail result =
          billingService.getSubmittedAssessment(CASE_REF, 555L).orElseThrow();
      assertThat(
              result
                  .getEntityTypes()
                  .getFirst()
                  .getEntities()
                  .getFirst()
                  .getAttributes()
                  .getFirst()
                  .getValue())
          .isEqualTo("120.00");
      assertThat(
              result
                  .getEntityTypes()
                  .get(1)
                  .getEntities()
                  .getFirst()
                  .getAttributes()
                  .get(3)
                  .getValue())
          .isEqualTo("120.00");
      assertReadOnly();
    }

    @Test
    void acceptsZeroValuedClaimsWithActualDatedLines() {
      source(invoice("0.00"));
      assertThat(billingService.getSubmittedAssessment(CASE_REF, 555L)).isPresent();
      assertReadOnly();
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
          "no-types",
          "null-type",
          "no-instances",
          "null-instance",
          "no-attributes",
          "null-attribute",
          "no-global-total",
          "bad-global-total",
          "no-line-date",
          "bad-line-date",
          "invalid-calendar-date",
          "no-line-total",
          "no-lines",
          "partial-second-line"
        })
    void rejectsMissingOrIncompleteSourceInsteadOfRenderingPartialReport(final String missing) {
      final InvoiceDataResponse source = invoice("120.00");
      final OpaEntity global = source.getOpaResponse().getFirst();
      final OpaEntity lines = source.getOpaResponse().get(1);
      final OpaInstance line = lines.getInstances().getFirst();
      switch (missing) {
        case "no-types" -> source.setOpaResponse(List.of());
        case "null-type" -> source.setOpaResponse(java.util.Collections.singletonList(null));
        case "no-instances" -> lines.setInstances(null);
        case "null-instance" -> lines.setInstances(java.util.Collections.singletonList(null));
        case "no-attributes" -> line.setAttributes(null);
        case "null-attribute" -> line.setAttributes(java.util.Collections.singletonList(null));
        case "no-global-total" ->
            global.getInstances().getFirst().getAttributes().getFirst().setResponseValue(null);
        case "bad-global-total" ->
            global
                .getInstances()
                .getFirst()
                .getAttributes()
                .getFirst()
                .setResponseValue("not a number");
        case "no-line-date" -> line.getAttributes().getFirst().setResponseValue(null);
        case "bad-line-date" -> line.getAttributes().getFirst().setResponseValue("not a date");
        case "invalid-calendar-date" ->
            line.getAttributes().getFirst().setResponseValue("31-02-2026");
        case "no-line-total" -> line.getAttributes().get(3).setResponseValue(null);
        case "no-lines" -> lines.setInstances(List.of());
        case "partial-second-line" ->
            lines.setInstances(
                List.of(line, new OpaInstance().instanceLabel("incomplete").attributes(List.of())));
        default -> throw new AssertionError(missing);
      }
      source(source);
      assertThat(billingService.getSubmittedAssessment(CASE_REF, 555L)).isEmpty();
      assertReadOnly();
    }

    @Test
    void missingAssessmentIsUnavailable() {
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(Mono.empty());
      assertThat(billingService.getSubmittedAssessment(CASE_REF, 555L)).isEmpty();
      assertReadOnly();
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 500})
    void propagatesOtherHttpFailuresUnchanged(final int status) {
      final EbsApiClientException failure =
          new EbsApiClientException(
              "upstream",
              WebClientResponseException.create(
                  status, "upstream", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(Mono.error(failure));
      assertThatThrownBy(() -> billingService.getSubmittedAssessment(CASE_REF, 555L))
          .isSameAs(failure);
      assertReadOnly();
    }

    @Test
    void propagatesUnclassifiedFailuresUnchanged() {
      final EbsApiClientException failure =
          new EbsApiClientException(
              "transport failure", new java.io.IOException("connection lost"));
      when(ebsApiClient.getInvoiceAssessment(CASE_REF, 555L)).thenReturn(Mono.error(failure));
      assertThatThrownBy(() -> billingService.getSubmittedAssessment(CASE_REF, 555L))
          .isSameAs(failure);
      assertReadOnly();
    }

    @Test
    void copyBillStillPropagatesNotFoundInsteadOfCreatingADraft() {
      final SoaApiClientException failure =
          new SoaApiClientException("missing", HttpStatus.NOT_FOUND);
      when(soaApiClient.getInvoiceData("555", "user1", "EXTERNAL")).thenReturn(Mono.error(failure));
      assertThatThrownBy(
              () ->
                  billingService.copyBill(
                      new ApplicationDetail().caseReferenceNumber(CASE_REF),
                      "10",
                      "555",
                      new StatementOfAccountDisplay(),
                      historicalUser))
          .isSameAs(failure);
      verifyNoInteractions(assessmentService, clientService);
      verify(caabApiClient, never()).createBill(any(), any());
    }

    @Test
    void historicalProjectionRendersActualLinesAndUsesCurrentHeaderFigures() {
      source(invoice("120.00"));
      final AssessmentDetail historical =
          billingService.getSubmittedAssessment(CASE_REF, 555L).orElseThrow();
      final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
      resolver.setPrefix("templates/");
      resolver.setSuffix(".html");
      final SpringTemplateEngine engine = spy(new SpringTemplateEngine());
      engine.setTemplateResolver(resolver);
      final SoaFigureColumn provider = new SoaFigureColumn();
      provider.setBillsAuthorised(new BigDecimal("500.00"));
      provider.setCostLimitationRemaining(new BigDecimal("1500.00"));
      final StatementOfAccountDisplay statement = new StatementOfAccountDisplay();
      statement.setProvider(provider);
      final byte[] pdf =
          new BillingSummaryPdfService(engine)
              .generateBillSummary(
                  new ApplicationDetail().caseReferenceNumber(CASE_REF),
                  "Current Firm",
                  historical,
                  statement,
                  new BigDecimal("2000.00"),
                  "Authorised");
      assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
      final ArgumentCaptor<IContext> context = ArgumentCaptor.forClass(IContext.class);
      verify(engine).process(eq("pdf/billing-summary"), context.capture());
      assertThat(context.getValue().getVariable("billLines"))
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.list(BillLine.class))
          .singleElement()
          .satisfies(
              line -> {
                assertThat(line.getDate()).isEqualTo(LocalDate.of(2026, 1, 1));
                assertThat(line.getTotalClaim()).isEqualByComparingTo("120.00");
              });
      assertThat(context.getValue().getVariable("topSectionData"))
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.type(TopSectionData.class))
          .satisfies(
              top -> {
                assertThat(top.getTotalValueOfClaim()).isEqualByComparingTo("120.00");
                assertThat(top.getTotalBills()).isEqualByComparingTo("500.00");
                assertThat(top.getCostLimit()).isEqualByComparingTo("2000.00");
                assertThat(top.getAvailableCostLimit()).isEqualByComparingTo("1500.00");
              });
      assertReadOnly();
    }
  }

  @Nested
  @DisplayName("Allocated cost limit")
  class AllocatedCostLimit {

    @Test
    @DisplayName("Uses the provider statement's certificate cost limitation when there is one")
    void usesProviderCertificateCostLimitation() {
      StatementOfAccountDisplay display = new StatementOfAccountDisplay();
      SoaFigureColumn provider = new SoaFigureColumn();
      provider.setCertificateCostLimitation(new BigDecimal("2500.00"));
      display.setProvider(provider);

      ApplicationDetail ebsCase =
          new ApplicationDetail()
              .costs(new CostStructureDetail().grantedCostLimitation(new BigDecimal("999.00")));

      assertThat(billingService.getAllocatedCostLimit(display, ebsCase))
          .isEqualByComparingTo("2500.00");
    }

    @Test
    @DisplayName("Falls back to the case's granted cost limitation when EBS holds no statement")
    void fallsBackToGrantedCostLimitation() {
      ApplicationDetail ebsCase =
          new ApplicationDetail()
              .costs(new CostStructureDetail().grantedCostLimitation(new BigDecimal("999.00")));

      assertThat(billingService.getAllocatedCostLimit(new StatementOfAccountDisplay(), ebsCase))
          .isEqualByComparingTo("999.00");
    }

    @Test
    @DisplayName("Is zero when neither a statement nor a granted cost limitation is available")
    void isZeroWhenNothingAvailable() {
      assertThat(
              billingService.getAllocatedCostLimit(
                  new StatementOfAccountDisplay(), new ApplicationDetail()))
          .isEqualByComparingTo("0");
    }
  }

  @Nested
  @DisplayName("Copy bill")
  class CopyBill {

    private UserDetail user() {
      return new UserDetail()
          .loginId("user1")
          .userType("EXTERNAL")
          .provider(new BaseProvider().id(10));
    }

    private ApplicationDetail ebsCase() {
      return new ApplicationDetail()
          .caseReferenceNumber(CASE_REF)
          .client(new uk.gov.laa.ccms.caab.model.ClientDetail().reference("C1"));
    }

    private OpaEntity entity(final String name, final String attribute, final String value) {
      return new OpaEntity()
          .entityName(name)
          .instances(
              List.of(
                  new OpaInstance()
                      .instanceLabel("global")
                      .attributes(
                          List.of(
                              new OpaAttribute()
                                  .attribute(attribute)
                                  .responseType("text")
                                  .responseValue(value)))));
    }

    private void noDraftBill() {
      when(clientService.getClient(any())).thenReturn(Mono.just(new ClientDetail()));
      when(caabApiClient.createBill(any(), any())).thenReturn(Mono.empty());
    }

    @SuppressWarnings("unchecked")
    private List<uk.gov.laa.ccms.caab.model.OpaEntity> copiedAnswersHandedToTheStart() {
      final ArgumentCaptor<List<uk.gov.laa.ccms.caab.model.OpaEntity>> captor =
          ArgumentCaptor.forClass(List.class);
      verify(assessmentService)
          .startAssessment(
              any(),
              eq(AssessmentRulebase.BILLING),
              any(),
              eq(user()),
              eq(false),
              any(),
              captor.capture());
      return captor.getValue();
    }

    @Test
    @DisplayName("Hands the copied answers to the assessment start, which builds and saves once")
    void handsTheCopiedAnswersToTheStart() {
      when(soaApiClient.getInvoiceData("555", "user1", "EXTERNAL"))
          .thenReturn(
              Mono.just(
                  new InvoiceDataResponse()
                      .opaResponse(List.of(entity("GLOBAL", "BILL_TYPE", "CLAIM")))));
      noDraftBill();

      billingService.copyBill(ebsCase(), "10", "555", new StatementOfAccountDisplay(), user());

      assertThat(copiedAnswersHandedToTheStart())
          .extracting(uk.gov.laa.ccms.caab.model.OpaEntity::getEntityName)
          .containsExactly("GLOBAL");

      verify(caabApiClient).createBill(any(), eq("user1"));
      verify(assessmentService, never()).deleteAssessments(any(), any(), any(), any());
      verify(assessmentService, never()).saveAssessment(any(), any());
    }

    @Test
    @DisplayName("Leaves the case's proceedings and opponents out of the copy")
    void dropsCaseSpecificEntities() {
      when(soaApiClient.getInvoiceData(any(), any(), any()))
          .thenReturn(
              Mono.just(
                  new InvoiceDataResponse()
                      .opaResponse(
                          List.of(
                              entity("GLOBAL", "BILL_TYPE", "CLAIM"),
                              entity("PROCEEDING", "PROCEEDING_ID", "P1"),
                              entity("OPPONENT_OTHER_PARTIES", "OPPONENT_ID", "O1")))));
      noDraftBill();

      billingService.copyBill(ebsCase(), "10", "555", new StatementOfAccountDisplay(), user());

      assertThat(copiedAnswersHandedToTheStart())
          .extracting(uk.gov.laa.ccms.caab.model.OpaEntity::getEntityName)
          .containsExactly("GLOBAL");
    }

    @Test
    @DisplayName("Carries a text-only answer through to the start")
    void carriesResponseTextThrough() {
      final OpaEntity textOnly =
          new OpaEntity()
              .entityName("GLOBAL")
              .instances(
                  List.of(
                      new OpaInstance()
                          .instanceLabel("GLOBAL-1")
                          .attributes(
                              List.of(
                                  new OpaAttribute()
                                      .attribute("BILL_NARRATIVE")
                                      .responseType("text")
                                      .responseText("Counsel attended a hearing")))));
      when(soaApiClient.getInvoiceData(any(), any(), any()))
          .thenReturn(Mono.just(new InvoiceDataResponse().opaResponse(List.of(textOnly))));
      noDraftBill();

      billingService.copyBill(ebsCase(), "10", "555", new StatementOfAccountDisplay(), user());

      assertThat(
              copiedAnswersHandedToTheStart().getFirst().getInstances().getFirst().getAttributes())
          .extracting(
              uk.gov.laa.ccms.caab.model.OpaAttribute::getAttribute,
              uk.gov.laa.ccms.caab.model.OpaAttribute::getResponseValue,
              uk.gov.laa.ccms.caab.model.OpaAttribute::getResponseText)
          .containsExactly(tuple("BILL_NARRATIVE", null, "Counsel attended a hearing"));
    }

    @Test
    @DisplayName("Still creates the draft when EBS holds no assessment data for the bill")
    void handlesEmptyInvoiceData() {
      when(soaApiClient.getInvoiceData(any(), any(), any()))
          .thenReturn(Mono.just(new InvoiceDataResponse()));
      noDraftBill();

      billingService.copyBill(ebsCase(), "10", "555", new StatementOfAccountDisplay(), user());

      verify(caabApiClient).createBill(any(), any());
    }

    @Test
    @DisplayName("Creates no draft bill when the assessment start fails")
    void createsNoDraftWhenTheStartFails() {
      when(soaApiClient.getInvoiceData(any(), any(), any()))
          .thenReturn(
              Mono.just(
                  new InvoiceDataResponse()
                      .opaResponse(List.of(entity("global", "BILL_TYPE", "CLAIM")))));
      when(clientService.getClient(any())).thenReturn(Mono.just(new ClientDetail()));
      doThrow(new CaabApplicationException("connector unreachable"))
          .when(assessmentService)
          .startAssessment(any(), any(), any(), any(), eq(false), any(), any());

      final StatementOfAccountDisplay statement = new StatementOfAccountDisplay();
      final ApplicationDetail ebsCase = ebsCase();
      final UserDetail user = user();

      assertThatThrownBy(() -> billingService.copyBill(ebsCase, "10", "555", statement, user))
          .isInstanceOf(CaabApplicationException.class);

      verify(caabApiClient, never()).createBill(any(), any());
    }

    @Test
    @DisplayName("Refuses to copy onto a case that already holds a draft bill")
    void refusesWhenADraftBillAlreadyExists() {
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.just(new Bills()));

      final StatementOfAccountDisplay statement = new StatementOfAccountDisplay();
      final ApplicationDetail ebsCase = ebsCase();
      final UserDetail user = user();

      assertThatThrownBy(() -> billingService.copyBill(ebsCase, "10", "555", statement, user))
          .isInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("already holds a draft bill");

      verify(assessmentService, never())
          .startAssessment(any(), any(), any(), any(), anyBoolean(), any(), any());
      verify(caabApiClient, never()).createBill(any(), any());
    }

    @Test
    @DisplayName("Aborts rather than starting anything when the draft lookup fails")
    void abortsWhenTheDraftLookupFails() {
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(Mono.error(new CaabApplicationException("draft store unreachable")));

      final StatementOfAccountDisplay statement = new StatementOfAccountDisplay();
      final ApplicationDetail ebsCase = ebsCase();
      final UserDetail user = user();

      assertThatThrownBy(() -> billingService.copyBill(ebsCase, "10", "555", statement, user))
          .isInstanceOf(CaabApplicationException.class);

      verify(assessmentService, never())
          .startAssessment(any(), any(), any(), any(), anyBoolean(), any(), any());
      verify(caabApiClient, never()).createBill(any(), any());
    }
  }

  @Nested
  @DisplayName("Submit bill")
  class SubmitBill {

    private UserDetail user() {
      return new UserDetail()
          .loginId("user1")
          .userType("EXTERNAL")
          .provider(new BaseProvider().id(10));
    }

    @Test
    @DisplayName("Maps the draft bill and assessment onto the invoice and submits it")
    void submitsDraftBill() {
      final Date sentToClient = new Date();
      final Date assessedOn = new Date();
      final Bills draft =
          new Bills()
              .lscCaseReferenceNumber(CASE_REF)
              .providerId("10")
              .typeOfBill("CLAIM")
              .supportingInfo("Info")
              .clientApproval(1)
              .dateSendToClient(sentToClient)
              .clientResponse("Agreed")
              .clientObjectionReason("None")
              .courtCode("C1")
              .courtAssessment(0)
              .courtAssessmentDate(assessedOn);
      draft.setId(7L);
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.just(draft));
      final AssessmentDetail assessment = new AssessmentDetail();
      when(soaApplicationMapper.mapAssessment(
              assessment, AssessmentRulebase.BILLING.getGoalAttributeName()))
          .thenReturn(List.of(new uk.gov.laa.ccms.soa.gateway.model.AssessmentResult()));
      when(soaApiClient.createInvoice(any(), eq("user1"), eq("EXTERNAL")))
          .thenReturn(Mono.just(new InvoiceResponse().invoiceReferenceId("INV-9")));
      when(caabApiClient.removeBill(eq(7L), eq("user1"))).thenReturn(Mono.empty());

      final String reference = billingService.submitBill(CASE_REF, "10", assessment, user());

      assertThat(reference).isEqualTo("INV-9");

      final ArgumentCaptor<InvoiceDetail> invoiceCaptor =
          ArgumentCaptor.forClass(InvoiceDetail.class);
      verify(soaApiClient).createInvoice(invoiceCaptor.capture(), eq("user1"), eq("EXTERNAL"));
      final uk.gov.laa.ccms.soa.gateway.model.BillDetail bill = invoiceCaptor.getValue().getBill();
      assertThat(bill.getCaseReferenceNumber()).isEqualTo(CASE_REF);
      // The provider firm is the logged-in user's own, as the legacy PUI takes it from the session.
      assertThat(bill.getProviderFirmId()).isEqualTo("10");
      assertThat(bill.getTypeOfBill()).isEqualTo("CLAIM");
      assertThat(bill.getSupportingInfo()).isEqualTo("Info");
      assertThat(bill.getDateSentToClient()).isEqualTo(sentToClient);
      assertThat(bill.getClientResponse()).isEqualTo("Agreed");
      assertThat(bill.getClientObjectionReason()).isEqualTo("None");
      assertThat(bill.getCourtCode()).isEqualTo("C1");
      assertThat(bill.getCourtAssessmentDate()).isEqualTo(assessedOn);
      assertThat(bill.getOpaResponse()).isNotNull();
      // The stored numeric flags become the booleans EBS expects.
      assertThat(bill.isClientApproval()).isTrue();
      assertThat(bill.isCourtAssessment()).isFalse();
      // A POA is never sent alongside a bill: EBS accepts exactly one of the two.
      assertThat(invoiceCaptor.getValue().getPoa()).isNull();

      // The submitted draft is removed, as the legacy post-submission cleanup does.
      verify(caabApiClient).removeBill(7L, "user1");
    }

    @Test
    @DisplayName("Leaves the draft in place when the submission fails")
    void keepsDraftWhenSubmissionFails() {
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(
              Mono.just(new Bills().id(7L).lscCaseReferenceNumber(CASE_REF).providerId("10")));
      when(soaApiClient.createInvoice(any(), any(), any()))
          .thenReturn(Mono.error(new RuntimeException("EBS is down")));

      assertThatThrownBy(
              () -> billingService.submitBill(CASE_REF, "10", new AssessmentDetail(), user()))
          .isInstanceOf(RuntimeException.class);

      verify(caabApiClient, never()).removeBill(any(), any());
    }

    @Test
    @DisplayName("Leaves an unanswered yes/no question unset rather than defaulting it to no")
    void leavesUnansweredFlagsUnset() {
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(Mono.just(new Bills().lscCaseReferenceNumber(CASE_REF).providerId("10")));
      when(soaApiClient.createInvoice(any(), any(), any()))
          .thenReturn(Mono.just(new InvoiceResponse().invoiceReferenceId("INV-9")));

      billingService.submitBill(CASE_REF, "10", new AssessmentDetail(), user());

      final ArgumentCaptor<InvoiceDetail> invoiceCaptor =
          ArgumentCaptor.forClass(InvoiceDetail.class);
      verify(soaApiClient).createInvoice(invoiceCaptor.capture(), any(), any());
      assertThat(invoiceCaptor.getValue().getBill().isClientApproval()).isNull();
      assertThat(invoiceCaptor.getValue().getBill().isCourtAssessment()).isNull();
    }

    @Test
    @DisplayName("Deletes the provider's draft bill by id")
    void deletesDraftBill() {
      when(caabApiClient.getBill(CASE_REF, "10"))
          .thenReturn(Mono.just(new Bills().id(7L).lscCaseReferenceNumber(CASE_REF)));
      when(caabApiClient.removeBill(eq(7L), eq("user1"))).thenReturn(Mono.empty());

      billingService.deleteDraftBill(CASE_REF, "10", user());

      verify(caabApiClient).removeBill(7L, "user1");
    }

    @Test
    @DisplayName("Deleting is a no-op when the provider has no draft bill")
    void deleteIsNoOpWithoutADraft() {
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.empty());

      billingService.deleteDraftBill(CASE_REF, "10", user());

      verify(caabApiClient, never()).removeBill(any(), any());
    }

    @Test
    @DisplayName("Throws when there is no draft bill to submit")
    void throwsWhenNoDraftBill() {
      when(caabApiClient.getBill(CASE_REF, "10")).thenReturn(Mono.empty());

      assertThatThrownBy(
              () -> billingService.submitBill(CASE_REF, "10", new AssessmentDetail(), user()))
          .isInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("No draft bill to submit");

      verifyNoInteractions(soaApiClient);
    }
  }

  @Nested
  @DisplayName("Submit payment on account")
  class SubmitPaymentOnAccount {

    private UserDetail user() {
      return new UserDetail()
          .loginId("user1")
          .userType("EXTERNAL")
          .provider(new BaseProvider().id(10));
    }

    @Test
    @DisplayName("Maps the draft and assessment onto the invoice, submits it and deletes the draft")
    void submitsAndDeletesDraft() {
      final PaymentOnAccountDetail draft =
          new PaymentOnAccountDetail()
              .id(5)
              .lscCaseReference(CASE_REF)
              .providerId("10")
              .reason("Reason")
              .courtType("CT")
              .actualNetCost(new BigDecimal("100"))
              .vatRate("1")
              .notes("Notes");
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(Mono.just(new PaymentOnAccountDetails().addContentItem(draft)));
      when(lookupService.getTaxRates())
          .thenReturn(
              Mono.just(
                  new TaxRateLookupDetail()
                      .addContentItem(new TaxRateLookupValueDetail().code("1").taxRate("20"))));
      final AssessmentDetail assessment = new AssessmentDetail();
      when(soaApplicationMapper.mapAssessment(
              assessment, AssessmentRulebase.POA.getGoalAttributeName()))
          .thenReturn(List.of(new uk.gov.laa.ccms.soa.gateway.model.AssessmentResult()));
      when(soaApiClient.createInvoice(any(), eq("user1"), eq("EXTERNAL")))
          .thenReturn(Mono.just(new InvoiceResponse().invoiceReferenceId("INV-1")));
      when(caabApiClient.removePaymentOnAccount(eq(5L), eq("user1"))).thenReturn(Mono.empty());

      final String reference =
          billingService.submitPaymentOnAccount(CASE_REF, "10", assessment, user());

      assertThat(reference).isEqualTo("INV-1");

      final ArgumentCaptor<InvoiceDetail> invoiceCaptor =
          ArgumentCaptor.forClass(InvoiceDetail.class);
      verify(soaApiClient).createInvoice(invoiceCaptor.capture(), eq("user1"), eq("EXTERNAL"));
      final uk.gov.laa.ccms.soa.gateway.model.PaymentOnAccountDetail poa =
          invoiceCaptor.getValue().getPoa();
      assertThat(poa.getProviderId()).isEqualTo("10");
      assertThat(poa.getCaseReferenceNumber()).isEqualTo(CASE_REF);
      assertThat(poa.getReason()).isEqualTo("Reason");
      assertThat(poa.getCourtType()).isEqualTo("CT");
      assertThat(poa.getActualNetCost()).isEqualByComparingTo("100");
      assertThat(poa.getVatRate()).isEqualTo("1");
      assertThat(poa.getNotes()).isEqualTo("Notes");
      // 100 net grossed up by the 20% VAT the rate code resolves to.
      assertThat(poa.getActualTotalCost()).isEqualByComparingTo("120.00");
      // The legacy PUI never populates the calculated net cost, so it is left unset.
      assertThat(poa.getCalculatedNetCost()).isNull();
      assertThat(poa.getOpaResponse()).isNotNull();

      // The submitted draft is removed.
      verify(caabApiClient).removePaymentOnAccount(5L, "user1");
    }

    @Test
    @DisplayName("Throws when there is no draft payment on account to submit")
    void throwsWhenNoDraft() {
      when(caabApiClient.getPaymentsOnAccount(CASE_REF, "10"))
          .thenReturn(Mono.just(new PaymentOnAccountDetails()));

      assertThatThrownBy(
              () ->
                  billingService.submitPaymentOnAccount(
                      CASE_REF, "10", new AssessmentDetail(), user()))
          .isInstanceOf(CaabApplicationException.class);

      verifyNoInteractions(soaApiClient);
    }
  }
}
