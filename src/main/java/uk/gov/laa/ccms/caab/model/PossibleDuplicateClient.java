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

  // The inward code is always the last three characters, so a postcode stored without its space
  // still splits correctly.
  public String postcodeDistrict() {
    if (postcode == null || postcode.isBlank()) {
      return null;
    }
    String trimmed = postcode.trim();
    int space = trimmed.indexOf(' ');
    if (space > 0) {
      return trimmed.substring(0, space);
    }
    return trimmed.length() >= 5 ? trimmed.substring(0, trimmed.length() - 3) : trimmed;
  }
}
