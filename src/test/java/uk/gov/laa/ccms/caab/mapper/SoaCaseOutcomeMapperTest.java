package uk.gov.laa.ccms.caab.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.RecoveryDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.TimeRecoveryDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.Award;
import uk.gov.laa.ccms.soa.gateway.model.CaseDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseDoc;
import uk.gov.laa.ccms.soa.gateway.model.CostAward;
import uk.gov.laa.ccms.soa.gateway.model.OtherParty;
import uk.gov.laa.ccms.soa.gateway.model.OtherPartyOrganisation;
import uk.gov.laa.ccms.soa.gateway.model.OtherPartyPerson;
import uk.gov.laa.ccms.soa.gateway.model.ProceedingDetail;
import uk.gov.laa.ccms.soa.gateway.model.Recovery;

@ExtendWith(MockitoExtension.class)
class SoaCaseOutcomeMapperTest {

  @Mock private SoaApplicationMapper soaApplicationMapper;

  @InjectMocks private SoaCaseOutcomeMapper mapper;

  private static final Date ORDER_DATE = new Date(1_000L);

  private static final UserDetail USER =
      new UserDetail().loginId("login").username("User Name").userType("EXTERNAL");

  @Test
  @DisplayName("Every proceeding outcome and award is sent together in one case update")
  void allOutcomesAndAwardsAreSentInOneUpdate() {
    final CaseOutcomeDetail draft =
        new CaseOutcomeDetail()
            .preCertificateCosts(new BigDecimal("12.34"))
            .legalCosts(new BigDecimal("56.78"))
            .officeCode("office")
            .uniqueFileNo("ufn")
            .proceedingOutcomes(
                List.of(
                    new ProceedingOutcomeDetail().proceedingCaseId("P1"),
                    new ProceedingOutcomeDetail().proceedingCaseId("P2")))
            .costAwards(List.of((CostAwardDetail) new CostAwardDetail().id(1).awardCode("COST")))
            .financialAwards(
                List.of((FinancialAwardDetail) new FinancialAwardDetail().id(2).awardCode("FIN")))
            .landAwards(List.of((LandAwardDetail) new LandAwardDetail().id(3).awardCode("LAND")))
            .otherAssetAwards(
                List.of((OtherAssetAwardDetail) new OtherAssetAwardDetail().id(4).awardCode("OA")));
    final ApplicationDetail currentCase =
        new ApplicationDetail()
            .caseReferenceNumber("300001")
            .larScopeFlag(Boolean.TRUE)
            .availableFunctions(List.of("PO", "SUBOUT"));

    final CaseDetail result = mapper.toCaseDetail(currentCase, draft, Map.of(), List.of(), USER);

    assertThat(result.getCaseReferenceNumber()).isEqualTo("300001");
    assertThat(result.getPreCertificateCosts()).isEqualByComparingTo("12.34");
    assertThat(result.getLegalHelpCosts()).isEqualByComparingTo("56.78");
    assertThat(result.getAvailableFunctions()).containsExactly("PO", "SUBOUT");
    assertThat(result.getAwards())
        .extracting(Award::getAwardCategory, Award::getAwardType)
        .containsExactly(
            tuple("CostAward", "COST"),
            tuple("FinancialAward", "FIN"),
            tuple("LandAward", "LAND"),
            tuple("OtherAssetAward", "OA"));
    assertThat(result.getApplicationDetails().getProceedings())
        .extracting(ProceedingDetail::getProceedingCaseId)
        .containsExactly("P1", "P2");
    assertThat(result.getApplicationDetails().getLarDetails().isLarScopeFlag()).isTrue();
    assertThat(result.getApplicationDetails().getLarDetails().getLegalHelpOfficeCode())
        .isEqualTo("office");
    assertThat(result.getApplicationDetails().getLarDetails().getLegalHelpUfn()).isEqualTo("ufn");
    assertThat(result.getRecordHistory().getLastUpdatedBy().getUserLoginId()).isEqualTo("login");
  }

