package uk.gov.laa.ccms.caab.bean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;

@ExtendWith(MockitoExtension.class)
class ClientSearchCriteriaTest {

  private ClientSearchCriteria clientSearchCriteria;

  @BeforeEach
  void setUp() {
    clientSearchCriteria = new ClientSearchCriteria();
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "1, AB123456C, AB123456C, null, true",
        "1, ab 12 34 56 c, AB123456C, null, true",
        "1, AB123456C, CD123654E, null, false",
        "1, AB123456C, null, null, false",
        "2, HO123456, null, ho123456, true",
        "2, HO123456, AB123456C, HO999999, false",
        "3, 300000000001, AB123456C, HO123456, null",
        "null, null, AB123456C, HO123456, null"
      },
      nullValues = "null")
  void matchesUniqueIdentifierFlagsTheSearchedIdentifier(
      Integer type,
      String searched,
      String nationalInsuranceNumber,
      String homeOfficeReference,
      Boolean expected) {
    clientSearchCriteria.setUniqueIdentifierType(type);
    clientSearchCriteria.setUniqueIdentifierValue(searched);

    assertEquals(
        expected,
        clientSearchCriteria.matchesUniqueIdentifier(nationalInsuranceNumber, homeOfficeReference));
  }

  @Test
  void testGetDateOfBirth() {
    // Set the date components
    clientSearchCriteria.setDateOfBirth("01/02/1990");

    // Get the formatted date of birth
    String dateOfBirth = clientSearchCriteria.getFormattedDateOfBirth();

    // Check the result
    assertEquals("1990-02-01", dateOfBirth);
  }

  @ParameterizedTest
  @CsvSource({"01/2000", "01//2000", "01/01/"})
  void testGetDateOfBirth_NullComponent(String dobDay) {
    clientSearchCriteria.setDateOfBirth(dobDay);

    Assertions.assertThrows(
        CaabApplicationException.class, () -> clientSearchCriteria.getFormattedDateOfBirth());
  }

  @Test
  void testGetUniqueIdentifier_MatchingType() {
    // Set the unique identifier type and value
    clientSearchCriteria.setUniqueIdentifierType(1); // Assuming 1 represents the matching type
    clientSearchCriteria.setUniqueIdentifierValue("ABC123");

    // Get the unique identifier
    String uniqueIdentifier =
        clientSearchCriteria.getUniqueIdentifier(1); // Passing matching type 1

    // Check the result
    assertEquals("ABC123", uniqueIdentifier);
  }

  @Test
  void testGetUniqueIdentifier_NonMatchingType() {
    // Set the unique identifier type and value
    clientSearchCriteria.setUniqueIdentifierType(1); // Assuming 1 represents the matching type
    clientSearchCriteria.setUniqueIdentifierValue("ABC123");

    // Get the unique identifier with a different matching type
    String uniqueIdentifier =
        clientSearchCriteria.getUniqueIdentifier(2); // Passing a non-matching type 2

    // Check the result, it should be null as the matching type doesn't match
    assertNull(uniqueIdentifier);
  }

  @ParameterizedTest
  @CsvSource(
      value = {"1, AB123456C, 1", "2, '', null", "3, '  ', null", "2, null, null", "null, X, null"},
      nullValues = "null")
  void searchedUniqueIdentifierTypeNeedsAnIdentifierValue(
      Integer type, String value, Integer expected) {
    clientSearchCriteria.setUniqueIdentifierType(type);
    clientSearchCriteria.setUniqueIdentifierValue(value);

    assertEquals(expected, clientSearchCriteria.searchedUniqueIdentifierType());
  }
}
