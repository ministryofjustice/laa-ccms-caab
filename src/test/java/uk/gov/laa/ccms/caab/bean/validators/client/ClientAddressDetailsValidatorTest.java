package uk.gov.laa.ccms.caab.bean.validators.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;

@ExtendWith(MockitoExtension.class)
class ClientAddressDetailsValidatorTest {

  @InjectMocks private ClientAddressDetailsValidator clientAddressDetailsValidator;

  @Mock private ClientFormDataAddressDetails addressDetails;

  private Errors errors;

  @BeforeEach
  public void setUp() {
    addressDetails = buildClientFormDataAddressDetails();
    errors = new BeanPropertyBindingResult(addressDetails, "addressDetails");
  }

  @Test
  public void supports_ReturnsTrueForClientFormDataAddressDetailsClass() {
    assertTrue(clientAddressDetailsValidator.supports(ClientFormDataAddressDetails.class));
  }

  @Test
  public void supports_ReturnsFalseForOtherClasses() {
    assertFalse(clientAddressDetailsValidator.supports(Object.class));
  }

  @Test
  public void validate() {
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertFalse(errors.hasErrors());
  }

  @ParameterizedTest
  @CsvSource({
    "country, test, 1",
    "country, GBR, 1",
    "houseNameNumber, test, 1",
    "postcode, SW1A 1AA, 1",
    "addressLine1, test, 1",
    "addressLine2, test, 1",
    "cityTown, test, 1",
    "county, test, 1"
  })
  public void validate_noFixedAbode_invalid(String field, String value, int numberOfErrors) {
    addressDetails = new ClientFormDataAddressDetails();
    addressDetails.setNoFixedAbode(true);
    addressDetails.setVulnerableClient(true);

    if ("country".equals(field)) {
      addressDetails.setCountry(value);
    } else if ("houseNameNumber".equals(field)) {
      addressDetails.setHouseNameNumber(value);
    } else if ("postcode".equals(field)) {
      addressDetails.setPostcode(value);
    } else if ("addressLine1".equals(field)) {
      addressDetails.setAddressLine1(value);
    } else if ("addressLine2".equals(field)) {
      addressDetails.setAddressLine2(value);
    } else if ("cityTown".equals(field)) {
      addressDetails.setCityTown(value);
    } else if ("county".equals(field)) {
      addressDetails.setCounty(value);
    }

    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertEquals(numberOfErrors, errors.getErrorCount());
  }

