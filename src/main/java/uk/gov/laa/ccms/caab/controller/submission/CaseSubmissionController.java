package uk.gov.laa.ccms.caab.controller.submission;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_COSTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_REFERENCE_NUMBER;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUBMISSION_SENT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_POLL_COUNT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_QUICK_EDIT_TYPE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_CONTEXT_OUTCOME;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;
import static uk.gov.laa.ccms.caab.util.SubmissionUtil.redirectToSubmissionResult;
import static uk.gov.laa.ccms.caab.util.SubmissionUtil.requireSessionAttribute;
import static uk.gov.laa.ccms.caab.util.SubmissionUtil.resolveSubmissionContextReturnUrl;

import jakarta.servlet.http.HttpSession;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.OutcomeSubmissionState;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.SubmissionConstants;
import uk.gov.laa.ccms.caab.logging.ChangesData;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Controller for the add case submission into ebs. */
@Controller
@RequiredArgsConstructor
@Slf4j
public class CaseSubmissionController {

  private final SubmissionConstants submissionConstants;

  private final ApplicationService applicationService;

  private final OutcomeSubmissionService outcomeSubmissionService;

  private static final String SUBMISSION_CONFIRMED = "confirmed";
  private static final String SUBMISSION_FAILED = "failed";

  /**
   * Handles the creation of a case submission and updates the model and session with relevant
   * details. If the case status is confirmed, redirects to the submission confirmation page.
   *
   * @param transactionId the ID of the submission transaction
   * @param user the user details for the case submission
   * @param session the HTTP session to be updated
   * @param model the model to be updated with submission details
   * @return the view name or a redirect to the confirmed submission page if the case status is
   *     valid
   */
  @ChangesData
  @GetMapping(
      value = {
        "/{caseContext}/submit-case",
        "/{caseContext}/submit-case/{submissionContext:undertaking|outcome}"
      })
  public String addCaseSubmission(
      @PathVariable final CaseContext caseContext,
      @PathVariable(value = "submissionContext", required = false) final String submissionContext,
      @SessionAttribute(value = SUBMISSION_TRANSACTION_ID, required = false)
          final String transactionId,
      @SessionAttribute(value = USER_DETAILS) final UserDetail user,
      @SessionAttribute(value = ACTIVE_CASE, required = false) final ActiveCase activeCase,
      final HttpSession session,
      final Model model) {

    model.addAttribute("submissionType", SUBMISSION_SUBMIT_CASE);
    model.addAttribute("caseContext", caseContext);
    model.addAttribute("submissionStatusUrl", submissionStatusUrl(caseContext, submissionContext));

    if (SUBMISSION_CONTEXT_OUTCOME.equals(submissionContext)) {
      return outcomeSubmissionProgress(caseContext, user, session, model);
    }

    if (!StringUtils.hasText(transactionId)) {
      final String submissionResult = (String) session.getAttribute(SUBMISSION_RESULT);
      if (StringUtils.hasText(submissionResult)) {
        if (submissionContext != null) {
          final String resultPath =
              SUBMISSION_CONFIRMED.equals(submissionResult)
                  ? SUBMISSION_CONFIRMED
                  : SUBMISSION_FAILED;
          return "redirect:"
              + submissionStatusUrl(caseContext, submissionContext)
              + "/"
              + resultPath;
        }
        return redirectToSubmissionResult(session, caseContext, SUBMISSION_SUBMIT_CASE);
      }
      return viewIncludingPollCount(session, caseContext, submissionContext, model);
    }

    requireSessionAttribute(user, USER_DETAILS);

    final TransactionStatus caseStatus = applicationService.getCaseStatus(transactionId).block();

    if (caseStatus != null && "ERROR".equalsIgnoreCase(caseStatus.getSubmissionStatus())) {
      log.warn("Case submission transaction {} failed in EBS", transactionId);
      return handleFailedSubmission(session, caseContext, submissionContext);
    }

    // An amendment already has a case reference, including when EBS rejects the update.
    // Only a successful transaction permits confirmation and deletion of the local assessment.
    if (caseStatus != null
        && "SUCCESS".equalsIgnoreCase(caseStatus.getSubmissionStatus())
        && StringUtils.hasText(caseStatus.getReferenceNumber())) {
      return handleConfirmedSubmission(
          caseContext, user, session, caseStatus.getReferenceNumber(), submissionContext);
    }

    // Fallback: if polling reached its limit for a new application, check whether the case is now
    // available in EBS to avoid a false "failed" submission.
    if (caseContext.isApplication()
        && pollCountExceeded(session)
        && isCaseAvailableInEbs(activeCase, user)) {
      final String caseReference = activeCase.getCaseReferenceNumber();
      return handleConfirmedSubmission(
          caseContext, user, session, caseReference, submissionContext);
    }

    return viewIncludingPollCount(session, caseContext, submissionContext, model);
  }

