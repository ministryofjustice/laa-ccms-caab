package uk.gov.laa.ccms.caab.model;

import java.time.LocalDate;

/**
 * An existing client who may be the person being registered: same name and date of birth, and one
 * shared identifier.
 */
public record PossibleDuplicateClient(
    String clientReferenceNumber,
    String firstName,
    String surname,
    LocalDate dateOfBirth,
    String postcode,
    MatchedOn matchedOn) {

  /** The identifier the existing client shares with the person being registered. */
  public enum MatchedOn {
    NATIONAL_INSURANCE_NUMBER,
    HOME_OFFICE_REFERENCE,
    POSTCODE
  }

  public String postcodeDistrict() {
    if (postcode == null || postcode.isBlank()) {
      return null;
    }
    String trimmed = postcode.trim();
    int space = trimmed.indexOf(' ');
    return space > 0 ? trimmed.substring(0, space) : trimmed;
  }
}
