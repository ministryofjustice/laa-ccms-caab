package uk.gov.laa.ccms.caab.bean;

import static uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_HOME_OFFICE_REFERENCE;
import static uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_NATIONAL_INSURANCE_NUMBER;

import jakarta.validation.constraints.Size;
import java.io.Serializable;
import lombok.Data;
import uk.gov.laa.ccms.caab.bean.common.Individual;

/** Represents the details used for client search. */
@Data
public class ClientSearchCriteria implements Serializable, Individual {

  /** The forename of the client. */
  @Size(max = 35)
  String forename;

  /** The surname of the client. */
  @Size(max = 35)
  String surname;

  /** The day of birth of the client. */
  String dateOfBirth;

  /** The gender of the client. */
  String gender;

  /** The type of unique identifier for the client. */
  Integer uniqueIdentifierType;

  /** The value of the unique identifier for the client. */
  @Size(max = 35)
  String uniqueIdentifierValue;

  /**
   * Retrieves the unique identifier value based on the matching type.
   *
   * @param matchingType The type of unique identifier to match against.
   * @return The unique identifier value if it matches the provided type, otherwise null.
   */
  public String getUniqueIdentifier(Integer matchingType) {
    if (this.uniqueIdentifierType != null && this.uniqueIdentifierType == matchingType) {
      return uniqueIdentifierValue;
    } else {
      return null;
    }
  }

  /** The identifier type searched for, or null when no identifier value was entered. */
  public Integer searchedUniqueIdentifierType() {
    return normalise(uniqueIdentifierValue) == null ? null : uniqueIdentifierType;
  }

  /**
   * Checks a client's identifiers against the NI number or Home Office reference searched for. As
   * in old PUI, the identifier does not filter the search; it flags which results match it.
   *
   * @param nationalInsuranceNumber the client's national insurance number
   * @param homeOfficeReference the client's Home Office reference
   * @return whether the searched identifier matches, or null when neither was searched for
   */
  public Boolean matchesUniqueIdentifier(
      String nationalInsuranceNumber, String homeOfficeReference) {
    String searched = normalise(uniqueIdentifierValue);
    if (searched == null) {
      return null;
    }
    if (Integer.valueOf(UNIQUE_IDENTIFIER_NATIONAL_INSURANCE_NUMBER).equals(uniqueIdentifierType)) {
      return searched.equals(normalise(nationalInsuranceNumber));
    }
    if (Integer.valueOf(UNIQUE_IDENTIFIER_HOME_OFFICE_REFERENCE).equals(uniqueIdentifierType)) {
      return searched.equals(normalise(homeOfficeReference));
    }
    return null;
  }

  private static String normalise(String identifier) {
    if (identifier == null || identifier.isBlank()) {
      return null;
    }
    return identifier.replaceAll("\\s", "").toUpperCase();
  }
}
