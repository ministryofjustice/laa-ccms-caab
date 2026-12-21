package uk.gov.laa.ccms.caab.model;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import uk.gov.laa.ccms.caab.util.PostcodeUtils;

/** Represents the display details for a single client result row. */
@Data
@RequiredArgsConstructor
public class ClientResultRowDisplay {

  private String firstName;
  private String surname;
  private String surnameAtBirth;
  private String postalCode;
  private String clientReferenceNumber;
  private String nationalInsuranceNumber;
  private String homeOfficeReference;
  private Boolean uniqueIdentifierMatched;

  /**
   * Retrieves the district portion of the client's postal code.
   *
   * @return the district part of the postal code or the full postal code if not separated by space.
   */
  public String getPostCodeDistrict() {
    return PostcodeUtils.outwardCode(this.postalCode);
  }
}
