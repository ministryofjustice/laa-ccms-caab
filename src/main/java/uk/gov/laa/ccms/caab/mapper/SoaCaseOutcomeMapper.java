package uk.gov.laa.ccms.caab.mapper;

import static uk.gov.laa.ccms.caab.mapper.NullableMapper.unwrap;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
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
import uk.gov.laa.ccms.caab.util.AwardUtil;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.Award;
import uk.gov.laa.ccms.soa.gateway.model.CaseDetail;
import uk.gov.laa.ccms.soa.gateway.model.ContactDetail;
import uk.gov.laa.ccms.soa.gateway.model.CostAward;
import uk.gov.laa.ccms.soa.gateway.model.Discharge;
import uk.gov.laa.ccms.soa.gateway.model.FinancialAward;
import uk.gov.laa.ccms.soa.gateway.model.LandAward;
import uk.gov.laa.ccms.soa.gateway.model.LarDetails;
import uk.gov.laa.ccms.soa.gateway.model.OfferedAmount;
import uk.gov.laa.ccms.soa.gateway.model.OtherAsset;
import uk.gov.laa.ccms.soa.gateway.model.OtherParty;
import uk.gov.laa.ccms.soa.gateway.model.OtherPartyOrganisation;
import uk.gov.laa.ccms.soa.gateway.model.OutcomeDetail;
import uk.gov.laa.ccms.soa.gateway.model.ProceedingDetail;
import uk.gov.laa.ccms.soa.gateway.model.RecordHistory;
import uk.gov.laa.ccms.soa.gateway.model.RecoveredAmount;
import uk.gov.laa.ccms.soa.gateway.model.Recovery;
import uk.gov.laa.ccms.soa.gateway.model.RecoveryAmount;
import uk.gov.laa.ccms.soa.gateway.model.ServiceAddress;
import uk.gov.laa.ccms.soa.gateway.model.SubmittedApplicationDetails;
import uk.gov.laa.ccms.soa.gateway.model.TimeRelatedAward;
import uk.gov.laa.ccms.soa.gateway.model.Valuation;

/**
 * Builds the SOA "Outcome" case update from a provider's draft outcome and awards. Ports the legacy
 * PUI's {@code EBSCaseClient.updateCaseWithOutcome} / {@code CaseToEBSCaseConverter} conversions,
 * so every proceeding outcome and award in the draft is sent together in one update.
 */
@Component
@RequiredArgsConstructor
public class SoaCaseOutcomeMapper {

  static final String COST_AWARD_CATEGORY = "CostAward";
  static final String FINANCIAL_AWARD_CATEGORY = "FinancialAward";
  static final String LAND_AWARD_CATEGORY = "LandAward";
  static final String OTHER_ASSET_AWARD_CATEGORY = "OtherAssetAward";

  private final SoaApplicationMapper soaApplicationMapper;

