package uk.gov.laa.ccms.caab.util;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.stream.Stream;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;

/** Award values shared by the outcome summary and the outcome submitted to EBS. */
public final class AwardUtil {
  private AwardUtil() {}

  /**
   * The parent award's value, which legacy copies onto its recovery and time recovery: the total
   * costs awarded for a cost award, the valuation for a land or other asset award, and otherwise
   * the award amount.
   *
   * @param award the award.
   * @return the award's value, which may be null for a land, other asset or financial award.
   */
  public static BigDecimal awardAmount(final BaseAwardDetail award) {
    if (award instanceof CostAwardDetail cost) {
      return Stream.of(
              cost.getPreCertificateLscCost(), cost.getPreCertificateOtherCost(),
              cost.getCertificateCostLsc(), cost.getCertificateCostMarket())
          .filter(Objects::nonNull)
          .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    if (award instanceof LandAwardDetail land) {
      return land.getValuationAmount();
    }
    if (award instanceof OtherAssetAwardDetail asset) {
      return asset.getValuationAmount();
    }
    return award.getAwardAmount();
  }

  /**
   * A land award's equity, as legacy derives it and the outcome summary shows it: the valuation
   * less the mortgage amount due, with an unset amount counted as zero.
   *
   * @param award the land award.
   * @return the equity.
   */
  public static BigDecimal equity(final LandAwardDetail award) {
    return Objects.requireNonNullElse(award.getValuationAmount(), BigDecimal.ZERO)
        .subtract(Objects.requireNonNullElse(award.getMortgageAmountDue(), BigDecimal.ZERO));
  }
}