  /**
   * Follows the outcome submission recorded by the outcome journey, which is held apart from the
   * transaction shared by the other submission journeys. Only a transaction confirmed for the
   * outcome's own case removes what was sent; until EBS confirms the outcome or reports a failure,
   * the submission stays claimed, so it cannot be sent twice.
   */
  private String outcomeSubmissionProgress(
      final CaseContext caseContext,
      final UserDetail user,
      final HttpSession session,
      final Model model) {
    requireSessionAttribute(user, USER_DETAILS);
    final OutcomeSubmissionState submission =
        session.getAttribute(OUTCOME_SUBMISSION_SENT) instanceof OutcomeSubmissionState state
                && Objects.equals(state.providerId(), user.getProvider().getId().intValue())
            ? state
            : null;

    if (submission == null) {
      final String submissionResult = (String) session.getAttribute(SUBMISSION_RESULT);
      if (StringUtils.hasText(submissionResult)) {
        return "redirect:"
            + submissionStatusUrl(caseContext, SUBMISSION_CONTEXT_OUTCOME)
            + "/"
            + (SUBMISSION_CONFIRMED.equals(submissionResult)
                ? SUBMISSION_CONFIRMED
                : SUBMISSION_FAILED);
      }
      throw new ResponseStatusException(HttpStatus.CONFLICT, "No outcome submission to follow");
    }

    if (submission.isSent()) {
      final TransactionStatus status =
          applicationService.getCaseStatus(submission.transactionId()).block();
      if (status != null && "ERROR".equalsIgnoreCase(status.getSubmissionStatus())) {
        log.warn("Outcome submission transaction {} failed in EBS", submission.transactionId());
        session.removeAttribute(OUTCOME_SUBMISSION_SENT);
        return handleFailedSubmission(session, caseContext, SUBMISSION_CONTEXT_OUTCOME);
      }
      if (status != null && "SUCCESS".equalsIgnoreCase(status.getSubmissionStatus())) {
        if (!submission.caseReference().equals(status.getReferenceNumber())) {
          log.error(
              "Outcome submission transaction {} for case {} was confirmed for case {}",
              submission.transactionId(),
              submission.caseReference(),
              status.getReferenceNumber());
          session.removeAttribute(OUTCOME_SUBMISSION_SENT);
          return handleFailedSubmission(session, caseContext, SUBMISSION_CONTEXT_OUTCOME);
        }
        return handleConfirmedOutcome(caseContext, user, session, submission);
      }
    }

    if (pollCountExceeded(session)) {
      // EBS may still apply the outcome, so it stays claimed and its progress can be followed
      // again, rather than being released for a retry that could send it twice.
      log.warn("Outcome submission for case {} is still processing", submission.caseReference());
      session.removeAttribute(SUBMISSION_POLL_COUNT);
      session.setAttribute(SUBMISSION_RESULT, SUBMISSION_FAILED);
      return "redirect:" + submissionStatusUrl(caseContext, SUBMISSION_CONTEXT_OUTCOME) + "/failed";
    }
    return viewIncludingPollCount(session, caseContext, SUBMISSION_CONTEXT_OUTCOME, model);
  }

