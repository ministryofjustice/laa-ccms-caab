package uk.gov.laa.ccms.caab.model;

import java.time.LocalDate;
import uk.gov.laa.ccms.caab.util.PostcodeUtils;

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
    return postcode == null || postcode.isBlank() ? null : PostcodeUtils.outwardCode(postcode);
  }
}