  /**
   * Maps the draft outcome to the SOA case detail sent with an "Outcome" update.
   *
   * @param currentCase the case, as held in EBS.
   * @param draft the provider's draft outcome and awards.
   * @param awardParties the opponents linked to each award, keyed by the award's TDS id.
   * @param caseDocs the registered outcome documents to attach.
   * @param user the submitting user, recorded as the case's last updater.
   * @return the SOA case detail.
   */
  public CaseDetail toCaseDetail(
      final ApplicationDetail currentCase,
      final CaseOutcomeDetail draft,
      final Map<Integer, List<OpponentDetail>> awardParties,
      final List<BaseEvidenceDocumentDetail> caseDocs,
      final UserDetail user) {

    final List<Award> awards = new ArrayList<>();
    list(draft.getCostAwards())
        .forEach(award -> awards.add(toCostAward(award, partyIds(award, awardParties))));
    list(draft.getFinancialAwards())
        .forEach(award -> awards.add(toFinancialAward(award, partyIds(award, awardParties))));
    list(draft.getLandAwards())
        .forEach(award -> awards.add(toLandAward(award, partyIds(award, awardParties))));
    list(draft.getOtherAssetAwards())
        .forEach(award -> awards.add(toOtherAssetAward(award, partyIds(award, awardParties))));

    final SubmittedApplicationDetails applicationDetails =
        new SubmittedApplicationDetails()
            .proceedings(
                list(draft.getProceedingOutcomes()).stream().map(this::toProceeding).toList())
            .otherParties(
                newAwardParties(currentCase, awardParties).stream()
                    .map(this::toOtherParty)
                    .toList())
            .larDetails(
                new LarDetails()
                    .larScopeFlag(currentCase.getLarScopeFlag())
                    .legalHelpOfficeCode(unwrap(draft.getOfficeCode()))
                    .legalHelpUfn(unwrap(draft.getUniqueFileNo())))
            .meansAssessmentAmended(false)
            .meritsAssessmentAmended(false);

    return new CaseDetail()
        .caseReferenceNumber(currentCase.getCaseReferenceNumber())
        .recordHistory(toRecordHistory(currentCase, user))
        .preCertificateCosts(zeroIfNull(unwrap(draft.getPreCertificateCosts())))
        .legalHelpCosts(zeroIfNull(unwrap(draft.getLegalCosts())))
        .awards(awards)
        .dischargeStatus(toDischarge(draft))
        .applicationDetails(applicationDetails)
        // soa-gateway reads these to decide the amendment type, so they must not be null.
        .availableFunctions(new ArrayList<>(list(currentCase.getAvailableFunctions())))
        .caseDocs(list(caseDocs).stream().map(soaApplicationMapper::toSoaCaseDoc).toList());
  }

  /**
   * The award parties EBS does not hold against the case yet, which legacy sends as other parties
   * so the awards can reference them. Parties already on the case are matched on their EBS id.
   */
  List<OpponentDetail> newAwardParties(
      final ApplicationDetail currentCase, final Map<Integer, List<OpponentDetail>> awardParties) {
    final List<String> caseOpponentIds =
        list(currentCase.getOpponents()).stream()
            .map(OpponentDetail::getEbsId)
            .filter(Objects::nonNull)
            .toList();
    final Map<String, OpponentDetail> distinct = new LinkedHashMap<>();
    Optional.ofNullable(awardParties).map(Map::values).stream()
        .flatMap(Collection::stream)
        .flatMap(parties -> list(parties).stream())
        .filter(party -> StringUtils.hasText(party.getEbsId()))
        .filter(party -> !caseOpponentIds.contains(party.getEbsId()))
        .forEach(party -> distinct.putIfAbsent(party.getEbsId(), party));
    return new ArrayList<>(distinct.values());
  }

  /**
   * As legacy's {@code convertToEBSOtherParty}, a new award party is sent with its address and
   * contact details, which the shared application mapping leaves out.
   */
  OtherParty toOtherParty(final OpponentDetail opponent) {
    final OtherParty otherParty = soaApplicationMapper.toSoaOtherParty(opponent);
    if (otherParty == null) {
      return null;
    }
    if (otherParty.getPerson() != null) {
      otherParty
          .getPerson()
          .address(soaApplicationMapper.toSoaAddressDetail(opponent.getAddress()))
          .contactDetails(toContactDetail(opponent));
    }
    if (otherParty.getOrganisation() != null) {
      final OtherPartyOrganisation organisation = otherParty.getOrganisation();
      if (organisation.getAddress() == null) {
        organisation.address(soaApplicationMapper.toSoaAddressDetail(opponent.getAddress()));
      }
      organisation.contactDetails(toContactDetail(opponent));
    }
    return otherParty;
  }

  private ContactDetail toContactDetail(final OpponentDetail opponent) {
    return new ContactDetail()
        .emailAddress(opponent.getEmailAddress())
        .mobileNumber(opponent.getTelephoneMobile())
        .telephoneHome(opponent.getTelephoneHome())
        .telephoneWork(opponent.getTelephoneWork())
        .fax(opponent.getFaxNumber());
  }

