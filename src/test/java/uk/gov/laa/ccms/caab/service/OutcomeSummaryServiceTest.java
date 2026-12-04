package uk.gov.laa.ccms.caab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RECOVERY_ASSET;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RECOVERY_LAND;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.mapper.LiablePartiesDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.context.LiablePartiesMappingContext;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.LiablePartyDetail;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.RecoveryDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.TimeRecoveryDetail;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Row;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Section;
import uk.gov.laa.ccms.caab.util.DateUtils;
import uk.gov.laa.ccms.caab.util.ProceedingOutcomeUtils;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupValueDetail;

@ExtendWith(MockitoExtension.class)
class OutcomeSummaryServiceTest {
  @Mock private LookupService lookup;
  @Mock private CaabApiClient client;

  @Mock(answer = Answers.CALLS_REAL_METHODS)
  private LiablePartiesDisplayMapper mapper;

  private OutcomeSummaryService service;
  private final ApplicationDetail currentCase = new ApplicationDetail().caseReferenceNumber("case");

  @BeforeEach
  void setup() {
    service = new OutcomeSummaryService(lookup, client, mapper);
  }

  @Test
  void resolvesSharedRecoveryCodeUsingLegacyAwardSpecificDescriptions() {
    when(lookup.getCommonValues(COMMON_VALUE_RECOVERY_LAND))
        .thenReturn(
            Mono.just(
                new CommonLookupDetail()
                    .content(
                        List.of(
                            new CommonLookupValueDetail()
                                .code("LOST")
                                .description("Not Awarded")))));
    when(lookup.getCommonValues(COMMON_VALUE_RECOVERY_ASSET))
        .thenReturn(
            Mono.just(
                new CommonLookupDetail()
                    .content(
                        List.of(
                            new CommonLookupValueDetail()
                                .code("LOST")
                                .description("Awarded to Opponent")))));

    final var summary =
        build(
            new CaseOutcomeDetail()
                .landAwards(List.of(new LandAwardDetail().recovery("LOST")))
                .otherAssetAwards(List.of(new OtherAssetAwardDetail().recovery("LOST"))));

    assertThat(
            rows(summary).stream().filter(row -> row.labelKey().equals(key("recovery"))).toList())
        .containsExactly(
            new Row(key("recovery"), "Not Awarded"),
            new Row(key("recovery"), "Awarded to Opponent"));
  }