  @Test
  @DisplayName("The submitting user is recorded as the case's last updater, as in legacy")
  void submittingUserIsRecordedAsLastUpdater() {
    final Date created = new Date(5_000L);

    final var result = mapper.toRecordHistory(new ApplicationDetail().dateCreated(created), USER);

    assertThat(result.getDateCreated()).isEqualTo(created);
    assertThat(result.getDateLastUpdated()).isNotNull();
    assertThat(result.getLastUpdatedBy().getUserLoginId()).isEqualTo("login");
    assertThat(result.getLastUpdatedBy().getUserName()).isEqualTo("User Name");
    assertThat(result.getLastUpdatedBy().getUserType()).isEqualTo("EXTERNAL");
  }

  @Test
  @DisplayName("An empty draft still sends the details soa-gateway requires")
  void emptyDraftStillSendsRequiredDetails() {
    final CaseDetail result =
        mapper.toCaseDetail(
            new ApplicationDetail().caseReferenceNumber("300001"),
            new CaseOutcomeDetail(),
            null,
            null,
            USER);

    assertThat(result.getApplicationDetails()).isNotNull();
    assertThat(result.getAvailableFunctions()).isNotNull().isEmpty();
    assertThat(result.getAwards()).isEmpty();
    assertThat(result.getCaseDocs()).isEmpty();
    assertThat(result.getPreCertificateCosts()).isEqualByComparingTo("0");
    assertThat(result.getLegalHelpCosts()).isEqualByComparingTo("0");
    verifyNoInteractions(soaApplicationMapper);
  }

  @Test
  @DisplayName("A proceeding outcome is mapped with its result and stage end codes")
  void proceedingOutcomeIsMapped() {
    final ProceedingDetail result =
        mapper.toProceeding(
            new ProceedingOutcomeDetail()
                .proceedingCaseId("P1")
                .resultInfo("info")
                .adrInfo("adr")
                .alternativeResolution("ALT")
                .courtCode("COURT")
                .outcomeCourtCaseNo("CN1")
                .dateOfFinalWork(ORDER_DATE)
                .resolutionMethod("METHOD")
                .result(new StringDisplayValue().id("SUCCESS").displayValue("Success"))
                .stageEnd(new StringDisplayValue().id("FH").displayValue("Final hearing"))
                .widerBenefits("WB"));

    assertThat(result.getProceedingCaseId()).isEqualTo("P1");
    assertThat(result.getOutcome().getAdditionalResultInfo()).isEqualTo("info");
    assertThat(result.getOutcome().getAltAcceptanceReason()).isEqualTo("adr");
    assertThat(result.getOutcome().getAltDisputeResolution()).isEqualTo("ALT");
    assertThat(result.getOutcome().getCourtCode()).isEqualTo("COURT");
    assertThat(result.getOutcome().getOutcomeCourtCaseNumber()).isEqualTo("CN1");
    assertThat(result.getOutcome().getFinalWorkDate()).isEqualTo(ORDER_DATE);
    assertThat(result.getOutcome().getResolutionMethod()).isEqualTo("METHOD");
    assertThat(result.getOutcome().getResult()).isEqualTo("SUCCESS");
    assertThat(result.getOutcome().getStageEnd()).isEqualTo("FH");
    assertThat(result.getOutcome().getWiderBenefits()).isEqualTo("WB");
  }

  @Test
  @DisplayName("A requested discharge is sent with its reason and details")
  void requestedDischargeIsSent() {
    final var result =
        mapper.toDischarge(
            new CaseOutcomeDetail()
                .dischargeCaseInd(true)
                .dischargeReason("REASON")
                .clientContinueInd(null)
                .otherDetails("other"));

    assertThat(result.getReason()).isEqualTo("REASON");
    assertThat(result.isClientContinuePvtInd()).isFalse();
    assertThat(result.getOtherDetails()).isEqualTo("other");
  }

  @Test
  @DisplayName("Discharge details are sent even when no discharge was requested, as in legacy")
  void dischargeIsAlwaysSent() {
    final var result = mapper.toDischarge(new CaseOutcomeDetail().dischargeCaseInd(false));

    assertThat(result).isNotNull();
    assertThat(result.isClientContinuePvtInd()).isFalse();
    assertThat(result.getReason()).isNull();
  }

