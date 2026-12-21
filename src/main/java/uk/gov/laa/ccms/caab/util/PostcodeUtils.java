package uk.gov.laa.ccms.caab.util;

/** Helpers for UK postcodes. */
public final class PostcodeUtils {

  private static final int INWARD_CODE_LENGTH = 3;

  private PostcodeUtils() {}

  /**
   * Returns the outward code (district) of a postcode, such as SW1A for SW1A 1AA. The inward code
   * is always three characters, so a postcode stored without its space still splits correctly.
   * Values too short to be a full postcode are returned trimmed.
   *
   * @param postcode the postcode, which may be null
   * @return the outward code, or null for a null postcode
   */
  public static String outwardCode(final String postcode) {
    if (postcode == null) {
      return null;
    }
    final String trimmed = postcode.trim();
    final int space = trimmed.indexOf(' ');
    if (space > 0) {
      return trimmed.substring(0, space);
    }
    return trimmed.length() > INWARD_CODE_LENGTH + 1
        ? trimmed.substring(0, trimmed.length() - INWARD_CODE_LENGTH)
        : trimmed;
  }
}