  private String handleConfirmedOutcome(
      final CaseContext caseContext,
      final UserDetail user,
      final HttpSession session,
      final OutcomeSubmissionState submission) {
    final String caseReferenceNumber = submission.caseReference();
    // The outcome is now held in EBS, so remove the spent local outcome draft. The refreshed case
    // then shows the proceedings' Outcome status and no longer offers Record Outcome.
    try {
      outcomeSubmissionService.removeSubmittedOutcome(submission, user);
    } catch (RuntimeException ex) {
      // EBS has accepted the outcome, so the user must still see it confirmed.
      log.error("Failed to remove submitted outcome draft for case {}", caseReferenceNumber, ex);
    }
    session.removeAttribute(OUTCOME_SUMMARY);
    session.removeAttribute(OUTCOME_SUBMISSION_SENT);
    try {
      refreshCaseSession(caseReferenceNumber, user, session);
    } catch (RuntimeException ex) {
      log.warn("Failed to refresh case {} after outcome submission", caseReferenceNumber, ex);
      session.setAttribute(CASE_REFERENCE_NUMBER, caseReferenceNumber);
      session.removeAttribute(CASE);
      session.removeAttribute(ACTIVE_CASE);
    }
    session.removeAttribute(SUBMISSION_POLL_COUNT);
    session.setAttribute(SUBMISSION_RESULT, SUBMISSION_CONFIRMED);
    return "redirect:"
        + submissionStatusUrl(caseContext, SUBMISSION_CONTEXT_OUTCOME)
        + "/"
        + SUBMISSION_CONFIRMED;
  }

  private String handleConfirmedSubmission(
      final CaseContext caseContext,
      final UserDetail user,
      final HttpSession session,
      final String caseReferenceNumber,
      final String submissionContext) {
    if (caseContext.isAmendment()) {
      // The amendment is now confirmed in EBS, so remove the spent TDS draft (mirrors old PUI's
      // post-submission cleanup) - otherwise a subsequent amendment would reuse the stale draft.
      // The submitting journey records its quick edit type in the session: it is not persisted
      // against the draft, so it cannot be read back from the TDS.
      applicationService.removeSubmittedAmendment(
          caseReferenceNumber, user, (String) session.getAttribute(SUBMISSION_QUICK_EDIT_TYPE));
      refreshCaseSession(caseReferenceNumber, user, session);
    } else {
      // The new case is now confirmed in EBS, so remove the spent TDS draft (mirrors old PUI's
      // ClearSubmittedData for a CASE_ADD submission) - otherwise the obsolete draft is left in
      // XXCCMS_APPLICATION, where it can interfere with a later amendment of the same case.
      applicationService.removeSubmittedApplication(caseReferenceNumber, user);
      // The active case stays for the confirmation page's banner, but is no longer a draft. Another
      // draft may have been opened since this submission started, so only this case is changed.
      if (session.getAttribute(ACTIVE_CASE) instanceof ActiveCase activeCase
          && caseReferenceNumber.equals(activeCase.getCaseReferenceNumber())) {
        activeCase.setDraftApplication(false);
        session.setAttribute(ACTIVE_CASE, activeCase);
      }
    }

    session.removeAttribute(SUBMISSION_POLL_COUNT);
    session.removeAttribute(SUBMISSION_TRANSACTION_ID);
    session.removeAttribute(SUBMISSION_QUICK_EDIT_TYPE);
    session.setAttribute(SUBMISSION_RESULT, SUBMISSION_CONFIRMED);
    return "redirect:" + submissionStatusUrl(caseContext, submissionContext) + "/confirmed";
  }

  private boolean pollCountExceeded(final HttpSession session) {
    if (session.getAttribute(SUBMISSION_POLL_COUNT) == null) {
      return false;
    }
    final int submissionPollCount = (int) session.getAttribute(SUBMISSION_POLL_COUNT);
    return submissionPollCount >= submissionConstants.getMaxPollCount();
  }

  private String submissionStatusUrl(
      final CaseContext caseContext, final String submissionContext) {
    return "/%s/%s%s"
        .formatted(
            caseContext.getPathValue(),
            SUBMISSION_SUBMIT_CASE,
            submissionContext == null ? "" : "/" + submissionContext);
  }