  /** As in legacy, the submitting user is recorded as the last updater of the case. */
  RecordHistory toRecordHistory(final ApplicationDetail currentCase, final UserDetail user) {
    return new RecordHistory()
        .dateCreated(currentCase.getDateCreated())
        .dateLastUpdated(new Date())
        .lastUpdatedBy(
            new uk.gov.laa.ccms.soa.gateway.model.UserDetail()
                .userLoginId(user.getLoginId())
                .userName(user.getUsername())
                .userType(user.getUserType()));
  }

  ProceedingDetail toProceeding(final ProceedingOutcomeDetail outcome) {
    return new ProceedingDetail()
        .proceedingCaseId(outcome.getProceedingCaseId())
        .outcome(
            new OutcomeDetail()
                .additionalResultInfo(outcome.getResultInfo())
                .altAcceptanceReason(outcome.getAdrInfo())
                .altDisputeResolution(outcome.getAlternativeResolution())
                .courtCode(outcome.getCourtCode())
                .outcomeCourtCaseNumber(outcome.getOutcomeCourtCaseNo())
                .finalWorkDate(outcome.getDateOfFinalWork())
                .resolutionMethod(outcome.getResolutionMethod())
                .result(code(outcome.getResult()))
                .stageEnd(code(outcome.getStageEnd()))
                .widerBenefits(outcome.getWiderBenefits()));
  }

  /** As in legacy, discharge details are sent with every outcome, requested or not. */
  Discharge toDischarge(final CaseOutcomeDetail draft) {
    return new Discharge()
        .reason(draft.getDischargeReason())
        .clientContinuePvtInd(Boolean.TRUE.equals(draft.getClientContinueInd()))
        .otherDetails(draft.getOtherDetails());
  }

  Award toCostAward(final CostAwardDetail award, final List<String> liableParties) {
    return award(award, COST_AWARD_CATEGORY)
        .costAward(
            new CostAward()
                .awardedBy(award.getAwardedBy())
                .courtAssessmentStatus(award.getCourtAssessmentStatus())
                .certificateCostRateLsc(zeroIfNull(award.getCertificateCostLsc()))
                .certificateCostRateMarket(zeroIfNull(award.getCertificateCostMarket()))
                .interestAwardedRate(award.getInterestAwardedRate())
                .orderDate(award.getDateOfOrder())
                .interestAwardedStartDate(award.getInterestStartDate())
                .orderDateServed(award.getOrderServedDate())
                .otherDetails(award.getOtherDetails())
                .preCertificateAwardLsc(zeroIfNull(award.getPreCertificateLscCost()))
                .preCertificateAwardOth(zeroIfNull(award.getPreCertificateOtherCost()))
                .liableParties(liableParties)
                .recovery(toRecovery(award.getRecovery(), AwardUtil.awardAmount(award)))
                .serviceAddress(
                    address(
                        award.getAddressLine1(),
                        award.getAddressLine2(),
                        award.getAddressLine3())));
  }

  Award toFinancialAward(final FinancialAwardDetail award, final List<String> liableParties) {
    return award(award, FINANCIAL_AWARD_CATEGORY)
        .financialAward(
            new FinancialAward()
                .amount(award.getAwardAmount() != null ? award.getAwardAmount() : award.getAmount())
                .awardedBy(award.getAwardedBy())
                .awardJustifications(award.getAwardJustifications())
                .interimAward(toInterimAward(award.getInterimAward()))
                .orderDate(award.getDateOfOrder())
                .orderDateServed(award.getOrderServedDate())
                .statutoryChangeReason(award.getStatutoryChargeExemptReason())
                .liableParties(liableParties)
                .recovery(toRecovery(award.getRecovery(), AwardUtil.awardAmount(award)))
                .serviceAddress(
                    address(
                        award.getAddressLine1(), award.getAddressLine2(), award.getAddressLine3()))
                .otherDetails(award.getOtherDetails()));
  }

