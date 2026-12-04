package uk.gov.laa.ccms.caab.service;

import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_AWARDED_BY;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_AWARD_ASSESSMENT_STATUS;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_INTERIM_AWARD;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_LAND_REGISTRATION;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_OUTCOME_ADR;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_OUTCOME_RESOLUTION_METHOD;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RECOVERY_ASSET;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_RECOVERY_LAND;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_VALUATION_BASIS;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_WIDER_BENEFITS;
import static uk.gov.laa.ccms.caab.mapper.NullableMapper.unwrap;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.mapper.LiablePartiesDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.context.LiablePartiesMappingContext;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.LiablePartyDetail;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.RecoveryDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.TimeRecoveryDetail;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Row;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay.Section;
import uk.gov.laa.ccms.caab.util.DateUtils;
import uk.gov.laa.ccms.caab.util.DisplayUtil;
import uk.gov.laa.ccms.caab.util.OpponentUtil;
import uk.gov.laa.ccms.caab.util.ProceedingOutcomeUtils;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;

/**
 * Builds the field order and inclusion rules of legacy CCMS_SU02 without changing case data.
 * Missing optional metadata is rendered blank; unresolved party links remain visible as localised
 * unavailable entries.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutcomeSummaryService {
  /** Legacy's wording when a submitted outcome holds no wider benefits. */
  private static final String NO_WIDER_BENEFITS = "No such wider public benefits achieved";

  private final LookupService lookupService;
  private final CaabApiClient client;
  private final LiablePartiesDisplayMapper partiesMapper;

  /** Summarises a local Outcome and Awards draft, resolving its parties from the CAAB API. */
  public OutcomeSummaryDisplay buildSummary(
      final ApplicationDetail currentCase,
      final CaseOutcomeDetail outcome,
      final Integer providerId) {
    return new SummaryBuilder(currentCase, outcome, providerId, false).buildSummary();
  }

  /**
   * Summarises the outcome held on the case loaded from EBS for Case Overview's View Outcome. Local
   * drafts are never consulted. An absent case outcome is treated as having no awards, discharge
   * details or proceeding outcomes of its own, but, as in legacy, each complete outcome held on the
   * case's EBS proceedings is still shown. EBS party ids are matched to the case's other parties.
   */
  public OutcomeSummaryDisplay buildCaseOutcomeSummary(
      final ApplicationDetail currentCase, final Integer providerId) {
    final CaseOutcomeDetail outcome =
        Objects.requireNonNullElseGet(currentCase.getCaseOutcome(), CaseOutcomeDetail::new);
    return new SummaryBuilder(currentCase, outcome, providerId, true).buildSummary();
  }

  private class SummaryBuilder {
    private final ApplicationDetail currentCase;
    private final CaseOutcomeDetail outcome;
    private final Integer providerId;
    private final boolean ebsOutcome;
    private final List<Section> sections = new ArrayList<>();
    private final Map<String, List<CommonLookupValueDetail>> lookups = new HashMap<>();
    private LiablePartiesMappingContext partyContext;

    SummaryBuilder(
        ApplicationDetail currentCase,
        CaseOutcomeDetail outcome,
        Integer providerId,
        boolean ebsOutcome) {
      this.currentCase = currentCase;
      this.outcome = outcome;
      this.providerId = providerId;
      this.ebsOutcome = ebsOutcome;
    }

    OutcomeSummaryDisplay buildSummary() {
      for (final var proceeding : orEmptyList(currentCase.getProceedings())) {
        final var recorded =
            orEmptyList(outcome.getProceedingOutcomes()).stream()
                .filter(
                    o -> Objects.equals(proceeding.getProceedingCaseId(), o.getProceedingCaseId()))
                .findFirst();
        final var resolved = recorded.orElse(proceeding.getOutcome());
        // View outcome shows an EBS outcome without wider benefits, as legacy does. Record outcome
        // only falls back to an EBS outcome whose codes are recognised.
        final boolean complete =
            ebsOutcome
                ? ProceedingOutcomeUtils.isCompleteIgnoringWiderBenefits(resolved)
                : recorded.isPresent()
                    ? ProceedingOutcomeUtils.isComplete(resolved)
                    : ProceedingOutcomeUtils.isCompleteWithRecognisedCodes(resolved);
        if (complete) {
          addProceedingSummarySection(
              resolved,
              proceeding.getProceedingType(),
              proceeding.getMatterType(),
              proceeding.getDescription());
        }
      }
      orEmptyList(outcome.getCostAwards()).forEach(this::addCostAwardSummarySections);
      orEmptyList(outcome.getFinancialAwards()).forEach(this::addFinancialAwardSummarySections);
      orEmptyList(outcome.getLandAwards()).forEach(this::addLandAwardSummarySections);
      orEmptyList(outcome.getOtherAssetAwards()).forEach(this::addOtherAssetAwardSummarySections);
      addSummarySection(
          "costs",
          2,
          buildCurrencyRow("preCertificateCosts", unwrap(outcome.getPreCertificateCosts())));
      addSummarySection(
          "legalHelp",
          3,
          buildCurrencyRow("legalCosts", unwrap(outcome.getLegalCosts())),
          buildRow("officeCode", unwrap(outcome.getOfficeCode())),
          buildRow("uniqueFileNo", unwrap(outcome.getUniqueFileNo())));
      return new OutcomeSummaryDisplay(
          currentCase.getCaseReferenceNumber(),
          providerId,
          List.copyOf(sections),
          buildDischargeSummarySection());
    }

    private void addProceedingSummarySection(
        ProceedingOutcomeDetail o,
        StringDisplayValue type,
        StringDisplayValue matter,
        String description) {
      addSummarySection(
          "proceeding",
          2,
          buildRow("proceedingType", resolveDisplayValue(type)),
          buildRow("matterType", resolveDisplayValue(matter)),
          buildRow("description", description),
          buildDateRow("dateOfFinalWork", o.getDateOfFinalWork()),
          buildRow("stageEnd", resolveDisplayValue(o.getStageEnd())),
          buildRow(
              "resolutionMethod",
              resolveLookupDescription(
                  COMMON_VALUE_OUTCOME_RESOLUTION_METHOD, o.getResolutionMethod())),
          buildRow("result", resolveDisplayValue(o.getResult())),
          buildRow("resultInfo", o.getResultInfo()),
          buildRow(
              "alternativeResolution",
              resolveLookupDescription(COMMON_VALUE_OUTCOME_ADR, o.getAlternativeResolution())),
          buildRow("adrInfo", o.getAdrInfo()),
          buildRow(
              "court",
              Stream.of(o.getCourtCode(), o.getCourtName())
                  .filter(StringUtils::hasText)
                  .distinct()
                  .collect(Collectors.joining(" "))),
          buildRow("courtCaseNumber", o.getOutcomeCourtCaseNo()),
          buildRow(
              "widerBenefits",
              StringUtils.hasText(o.getWiderBenefits())
                  ? resolveLookupDescription(COMMON_VALUE_WIDER_BENEFITS, o.getWiderBenefits())
                  : NO_WIDER_BENEFITS));
    }

    private void addCostAwardSummarySections(CostAwardDetail a) {
      final BigDecimal pre =
          sumAmounts(a.getPreCertificateLscCost(), a.getPreCertificateOtherCost());
      final BigDecimal during = sumAmounts(a.getCertificateCostLsc(), a.getCertificateCostMarket());
      addSummarySection(
          "costAward",
          2,
          buildDateRow("dateOfOrder", a.getDateOfOrder()),
          buildRow(
              "courtAssessmentStatus",
              resolveLookupDescription(
                  COMMON_VALUE_AWARD_ASSESSMENT_STATUS, a.getCourtAssessmentStatus())));
      addSummarySection(
          "preCertificateCostsAwarded",
          3,
          buildCurrencyRow("preCertificateLscCost", a.getPreCertificateLscCost()),
          buildCurrencyRow("preCertificateOtherCost", a.getPreCertificateOtherCost()),
          buildCurrencyRow("totalPreCertificateCosts", pre));
      addSummarySection(
          "certificateCostsAwarded",
          3,
          buildCurrencyRow("certificateCostLsc", a.getCertificateCostLsc()),
          buildCurrencyRow("certificateCostMarket", a.getCertificateCostMarket()),
          buildCurrencyRow("totalCertificateCosts", during),
          buildCurrencyRow("totalCosts", pre.add(during)),
          buildRow(
              "awardedBy", resolveLookupDescription(COMMON_VALUE_AWARDED_BY, a.getAwardedBy())));
      addSummarySection(
          "interest",
          3,
          buildPercentageRow("interestRate", a.getInterestAwardedRate()),
          buildDateRow("interestStartDate", a.getInterestStartDate()),
          buildDateRow("orderServedDate", a.getOrderServedDate()),
          buildRow("serviceAddress1", a.getAddressLine1()),
          buildRow("serviceAddress2", a.getAddressLine2()),
          buildRow("serviceAddress3", a.getAddressLine3()),
          buildRow("costOtherDetails", a.getOtherDetails()));
      addRecoverySummarySections(a, a.getRecovery());
      addLiablePartySummarySections(a);
    }

    private void addFinancialAwardSummarySections(FinancialAwardDetail a) {
      addSummarySection(
          "financialAward",
          2,
          buildDateRow("dateOfOrder", a.getDateOfOrder()),
          buildCurrencyRow("awardAmount", a.getAwardAmount()),
          buildRow(
              "interimAward",
              resolveLookupDescription(COMMON_VALUE_INTERIM_AWARD, a.getInterimAward())),
          buildRow(
              "awardedBy", resolveLookupDescription(COMMON_VALUE_AWARDED_BY, a.getAwardedBy())),
          buildRow("awardJustifications", a.getAwardJustifications()),
          buildDateRow("orderServedDate", a.getOrderServedDate()),
          buildRow("serviceAddress1", a.getAddressLine1()),
          buildRow("serviceAddress2", a.getAddressLine2()),
          buildRow("serviceAddress3", a.getAddressLine3()),
          buildRow("statutoryChargeExemptReason", a.getStatutoryChargeExemptReason()),
          buildRow("financialOtherDetails", a.getOtherDetails()));
      addRecoverySummarySections(a, a.getRecovery());
      addLiablePartySummarySections(a);
    }

    private void addLandAwardSummarySections(LandAwardDetail a) {
      addSummarySection(
          "landAward",
          2,
          buildDateRow("dateOfOrder", a.getDateOfOrder()),
          buildRow("awardDescription", a.getDescription()),
          buildRow("titleNumber", a.getTitleNumber()),
          buildRow("propertyAddress1", a.getAddressLine1()),
          buildRow("propertyAddress2", a.getAddressLine2()),
          buildRow("propertyAddress3", a.getAddressLine3()),
          buildCurrencyRow("valuationAmount", a.getValuationAmount()),
          buildRow(
              "valuationCriteria",
              resolveLookupDescription(COMMON_VALUE_VALUATION_BASIS, a.getValuationCriteria())),
          buildDateRow("valuationDate", a.getValuationDate()),
          buildPercentageRow("disputedPercentage", a.getDisputedPercentage()),
          buildPercentageRow("awardedPercentage", a.getAwardedPercentage()),
          buildCurrencyRow("mortgageAmountDue", a.getMortgageAmountDue()),
          buildCurrencyRow(
              "equity",
              sumAmounts(a.getValuationAmount()).subtract(sumAmounts(a.getMortgageAmountDue()))),
          buildRow(
              "awardedBy", resolveLookupDescription(COMMON_VALUE_AWARDED_BY, a.getAwardedBy())),
          buildRow(
              "recovery", resolveLookupDescription(COMMON_VALUE_RECOVERY_LAND, a.getRecovery())),
          buildRow("noRecoveryDetails", a.getNoRecoveryDetails()),
          buildRow("statutoryChargeExemptReason", a.getStatutoryChargeExemptReason()),
          buildRow(
              "landChargeRegistration",
              resolveLookupDescription(
                  COMMON_VALUE_LAND_REGISTRATION, a.getLandChargeRegistration())),
          buildRow("registrationReference", a.getRegistrationReference()),
          buildYesNoRow("recoveryOfAwardTimeRelated", a.getRecoveryOfAwardTimeRelated()));
      addTimeRecoverySummarySections(a, a.getTimeRecovery());
      addLiablePartySummarySections(a);
    }

    private void addOtherAssetAwardSummarySections(OtherAssetAwardDetail a) {
      addSummarySection(
          "otherAssetAward",
          2,
          buildDateRow("dateOfOrder", a.getDateOfOrder()),
          buildRow("assetDescription", a.getDescription()),
          buildCurrencyRow("valuationAmount", a.getValuationAmount()),
          buildRow(
              "validationCriteria",
              resolveLookupDescription(COMMON_VALUE_VALUATION_BASIS, a.getValuationCriteria())),
          buildDateRow("validationDate", a.getValuationDate()));
      addSummaryTable(
          "awardAndRecovery",
          List.of("awardAndRecovery", "percent", "amount"),
          new Row(
              "case.outcomeSummary.disputed",
              buildPercentageRow("", a.getDisputedPercentage()).value(),
              List.of(formatOptionalCurrency(a.getDisputedAmount()))),
          new Row(
              "case.outcomeSummary.awarded",
              buildPercentageRow("", a.getAwardedPercentage()).value(),
              List.of(formatOptionalCurrency(a.getAwardedAmount()))),
          new Row(
              "case.outcomeSummary.recovered",
              buildPercentageRow("", a.getRecoveredPercentage()).value(),
              List.of(formatOptionalCurrency(a.getRecoveredAmount()))));
      addSummarySection(
          "otherAssetAward",
          0,
          buildRow(
              "awardedBy", resolveLookupDescription(COMMON_VALUE_AWARDED_BY, a.getAwardedBy())),
          buildRow(
              "recovery", resolveLookupDescription(COMMON_VALUE_RECOVERY_ASSET, a.getRecovery())),
          buildRow("noRecoveryDetails", a.getNoRecoveryDetails()),
          buildRow("statutoryChargeExemptReason", a.getStatutoryChargeExemptReason()),
          buildYesNoRow("recoveryOfAwardTimeRelated", a.getRecoveryOfAwardTimeRelated()));
      addTimeRecoverySummarySections(a, a.getTimeRecovery());
      addLiablePartySummarySections(a);
    }

    private void addRecoverySummarySections(BaseAwardDetail a, RecoveryDetail r) {
      if (r == null) {
        return;
      }
      final BigDecimal awardAmount = partiesMapper.awardAmount(a);
      final BigDecimal total =
          sumAmounts(
              r.getSolicitorRecoveryAmount(),
              r.getCourtRecoveryAmount(),
              r.getClientRecoveryAmount());
      addSummarySection(
          "recovery",
          3,
          buildRow("awardType", a.getAwardType()),
          buildRow("awardDescription", a.getDescription()),
          buildCurrencyRow("awardValue", awardAmount));
      addSummaryTable(
          "recovery",
          List.of("recovery", "amount", "dateReceived", "paidToLaa"),
          buildRecoveryRow(
              "solicitor",
              r.getSolicitorRecoveryAmount(),
              r.getSolicitorRecoveryDate(),
              r.getSolicitorAmountPaidToLsc()),
          buildRecoveryRow(
              "court",
              r.getCourtRecoveryAmount(),
              r.getCourtRecoveryDate(),
              r.getCourtAmountPaidToLsc()),
          buildRecoveryRow(
              "client",
              r.getClientRecoveryAmount(),
              r.getClientRecoveryDate(),
              r.getClientAmountPaidToLsc()));
      addSummarySection(
          "recovery",
          0,
          buildCurrencyRow("totalRecovered", total),
          buildCurrencyRow("unrecoveredAmount", sumAmounts(awardAmount).subtract(total)),
          buildYesNoRow("leaveOfCourt", r.getLeaveOfCourtRequiredInd()),
          buildRow("offerDetails", r.getOfferDetails()),
          buildCurrencyRow("offeredAmount", r.getOfferedAmount()));
    }

    private void addTimeRecoverySummarySections(BaseAwardDetail a, TimeRecoveryDetail r) {
      if (r != null) {
        addSummarySection(
            "timeRecovery",
            3,
            buildRow("awardType", a.getAwardType()),
            buildRow("awardDescription", a.getDescription()),
            buildCurrencyRow("awardValue", partiesMapper.awardAmount(a)));
        addSummarySection(
            "awardBecomesEffectiveOn",
            3,
            buildRow("triggeringEvent", r.getTriggeringEvent()),
            buildDateRow("effectiveDate", r.getEffectiveDate()),
            buildRow("timeRelatedRecoveryDetails", r.getTimeRelatedRecoveryDetails()));
      }
    }

    private void addLiablePartySummarySections(BaseAwardDetail award) {
      if (orEmptyList(award.getLiableParties()).isEmpty()) {
        return;
      }
      if (partyContext == null) {
        partyContext =
            lookupService
                .getLiablePartiesMappingContext()
                .blockOptional()
                .orElseThrow(
                    () ->
                        new IllegalStateException("Outcome party lookups could not be retrieved"));
      }
      final List<OpponentDetail> opponents =
          ebsOutcome
              ? orEmptyList(currentCase.getOpponents())
              : client
                  .getAwardLiableParties(outcome.getId(), award.getAwardType(), award.getId())
                  .blockOptional()
                  .orElseThrow(
                      () -> new IllegalStateException("Outcome parties could not be retrieved"));
      for (final var link : award.getLiableParties()) {
        final OpponentDetail opponent =
            opponents.stream().filter(o -> isLinkedParty(o, link)).findFirst().orElse(null);
        if (opponent == null) {
          log.warn(
              "Case {} outcome {} award {} liable party {} has unresolved opponent id {}",
              currentCase.getCaseReferenceNumber(),
              outcome.getId(),
              award.getId(),
              link.getId(),
              link.getOpponentId());
          addSummarySection(
              "liableParty", 3, new Row("case.liableParties.partyDetailsUnavailable", ""));
          continue;
        }
        addSummarySection(
            "liableParty",
            3,
            buildRow(
                "partyName",
                OpponentUtil.getPartyName(
                    opponent, orEmptyList(partyContext.getContactTitle().getContent()))),
            buildRow("partyAddress", partiesMapper.compactAddress(opponent.getAddress())),
            buildRow("partyType", opponent.getType()),
            buildRow(
                "relationshipToCase",
                OpponentUtil.getRelationshipToCase(
                        opponent,
                        orEmptyList(partyContext.getOrganisationRelationshipsToCase().getContent()),
                        orEmptyList(partyContext.getIndividualRelationshipsToCase().getContent()))
                    .getDescription()));
      }
    }

    /** EBS outcomes link parties by EBS party id; local drafts by CAAB opponent id. */
    private boolean isLinkedParty(OpponentDetail opponent, LiablePartyDetail link) {
      if (!ebsOutcome) {
        return Objects.equals(opponent.getId(), link.getOpponentId());
      }
      return link.getOpponentId() != null
          && Objects.equals(opponent.getEbsId(), link.getOpponentId().toString());
    }

    private Section buildDischargeSummarySection() {
      if (outcome.getDischargeCaseInd() == null
          && outcome.getClientContinueInd() == null
          && !StringUtils.hasLength(outcome.getDischargeReason())
          && !StringUtils.hasLength(outcome.getOtherDetails())) {
        return null;
      }
      final List<Row> rows = new ArrayList<>();
      // A submitted outcome never answers Discharge Case, so only a draft shows it unanswered.
      if (!ebsOutcome || outcome.getDischargeCaseInd() != null) {
        rows.add(buildYesNoRow("dischargeCase", outcome.getDischargeCaseInd()));
      }
      rows.add(
          buildRow(
              "dischargeReason",
              resolveLookupDescription("XXCCMS_DISCHARGE_REASON", outcome.getDischargeReason())));
      rows.add(buildYesNoRow("clientContinuing", outcome.getClientContinueInd()));
      rows.add(buildRow("dischargeOtherDetails", outcome.getOtherDetails()));
      return new Section("case.outcomeSummary.discharge", 2, List.copyOf(rows));
    }

    private String resolveLookupDescription(String type, String code) {
      if (!StringUtils.hasText(code)) {
        return "";
      }
      final var values =
          lookups.computeIfAbsent(
              type,
              key -> {
                final var response =
                    lookupService
                        .getCommonValues(key)
                        .blockOptional()
                        .orElseThrow(
                            () ->
                                new IllegalStateException(
                                    "Outcome lookup could not be retrieved: " + key));
                return orEmptyList(response.getContent());
              });
      return values.stream()
          .filter(v -> code.equals(v.getCode()))
          .map(CommonLookupValueDetail::getDescription)
          .filter(Objects::nonNull)
          .findFirst()
          .orElseGet(
              () -> {
                log.warn("No outcome summary lookup description for {} code {}", type, code);
                return code;
              });
    }

    private void addSummarySection(String title, int level, Row... rows) {
      sections.add(new Section("case.outcomeSummary." + title, level, List.of(rows)));
    }

    private void addSummaryTable(String title, List<String> columns, Row... rows) {
      sections.add(
          new Section(
              "case.outcomeSummary." + title,
              0,
              List.of(rows),
              columns.stream().map(c -> c.isEmpty() ? "" : "case.outcomeSummary." + c).toList()));
    }
  }

  private static Row buildRecoveryRow(
      String label, BigDecimal amount, Date received, BigDecimal paid) {
    return new Row(
        "case.outcomeSummary." + label,
        buildCurrencyRow("", amount).value(),
        List.of(buildDateRow("", received).value(), buildCurrencyRow("", paid).value()));
  }

  private static String resolveDisplayValue(StringDisplayValue value) {
    return value == null
        ? ""
        : DisplayUtil.getDisplayValue(value, Objects.requireNonNullElse(value.getId(), ""));
  }

  private static Row buildRow(String label, Object value) {
    return new Row("case.outcomeSummary." + label, value == null ? "" : value.toString());
  }

  private static Row buildCurrencyRow(String label, BigDecimal value) {
    return buildRow(label, NumberFormat.getCurrencyInstance(Locale.UK).format(sumAmounts(value)));
  }

  private static String formatOptionalCurrency(BigDecimal value) {
    return value == null ? "" : buildCurrencyRow("", value).value();
  }

  private static Row buildPercentageRow(String label, BigDecimal value) {
    return buildRow(label, value == null ? "" : value + "%");
  }

  private static Row buildDateRow(String label, Date value) {
    return buildRow(label, value == null ? "" : DateUtils.convertToComponentDate(value));
  }

  private static Row buildYesNoRow(String label, Boolean value) {
    return buildRow(label, value == null ? "" : value ? "Yes" : "No");
  }

  private static BigDecimal sumAmounts(BigDecimal... values) {
    return Stream.of(values).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private static <T> List<T> orEmptyList(List<T> value) {
    return value == null ? List.of() : value;
  }
}
