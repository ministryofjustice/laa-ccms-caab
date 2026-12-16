package uk.gov.laa.ccms.caab.service;

import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.AWARD_TYPE_COST;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.AWARD_TYPE_FINANCIAL;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.AWARD_TYPE_LAND;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.AWARD_TYPE_OTHER_ASSET;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.OPPONENT_TYPE_ORGANISATION;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_ORGANISATION_TYPES;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.PreCertificateAndLegalHelpCostsFormData;
import uk.gov.laa.ccms.caab.bean.award.CostAwardFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualLiablePartyFlow;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentOtherDetailsFormData;
import uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.CaabApiClientException;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.CostAwardMapper;
import uk.gov.laa.ccms.caab.mapper.LiablePartiesDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.OpponentMapper;
import uk.gov.laa.ccms.caab.model.AddressDetail;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeCostsRequest;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardRequest;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardRequest;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardRequest;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.RecoveryRequest;
import uk.gov.laa.ccms.caab.model.TimeRecoveryRequest;
import uk.gov.laa.ccms.caab.model.sections.LiablePartiesDisplay;
import uk.gov.laa.ccms.caab.util.OpponentUtil;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;

/** Service class to handle Case Outcomes. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CaseOutcomeService {

  private final CaabApiClient caabApiClient;
  private final LookupService lookupService;
  private final LiablePartiesDisplayMapper liablePartiesDisplayMapper;
  private final CostAwardMapper costAwardMapper;
  private final OpponentMapper opponentMapper;

  /** Saves validated costs on Next without replacing the outcome or its children. */
  public void updatePreCertificateAndLegalHelpCosts(
      final String caseReferenceNumber,
      final Integer providerId,
      final PreCertificateAndLegalHelpCostsFormData form,
      final String loginId) {
    final CaseOutcomeDetail outcome = requireCaseOutcome(caseReferenceNumber, providerId);
    final var details =
        new CaseOutcomeCostsRequest()
            .caseReferenceNumber(caseReferenceNumber)
            .providerId(String.valueOf(providerId))
            .preCertificateCosts(costAmount(form.getPreCertificateCosts()))
            .legalCosts(costAmount(form.getLegalHelpCosts()))
            .officeCode(
                StringUtils.hasText(form.getOfficeCode()) ? form.getOfficeCode().trim() : null)
            .uniqueFileNo(
                StringUtils.hasText(form.getUniqueFileNumber())
                    ? form.getUniqueFileNumber().trim()
                    : null);
    caabApiClient.updateCaseOutcomeCosts(outcome.getId(), loginId, details).block();
  }

  private BigDecimal costAmount(final String value) {
    return StringUtils.hasText(value) ? new BigDecimal(value.trim()) : BigDecimal.ZERO;
  }

  /** Loads both pages of an editable individual linked to the requested award. */
  public IndividualLiablePartyFlow getIndividualLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId) {
    final var opponent =
        requireIndividualLiableParty(caseReference, providerId, awardPath, awardId, opponentId)
            .opponent();
    final var flow =
        new IndividualLiablePartyFlow(caseReference, providerId, awardPath, awardId, opponentId);
    flow.setContactDetails(
        opponentMapper.toIndividualOpponentFormData(opponent, null, null, null, null, true));
    flow.setOtherDetails(opponentMapper.toIndividualOpponentOtherDetailsFormData(opponent));
    return flow;
  }

  /** Saves contact changes on Next without persisting draft changes from Other Details. */
  public void updateIndividualLiablePartyContactDetails(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId,
      final String loginId,
      final IndividualOpponentFormData contact) {
    final var party =
        requireIndividualLiableParty(caseReference, providerId, awardPath, awardId, opponentId);
    final var updated = opponentMapper.toIndividualOpponent(contact);
    opponentMapper.updateIndividualOtherDetails(
        opponentMapper.toIndividualOpponentOtherDetailsFormData(party.opponent()), updated);
    updateAwardLiableParty(party, loginId, updated);
  }

  /** Saves Other Details while retaining the latest persisted contact details. */
  public void updateIndividualLiablePartyOtherDetails(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId,
      final String loginId,
      final IndividualOpponentOtherDetailsFormData other) {
    final var party =
        requireIndividualLiableParty(caseReference, providerId, awardPath, awardId, opponentId);
    opponentMapper.updateIndividualOtherDetails(other, party.opponent());
    updateAwardLiableParty(party, loginId, party.opponent());
  }

  /**
   * Validated ownership context for updating an award-linked individual.
   *
   * @param outcome the owning case outcome
   * @param award the award to which the opponent is linked
   * @param opponent the editable individual
   */
  private record AwardParty(
      CaseOutcomeDetail outcome, BaseAwardDetail award, OpponentDetail opponent) {}

  /**
   * Loads an award-linked individual and checks that it is award-created and not shared.
   *
   * @param caseReference the case reference number
   * @param providerId the provider owning the case
   * @param awardPath the award type's URL path segment
   * @param awardId the award containing the party
   * @param opponentId the individual to load
   * @return the owning case outcome, award and editable opponent
   * @throws CaabApplicationException if the award or party is unavailable or not editable
   * @throws IllegalStateException if the case has no outcome
   */
  private AwardParty requireIndividualLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId) {
    final var party =
        requireAwardLiableParty(caseReference, providerId, awardPath, awardId, opponentId);
    if (!"Individual".equals(party.opponent().getType())
        || !isAwardCreatedUnshared(party.opponent())) {
      throw new CaabApplicationException("This individual party cannot be edited");
    }
    return party;
  }

  /**
   * Loads an award-linked organisation, which may be award-created, shared or a case opponent.
   *
   * @throws CaabApplicationException if the award or organisation is unavailable
   */
  private AwardParty requireOrganisationLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId) {
    final var party =
        requireAwardLiableParty(caseReference, providerId, awardPath, awardId, opponentId);
    if (!OpponentUtil.isOrganisation(party.opponent())) {
      throw new CaabApplicationException("This organisation party cannot be edited");
    }
    return party;
  }

  /** Loads an opponent linked to the requested award within the case's outcome. */
  private AwardParty requireAwardLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId) {
    final var outcome = requireCaseOutcome(caseReference, providerId);
    final var award = requireAward(outcome, awardTypeForPath(awardPath), awardId);
    final var opponents =
        caabApiClient
            .getAwardLiableParties(outcome.getId(), award.getAwardType(), awardId)
            .blockOptional()
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve award parties"));
    final var opponent =
        opponents.stream()
            .filter(candidate -> opponentId.equals(candidate.getId()))
            .findFirst()
            .orElseThrow(
                () -> new CaabApplicationException("Opponent is not linked to the selected award"));
    return new AwardParty(outcome, award, opponent);
  }

  /**
   * Checks whether a party was created within an award and is not shared, so all of its details may
   * be edited. Other organisations may only have their relationships edited.
   *
   * @param opponent the party to check
   * @return true for non-shared parties with an AWARD-prefixed EBS id
   */
  private static boolean isAwardCreatedUnshared(final OpponentDetail opponent) {
    return StringUtils.startsWithIgnoreCase(opponent.getEbsId(), "AWARD")
        && !Boolean.TRUE.equals(opponent.getSharedInd());
  }

  /**
   * Loads an award-linked organisation for editing. Award-created organisations are marked
   * editable; shared organisations and case opponents are not, so only their relationships may be
   * changed.
   *
   * @param caseReference the case reference number
   * @param providerId the provider owning the case
   * @param awardPath the award type's URL path segment
   * @param awardId the award containing the party
   * @param opponentId the organisation to load
   * @return the organisation's form data, with display values for its read-only summary
   */
  public OrganisationOpponentFormData getOrganisationLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId) {
    final var opponent =
        requireOrganisationLiableParty(caseReference, providerId, awardPath, awardId, opponentId)
            .opponent();
    final String countryCode =
        Optional.ofNullable(opponent.getAddress()).map(AddressDetail::getCountry).orElse(null);
    final String organisationType =
        describeCode(
            opponent.getOrganisationType(),
            code -> lookupService.getCommonValue(COMMON_VALUE_ORGANISATION_TYPES, code));
    final String country = describeCode(countryCode, lookupService::getCountry);
    return opponentMapper.toOrganisationOpponentFormData(
        opponent, null, organisationType, null, null, country, isAwardCreatedUnshared(opponent));
  }

  private static String describeCode(
      final String code, final Function<String, Mono<Optional<CommonLookupValueDetail>>> lookup) {
    if (!StringUtils.hasText(code)) {
      return null;
    }
    return lookup
        .apply(code)
        .blockOptional()
        .flatMap(Function.identity())
        .map(CommonLookupValueDetail::getDescription)
        .orElse(code);
  }

  /**
   * Saves an award-linked organisation. All details of an award-created organisation are updated;
   * only the relationships and other information of any other organisation are updated.
   *
   * @param caseReference the case reference number
   * @param providerId the provider owning the case
   * @param awardPath the award type's URL path segment
   * @param awardId the award containing the party
   * @param opponentId the organisation to update
   * @param loginId the user performing the update
   * @param organisation the validated organisation details
   */
  public void updateOrganisationLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer opponentId,
      final String loginId,
      final OrganisationOpponentFormData organisation) {
    final var party =
        requireOrganisationLiableParty(caseReference, providerId, awardPath, awardId, opponentId);
    final var opponent = party.opponent();
    if (isAwardCreatedUnshared(opponent)) {
      opponentMapper.updateOrganisationDetails(organisation, opponent);
    } else {
      opponent.setRelationshipToCase(organisation.getRelationshipToCase());
      opponent.setRelationshipToClient(organisation.getRelationshipToClient());
      opponent.setOtherInformation(organisation.getOtherInformation());
    }
    updateAwardLiableParty(party, loginId, opponent);
  }

  /**
   * Persists an opponent's details using its validated case-outcome and award scope.
   *
   * @param party the validated ownership and opponent identity
   * @param loginId the user performing the update
   * @param opponent the updated opponent payload
   */
  private void updateAwardLiableParty(
      final AwardParty party, final String loginId, final OpponentDetail opponent) {
    caabApiClient
        .updateAwardLiableParty(
            party.outcome().getId(),
            party.award().getAwardType(),
            party.award().getId(),
            party.opponent().getId(),
            loginId,
            opponent)
        .block();
  }

  /** Checks the case/provider and award scope without loading unrelated opponent forms. */
  public void validatePartyAward(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId) {
    requireAward(
        requireCaseOutcome(caseReference, providerId), awardTypeForPath(awardPath), awardId);
  }

  /** Saves all individual details through the atomic outcome/award endpoint. */
  public void createIndividualLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final String loginId,
      final IndividualOpponentFormData contact,
      final IndividualOpponentOtherDetailsFormData other) {
    final CaseOutcomeDetail outcome = requireCaseOutcome(caseReference, providerId);
    final BaseAwardDetail award = requireAward(outcome, awardTypeForPath(awardPath), awardId);
    final var opponent = opponentMapper.toIndividualOpponent(contact);
    opponentMapper.updateIndividualOtherDetails(other, opponent);
    caabApiClient
        .createAwardLiableParty(outcome.getId(), award.getAwardType(), awardId, loginId, opponent)
        .block();
  }

  /**
   * Creates an organisation, either shared from the organisation search or newly entered, and links
   * it to the award through the atomic outcome/award endpoint.
   *
   * @param caseReference the case reference number
   * @param providerId the provider owning the case
   * @param awardPath the award type's URL path segment
   * @param awardId the award receiving the new party
   * @param loginId the user performing the update
   * @param organisation the validated organisation details
   */
  public void createOrganisationLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final String loginId,
      final OrganisationOpponentFormData organisation) {
    final CaseOutcomeDetail outcome = requireCaseOutcome(caseReference, providerId);
    final BaseAwardDetail award = requireAward(outcome, awardTypeForPath(awardPath), awardId);
    final OpponentDetail opponent = opponentMapper.toOrganisationOpponent(organisation);
    opponent.setType(OPPONENT_TYPE_ORGANISATION);
    caabApiClient
        .createAwardLiableParty(outcome.getId(), award.getAwardType(), awardId, loginId, opponent)
        .block();
  }

  /**
   * Checks whether another organisation linked to the award is the same organisation, by party id
   * (or EBS id, which holds the party id for shared organisations), or has the same name, ignoring
   * case and extra whitespace. Names are not compared when both organisations come from the search,
   * as different organisations, such as branches, can share a name.
   *
   * @param caseReference the case reference number
   * @param providerId the provider owning the case
   * @param awardPath the award type's URL path segment
   * @param awardId the award to check
   * @param organisation the organisation being added or edited
   * @param excludeOpponentId the organisation being edited, or null when adding
   * @return true when a matching organisation is already linked to the award
   */
  public boolean hasDuplicateOrganisationLiableParty(
      final String caseReference,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final OrganisationOpponentFormData organisation,
      @Nullable final Integer excludeOpponentId) {
    final String partyId = organisation.getPartyId();
    final String name = normaliseName(organisation.getOrganisationName());
    return getAwardLiableParties(caseReference, providerId, awardPath, awardId).stream()
        .filter(OpponentUtil::isOrganisation)
        .filter(opponent -> !Objects.equals(opponent.getId(), excludeOpponentId))
        .anyMatch(
            opponent ->
                (StringUtils.hasText(partyId)
                        && (partyId.equals(opponent.getPartyId())
                            || (Boolean.TRUE.equals(opponent.getSharedInd())
                                && partyId.equals(opponent.getEbsId()))))
                    || ((!StringUtils.hasText(partyId) || !isFromSearch(opponent))
                        && !name.isEmpty()
                        && name.equals(normaliseName(opponent.getOrganisationName()))));
  }

  /** Whether an organisation has an EBS party identity, rather than being entered by the user. */
  private static boolean isFromSearch(final OpponentDetail opponent) {
    return StringUtils.hasText(opponent.getPartyId())
        || Boolean.TRUE.equals(opponent.getSharedInd());
  }

  /**
   * Normalises an organisation name for duplicate comparison.
   *
   * @param name the organisation name
   * @return the trimmed, lower-case name with internal whitespace collapsed, or empty if blank
   */
  public static String normaliseName(@Nullable final String name) {
    return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }

  /** Deletes only the selected award, without replacing the case outcome aggregate. */
  public void deleteAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardType,
      final Integer awardId,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome = requireCaseOutcome(caseReferenceNumber, providerId);
    requireAward(caseOutcome, awardType, awardId);
    caabApiClient.deleteAward(caseOutcome.getId(), awardType, awardId, loginId).block();
  }

  /** Retrieves an existing provider-scoped outcome with the id required by its editing journeys. */
  public CaseOutcomeDetail requireCaseOutcome(
      final String caseReferenceNumber, final Integer providerId) {
    final CaseOutcomeDetail outcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: "
                            + caseReferenceNumber));
    requireCaseOutcomeId(outcome, caseReferenceNumber);
    return outcome;
  }

  private BaseAwardDetail requireAward(
      final CaseOutcomeDetail caseOutcome, final String awardType, final Integer awardId) {
    final List<? extends BaseAwardDetail> awards =
        switch (awardType) {
          case AWARD_TYPE_COST -> caseOutcome.getCostAwards();
          case AWARD_TYPE_FINANCIAL -> caseOutcome.getFinancialAwards();
          case AWARD_TYPE_LAND -> caseOutcome.getLandAwards();
          case AWARD_TYPE_OTHER_ASSET -> caseOutcome.getOtherAssetAwards();
          default -> throw new IllegalArgumentException("Unsupported award type: " + awardType);
        };
    return Optional.ofNullable(awards).orElse(Collections.emptyList()).stream()
        .filter(award -> awardId.equals(award.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new CaabApplicationException(
                    "Could not find award with id: %s for case outcome: %s"
                        .formatted(awardId, caseOutcome.getId())));
  }

  /**
   * Resolves an award URL path segment to its API award type.
   *
   * @param awardPath the award type's URL path segment
   * @return the corresponding API award type
   * @throws CaabApplicationException if the path does not identify a supported award type
   */
  private String awardTypeForPath(final String awardPath) {
    return switch (awardPath) {
      case "cost-award" -> AWARD_TYPE_COST;
      case "financial-award" -> AWARD_TYPE_FINANCIAL;
      case "land" -> AWARD_TYPE_LAND;
      case "asset" -> AWARD_TYPE_OTHER_ASSET;
      default -> throw new CaabApplicationException("Unsupported award path: " + awardPath);
    };
  }

  /**
   * Get a single Case Outcome based on the supplied case reference number and provider id.
   *
   * @param caseReferenceNumber - the case reference number.
   * @param providerId - the provider id.
   * @return Optional CaseOutcomeDetail if one exists for the supplied search criteria.
   */
  public Optional<CaseOutcomeDetail> getCaseOutcome(
      final String caseReferenceNumber, final Integer providerId) {
    return caabApiClient
        .getCaseOutcomes(caseReferenceNumber, providerId)
        .mapNotNull(caseOutcomeDetails -> caseOutcomeDetails.getContent().stream().findFirst())
        .block();
  }

  /** Loads one award and its parties to build the liable or interested party summary. */
  public LiablePartiesDisplay getLiablePartiesDisplay(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardPath,
      final Integer awardId) {
    final CaseOutcomeDetail outcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(() -> new CaabApplicationException("Could not find case outcome"));
    final BaseAwardDetail award = requireAward(outcome, awardTypeForPath(awardPath), awardId);
    if (award.getLiableParties() == null || award.getLiableParties().isEmpty()) {
      return liablePartiesDisplayMapper.toLiablePartiesDisplay(award, List.of(), null);
    }
    return Mono.zip(
            caabApiClient.getAwardLiableParties(outcome.getId(), award.getAwardType(), awardId),
            lookupService.getLiablePartiesMappingContext())
        .map(
            tuple ->
                liablePartiesDisplayMapper.toLiablePartiesDisplay(
                    award, tuple.getT1(), tuple.getT2()))
        .blockOptional()
        .orElseThrow(
            () -> new CaabApplicationException("Failed to retrieve award parties or lookup data"));
  }

  /**
   * Loads the opponents linked as liable or interested parties to one award, for identity matching
   * rather than display.
   *
   * @param caseReferenceNumber the case reference number
   * @param providerId the provider id
   * @param awardPath the award type's URL path segment
   * @param awardId the award whose linked opponents are loaded
   * @return the opponents linked to the award, or an empty list if none are linked
   */
  public List<OpponentDetail> getAwardLiableParties(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardPath,
      final Integer awardId) {
    final CaseOutcomeDetail outcome = requireCaseOutcome(caseReferenceNumber, providerId);
    final BaseAwardDetail award = requireAward(outcome, awardTypeForPath(awardPath), awardId);
    if (award.getLiableParties() == null || award.getLiableParties().isEmpty()) {
      return List.of();
    }
    return caabApiClient
        .getAwardLiableParties(outcome.getId(), award.getAwardType(), awardId)
        .blockOptional()
        .orElse(List.of());
  }

  /**
   * Links opponents to an award as liable or interested parties, one at a time, via the
   * create-or-reuse endpoint. Candidates sourced from the party list carry, at most, an
   * application-scoped CAAB id, which cannot be used to link directly to a different,
   * case-outcome-scoped opponent record, so every opponent is submitted with its CAAB id cleared;
   * the API reuses an existing outcome opponent with a matching EBS id rather than creating a
   * duplicate.
   *
   * @param caseReferenceNumber the case reference number
   * @param providerId the provider id
   * @param awardPath the award type's URL path segment
   * @param awardId the award to link the parties to
   * @param opponents the case/application opponents selected to add
   * @param loginId the login id of the user performing the update
   */
  public void addLiableParties(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final List<OpponentDetail> opponents,
      final String loginId) {
    final List<OpponentDetail> selected =
        Optional.ofNullable(opponents).orElse(List.of()).stream().filter(Objects::nonNull).toList();
    if (selected.isEmpty()) {
      return;
    }
    final Integer caseOutcomeId = requireCaseOutcome(caseReferenceNumber, providerId).getId();
    final String awardType = awardTypeForPath(awardPath);
    for (final OpponentDetail opponent : selected) {
      caabApiClient
          .createAwardLiableParty(
              caseOutcomeId, awardType, awardId, loginId, copyOpponentForAwardLink(opponent))
          .block();
    }
  }

  /**
   * Clears the CAAB id before an opponent is submitted to the create-or-reuse endpoint. The id on a
   * party-list candidate is application-scoped, not case-outcome-scoped, so it must never be sent
   * as-is; the source opponent is left untouched since it may still be referenced elsewhere in the
   * session.
   */
  private OpponentDetail copyOpponentForAwardLink(final OpponentDetail source) {
    final OpponentDetail copy = new OpponentDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  /**
   * Removes one liable-party link from an award after resolving its opponent id. A party that is no
   * longer linked to the award (for example after a repeated submission) is treated as already
   * removed.
   */
  public void removePartyFromAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardPath,
      final Integer awardId,
      final Integer partyId,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome = requireCaseOutcome(caseReferenceNumber, providerId);
    final String awardType = awardTypeForPath(awardPath);
    final BaseAwardDetail award = requireAward(caseOutcome, awardType, awardId);
    final var party =
        Optional.ofNullable(award.getLiableParties()).orElse(Collections.emptyList()).stream()
            .filter(Objects::nonNull)
            .filter(p -> partyId.equals(p.getId()))
            .findFirst();
    if (party.isEmpty()) {
      log.info("Party {} is already removed from {} award {}", partyId, awardType, awardId);
      return;
    }
    final Integer opponentId =
        Optional.ofNullable(party.get().getOpponentId())
            .orElseThrow(
                () -> new CaabApplicationException("Party has no opponent id on the award"));
    caabApiClient
        .removeAwardParty(
            requireCaseOutcomeId(caseOutcome, caseReferenceNumber),
            awardType,
            awardId,
            opponentId,
            loginId)
        .block();
  }

  /**
   * Loads the case outcome for Outcome and Awards, creating a bootstrap record when one does not
   * already exist.
   */
  public CaseOutcomeDetail getOrCreateCaseOutcome(
      final String caseReferenceNumber,
      final Integer providerId,
      final String loginId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    return getCaseOutcome(caseReferenceNumber, providerId)
        .orElseGet(
            () ->
                createAndReloadCaseOutcome(
                    caseReferenceNumber, providerId, loginId, bootstrapCaseOutcome));
  }

  /** Returns a financial award only when it belongs to the supplied case outcome. */
  public Optional<FinancialAwardDetail> getFinancialAward(
      final String caseReferenceNumber, final Integer providerId, final Integer financialAwardId) {
    final Integer caseOutcomeId =
        requireCaseOutcomeId(
            getCaseOutcome(caseReferenceNumber, providerId)
                .orElseThrow(
                    () ->
                        new IllegalStateException(
                            "No case outcome exists for case reference number: "
                                + caseReferenceNumber)),
            caseReferenceNumber);
    return Optional.ofNullable(
        caabApiClient.getFinancialAward(caseOutcomeId, financialAwardId).block());
  }

  /** Creates a financial award without replacing the owning case outcome aggregate. */
  public Integer createFinancialAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final FinancialAwardRequest financialAward,
      final String loginId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    final Integer caseOutcomeId =
        requireCaseOutcomeId(
            getOrCreateCaseOutcome(
                caseReferenceNumber,
                providerId,
                loginId,
                sanitiseAwardBootstrapCaseOutcome(bootstrapCaseOutcome)),
            caseReferenceNumber);
    final String id =
        caabApiClient.createFinancialAward(caseOutcomeId, loginId, financialAward).block();
    if (id == null) {
      throw new IllegalStateException("No id returned for the newly created financial award");
    }
    return Integer.valueOf(id);
  }

  /** Updates a financial award without replacing the owning case outcome aggregate. */
  public void updateFinancialAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final Integer financialAwardId,
      final FinancialAwardRequest financialAward,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: "
                            + caseReferenceNumber));
    final Integer caseOutcomeId = requireCaseOutcomeId(caseOutcome, caseReferenceNumber);
    Optional.ofNullable(caseOutcome.getFinancialAwards()).orElse(Collections.emptyList()).stream()
        .filter(award -> financialAwardId.equals(award.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Financial award %s does not belong to case reference number: %s"
                        .formatted(financialAwardId, caseReferenceNumber)));
    caabApiClient
        .updateFinancialAward(caseOutcomeId, financialAwardId, loginId, financialAward)
        .block();
  }

  /** Returns a cost award only when it belongs to the supplied case outcome. */
  public Optional<CostAwardDetail> getCostAward(
      final String caseReferenceNumber, final Integer providerId, final Integer costAwardId) {
    final Integer caseOutcomeId =
        requireCaseOutcomeId(
            getCaseOutcome(caseReferenceNumber, providerId)
                .orElseThrow(
                    () ->
                        new IllegalStateException(
                            "No case outcome exists for case reference number: "
                                + caseReferenceNumber)),
            caseReferenceNumber);
    return Optional.ofNullable(caabApiClient.getCostAward(caseOutcomeId, costAwardId).block());
  }

  /** Creates a cost award without replacing the owning case outcome aggregate. */
  public Integer createCostAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final CostAwardDetail costAward,
      final String loginId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    final Integer caseOutcomeId =
        requireCaseOutcomeId(
            getOrCreateCaseOutcome(
                caseReferenceNumber,
                providerId,
                loginId,
                sanitiseAwardBootstrapCaseOutcome(bootstrapCaseOutcome)),
            caseReferenceNumber);
    final String id = caabApiClient.createCostAward(caseOutcomeId, loginId, costAward).block();
    if (id == null) {
      throw new IllegalStateException("No id returned for the newly created cost award");
    }
    return Integer.valueOf(id);
  }

  /** Updates a cost award without replacing the owning case outcome aggregate. */
  public void updateCostAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final Integer costAwardId,
      final CostAwardFormData costAwardFormData,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: "
                            + caseReferenceNumber));
    final Integer caseOutcomeId = requireCaseOutcomeId(caseOutcome, caseReferenceNumber);
    Optional.ofNullable(caseOutcome.getCostAwards()).orElse(Collections.emptyList()).stream()
        .filter(award -> costAwardId.equals(award.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Cost award %s does not belong to case reference number: %s"
                        .formatted(costAwardId, caseReferenceNumber)));
    final CostAwardDetail existingCostAward =
        Optional.ofNullable(caabApiClient.getCostAward(caseOutcomeId, costAwardId).block())
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "Cost award %s could not be loaded for case reference number: %s"
                            .formatted(costAwardId, caseReferenceNumber)));
    costAwardMapper.updateCostAward(costAwardFormData, existingCostAward);
    caabApiClient.updateCostAward(caseOutcomeId, costAwardId, loginId, existingCostAward).block();
  }

  /** Returns an other asset award only when it belongs to the supplied case outcome. */
  public Optional<OtherAssetAwardDetail> getOtherAssetAward(
      final String caseReferenceNumber, final Integer providerId, final Integer otherAssetAwardId) {
    final Integer caseOutcomeId =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: " + caseReferenceNumber))
            .getId();
    return Optional.ofNullable(
        caabApiClient.getOtherAssetAward(caseOutcomeId, otherAssetAwardId).block());
  }

  /** Creates an other asset award without replacing the owning case outcome aggregate. */
  public Integer createOtherAssetAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final OtherAssetAwardRequest otherAssetAward,
      final String loginId) {
    final Integer caseOutcomeId =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: " + caseReferenceNumber))
            .getId();
    final String id =
        caabApiClient.createOtherAssetAward(caseOutcomeId, loginId, otherAssetAward).block();
    if (id == null) {
      throw new IllegalStateException("No id returned for the newly created other asset award");
    }
    return Integer.valueOf(id);
  }

  /** Updates an other asset award without replacing the owning case outcome aggregate. */
  public void updateOtherAssetAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final Integer otherAssetAwardId,
      final OtherAssetAwardRequest otherAssetAward,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: "
                            + caseReferenceNumber));
    Optional.ofNullable(caseOutcome.getOtherAssetAwards()).orElse(Collections.emptyList()).stream()
        .filter(award -> otherAssetAwardId.equals(award.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Other asset award %s does not belong to case reference number: %s"
                        .formatted(otherAssetAwardId, caseReferenceNumber)));
    caabApiClient
        .updateOtherAssetAward(caseOutcome.getId(), otherAssetAwardId, loginId, otherAssetAward)
        .block();
  }

  /** Returns a land award only when it belongs to the supplied case outcome. */
  public Optional<LandAwardDetail> getLandAward(
      final String caseReferenceNumber, final Integer providerId, final Integer landAwardId) {
    final Integer caseOutcomeId =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: " + caseReferenceNumber))
            .getId();
    return Optional.ofNullable(caabApiClient.getLandAward(caseOutcomeId, landAwardId).block());
  }

  /** Creates a land award without replacing the owning case outcome aggregate. */
  public Integer createLandAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final LandAwardRequest landAward,
      final String loginId) {
    final Integer caseOutcomeId =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: " + caseReferenceNumber))
            .getId();
    final String id = caabApiClient.createLandAward(caseOutcomeId, loginId, landAward).block();
    if (id == null) {
      throw new IllegalStateException("No id returned for the newly created land award");
    }
    return Integer.valueOf(id);
  }

  /** Updates a land award without replacing the owning case outcome aggregate. */
  public void updateLandAward(
      final String caseReferenceNumber,
      final Integer providerId,
      final Integer landAwardId,
      final LandAwardRequest landAward,
      final String loginId) {
    final CaseOutcomeDetail caseOutcome =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: "
                            + caseReferenceNumber));
    Optional.ofNullable(caseOutcome.getLandAwards()).orElse(Collections.emptyList()).stream()
        .filter(award -> landAwardId.equals(award.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Land award %s does not belong to case reference number: %s"
                        .formatted(landAwardId, caseReferenceNumber)));
    caabApiClient.updateLandAward(caseOutcome.getId(), landAwardId, loginId, landAward).block();
  }

  /** Saves only the selected cost or financial award's recovery in its owning case outcome. */
  public void upsertRecovery(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardType,
      final Integer awardId,
      final RecoveryRequest recovery,
      final String loginId) {
    final CaseOutcomeDetail outcome = requireCaseOutcome(caseReferenceNumber, providerId);
    requireAward(outcome, awardType, awardId);
    caabApiClient.upsertRecovery(outcome.getId(), awardType, awardId, loginId, recovery).block();
  }

  /**
   * Saves a time-related recovery against a land or other asset award in the current case outcome.
   */
  public void upsertTimeRecovery(
      final String caseReferenceNumber,
      final Integer providerId,
      final String awardType,
      final Integer awardId,
      final TimeRecoveryRequest recovery,
      final String loginId) {
    final Integer caseOutcomeId =
        getCaseOutcome(caseReferenceNumber, providerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No case outcome exists for case reference number: " + caseReferenceNumber))
            .getId();
    caabApiClient.upsertTimeRecovery(caseOutcomeId, awardType, awardId, loginId, recovery).block();
  }

  /**
   * Creates or updates a single proceeding outcome within the case outcome record. Because the CAAB
   * API has no PATCH endpoint for case outcomes, the existing record is recreated with the updated
   * proceeding outcome.
   *
   * @param caseReferenceNumber - the case reference number.
   * @param providerId - the provider id.
   * @param proceedingOutcome - the updated proceeding outcome to store.
   * @param loginId - the login ID of the user performing the update.
   * @param bootstrapCaseOutcome - the EBS case outcome used to seed a new local record, if any.
   */
  public void updateProceedingOutcome(
      final String caseReferenceNumber,
      final Integer providerId,
      final ProceedingOutcomeDetail proceedingOutcome,
      final String loginId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {

    Optional<CaseOutcomeDetail> existing = getCaseOutcome(caseReferenceNumber, providerId);

    if (existing.isEmpty()) {
      final CaseOutcomeDetail caseOutcome =
          initialiseCaseOutcomeForCreate(caseReferenceNumber, providerId, bootstrapCaseOutcome);
      replaceProceedingOutcome(caseOutcome, proceedingOutcome);
      caabApiClient.createCaseOutcome(loginId, caseOutcome).block();
      return;
    }

    final CaseOutcomeDetail existingCaseOutcome = existing.get();
    final Integer existingCaseOutcomeId =
        requireCaseOutcomeId(existingCaseOutcome, caseReferenceNumber);

    final CaseOutcomeDetail rollbackCaseOutcome = copyCaseOutcomeForCreate(existingCaseOutcome);
    final CaseOutcomeDetail caseOutcome = copyCaseOutcomeForCreate(existingCaseOutcome);
    replaceProceedingOutcome(caseOutcome, proceedingOutcome);

    caabApiClient.deleteCaseOutcome(existingCaseOutcomeId, loginId).block();
    recreateCaseOutcomeWithRollback(caseReferenceNumber, loginId, caseOutcome, rollbackCaseOutcome);
  }

  private void replaceProceedingOutcome(
      final CaseOutcomeDetail caseOutcome, final ProceedingOutcomeDetail proceedingOutcome) {
    if (caseOutcome.getProceedingOutcomes() == null) {
      caseOutcome.setProceedingOutcomes(new ArrayList<>());
    }
    caseOutcome
        .getProceedingOutcomes()
        .removeIf(
            o ->
                proceedingOutcome.getProceedingCaseId() != null
                    && proceedingOutcome.getProceedingCaseId().equals(o.getProceedingCaseId()));
    caseOutcome.addProceedingOutcomesItem(proceedingOutcome);
  }

  /**
   * Clears a single proceeding outcome from the case outcome record. Because the CAAB API has no
   * PATCH endpoint for case outcomes, the existing record is deleted and recreated with a
   * proceeding-level clear marker. This allows the display layer to suppress EBS fallback for the
   * specifically cleared proceeding while still hiding the clear action (marker has no clearable
   * outcome data).
   *
   * @param caseReferenceNumber - the case reference number.
   * @param providerId - the provider id.
   * @param proceedingCaseId - the proceeding case id whose outcome should be cleared.
   * @param loginId - the login ID of the user performing the update.
   */
  public void clearProceedingOutcome(
      final String caseReferenceNumber,
      final Integer providerId,
      final String proceedingCaseId,
      final String loginId) {
    if (proceedingCaseId == null) {
      return;
    }

    final Optional<CaseOutcomeDetail> existing = getCaseOutcome(caseReferenceNumber, providerId);
    if (existing.isEmpty()) {
      return;
    }

    final CaseOutcomeDetail existingCaseOutcome = existing.get();
    final Integer existingCaseOutcomeId = existingCaseOutcome.getId();
    if (existingCaseOutcomeId == null) {
      throw new IllegalStateException(
          "Case outcome record exists but has no id for case reference number: "
              + caseReferenceNumber);
    }

    final CaseOutcomeDetail rollbackCaseOutcome = copyCaseOutcomeForCreate(existingCaseOutcome);
    final CaseOutcomeDetail caseOutcome = copyCaseOutcomeForCreate(existingCaseOutcome);

    if (caseOutcome.getProceedingOutcomes() == null
        || caseOutcome.getProceedingOutcomes().isEmpty()) {
      return;
    }

    final boolean removed =
        caseOutcome
            .getProceedingOutcomes()
            .removeIf(outcome -> proceedingCaseId.equals(outcome.getProceedingCaseId()));
    if (!removed) {
      return;
    }
    caseOutcome.addProceedingOutcomesItem(buildClearedProceedingOutcomeMarker(proceedingCaseId));

    caabApiClient.deleteCaseOutcome(existingCaseOutcomeId, loginId).block();
    recreateCaseOutcomeWithRollback(caseReferenceNumber, loginId, caseOutcome, rollbackCaseOutcome);
  }

  private void recreateCaseOutcomeWithRollback(
      final String caseReferenceNumber,
      final String loginId,
      final CaseOutcomeDetail caseOutcomeToCreate,
      final CaseOutcomeDetail rollbackCaseOutcome) {
    try {
      caabApiClient.createCaseOutcome(loginId, caseOutcomeToCreate).block();
    } catch (CaabApiClientException ex) {
      log.warn(
          "Failed to create updated case outcome for case reference number: {}. "
              + "Attempting to restore previous case outcome data.",
          caseReferenceNumber,
          ex);
      try {
        caabApiClient.createCaseOutcome(loginId, rollbackCaseOutcome).block();
      } catch (CaabApiClientException restoreEx) {
        log.error(
            "Failed to restore previous case outcome for case reference number: {}",
            caseReferenceNumber,
            restoreEx);
        ex.addSuppressed(restoreEx);
      }
      throw ex;
    }
  }

  private CaseOutcomeDetail copyCaseOutcomeForCreate(final CaseOutcomeDetail source) {
    final CaseOutcomeDetail copy = new CaseOutcomeDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    if (source.getProceedingOutcomes() != null) {
      copy.setProceedingOutcomes(
          source.getProceedingOutcomes().stream()
              .map(this::copyProceedingOutcome)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
    if (source.getCostAwards() != null) {
      copy.setCostAwards(
          source.getCostAwards().stream()
              .map(this::copyCostAward)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
    if (source.getFinancialAwards() != null) {
      copy.setFinancialAwards(
          source.getFinancialAwards().stream()
              .map(this::copyFinancialAward)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
    if (source.getLandAwards() != null) {
      copy.setLandAwards(
          source.getLandAwards().stream()
              .map(this::copyLandAward)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
    if (source.getOtherAssetAwards() != null) {
      copy.setOtherAssetAwards(
          source.getOtherAssetAwards().stream()
              .map(this::copyOtherAssetAward)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
    return copy;
  }

  private ProceedingOutcomeDetail copyProceedingOutcome(final ProceedingOutcomeDetail source) {
    final ProceedingOutcomeDetail copy = new ProceedingOutcomeDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  private CostAwardDetail copyCostAward(final CostAwardDetail source) {
    final CostAwardDetail copy = new CostAwardDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  private FinancialAwardDetail copyFinancialAward(final FinancialAwardDetail source) {
    final FinancialAwardDetail copy = new FinancialAwardDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  private LandAwardDetail copyLandAward(final LandAwardDetail source) {
    final LandAwardDetail copy = new LandAwardDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  private OtherAssetAwardDetail copyOtherAssetAward(final OtherAssetAwardDetail source) {
    final OtherAssetAwardDetail copy = new OtherAssetAwardDetail();
    BeanUtils.copyProperties(source, copy);
    copy.setId(null);
    return copy;
  }

  private CaseOutcomeDetail createAndReloadCaseOutcome(
      final String caseReferenceNumber,
      final Integer providerId,
      final String loginId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    final CaseOutcomeDetail caseOutcomeToCreate =
        initialiseCaseOutcomeForCreate(caseReferenceNumber, providerId, bootstrapCaseOutcome);
    try {
      caabApiClient.createCaseOutcome(loginId, caseOutcomeToCreate).block();
    } catch (CaabApiClientException ex) {
      if (!ex.hasHttpStatus(HttpStatus.CONFLICT)) {
        throw ex;
      }
      log.info(
          "Case outcome already exists for case reference number: {}. Reloading after conflict.",
          caseReferenceNumber,
          ex);
    }
    return getCaseOutcome(caseReferenceNumber, providerId)
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "Created case outcome could not be reloaded for case reference number: "
                        + caseReferenceNumber));
  }

  private CaseOutcomeDetail initialiseCaseOutcomeForCreate(
      final String caseReferenceNumber,
      final Integer providerId,
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    final CaseOutcomeDetail caseOutcome =
        bootstrapCaseOutcome == null
            ? new CaseOutcomeDetail()
            : copyCaseOutcomeForCreate(bootstrapCaseOutcome);
    caseOutcome.setId(null);
    caseOutcome.setCaseReferenceNumber(caseReferenceNumber);
    caseOutcome.setProviderId(String.valueOf(providerId));
    return caseOutcome;
  }

  private CaseOutcomeDetail sanitiseAwardBootstrapCaseOutcome(
      @Nullable final CaseOutcomeDetail bootstrapCaseOutcome) {
    if (bootstrapCaseOutcome == null) {
      return null;
    }
    final CaseOutcomeDetail sanitised = copyCaseOutcomeForCreate(bootstrapCaseOutcome);
    sanitised.setProceedingOutcomes(null);
    return sanitised;
  }

  private Integer requireCaseOutcomeId(
      final CaseOutcomeDetail caseOutcome, final String caseReferenceNumber) {
    if (caseOutcome.getId() == null) {
      throw new IllegalStateException(
          "Case outcome record exists but has no id for case reference number: "
              + caseReferenceNumber);
    }
    return caseOutcome.getId();
  }

  private ProceedingOutcomeDetail buildClearedProceedingOutcomeMarker(
      final String proceedingCaseId) {
    return new ProceedingOutcomeDetail().proceedingCaseId(proceedingCaseId);
  }
}