  Award toLandAward(final LandAwardDetail award, final List<String> otherProprietors) {
    return award(award, LAND_AWARD_CATEGORY)
        .landAward(
            new LandAward()
                .awardedBy(award.getAwardedBy())
                .awardedPercentage(award.getAwardedPercentage())
                .description(award.getDescription())
                .disputedPercentage(award.getDisputedPercentage())
                // As in legacy, equity is derived rather than taken as stored.
                .equity(AwardUtil.equity(award).toPlainString())
                .landChargeRegistration(award.getLandChargeRegistration())
                .mortgageAmountDue(award.getMortgageAmountDue())
                .noRecoveryDetails(award.getNoRecoveryDetails())
                .orderDate(award.getDateOfOrder())
                .otherProprietors(otherProprietors.isEmpty() ? null : otherProprietors)
                .recovery(award.getRecovery())
                .registrationRef(award.getRegistrationReference())
                .statChargeExemptReason(award.getStatutoryChargeExemptReason())
                .titleNo(award.getTitleNumber())
                .propertyAddress(
                    address(
                        award.getAddressLine1(), award.getAddressLine2(), award.getAddressLine3()))
                .valuation(
                    new Valuation()
                        .amount(award.getValuationAmount())
                        .criteria(award.getValuationCriteria())
                        .date(award.getValuationDate()))
                .timeRelatedAward(
                    Boolean.TRUE.equals(award.getRecoveryOfAwardTimeRelated())
                        ? toTimeRelatedAward(award, award.getTimeRecovery())
                        : null));
  }

  Award toOtherAssetAward(final OtherAssetAwardDetail award, final List<String> heldBy) {
    return award(award, OTHER_ASSET_AWARD_CATEGORY)
        .otherAsset(
            new OtherAsset()
                .awardedAmount(award.getAwardedAmount())
                .awardedBy(award.getAwardedBy())
                .awardedPercentage(award.getAwardedPercentage())
                .description(award.getDescription())
                .disputedAmount(award.getDisputedAmount())
                .disputedPercentage(award.getDisputedPercentage())
                .heldBy(heldBy.isEmpty() ? null : heldBy)
                .noRecoveryDetails(award.getNoRecoveryDetails())
                .orderDate(award.getDateOfOrder())
                .recoveredAmount(award.getRecoveredAmount())
                .recoveredPercentage(award.getRecoveredPercentage())
                .recovery(award.getRecovery())
                .statChargeExemptReason(award.getStatutoryChargeExemptReason())
                .valuation(
                    new Valuation()
                        .amount(award.getValuationAmount())
                        .criteria(award.getValuationCriteria())
                        .date(award.getValuationDate()))
                .timeRelatedAward(
                    Boolean.TRUE.equals(award.getRecoveryOfAwardTimeRelated())
                        ? toTimeRelatedAward(award, award.getTimeRecovery())
                        : null));
  }