  @Test
  @DisplayName("Award parties reference saved opponents only, once each")
  void awardPartiesReferenceSavedOpponentsOnce() {
    final CaseOutcomeDetail draft =
        new CaseOutcomeDetail()
            .costAwards(List.of((CostAwardDetail) new CostAwardDetail().id(1).awardCode("COST")));
    final Map<Integer, List<OpponentDetail>> parties =
        Map.of(
            1,
            List.of(
                new OpponentDetail().ebsId("OPP1"),
                new OpponentDetail().ebsId(" "),
                new OpponentDetail(),
                new OpponentDetail().ebsId("OPP1"),
                new OpponentDetail().ebsId("OPP2")));

    final CaseDetail result =
        mapper.toCaseDetail(
            new ApplicationDetail().opponents(List.of(new OpponentDetail().ebsId("OPP1"))),
            draft,
            parties,
            List.of(),
            USER);

    assertThat(result.getAwards().getFirst().getCostAward().getLiableParties())
        .containsExactly("OPP1", "OPP2");
  }

  @Test
  @DisplayName("Award parties not yet held against the case are sent as other parties")
  void newAwardPartiesAreSentAsOtherParties() {
    final OpponentDetail existing = new OpponentDetail().ebsId("OPP1");
    final OpponentDetail added = new OpponentDetail().ebsId("OPP2");
    final OtherParty otherParty = new OtherParty().otherPartyId("OPP2");
    when(soaApplicationMapper.toSoaOtherParty(added)).thenReturn(otherParty);

    final CaseDetail result =
        mapper.toCaseDetail(
            new ApplicationDetail().opponents(List.of(new OpponentDetail().ebsId("OPP1"))),
            new CaseOutcomeDetail(),
            Map.of(1, List.of(existing, added), 2, List.of(added)),
            List.of(),
            USER);

    assertThat(result.getApplicationDetails().getOtherParties()).containsExactly(otherParty);
  }

  @Test
  @DisplayName("New award parties are sent with their addresses and contact details, as in legacy")
  void newAwardPartiesKeepAddressAndContactDetails() {
    final SoaCaseOutcomeMapper realMapper =
        new SoaCaseOutcomeMapper(new SoaApplicationMapperImpl());
    final AddressDetail address =
        new AddressDetail().houseNameOrNumber("1").addressLine1("High Street").postcode("AB1 2CD");
    final OpponentDetail person =
        new OpponentDetail()
            .ebsId("OPP1")
            .type("Individual")
            .surname("Smith")
            .address(address)
            .emailAddress("person@example.com")
            .telephoneHome("01")
            .telephoneWork("02")
            .telephoneMobile("03")
            .faxNumber("04");
    final OpponentDetail organisation =
        new OpponentDetail()
            .ebsId("OPP2")
            .type("Organisation")
            .organisationName("Acme")
            .address(address)
            .emailAddress("org@example.com")
            .telephoneWork("05");

    final List<OtherParty> result =
        realMapper
            .toCaseDetail(
                new ApplicationDetail(),
                new CaseOutcomeDetail(),
                Map.of(1, List.of(person, organisation)),
                List.of(),
                USER)
            .getApplicationDetails()
            .getOtherParties();

    final OtherPartyPerson sentPerson = result.getFirst().getPerson();
    assertThat(sentPerson.getAddress().getHouse()).isEqualTo("1");
    assertThat(sentPerson.getAddress().getAddressLine1()).isEqualTo("High Street");
    assertThat(sentPerson.getAddress().getPostalCode()).isEqualTo("AB1 2CD");
    assertThat(sentPerson.getContactDetails().getEmailAddress()).isEqualTo("person@example.com");
    assertThat(sentPerson.getContactDetails().getTelephoneHome()).isEqualTo("01");
    assertThat(sentPerson.getContactDetails().getTelephoneWork()).isEqualTo("02");
    assertThat(sentPerson.getContactDetails().getMobileNumber()).isEqualTo("03");
    assertThat(sentPerson.getContactDetails().getFax()).isEqualTo("04");
    final OtherPartyOrganisation sentOrganisation = result.get(1).getOrganisation();
    assertThat(sentOrganisation.getAddress().getAddressLine1()).isEqualTo("High Street");
    assertThat(sentOrganisation.getContactDetails().getEmailAddress()).isEqualTo("org@example.com");
    assertThat(sentOrganisation.getContactDetails().getTelephoneWork()).isEqualTo("05");
  }

