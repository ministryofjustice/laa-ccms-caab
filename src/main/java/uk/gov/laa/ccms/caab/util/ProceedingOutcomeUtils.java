package uk.gov.laa.ccms.caab.util;

import org.springframework.util.StringUtils;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingOutcomeFormData;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;

/** Identifies persisted clear markers so they never restore an outcome through EBS fallback. */
public final class ProceedingOutcomeUtils {
  private ProceedingOutcomeUtils() {}

  /** Legacy's completeness gate for including a proceeding in the outcome summary. */
  public static boolean isComplete(final ProceedingOutcomeDetail outcome) {
    return isCompleteIgnoringWiderBenefits(outcome)
        && StringUtils.hasText(outcome.getWiderBenefits());
  }

  /**
   * The completeness gate for View outcome. EBS can return a submitted outcome without its wider
   * benefits, which legacy still shows, so its absence does not hide the proceeding.
   */
  public static boolean isCompleteIgnoringWiderBenefits(final ProceedingOutcomeDetail outcome) {
    return outcome != null
        && outcome.getDateOfFinalWork() != null
        && outcome.getDateOfFinalWork().getTime() > 0
        && outcome.getStageEnd() != null
        && StringUtils.hasText(outcome.getStageEnd().getId())
        && outcome.getResult() != null
        && StringUtils.hasText(outcome.getResult().getId())
        && StringUtils.hasText(outcome.getResolutionMethod())
        && StringUtils.hasText(outcome.getAlternativeResolution());
  }

  /**
   * The completeness gate for record-outcome's fallback to the outcome on the EBS case. An EBS
   * result or stage-end code with no reference-data match is kept for View outcome without a
   * display value, and does not count towards a recorded outcome being complete.
   */
  public static boolean isCompleteWithRecognisedCodes(final ProceedingOutcomeDetail outcome) {
    return isComplete(outcome)
        && StringUtils.hasText(outcome.getStageEnd().getDisplayValue())
        && StringUtils.hasText(outcome.getResult().getDisplayValue());
  }

  public static boolean isCleared(final ProceedingOutcomeDetail outcome) {
    return outcome != null
        && outcome.getProceedingCaseId() != null
        && outcome.getDateOfFinalWork() == null
        && !hasValue(outcome.getStageEnd())
        && !StringUtils.hasText(outcome.getResolutionMethod())
        && !hasValue(outcome.getResult())
        && !StringUtils.hasText(outcome.getResultInfo())
        && !StringUtils.hasText(outcome.getAlternativeResolution())
        && !StringUtils.hasText(outcome.getAdrInfo())
        && !StringUtils.hasText(
            ProceedingOutcomeFormData.normaliseCourtValue(outcome.getCourtCode()))
        && !StringUtils.hasText(
            ProceedingOutcomeFormData.normaliseCourtValue(outcome.getCourtName()))
        && !StringUtils.hasText(outcome.getOutcomeCourtCaseNo())
        && !StringUtils.hasText(outcome.getWiderBenefits());
  }

  private static boolean hasValue(final StringDisplayValue value) {
    return value != null
        && (StringUtils.hasText(value.getId()) || StringUtils.hasText(value.getDisplayValue()));
  }
}
