package uk.gov.laa.ccms.caab.constants;

import java.util.Map;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Constants for submission types used on the submission screens. */
@Component
@Getter
public class SubmissionConstants {

  /** submission used for create client. */
  public static final String SUBMISSION_CREATE_CLIENT = "client-create";

  /** submission used for edit client. */
  public static final String SUBMISSION_UPDATE_CLIENT = "client-update";

  /** submission used for create case. */
  public static final String SUBMISSION_SUBMIT_CASE = "submit-case";

  /** Default destination after completing an amendment submission result screen. */
  public static final String DEFAULT_AMENDMENT_RETURN_URL = "/case/overview";

  /** Submission context for an undertaking submitted from billing. */
  public static final String SUBMISSION_CONTEXT_UNDERTAKING = "undertaking";

  /** Submission context for an outcome and awards submission; returns to the case overview. */
  public static final String SUBMISSION_CONTEXT_OUTCOME = "outcome";

  /** Return URLs for submission contexts that have a destination other than the default. */
  public static final Map<String, String> SUBMISSION_CONTEXT_RETURN_URLS =
      Map.of(SUBMISSION_CONTEXT_UNDERTAKING, "/case/billing");

  /** submission used for submit general provider request. */
  public static final String SUBMISSION_SUBMIT_GENERAL_PROVIDER_REQUEST =
      "submit-general-provider-request";

  /** submission used for submit case provider request. */
  public static final String SUBMISSION_SUBMIT_CASE_PROVIDER_REQUEST =
      "submit-case-provider-request";

  /** the maximum amount of poll request for a submission. */
  @Value("${submission.max-poll-count:6}")
  private Integer maxPollCount;
}
