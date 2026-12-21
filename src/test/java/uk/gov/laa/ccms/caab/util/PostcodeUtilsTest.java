package uk.gov.laa.ccms.caab.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PostcodeUtilsTest {

  @ParameterizedTest
  @CsvSource(
      nullValues = "null",
      value = {
        "SW1A 1AA, SW1A",
        "SW1A1AA, SW1A",
        "M11AA, M1",
        "' B33 8TH ', B33",
        "EC1A1BB, EC1A",
        "W1A0AX, W1A",
        "90210, 90210",
        "75001, 75001",
        "1012AB, 1012AB",
        "SW, SW",
        "AB1, AB1",
        "'', ''",
        "null, null"
      })
  void outwardCodeIsTheDistrict(String postcode, String expected) {
    assertEquals(expected, PostcodeUtils.outwardCode(postcode));
  }
}
