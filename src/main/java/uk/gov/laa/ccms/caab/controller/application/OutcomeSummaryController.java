package uk.gov.laa.ccms.caab.controller.application;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import jakarta.servlet.http.HttpSession;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import uk.gov.laa.ccms.caab.advice.ActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.client.ApiClientException;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.CaseOutcomeService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.caab.service.OutcomeSummaryService;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Read-only outcome review, print and declaration hand-off (legacy CCMS_SU02/CCMS_PT02). */
@Controller
@RequiredArgsConstructor
public class OutcomeSummaryController {
  private static final String SUMMARY_VIEW = "application/outcome-and-awards-summary";
  private static final String DECLARATION = "redirect:/case/outcome-and-awards/declaration";
  private final CaseOutcomeService caseOutcomeService;
  private final OutcomeSummaryService summaryService;
  private final OutcomeSubmissionService submissionService;
  private final LookupService lookupService;
  private final ApplicationService applicationService;

  /** Distinguishes a fresh working summary from returning to its print snapshot. */
  public enum Mode {
    DRAFT,
    RETURN
  }

  @GetMapping("/case/outcome-and-awards/summary")
  public String showOutcomeSummary(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @RequestParam(defaultValue = "DRAFT") final Mode mode,
      final HttpSession session,
      final Model model) {
    if (mode == Mode.RETURN) {
      model.addAttribute(
          "outcomeSummary", requireOutcomeSummarySnapshot(currentCase, user, session));
      return SUMMARY_VIEW;
    }
    submissionService.requireSubmissionPermission(currentCase, user);
    final CaseOutcomeDetail draft =
        caseOutcomeService.requireCaseOutcome(
            currentCase.getCaseReferenceNumber(), user.getProvider().getId().intValue());
    final var summary =
        summaryService.buildSummary(currentCase, draft, user.getProvider().getId().intValue());
    session.setAttribute(OUTCOME_SUMMARY, summary);
    model.addAttribute("outcomeSummary", summary);
    return SUMMARY_VIEW;
  }

  @GetMapping("/case/outcome-and-awards/summary/print")
  public String showPrintableOutcomeSummary(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final HttpSession session,
      final Model model) {
    model.addAttribute("outcomeSummary", requireOutcomeSummarySnapshot(currentCase, user, session));
    return "application/outcome-and-awards-summary-printable";
  }

  @PostMapping("/case/outcome-and-awards/summary")
  public String continueToOutcomeDeclaration(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final HttpSession session) {
    requireOutcomeSummarySnapshot(currentCase, user, session);
    final var declarations =
        lookupService
            .getDeclarations("OUTCOME")
            .blockOptional()
            .orElseThrow(
                () -> new IllegalStateException("Outcome declarations could not be retrieved"));
    if (declarations.getContent() == null || declarations.getContent().isEmpty()) {
      // TODO: Submit the outcome directly when no declaration is configured, as in legacy PUI.
      return DECLARATION;
    }
    return DECLARATION;
  }

  /**
   * Case Overview's View Outcome: the read-only summary of the outcome held on the named case
   * loaded from EBS. It never reads or stores the local Outcome and Awards draft or its summary
   * snapshot, and never changes the case held in the session.
   */
  @GetMapping("/case/view-outcome")
  public String viewCaseOutcome(
      @RequestParam final String caseReferenceNumber,
      @SessionAttribute(name = CASE, required = false) @Nullable
          final ApplicationDetail sessionCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final Model model) {
    final boolean caseSelected =
        sessionCase != null
            && Objects.equals(sessionCase.getCaseReferenceNumber(), caseReferenceNumber);
    final ApplicationDetail currentCase =
        caseSelected ? sessionCase : loadCase(caseReferenceNumber, user);
    if (currentCase == null
        || !Objects.equals(currentCase.getCaseReferenceNumber(), caseReferenceNumber)) {
      throw new AccessDeniedException("The requested case could not be opened");
    }
    if (currentCase.getAvailableFunctions() == null
        || !currentCase.getAvailableFunctions().contains(FunctionConstants.VIEW_CASE_OUTCOME)) {
      throw new AccessDeniedException("View outcome is not available for this case");
    }
    // The session's active case can belong to another case or draft opened since.
    model.addAttribute(ACTIVE_CASE, ActiveCaseModelAdvice.forCase(currentCase));
    // Reopening the case clears its in-progress forms, so only do so if another case is selected.
    model.addAttribute(
        "returnUrl",
        caseSelected
            ? "/case/overview"
            : UriComponentsBuilder.fromPath("/application/{caseReferenceNumber}/view")
                .encode()
                .buildAndExpand(caseReferenceNumber)
                .toUriString());
    model.addAttribute(
        "outcomeSummary",
        summaryService.buildCaseOutcomeSummary(currentCase, user.getProvider().getId().intValue()));
    return "application/view-outcome";
  }

  private ApplicationDetail loadCase(final String caseReferenceNumber, final UserDetail user) {
    try {
      return applicationService.getCase(
          caseReferenceNumber, user.getProvider().getId(), user.getLoginId());
    } catch (final ApiClientException e) {
      if (e.hasHttpStatus(HttpStatus.NOT_FOUND)) {
        throw new AccessDeniedException("The requested case could not be opened", e);
      }
      throw e;
    }
  }

  private OutcomeSummaryDisplay requireOutcomeSummarySnapshot(
      ApplicationDetail currentCase, UserDetail user, HttpSession session) {
    if (!(session.getAttribute(OUTCOME_SUMMARY) instanceof OutcomeSummaryDisplay summary)
        || !Objects.equals(summary.caseReference(), currentCase.getCaseReferenceNumber())
        || !Objects.equals(summary.providerId(), user.getProvider().getId().intValue())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Return to the outcome summary before continuing");
    }
    submissionService.requireSubmissionPermission(currentCase, user);
    return summary;
  }
}