  /**
   * The award value is the parent award's, which legacy copies onto the recovery and the summary
   * shows, rather than the amount stored against the recovery.
   */
  Recovery toRecovery(final RecoveryDetail recovery, final BigDecimal parentAwardAmount) {
    if (recovery == null) {
      return null;
    }
    final BigDecimal awardValue = zeroIfNull(parentAwardAmount);
    return new Recovery()
        .awardValue(awardValue)
        .leaveOfCourtReqdInd(recovery.getLeaveOfCourtRequiredInd())
        .recoveredAmount(
            new RecoveredAmount()
                .solicitor(
                    recoveryAmount(
                        recovery.getSolicitorRecoveryAmount(),
                        recovery.getSolicitorAmountPaidToLsc(),
                        recovery.getSolicitorRecoveryDate()))
                .court(
                    recoveryAmount(
                        recovery.getCourtRecoveryAmount(),
                        recovery.getCourtAmountPaidToLsc(),
                        recovery.getCourtRecoveryDate()))
                .client(
                    recoveryAmount(
                        recovery.getClientRecoveryAmount(),
                        recovery.getClientAmountPaidToLsc(),
                        recovery.getClientRecoveryDate())))
        .offeredAmount(
            new OfferedAmount()
                .amount(zeroIfNull(recovery.getOfferedAmount()))
                .conditionsOfOffer(
                    StringUtils.hasText(recovery.getOfferDetails())
                        ? recovery.getOfferDetails()
                        : recovery.getConditionsOfOffer()))
        // As in legacy, the unrecovered amount is derived rather than taken as entered.
        .unRecoveredAmount(
            awardValue
                .subtract(zeroIfNull(recovery.getSolicitorRecoveryAmount()))
                .subtract(zeroIfNull(recovery.getCourtRecoveryAmount()))
                .subtract(zeroIfNull(recovery.getClientRecoveryAmount())));
  }

  /**
   * As in legacy, the amount, description and award type come from the parent land or other asset
   * award, as shown on the summary; the trigger, date and details are the time recovery's own.
   */
  TimeRelatedAward toTimeRelatedAward(
      final BaseAwardDetail award, final TimeRecoveryDetail recovery) {
    if (recovery == null) {
      return null;
    }
    return new TimeRelatedAward()
        .amount(AwardUtil.awardAmount(award))
        .awardDate(recovery.getEffectiveDate())
        .awardTriggeringEvent(recovery.getTriggeringEvent())
        .awardType(award.getAwardCode())
        .description(award.getDescription())
        .otherDetails(recovery.getTimeRelatedRecoveryDetails());
  }

  /** EBS holds the interim award as a number; legacy converts the selected code directly. */
  BigDecimal toInterimAward(final String interimAward) {
    if (!StringUtils.hasText(interimAward)) {
      return null;
    }
    try {
      return new BigDecimal(interimAward.trim());
    } catch (NumberFormatException e) {
      throw new IllegalStateException("Invalid interim award value: " + interimAward, e);
    }
  }

  private Award award(final BaseAwardDetail award, final String awardCategory) {
    return new Award()
        .awardId(award.getEbsId())
        .awardType(award.getAwardCode())
        .awardCategory(awardCategory);
  }

  /** Legacy skips parties without an EBS id; an unsaved party cannot be referenced. */
  private List<String> partyIds(
      final BaseAwardDetail award, final Map<Integer, List<OpponentDetail>> awardParties) {
    return Optional.ofNullable(awardParties).map(parties -> parties.get(award.getId())).stream()
        .flatMap(Collection::stream)
        .map(OpponentDetail::getEbsId)
        .filter(StringUtils::hasText)
        .distinct()
        .toList();
  }

  private RecoveryAmount recoveryAmount(
      final BigDecimal amount, final BigDecimal paidToLsc, final Date dateReceived) {
    return new RecoveryAmount()
        .amount(zeroIfNull(amount))
        .paidToLsc(zeroIfNull(paidToLsc))
        .dateReceived(dateReceived);
  }

  /** Legacy's outcome and award getters return 0.00 in place of an unset amount. */
  private static BigDecimal zeroIfNull(final BigDecimal amount) {
    return amount == null ? new BigDecimal("0.00") : amount;
  }

  private ServiceAddress address(
      final String addressLine1, final String addressLine2, final String addressLine3) {
    return new ServiceAddress()
        .addressLine1(addressLine1)
        .addressLine2(addressLine2)
        .addressLine3(addressLine3);
  }

  private String code(final StringDisplayValue value) {
    return value == null ? null : value.getId();
  }

  private static <T> List<T> list(final List<T> values) {
    return values == null ? List.of() : values;
  }
}