  @Test
  @DisplayName("Registered outcome documents are attached to the update")
  void registeredDocumentsAreAttached() {
    final BaseEvidenceDocumentDetail document = new BaseEvidenceDocumentDetail();
    final CaseDoc caseDoc = new CaseDoc().ccmsDocumentId("DOC1");
    when(soaApplicationMapper.toSoaCaseDoc(any())).thenReturn(caseDoc);

    final CaseDetail result =
        mapper.toCaseDetail(
            new ApplicationDetail(), new CaseOutcomeDetail(), Map.of(), List.of(document), USER);

    assertThat(result.getCaseDocs()).containsExactly(caseDoc);
    verify(soaApplicationMapper).toSoaCaseDoc(document);
  }

  @Test
  @DisplayName("A cost award is mapped with its rates, dates, address and recovery")
  void costAwardIsMapped() {
    final CostAwardDetail award =
        (CostAwardDetail)
            new CostAwardDetail()
                .awardedBy("COURT")
                .courtAssessmentStatus("ASSESSED")
                .certificateCostLsc(new BigDecimal("1"))
                .certificateCostMarket(new BigDecimal("2"))
                .interestAwardedRate(new BigDecimal("3"))
                .dateOfOrder(ORDER_DATE)
                .otherDetails("other")
                .preCertificateLscCost(new BigDecimal("4"))
                .preCertificateOtherCost(new BigDecimal("5"))
                .addressLine1("1 Street")
                .recovery(new RecoveryDetail().awardAmount(new BigDecimal("999")))
                .ebsId("AWD1")
                .awardCode("COST");

    final Award result = mapper.toCostAward(award, List.of("OPP1"));

    assertThat(result.getAwardId()).isEqualTo("AWD1");
    assertThat(result.getCostAward().getAwardedBy()).isEqualTo("COURT");
    assertThat(result.getCostAward().getCourtAssessmentStatus()).isEqualTo("ASSESSED");
    assertThat(result.getCostAward().getCertificateCostRateLsc()).isEqualByComparingTo("1");
    assertThat(result.getCostAward().getCertificateCostRateMarket()).isEqualByComparingTo("2");
    assertThat(result.getCostAward().getInterestAwardedRate()).isEqualByComparingTo("3");
    assertThat(result.getCostAward().getOrderDate()).isEqualTo(ORDER_DATE);
    assertThat(result.getCostAward().getOtherDetails()).isEqualTo("other");
    assertThat(result.getCostAward().getPreCertificateAwardLsc()).isEqualByComparingTo("4");
    assertThat(result.getCostAward().getPreCertificateAwardOth()).isEqualByComparingTo("5");
    assertThat(result.getCostAward().getServiceAddress().getAddressLine1()).isEqualTo("1 Street");
    assertThat(result.getCostAward().getLiableParties()).containsExactly("OPP1");
    // The recovery's award value is the total costs awarded, not the amount stored on it.
    assertThat(result.getCostAward().getRecovery().getAwardValue()).isEqualByComparingTo("12");
  }