  private boolean isCaseAvailableInEbs(final ActiveCase activeCase, final UserDetail user) {
    if (activeCase == null || !StringUtils.hasText(activeCase.getCaseReferenceNumber())) {
      return false;
    }

    try {
      return applicationService.getCase(
              activeCase.getCaseReferenceNumber(), user.getProvider().getId(), user.getLoginId())
          != null;
    } catch (RuntimeException ex) {
      log.debug(
          "Unable to resolve case {} during submit polling fallback.",
          activeCase.getCaseReferenceNumber(),
          ex);
      return false;
    }
  }

  private void refreshCaseSession(
      final String caseReferenceNumber, final UserDetail user, final HttpSession session) {
    final var refreshedCase =
        applicationService.getCase(
            caseReferenceNumber, user.getProvider().getId(), user.getLoginId());

    session.setAttribute(CASE, refreshedCase);
    session.setAttribute(CASE_REFERENCE_NUMBER, refreshedCase.getCaseReferenceNumber());
    session.removeAttribute(ACTIVE_CASE);

    session.removeAttribute(APPLICATION_SUMMARY);
    session.removeAttribute(APPLICATION);
    session.removeAttribute(APPLICATION_DETAILS);
    session.removeAttribute(APPLICATION_COSTS);
    session.removeAttribute(APPLICATION_FORM_DATA);
  }

  /**
   * Handles the confirmation of a case creation submission and updates the client session. // ...
   * existing code ... /** Handles the confirmation of a case creation submission and updates the
   * client session.
   *
   * @param session the HTTP session to be updated
   * @return a redirect to the home page after removing the active case attribute
   */
  @PostMapping(
      value = {
        "/{caseContext}/submit-case/confirmed",
        "/{caseContext}/submit-case/{submissionContext:undertaking|outcome}/confirmed"
      })
  public String clientUpdateSubmitted(
      @PathVariable("caseContext") CaseContext caseContext,
      @PathVariable(value = "submissionContext", required = false) final String submissionContext,
      final HttpSession session) {
    session.removeAttribute(APPLICATION);
    session.removeAttribute(APPLICATION_DETAILS);
    session.removeAttribute(APPLICATION_SUMMARY);
    session.removeAttribute(APPLICATION_COSTS);
    session.removeAttribute(APPLICATION_FORM_DATA);
    session.removeAttribute(SUBMISSION_RESULT);

    if (caseContext.isApplication()) {
      session.removeAttribute(CASE);
      session.removeAttribute(ACTIVE_CASE);
      session.removeAttribute(APPLICATION_ID);
      return "redirect:/home";
    } else {
      return "redirect:" + resolveSubmissionContextReturnUrl(submissionContext);
    }
  }

  /**
   * Returns the view based on the submission poll count from the session. If the poll count exceeds
   * the maximum, redirects to the failed submission page.
   *
   * @param session the HTTP session containing the submission poll count
   * @param model the model to be updated with submission details
   * @return the view name or a redirect to the failed submission page if the max poll count is
   *     exceeded
   */
  protected String viewIncludingPollCount(
      final HttpSession session,
      final CaseContext caseContext,
      final String submissionContext,
      final Model model) {
    int submissionPollCount = 0;

    if (session.getAttribute(SUBMISSION_POLL_COUNT) != null) {
      submissionPollCount = (int) session.getAttribute(SUBMISSION_POLL_COUNT);
      if (submissionPollCount >= submissionConstants.getMaxPollCount()) {
        return handleFailedSubmission(session, caseContext, submissionContext);
      }
    }
    submissionPollCount += 1;
    session.setAttribute(SUBMISSION_POLL_COUNT, submissionPollCount);
    model.addAttribute("caseContext", caseContext);
    return "submissions/submissionInProgress";
  }

  private String handleFailedSubmission(
      final HttpSession session, final CaseContext caseContext, final String submissionContext) {
    session.removeAttribute(SUBMISSION_POLL_COUNT);
    session.removeAttribute(SUBMISSION_TRANSACTION_ID);
    session.removeAttribute(SUBMISSION_QUICK_EDIT_TYPE);
    session.setAttribute(SUBMISSION_RESULT, SUBMISSION_FAILED);
    return "redirect:" + submissionStatusUrl(caseContext, submissionContext) + "/failed";
  }
}
