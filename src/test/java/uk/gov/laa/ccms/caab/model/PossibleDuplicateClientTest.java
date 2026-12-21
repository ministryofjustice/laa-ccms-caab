package uk.gov.laa.ccms.caab.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PossibleDuplicateClientTest {

  @ParameterizedTest
  @CsvSource(
      nullValues = "null",
      value = {
        "SW1A 1AA, SW1A",
        "SW1A1AA, SW1A",
        "M11AA, M1",
        "' B33 8TH ', B33",
        "B338TH, B33",
        "AB1, AB1",
        "'  ', null",
        "null, null"
      })
  void postcodeDistrictIsTheOutwardCode(String postcode, String expected) {
    PossibleDuplicateClient client =
        new PossibleDuplicateClient("1", "John", "Smith", null, postcode, null);

    assertEquals(expected, client.postcodeDistrict());
  }
}