  @Test
  void resolvesInCaseOrderWithoutRestoringClearedOrIncompleteLocalOutcomesOrMutatingCase() {
    lookups();
    final var originals = List.of(complete("a"), complete("b"), complete("c"), complete("d"));
    currentCase.setProceedings(
        originals.stream()
            .map(
                o ->
                    new ProceedingDetail()
                        .proceedingCaseId(o.getProceedingCaseId())
                        .proceedingType(value(o.getProceedingCaseId()))
                        .description(o.getProceedingCaseId())
                        .outcome(o))
            .toList());
    final var local = complete("a").resultInfo("Local A");
    final var cleared = new ProceedingOutcomeDetail().proceedingCaseId("b");
    final var incomplete = complete("d").widerBenefits(null);
    final var draft =
        new CaseOutcomeDetail()
            .proceedingOutcomes(List.of(complete("orphan"), incomplete, cleared, local));

    final var summary = build(draft);
    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("proceeding"), key("proceeding"), key("costs"), key("legalHelp"));
    assertThat(summary.sections().getFirst().rows())
        .extracting(Row::labelKey)
        .containsExactly(
            key("proceedingType"),
            key("matterType"),
            key("description"),
            key("dateOfFinalWork"),
            key("stageEnd"),
            key("resolutionMethod"),
            key("result"),
            key("resultInfo"),
            key("alternativeResolution"),
            key("adrInfo"),
            key("court"),
            key("courtCaseNumber"),
            key("widerBenefits"));
    assertThat(summary.sections().getFirst().rows())
        .contains(new Row(key("resultInfo"), "Local A"));
    assertThat(summary.sections().get(1).rows()).contains(new Row(key("description"), "c"));
    assertThat(currentCase.getProceedings())
        .extracting(ProceedingDetail::getOutcome)
        .containsExactlyElementsOf(originals);
    assertThat(draft.getProceedingOutcomes()).hasSize(4);
    verify(lookup).getCommonValues("XXCCMS_METHOD_OF_RES");
    verifyNoInteractions(client);
  }

  @ParameterizedTest
  @MethodSource("optionalProceedingMetadata")
  void optionalMetadataDoesNotPreventCompleteProceedingSummary(
      StringDisplayValue metadata, String expected) {
    lookups();
    final var outcome = complete("p");
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail()
                .proceedingCaseId("p")
                .proceedingType(metadata)
                .matterType(metadata)
                .description("Complete proceeding")));

    final var summary = build(new CaseOutcomeDetail().proceedingOutcomes(List.of(outcome)));

    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("proceeding"), key("costs"), key("legalHelp"));
    assertThat(summary.sections().getFirst().rows())
        .contains(
            new Row(key("proceedingType"), expected),
            new Row(key("matterType"), expected),
            new Row(key("description"), "Complete proceeding"),
            new Row(key("dateOfFinalWork"), "01/02/2026"),
            new Row(key("stageEnd"), "Description stage"),
            new Row(key("result"), "Description result"));
  }

  static Stream<Arguments> optionalProceedingMetadata() {
    return Stream.of(
        Arguments.of(null, ""),
        Arguments.of(new StringDisplayValue(), ""),
        Arguments.of(new StringDisplayValue().id("CODE"), "CODE"),
        Arguments.of(new StringDisplayValue().displayValue("Description"), "Description"),
        Arguments.of(
            new StringDisplayValue().id("CODE").displayValue("Description"), "Description"),
        Arguments.of(new StringDisplayValue().id("CODE").displayValue(""), ""));
  }

  @ParameterizedTest
  @MethodSource("incompleteOutcomes")
  void allLegacyCompletenessFieldsAreRequired(Consumer<ProceedingOutcomeDetail> makeIncomplete) {
    final var outcome = complete("p");
    assertThat(ProceedingOutcomeUtils.isComplete(outcome)).isTrue();
    makeIncomplete.accept(outcome);
    assertThat(ProceedingOutcomeUtils.isComplete(outcome)).isFalse();
    currentCase.setProceedings(
        List.of(new ProceedingDetail().proceedingCaseId("p").outcome(complete("p"))));
    assertThat(build(new CaseOutcomeDetail().proceedingOutcomes(List.of(outcome))).sections())
        .extracting(Section::titleKey)
        .containsExactly(key("costs"), key("legalHelp"));
    verifyNoInteractions(lookup, client);
  }

  static Stream<Consumer<ProceedingOutcomeDetail>> incompleteOutcomes() {
    return Stream.of(
        o -> o.setDateOfFinalWork(null),
        o -> o.setDateOfFinalWork(new Date(0)),
        o -> o.setStageEnd(null),
        o -> o.setStageEnd(new StringDisplayValue().id("")),
        o -> o.setResult(null),
        o -> o.setResult(new StringDisplayValue().id("")),
        o -> o.setResolutionMethod(""),
        o -> o.setAlternativeResolution(null),
        o -> o.setWiderBenefits(""));
  }

  @Test
  void preservesAwardTypeOrderAndStoredListOrderWithEveryFieldAndCalculatedTotals() {
    lookups();
    final var cost =
        new CostAwardDetail()
            .awardType("COST")
            .preCertificateLscCost(new BigDecimal("10.10"))
            .preCertificateOtherCost(new BigDecimal("20.20"))
            .certificateCostLsc(new BigDecimal("30.30"))
            .certificateCostMarket(new BigDecimal("40.40"))
            .awardAmount(new BigDecimal("99999"))
            .courtAssessmentStatus("CODE")
            .awardedBy("CODE")
            .dateOfOrder(DateUtils.convertToDate("12/02/2026"))
            .interestAwardedRate(new BigDecimal("3"))
            .otherDetails("Cost details");
    final var financial =
        new FinancialAwardDetail()
            .awardType("DAMAGE")
            .description("First")
            .awardAmount(new BigDecimal("100"))
            .interimAward("CODE")
            .awardedBy("CODE")
            .recovery(
                new RecoveryDetail()
                    .awardAmount(new BigDecimal("80"))
                    .solicitorRecoveryAmount(new BigDecimal("10"))
                    .solicitorRecoveryDate(DateUtils.convertToDate("04/02/2026"))
                    .solicitorAmountPaidToLsc(new BigDecimal("1"))
                    .courtRecoveryAmount(new BigDecimal("20"))
                    .courtRecoveryDate(DateUtils.convertToDate("05/02/2026"))
                    .courtAmountPaidToLsc(new BigDecimal("2"))
                    .clientRecoveryAmount(new BigDecimal("30"))
                    .clientRecoveryDate(DateUtils.convertToDate("06/02/2026"))
                    .clientAmountPaidToLsc(new BigDecimal("3"))
                    .offerDetails("Offer")
                    .leaveOfCourtRequiredInd(false));
    final var land =
        new LandAwardDetail()
            .awardType("LAND")
            .description("Land award description")
            .valuationAmount(new BigDecimal("1000"))
            .mortgageAmountDue(new BigDecimal("250"))
            .equity(new BigDecimal("99999"))
            .disputedPercentage(new BigDecimal("25.50"))
            .awardedPercentage(BigDecimal.ZERO)
            .recovery("CODE")
            .valuationCriteria("CODE")
            .landChargeRegistration("CODE")
            .recoveryOfAwardTimeRelated(false)
            .timeRecovery(
                new TimeRecoveryDetail()
                    .awardAmount(new BigDecimal("123"))
                    .description("Time recovery description")
                    .triggeringEvent("Event")
                    .effectiveDate(DateUtils.convertToDate("03/04/2026")));
    final var asset =
        new OtherAssetAwardDetail()
            .awardType("ASSET")
            .recovery("CODE")
            .disputedPercentage(new BigDecimal("50"))
            .disputedAmount(new BigDecimal("100"))
            .awardedPercentage(new BigDecimal("40"))
            .awardedAmount(new BigDecimal("80"))
            .recoveredPercentage(new BigDecimal("10"))
            .recoveredAmount(new BigDecimal("20"));
    final var summary =
        build(
            new CaseOutcomeDetail()
                .costAwards(List.of(cost))
                .financialAwards(
                    List.of(financial, new FinancialAwardDetail().description("Second")))
                .landAwards(List.of(land))
                .otherAssetAwards(List.of(asset))
                .preCertificateCosts(new BigDecimal("12.34"))
                .legalCosts(new BigDecimal("56.78"))
                .officeCode("office")
                .uniqueFileNo("file"));
    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(
            key("costAward"),
            key("preCertificateCostsAwarded"),
            key("certificateCostsAwarded"),
            key("interest"),
            key("financialAward"),
            key("recovery"),
            key("recovery"),
            key("recovery"),
            key("financialAward"),
            key("landAward"),
            key("timeRecovery"),
            key("awardBecomesEffectiveOn"),
            key("otherAssetAward"),
            key("awardAndRecovery"),
            key("otherAssetAward"),
            key("costs"),
            key("legalHelp"));
    assertThat(rows(summary))
        .contains(
            new Row(key("dateOfOrder"), "12/02/2026"),
            new Row(key("totalPreCertificateCosts"), "\u00a330.30"),
            new Row(key("totalCertificateCosts"), "\u00a370.70"),
            new Row(key("totalCosts"), "\u00a3101.00"),
            new Row(key("totalRecovered"), "\u00a360.00"),
            new Row(key("awardValue"), "\u00a3100.00"),
            new Row(key("unrecoveredAmount"), "\u00a340.00"),
            new Row(key("leaveOfCourt"), "No"),
            new Row(key("interestRate"), "3%"),
            new Row(key("disputedPercentage"), "25.50%"),
            new Row(key("awardedPercentage"), "0%"),
            new Row(key("equity"), "\u00a3750.00"),
            new Row(key("awardValue"), "\u00a31,000.00"),
            new Row(key("awardDescription"), "Land award description"),
            new Row(key("effectiveDate"), "03/04/2026"),
            new Row(key("preCertificateCosts"), "\u00a312.34"),
            new Row(key("legalCosts"), "\u00a356.78"),
            new Row(key("officeCode"), "office"),
            new Row(key("uniqueFileNo"), "file"),
            new Row(key("recovery"), "Description XXCCMS_RECOVERY_LAND"),
            new Row(key("recovery"), "Description XXCCMS_RECOVERY_ASSET"));
    assertThat(summary.sections().get(12).rows())
        .extracting(Row::labelKey)
        .containsExactly(
            key("dateOfOrder"),
            key("assetDescription"),
            key("valuationAmount"),
            key("validationCriteria"),
            key("validationDate"));
    assertThat(summary.sections().get(14).rows())
        .extracting(Row::labelKey)
        .containsExactly(
            key("awardedBy"),
            key("recovery"),
            key("noRecoveryDetails"),
            key("statutoryChargeExemptReason"),
            key("recoveryOfAwardTimeRelated"));
    assertThat(summary.sections().get(6).columns())
        .containsExactly(key("recovery"), key("amount"), key("dateReceived"), key("paidToLaa"));
    assertThat(summary.sections().get(6).rows())
        .containsExactly(
            new Row(key("solicitor"), "\u00a310.00", List.of("04/02/2026", "\u00a31.00")),
            new Row(key("court"), "\u00a320.00", List.of("05/02/2026", "\u00a32.00")),
            new Row(key("client"), "\u00a330.00", List.of("06/02/2026", "\u00a33.00")));
    assertThat(summary.sections().get(13).columns())
        .containsExactly(key("awardAndRecovery"), key("percent"), key("amount"));
    assertThat(summary.sections().get(13).rows())
        .containsExactly(
            new Row(key("disputed"), "50%", List.of("\u00a3100.00")),
            new Row(key("awarded"), "40%", List.of("\u00a380.00")),
            new Row(key("recovered"), "10%", List.of("\u00a320.00")));
    assertThat(rows(summary))
        .filteredOn(r -> r.labelKey().equals(key("offerDetails")))
        .extracting(Row::value)
        .containsExactly("Offer");
    assertThat(rows(summary)).extracting(Row::value).doesNotContain("\u00a399,999.00");
    verify(lookup).getCommonValues("XXCCMS_AWARDED_BY");
    assertThat(cost.getAwardAmount()).isEqualByComparingTo("99999");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"1", "2000"})
  void recoveryUsesParentFinancialAmountAndCalculatedCostTotalWithoutMutatingStoredAmounts(
      String cachedAmount) {
    final BigDecimal storedAmount =
        cachedAmount == null || cachedAmount.isEmpty() ? null : new BigDecimal(cachedAmount);
    final var recovery =
        new RecoveryDetail()
            .awardAmount(storedAmount)
            .solicitorRecoveryAmount(BigDecimal.TEN)
            .courtRecoveryAmount(new BigDecimal("20"))
            .clientRecoveryAmount(new BigDecimal("30"));
    final var financial =
        new FinancialAwardDetail().awardAmount(new BigDecimal("1000")).recovery(recovery);
    final var cost =
        new CostAwardDetail()
            .awardAmount(new BigDecimal("99999"))
            .preCertificateLscCost(new BigDecimal("100"))
            .preCertificateOtherCost(new BigDecimal("200"))
            .certificateCostLsc(new BigDecimal("700"))
            .certificateCostMarket(null)
            .recovery(recovery);

    final var summary =
        build(
            new CaseOutcomeDetail().costAwards(List.of(cost)).financialAwards(List.of(financial)));

    assertThat(rows(summary))
        .filteredOn(r -> r.labelKey().equals(key("awardValue")))
        .extracting(Row::value)
        .containsExactly("\u00a31,000.00", "\u00a31,000.00");
    assertThat(rows(summary))
        .filteredOn(r -> r.labelKey().equals(key("unrecoveredAmount")))
        .extracting(Row::value)
        .containsExactly("\u00a3940.00", "\u00a3940.00");
    assertThat(recovery.getAwardAmount()).isEqualTo(storedAmount);
    assertThat(cost.getAwardAmount()).isEqualByComparingTo("99999");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void timeRecoveryUsesParentLandAndAssetMetadataWithoutMutatingRecovery(boolean staleMetadata) {
    final var recovery =
        new TimeRecoveryDetail()
            .description(staleMetadata ? "Stale description" : null)
            .awardAmount(staleMetadata ? BigDecimal.ONE : null)
            .triggeringEvent("Event")
            .effectiveDate(DateUtils.convertToDate("03/04/2026"))
            .timeRelatedRecoveryDetails("Recovery details");
    final var land =
        new LandAwardDetail()
            .awardType("LAND")
            .description("Land")
            .valuationAmount(new BigDecimal("1000"))
            .awardAmount(new BigDecimal("99999"))
            .timeRecovery(recovery);
    final var asset =
        new OtherAssetAwardDetail()
            .awardType("ASSET")
            .description("Asset")
            .valuationAmount(new BigDecimal("2000"))
            .awardAmount(new BigDecimal("99999"))
            .timeRecovery(recovery);

    final var summary =
        build(new CaseOutcomeDetail().landAwards(List.of(land)).otherAssetAwards(List.of(asset)));

    assertThat(summary.sections())
        .filteredOn(s -> s.titleKey().equals(key("timeRecovery")))
        .extracting(Section::rows)
        .containsExactly(
            List.of(
                new Row(key("awardType"), "LAND"),
                new Row(key("awardDescription"), "Land"),
                new Row(key("awardValue"), "\u00a31,000.00")),
            List.of(
                new Row(key("awardType"), "ASSET"),
                new Row(key("awardDescription"), "Asset"),
                new Row(key("awardValue"), "\u00a32,000.00")));
    assertThat(summary.sections())
        .filteredOn(s -> s.titleKey().equals(key("awardBecomesEffectiveOn")))
        .allSatisfy(
            s ->
                assertThat(s.rows())
                    .containsExactly(
                        new Row(key("triggeringEvent"), "Event"),
                        new Row(key("effectiveDate"), "03/04/2026"),
                        new Row(key("timeRelatedRecoveryDetails"), "Recovery details")));
    assertThat(recovery.getDescription()).isEqualTo(staleMetadata ? "Stale description" : null);
    assertThat(recovery.getAwardAmount()).isEqualTo(staleMetadata ? BigDecimal.ONE : null);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void costAndFinancialRecoveriesShowEachFieldOnceWithOfferDetailsBeforeOfferedAmount(
      boolean costAward) {
    final var recovery =
        new RecoveryDetail().offerDetails("Recovery offer details").offeredAmount(BigDecimal.TEN);
    final var outcome =
        costAward
            ? new CaseOutcomeDetail().costAwards(List.of(new CostAwardDetail().recovery(recovery)))
            : new CaseOutcomeDetail()
                .financialAwards(List.of(new FinancialAwardDetail().recovery(recovery)));
    final var summary = build(outcome);
    assertThat(
            summary.sections().stream()
                .filter(s -> s.titleKey().equals(key("recovery")))
                .flatMap(s -> s.rows().stream())
                .toList())
        .extracting(Row::labelKey)
        .containsExactly(
            key("awardType"),
            key("awardDescription"),
            key("awardValue"),
            key("solicitor"),
            key("court"),
            key("client"),
            key("totalRecovered"),
            key("unrecoveredAmount"),
            key("leaveOfCourt"),
            key("offerDetails"),
            key("offeredAmount"));
    assertThat(rows(summary))
        .filteredOn(r -> r.value().equals("Recovery offer details"))
        .hasSize(1);
    for (final var section : summary.sections()) {
      assertThat(section.rows()).extracting(Row::labelKey).doesNotHaveDuplicates();
    }
  }

  @Test
  void absentPercentagesStayBlankAndZeroPercentagesKeepTheirUnit() {
    final var summary =
        build(
            new CaseOutcomeDetail()
                .costAwards(List.of(new CostAwardDetail().interestAwardedRate(BigDecimal.ZERO)))
                .landAwards(
                    List.of(new LandAwardDetail().disputedPercentage(null).awardedPercentage(null)))
                .otherAssetAwards(
                    List.of(
                        new OtherAssetAwardDetail()
                            .awardedPercentage(BigDecimal.ZERO)
                            .recoveredAmount(BigDecimal.ZERO))));
    assertThat(rows(summary))
        .contains(
            new Row(key("interestRate"), "0%"),
            new Row(key("disputedPercentage"), ""),
            new Row(key("awardedPercentage"), ""),
            new Row(key("disputed"), "", List.of("")),
            new Row(key("awarded"), "0%", List.of("")),
            new Row(key("recovered"), "", List.of("\u00a30.00")));
    assertThat(rows(summary)).extracting(Row::value).doesNotContain("%", "null%");
  }

  @Test
  void partiesFollowAssociationOrderUseFullOrganisationNameAndCompactAddress() {
    final var award =
        new FinancialAwardDetail()
            .id(1)
            .awardType("DAMAGE")
            .liableParties(
                List.of(
                    new LiablePartyDetail().opponentId(2),
                    new LiablePartyDetail().id(3).opponentId(3),
                    new LiablePartyDetail().opponentId(1)));
    final var organisation =
        new OpponentDetail()
            .id(2)
            .ebsId("200")
            .type("Organisation")
            .organisationName("Actual organisation")
            .contactNameRole("Not the organisation name")
            .relationshipToCase("REL")
            .address(new AddressDetail().addressLine1("First line").postcode("AB1 2CD"));
    final var person =
        new OpponentDetail()
            .id(1)
            .ebsId("100")
            .type("Individual")
            .title("MR")
            .firstName("First")
            .middleNames("Omitted")
            .surname("Last")
            .relationshipToCase("REL");
    when(lookup.getLiablePartiesMappingContext())
        .thenReturn(
            Mono.just(
                LiablePartiesMappingContext.builder()
                    .contactTitle(
                        new CommonLookupDetail()
                            .content(
                                List.of(
                                    new CommonLookupValueDetail().code("MR").description("Mr"))))
                    .organisationRelationshipsToCase(
                        new RelationshipToCaseLookupDetail()
                            .content(
                                List.of(
                                    new RelationshipToCaseLookupValueDetail()
                                        .code("REL")
                                        .description("Org relationship"))))
                    .individualRelationshipsToCase(
                        new RelationshipToCaseLookupDetail()
                            .content(
                                List.of(
                                    new RelationshipToCaseLookupValueDetail()
                                        .code("REL")
                                        .description("Person relationship"))))
                    .build()));
    when(client.getAwardLiableParties(42, "DAMAGE", 1))
        .thenReturn(Mono.just(List.of(person, organisation)));
    final var summary = build(new CaseOutcomeDetail().id(42).financialAwards(List.of(award)));
    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(
            key("financialAward"),
            key("liableParty"),
            key("liableParty"),
            key("liableParty"),
            key("costs"),
            key("legalHelp"));
    assertThat(summary.sections().get(1).rows())
        .containsExactly(
            new Row(key("partyName"), "Actual organisation"),
            new Row(key("partyAddress"), "First line AB1 2CD"),
            new Row(key("partyType"), "Organisation"),
            new Row(key("relationshipToCase"), "Org relationship"));
    assertThat(summary.sections().get(2).rows())
        .containsExactly(new Row("case.liableParties.partyDetailsUnavailable", ""));
    assertThat(summary.sections().get(3).rows())
        .contains(new Row(key("partyName"), "Mr First Last"));
  }

  @Test
  void missingPartyRemainsVisibleWithoutFailingTheSummary() {
    when(lookup.getLiablePartiesMappingContext())
        .thenReturn(Mono.just(LiablePartiesMappingContext.builder().build()));
    when(client.getAwardLiableParties(42, "LAND", 1)).thenReturn(Mono.just(List.of()));
    final var summary =
        build(
            new CaseOutcomeDetail()
                .id(42)
                .landAwards(
                    List.of(
                        new LandAwardDetail()
                            .id(1)
                            .awardType("LAND")
                            .liableParties(List.of(new LiablePartyDetail().id(7).opponentId(2))))));
    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("landAward"), key("liableParty"), key("costs"), key("legalHelp"));
    assertThat(summary.sections().get(1).rows())
        .containsExactly(new Row("case.liableParties.partyDetailsUnavailable", ""));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void partyListRetrievalFailureIsNotReplacedWithUnavailableEntries(boolean emptyResponse) {
    when(lookup.getLiablePartiesMappingContext())
        .thenReturn(Mono.just(LiablePartiesMappingContext.builder().build()));
    when(client.getAwardLiableParties(42, "LAND", 1))
        .thenReturn(
            emptyResponse
                ? Mono.empty()
                : Mono.error(new IllegalStateException("Party service unavailable")));
    assertThatIllegalStateException()
        .isThrownBy(
            () ->
                build(
                    new CaseOutcomeDetail()
                        .id(42)
                        .landAwards(
                            List.of(
                                new LandAwardDetail()
                                    .id(1)
                                    .awardType("LAND")
                                    .liableParties(
                                        List.of(new LiablePartyDetail().opponentId(2)))))))
        .withMessage(
            emptyResponse ? "Outcome parties could not be retrieved" : "Party service unavailable");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "Not Available"})
  void organisationSummaryKeepsLegacyDisplayNameRatherThanSubstitutingContact(String name) {
    final var organisation =
        new OpponentDetail()
            .id(2)
            .type("Organisation")
            .organisationName(name)
            .contactNameRole("Contact, not organisation");
    when(lookup.getLiablePartiesMappingContext())
        .thenReturn(
            Mono.just(
                LiablePartiesMappingContext.builder()
                    .contactTitle(new CommonLookupDetail().content(List.of()))
                    .organisationRelationshipsToCase(
                        new RelationshipToCaseLookupDetail().content(List.of()))
                    .individualRelationshipsToCase(
                        new RelationshipToCaseLookupDetail().content(List.of()))
                    .build()));
    when(client.getAwardLiableParties(42, "DAMAGE", 1))
        .thenReturn(Mono.just(List.of(organisation)));

    final var summary =
        build(
            new CaseOutcomeDetail()
                .id(42)
                .financialAwards(
                    List.of(
                        new FinancialAwardDetail()
                            .id(1)
                            .awardType("DAMAGE")
                            .liableParties(List.of(new LiablePartyDetail().opponentId(2))))));

    assertThat(rows(summary))
        .filteredOn(r -> r.labelKey().equals(key("partyName")))
        .containsExactly(new Row(key("partyName"), name == null ? "" : name));
  }

  @Test
  void falseAndDependentDischargeDetailsAreRecordedAndBlankOutcomeHasNoDischarge() {
    assertThat(build(new CaseOutcomeDetail()).discharge()).isNull();
    final var summary =
        build(
            new CaseOutcomeDetail()
                .dischargeCaseInd(false)
                .clientContinueInd(false)
                .otherDetails("Kept"));
    assertThat(summary.discharge().rows())
        .containsExactly(
            new Row(key("dischargeCase"), "No"),
            new Row(key("dischargeReason"), ""),
            new Row(key("clientContinuing"), "No"),
            new Row(key("dischargeOtherDetails"), "Kept"));
    assertThat(build(new CaseOutcomeDetail().otherDetails("Only details")).discharge()).isNotNull();
    verifyNoInteractions(client);
  }

  @Test
  void lookupFailureIsNotTreatedAsAnEmptyLookup() {
    when(lookup.getCommonValues("XXCCMS_INTERIM_AWARD")).thenReturn(Mono.empty());
    assertThatIllegalStateException()
        .isThrownBy(
            () ->
                build(
                    new CaseOutcomeDetail()
                        .financialAwards(List.of(new FinancialAwardDetail().interimAward("CODE")))))
        .withMessageContaining("lookup could not be retrieved");
  }

  @Test
  void caseOutcomeSummaryUsesEbsOutcomeAndResolvesPartiesByEbsIdWithoutCaabApi() {
    when(lookup.getLiablePartiesMappingContext())
        .thenReturn(
            Mono.just(
                LiablePartiesMappingContext.builder()
                    .contactTitle(new CommonLookupDetail().content(List.of()))
                    .organisationRelationshipsToCase(
                        new RelationshipToCaseLookupDetail().content(List.of()))
                    .individualRelationshipsToCase(
                        new RelationshipToCaseLookupDetail().content(List.of()))
                    .build()));
    final var opponent =
        new OpponentDetail().id(5).ebsId("200").type("Organisation").organisationName("EBS party");
    currentCase
        .opponents(List.of(new OpponentDetail().id(200).ebsId("999"), opponent))
        .caseOutcome(
            new CaseOutcomeDetail()
                .clientContinueInd(false)
                .financialAwards(
                    List.of(
                        new FinancialAwardDetail()
                            .awardType("DAMAGE")
                            .liableParties(
                                List.of(
                                    new LiablePartyDetail().opponentId(200),
                                    new LiablePartyDetail().opponentId(404))))));

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.caseReference()).isEqualTo("case");
    assertThat(summary.providerId()).isEqualTo(7);
    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(
            key("financialAward"),
            key("liableParty"),
            key("liableParty"),
            key("costs"),
            key("legalHelp"));
    assertThat(summary.sections().get(1).rows()).contains(new Row(key("partyName"), "EBS party"));
    assertThat(summary.sections().get(2).rows())
        .containsExactly(new Row("case.liableParties.partyDetailsUnavailable", ""));
    assertThat(summary.discharge().rows()).contains(new Row(key("clientContinuing"), "No"));
    verifyNoInteractions(client);
  }

  @Test
  void caseOutcomeDischargeOmitsUnansweredDischargeCaseButKeepsOtherDetails() {
    currentCase.caseOutcome(
        new CaseOutcomeDetail().clientContinueInd(true).otherDetails("Submitted details"));

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.discharge().rows())
        .containsExactly(
            new Row(key("dischargeReason"), ""),
            new Row(key("clientContinuing"), "Yes"),
            new Row(key("dischargeOtherDetails"), "Submitted details"));
    assertThat(build(new CaseOutcomeDetail().otherDetails("Draft details")).discharge().rows())
        .contains(new Row(key("dischargeCase"), ""));
  }

  @Test
  void absentCaseOutcomeStillShowsCompleteEbsProceedingOutcomesAsInLegacy() {
    lookups();
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail()
                .proceedingCaseId("a")
                .proceedingType(value("a"))
                .outcome(complete("a"))));

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("proceeding"), key("costs"), key("legalHelp"));
    assertThat(summary.discharge()).isNull();
  }

  @Test
  void unrecognisedEbsCodesShowOnViewOutcomeButNotInRecordOutcomeSummary() {
    lookups();
    final var unrecognised =
        complete("a")
            .stageEnd(new StringDisplayValue().id("SE"))
            .result(new StringDisplayValue().id("RES"));
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail()
                .proceedingCaseId("a")
                .proceedingType(value("a"))
                .outcome(unrecognised)));

    assertThat(rows(service.buildCaseOutcomeSummary(currentCase, 7)))
        .contains(new Row(key("stageEnd"), "SE"), new Row(key("result"), "RES"));
    assertThat(build(new CaseOutcomeDetail()).sections())
        .extracting(Section::titleKey)
        .doesNotContain(key("proceeding"));
    assertThat(build(new CaseOutcomeDetail().proceedingOutcomes(List.of(unrecognised))).sections())
        .extracting(Section::titleKey)
        .contains(key("proceeding"));
  }

  @Test
  void ebsOutcomeWithoutWiderBenefitsShowsOnViewOutcomeButNotInRecordOutcomeSummary() {
    lookups();
    final var withoutWiderBenefits =
        complete("a").widerBenefits(null).courtCode("Not Available").courtName("Not Available");
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail()
                .proceedingCaseId("a")
                .proceedingType(value("a"))
                .outcome(withoutWiderBenefits)));

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("proceeding"), key("costs"), key("legalHelp"));
    assertThat(summary.sections().getFirst().rows())
        .contains(
            new Row(key("widerBenefits"), "No such wider public benefits achieved"),
            new Row(key("court"), "Not Available"));
    assertThat(build(new CaseOutcomeDetail()).sections())
        .extracting(Section::titleKey)
        .doesNotContain(key("proceeding"));
    assertThat(
            build(new CaseOutcomeDetail().proceedingOutcomes(List.of(withoutWiderBenefits)))
                .sections())
        .extracting(Section::titleKey)
        .doesNotContain(key("proceeding"));
  }

  @Test
  void absentCaseOutcomeIsSummarisedAsEmptyOutcomeWithZeroCostsAndNoDischarge() {
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail().proceedingCaseId("a").outcome(complete("a").stageEnd(null))));

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("costs"), key("legalHelp"));
    assertThat(rows(summary))
        .containsExactly(
            new Row(key("preCertificateCosts"), "\u00a30.00"),
            new Row(key("legalCosts"), "\u00a30.00"),
            new Row(key("officeCode"), ""),
            new Row(key("uniqueFileNo"), ""));
    assertThat(summary.discharge()).isNull();
    verifyNoInteractions(client, lookup);
  }

  @Test
  void caseOutcomeSummaryIncludesOnlyCompleteEbsProceedingOutcomes() {
    lookups();
    currentCase.setProceedings(
        List.of(
            new ProceedingDetail()
                .proceedingCaseId("a")
                .proceedingType(value("a"))
                .outcome(complete("a")),
            new ProceedingDetail()
                .proceedingCaseId("b")
                .proceedingType(value("b"))
                .outcome(complete("b").stageEnd(null))));
    currentCase.setCaseOutcome(new CaseOutcomeDetail());

    final var summary = service.buildCaseOutcomeSummary(currentCase, 7);

    assertThat(summary.sections())
        .extracting(Section::titleKey)
        .containsExactly(key("proceeding"), key("costs"), key("legalHelp"));
    assertThat(summary.sections().getFirst().rows())
        .contains(new Row(key("proceedingType"), "Description a"));
    verifyNoInteractions(client);
  }

  private void lookups() {
    when(lookup.getCommonValues(anyString()))
        .thenAnswer(
            invocation ->
                Mono.just(
                    new CommonLookupDetail()
                        .content(
                            List.of(
                                new CommonLookupValueDetail()
                                    .code("CODE")
                                    .description("Description " + invocation.getArgument(0))))));
  }

  private OutcomeSummaryDisplay build(CaseOutcomeDetail outcome) {
    return service.buildSummary(currentCase, outcome, 7);
  }

  private static List<Row> rows(OutcomeSummaryDisplay summary) {
    return summary.sections().stream().flatMap(s -> s.rows().stream()).toList();
  }

  private static String key(String suffix) {
    return "case.outcomeSummary." + suffix;
  }

  private static StringDisplayValue value(String id) {
    return new StringDisplayValue().id(id).displayValue("Description " + id);
  }

  private static ProceedingOutcomeDetail complete(String id) {
    return new ProceedingOutcomeDetail()
        .proceedingCaseId(id)
        .proceedingType(value(id))
        .matterType(value("matter"))
        .dateOfFinalWork(DateUtils.convertToDate("01/02/2026"))
        .stageEnd(value("stage"))
        .result(value("result"))
        .resolutionMethod("CODE")
        .alternativeResolution("CODE")
        .widerBenefits("CODE")
        .courtCode("123")
        .courtName("Court");
  }
}
