package uk.gov.laa.ccms.caab.bean;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

/**
 * An outcome submission in progress, held apart from the other submission journeys so that their
 * progress cannot be mistaken for the outcome's. It is claimed before the outcome is sent, then
 * records what was sent so that only that is removed once EBS confirms it.
 *
 * @param caseReference the case the outcome was submitted for.
 * @param providerId the submitting provider.
 * @param transactionId the SOA transaction to poll, or null while the outcome is being sent.
 * @param draftId the local outcome draft that was sent.
 * @param documentIds the outcome documents attached to the update.
 */
public record OutcomeSubmissionState(
    String caseReference,
    Integer providerId,
    String transactionId,
    Integer draftId,
    List<Integer> documentIds)
    implements Serializable {

  public OutcomeSubmissionState {
    documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
  }

  /** Claims the submission of a case's outcome before it is sent. */
  public static OutcomeSubmissionState claimed(
      final String caseReference, final Integer providerId) {
    return new OutcomeSubmissionState(caseReference, providerId, null, null, List.of());
  }

  public boolean isSent() {
    return transactionId != null;
  }

  public boolean belongsTo(final String caseReference, final Integer providerId) {
    return Objects.equals(this.caseReference, caseReference)
        && Objects.equals(this.providerId, providerId);
  }
}