  @Test
  @DisplayName("A financial award sends its interim award flag as a number")
  void financialAwardIsMapped() {
    final FinancialAwardDetail award =
        (FinancialAwardDetail)
            new FinancialAwardDetail()
                .awardAmount(new BigDecimal("100"))
                .interimAward("1")
                .statutoryChargeExemptReason("EXEMPT")
                .awardJustifications("why")
                .dateOfOrder(ORDER_DATE);

    final Award result = mapper.toFinancialAward(award, List.of("OPP1"));

    assertThat(result.getFinancialAward().getAmount()).isEqualByComparingTo("100");
    assertThat(result.getFinancialAward().getInterimAward()).isEqualByComparingTo("1");
    assertThat(result.getFinancialAward().getStatutoryChangeReason()).isEqualTo("EXEMPT");
    assertThat(result.getFinancialAward().getAwardJustifications()).isEqualTo("why");
    assertThat(result.getFinancialAward().getLiableParties()).containsExactly("OPP1");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " "})
  @DisplayName("A financial award without an interim award flag sends none")
  void blankInterimAwardIsNotSent(final String interimAward) {
    assertThat(mapper.toInterimAward(interimAward)).isNull();
  }

  @Test
  @DisplayName("An interim award flag that is not a number cannot be sent")
  void nonNumericInterimAwardIsRejected() {
    assertThatThrownBy(() -> mapper.toInterimAward("CODE"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("CODE");
  }

  @Test
  @DisplayName("A land award is mapped with its proprietors, valuation and time-related award")
  void landAwardIsMapped() {
    final LandAwardDetail award =
        (LandAwardDetail)
            new LandAwardDetail()
                .equity(new BigDecimal("1"))
                .titleNumber("TN1")
                .description("House")
                .valuationAmount(new BigDecimal("200000"))
                .mortgageAmountDue(new BigDecimal("50000"))
                .recoveryOfAwardTimeRelated(true)
                .timeRecovery(
                    new TimeRecoveryDetail()
                        .awardAmount(new BigDecimal("10"))
                        .description("stale")
                        .effectiveDate(ORDER_DATE)
                        .triggeringEvent("EVENT")
                        .timeRelatedRecoveryDetails("details"))
                .awardCode("LAND");

    final Award result = mapper.toLandAward(award, List.of("OPP1"));

    // Equity is derived from the valuation and mortgage, as the summary shows it.
    assertThat(result.getLandAward().getEquity()).isEqualTo("150000");
    assertThat(result.getLandAward().getTitleNo()).isEqualTo("TN1");
    assertThat(result.getLandAward().getValuation().getAmount()).isEqualByComparingTo("200000");
    assertThat(result.getLandAward().getOtherProprietors()).containsExactly("OPP1");
    assertThat(result.getLandAward().getTimeRelatedAward().getAwardType()).isEqualTo("LAND");
    assertThat(result.getLandAward().getTimeRelatedAward().getAwardDate()).isEqualTo(ORDER_DATE);
    assertThat(result.getLandAward().getTimeRelatedAward().getAwardTriggeringEvent())
        .isEqualTo("EVENT");
    assertThat(result.getLandAward().getTimeRelatedAward().getOtherDetails()).isEqualTo("details");
    // The amount and description are the parent land award's, as the summary shows them.
    assertThat(result.getLandAward().getTimeRelatedAward().getAmount())
        .isEqualByComparingTo("200000");
    assertThat(result.getLandAward().getTimeRelatedAward().getDescription()).isEqualTo("House");
  }

  @Test
  @DisplayName("A land award with no valuation or mortgage sends zero equity")
  void unsetLandAwardAmountsGiveZeroEquity() {
    final Award result =
        mapper.toLandAward((LandAwardDetail) new LandAwardDetail().awardCode("LAND"), List.of());

    assertThat(new BigDecimal(result.getLandAward().getEquity())).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("An award not recovered over time sends no time-related award or empty parties")
  void awardNotRecoveredOverTimeHasNoTimeRelatedAward() {
    final TimeRecoveryDetail timeRecovery =
        new TimeRecoveryDetail().awardAmount(new BigDecimal("10"));

    final Award land =
        mapper.toLandAward(
            (LandAwardDetail)
                new LandAwardDetail().recoveryOfAwardTimeRelated(false).timeRecovery(timeRecovery),
            List.of());
    final Award otherAsset =
        mapper.toOtherAssetAward(
            (OtherAssetAwardDetail) new OtherAssetAwardDetail().timeRecovery(timeRecovery),
            List.of());

    assertThat(land.getLandAward().getTimeRelatedAward()).isNull();
    assertThat(land.getLandAward().getOtherProprietors()).isNull();
    assertThat(otherAsset.getOtherAsset().getTimeRelatedAward()).isNull();
    assertThat(otherAsset.getOtherAsset().getHeldBy()).isNull();
  }

  @Test
  @DisplayName("An other asset award is mapped with its holders and amounts")
  void otherAssetAwardIsMapped() {
    final OtherAssetAwardDetail award =
        (OtherAssetAwardDetail)
            new OtherAssetAwardDetail()
                .awardedAmount(new BigDecimal("1000"))
                .recoveredAmount(new BigDecimal("500"))
                .description("Car")
                .valuationAmount(new BigDecimal("2000"))
                .recoveryOfAwardTimeRelated(true)
                .timeRecovery(
                    new TimeRecoveryDetail().description("stale").awardAmount(new BigDecimal("1")))
                .awardCode("OA");

    final Award result = mapper.toOtherAssetAward(award, List.of("OPP1"));

    assertThat(result.getOtherAsset().getAwardedAmount()).isEqualByComparingTo("1000");
    assertThat(result.getOtherAsset().getRecoveredAmount()).isEqualByComparingTo("500");
    assertThat(result.getOtherAsset().getDescription()).isEqualTo("Car");
    assertThat(result.getOtherAsset().getHeldBy()).containsExactly("OPP1");
    assertThat(result.getOtherAsset().getTimeRelatedAward().getDescription()).isEqualTo("Car");
    assertThat(result.getOtherAsset().getTimeRelatedAward().getAmount())
        .isEqualByComparingTo("2000");
    assertThat(result.getOtherAsset().getTimeRelatedAward().getAwardType()).isEqualTo("OA");
  }

  @Test
  @DisplayName("Recovery amounts are mapped for the solicitor, court and client")
  void recoveryIsMapped() {
    final Recovery result =
        mapper.toRecovery(
            new RecoveryDetail()
                .awardAmount(new BigDecimal("7"))
                .leaveOfCourtRequiredInd(true)
                .solicitorRecoveryAmount(new BigDecimal("1"))
                .courtAmountPaidToLsc(new BigDecimal("2"))
                .clientRecoveryDate(ORDER_DATE)
                .offeredAmount(new BigDecimal("3"))
                .conditionsOfOffer("conditions")
                .unrecoveredAmount(new BigDecimal("4")),
            new BigDecimal("100"));

    assertThat(result.getAwardValue()).isEqualByComparingTo("100");
    assertThat(result.isLeaveOfCourtReqdInd()).isTrue();
    assertThat(result.getRecoveredAmount().getSolicitor().getAmount()).isEqualByComparingTo("1");
    assertThat(result.getRecoveredAmount().getCourt().getPaidToLsc()).isEqualByComparingTo("2");
    assertThat(result.getRecoveredAmount().getClient().getDateReceived()).isEqualTo(ORDER_DATE);
    assertThat(result.getOfferedAmount().getAmount()).isEqualByComparingTo("3");
    assertThat(result.getOfferedAmount().getConditionsOfOffer()).isEqualTo("conditions");
    assertThat(result.getUnRecoveredAmount()).isEqualByComparingTo("99");
  }

  @Test
  @DisplayName("Unset recovery amounts are sent as 0.00, as in legacy")
  void unsetRecoveryAmountsAreZero() {
    final Recovery result =
        mapper.toRecovery(new RecoveryDetail().awardAmount(new BigDecimal("5")), null);

    assertThat(result.getAwardValue()).isEqualByComparingTo("0");
    assertThat(result.getRecoveredAmount().getSolicitor().getAmount()).isEqualByComparingTo("0");
    assertThat(result.getRecoveredAmount().getCourt().getPaidToLsc()).isEqualByComparingTo("0");
    assertThat(result.getRecoveredAmount().getClient().getAmount()).isEqualByComparingTo("0");
    assertThat(result.getOfferedAmount().getAmount()).isEqualByComparingTo("0");
    assertThat(result.getUnRecoveredAmount()).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("Unset cost award amounts are sent as 0.00, as in legacy")
  void unsetCostAwardAmountsAreZero() {
    final CostAward result =
        mapper.toCostAward(new CostAwardDetail().awardCode("COST"), List.of()).getCostAward();

    assertThat(result.getCertificateCostRateLsc()).isEqualByComparingTo("0");
    assertThat(result.getCertificateCostRateMarket()).isEqualByComparingTo("0");
    assertThat(result.getPreCertificateAwardLsc()).isEqualByComparingTo("0");
    assertThat(result.getPreCertificateAwardOth()).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("Offer details take precedence over the conditions of offer")
  void offerDetailsTakePrecedence() {
    final Recovery result =
        mapper.toRecovery(
            new RecoveryDetail().offerDetails("details").conditionsOfOffer("conditions"), null);

    assertThat(result.getOfferedAmount().getConditionsOfOffer()).isEqualTo("details");
    assertThat(mapper.toRecovery(null, BigDecimal.ONE)).isNull();
  }
}
