package uk.gov.laa.ccms.caab.bean.opponent;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import uk.gov.laa.ccms.caab.model.OrganisationResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;

/**
 * Award-specific organisation search and selection draft, deliberately separate from the
 * application opponent session attributes so that it does not depend on an in-progress application.
 */
@Getter
@RequiredArgsConstructor
public class OrganisationLiablePartyFlow {
  private final String journeyToken = UUID.randomUUID().toString();
  private final String caseReference;
  private final Integer providerId;
  private final String awardPath;
  private final Integer awardId;

  private OrganisationSearchCriteria searchCriteria = new OrganisationSearchCriteria();

  /**
   * Party ids offered on any results page of the current search, so that links on a page opened
   * earlier remain usable after another page is loaded.
   */
  @Getter(AccessLevel.NONE)
  private final Set<String> offeredPartyIds = new HashSet<>();

  /** The shared organisation chosen from the results, awaiting its relationship details. */
  @Setter private OrganisationOpponentFormData selectedOrganisation;

  /**
   * Starts a new search, forgetting the organisations offered by the previous one.
   *
   * @param searchCriteria the new search criteria
   */
  public void startSearch(final OrganisationSearchCriteria searchCriteria) {
    this.searchCriteria = searchCriteria;
    offeredPartyIds.clear();
    selectedOrganisation = null;
  }

  /**
   * Records the organisations offered on a page of the current search's results.
   *
   * @param results the results page shown to the user
   */
  public void recordOffered(final ResultsDisplay<OrganisationResultRowDisplay> results) {
    if (results != null && results.getContent() != null) {
      results.getContent().stream()
          .map(OrganisationResultRowDisplay::getPartyId)
          .filter(Objects::nonNull)
          .forEach(offeredPartyIds::add);
    }
  }

  /**
   * Checks whether an organisation was offered on any results page of the current search.
   *
   * @param partyId the selected organisation's party id
   * @return true when the organisation was offered
   */
  public boolean wasOffered(final String partyId) {
    return offeredPartyIds.contains(partyId);
  }
}