  @ParameterizedTest
  @NullAndEmptySource
  public void validate_countryRequired(String country) {
    addressDetails.setCountry(country);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("country"));
    assertEquals("required.country", errors.getFieldError("country").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @NullAndEmptySource
  public void validate_houseNameNumberRequired(String houseNameNumber) {
    addressDetails.setHouseNameNumber(houseNameNumber);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("houseNameNumber"));
    assertEquals("required.houseNameNumber", errors.getFieldError("houseNameNumber").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @NullAndEmptySource
  public void validate_addressLine1Required(String addressLine1) {
    addressDetails.setAddressLine1(addressLine1);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("addressLine1"));
    assertEquals("required.addressLine1", errors.getFieldError("addressLine1").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @NullAndEmptySource
  public void validate_cityTownRequired(String cityTown) {
    addressDetails.setCityTown(cityTown);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("cityTown"));
    assertEquals("required.cityTown", errors.getFieldError("cityTown").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  // Test for UK postcodes
  @ParameterizedTest
  @NullAndEmptySource
  public void validate_postcodeRequired_UK(String postcode) {
    addressDetails.setCountry("GBR");
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("postcode"));
    assertEquals("required.postcode", errors.getFieldError("postcode").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({"USA", "GBR"})
  public void validate_validatePostcodeFormat(String country) {
    addressDetails.setCountry(country);
    addressDetails.setPostcode("@@@@@@");
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("postcode"));
    assertEquals("invalid.format", errors.getFieldError("postcode").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({"sa58ab, SA5 8AB", "SA58AB, SA5 8AB", "SA5 8AB, SA5 8AB"})
  public void validate_acceptsUkPostcodeInputVariants(String postcode, String expected) {
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertFalse(errors.hasErrors());
    assertEquals(expected, uk.gov.laa.ccms.caab.util.UkPostcode.normalize(postcode));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "   "})
  public void validateForAddressComponent_postcodeOptionalForInternationalAddress(String postcode) {
    addressDetails.setCountry("USA");
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertFalse(errors.hasErrors());
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "   "})
  public void validateForAddressComponent_postcodeRequiredForUkAddress(String postcode) {
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("postcode"));
    assertEquals("required.postcode", errors.getFieldError("postcode").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({"USA, @@@@@@", "GBR, @@@@@@", "GBR, SW1A"})
  public void validateForAddressComponent_rejectsInvalidPostcodeFormat(
      String country, String postcode) {
    addressDetails.setCountry(country);
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertNotNull(errors.getFieldError("postcode"));
    assertEquals("invalid.format", errors.getFieldError("postcode").getCode());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({"USA, 90210", "GBR, sa58ab", "GBR, SA58AB", "GBR, SA5 8AB"})
  public void validateForAddressComponent_acceptsValidPostcode(String country, String postcode) {
    addressDetails.setCountry(country);
    addressDetails.setPostcode(postcode);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertFalse(errors.hasErrors());
  }

  @Test
  public void validateForAddressComponent_houseNameNumberOptional() {
    addressDetails.setHouseNameNumber(null);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertFalse(errors.hasErrors());
  }

  @Test
  public void validateForAddressComponent_usesGovukMessagesInOnScreenOrder() {
    addressDetails.setAddressLine1(null);
    addressDetails.setCityTown(" ");
    addressDetails.setPostcode(null);
    addressDetails.setCountry(null);
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertEquals(
        List.of(
            "Enter address line 1, typically the building and street",
            "Enter town or city",
            "Select a country"),
        errors.getFieldErrors().stream().map(FieldError::getDefaultMessage).toList());
  }

  @Test
  public void validateForAddressComponent_missingUkPostcodeAsksForAPostcode() {
    addressDetails.setPostcode(" ");
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertEquals("Enter a postcode", errors.getFieldError("postcode").getDefaultMessage());
  }

  @Test
  public void validateForAddressComponent_invalidUkPostcodeAsksForAFullPostcode() {
    addressDetails.setPostcode("SA5");
    clientAddressDetailsValidator.validateForAddressComponent(addressDetails, errors);
    assertEquals("Enter a full UK postcode", errors.getFieldError("postcode").getDefaultMessage());
  }

  @Test
  public void validate_keepsLegacyMessagesOutsideTheAddressComponent() {
    addressDetails.setAddressLine1(null);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertEquals(
        "Please complete 'Address line 1'.",
        errors.getFieldError("addressLine1").getDefaultMessage());
  }

  private ClientFormDataAddressDetails buildClientFormDataAddressDetails() {
    ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    addressDetails.setVulnerableClient(false);
    addressDetails.setNoFixedAbode(false);
    addressDetails.setCountry("GBR");
    addressDetails.setHouseNameNumber("1234");
    addressDetails.setPostcode("SW1A 1AA");
    addressDetails.setAddressLine1("Address Line 1");
    addressDetails.setCityTown("CITY");
    return addressDetails;
  }

  @ParameterizedTest
  @CsvSource({
    "12  The  Street", // Double Spaces
    "12@The :Street" // Invalid Characters
  })
  void validate_InvalidAddressLine1Format(String addressLine1) {
    addressDetails.setAddressLine1(addressLine1);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({
    "12  The  Street", // Double Spaces
    "12@The :Street" // Invalid Characters
  })
  void validate_InvalidAddressLine2Format(String addressLine2) {
    addressDetails.setAddressLine2(addressLine2);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({
    "South  Cardiff", // Double Spaces
    "North:@Swansea;" // Invalid Characters
  })
  void validate_InvalidCityTownFormat(String cityTown) {
    addressDetails.setCityTown(cityTown);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertEquals(1, errors.getErrorCount());
  }

  @ParameterizedTest
  @CsvSource({
    "Vale  of  Glamorgan", // Double Spaces
    "Vale;of@Glamorgan:" // Invalid Characters
  })
  void validate_InvalidCountyFormat(String county) {
    addressDetails.setCounty(county);
    clientAddressDetailsValidator.validate(addressDetails, errors);
    assertTrue(errors.hasErrors());
    assertEquals(1, errors.getErrorCount());
  }
}
