package uk.gov.laa.ccms.caab.controller.application;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUBMISSION_SENT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_POLL_COUNT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_CONTEXT_OUTCOME;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;

import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.WebUtils;
import uk.gov.laa.ccms.caab.advice.ActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.bean.validators.declaration.PoaDeclarationSubmissionValidator;
import uk.gov.laa.ccms.caab.client.CaabApiClientException;
import uk.gov.laa.ccms.caab.client.SoaApiClientException;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.mapper.SubmissionSummaryDisplayMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.summary.OutcomeSummaryDisplay;
import uk.gov.laa.ccms.caab.service.CaseOutcomeService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.caab.service.OutcomeSummaryService;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/**
 * Outcome review, print, declaration and submission (legacy CCMS_SU02/CCMS_PT02/CCMS_DE01). The
 * submission progress and confirmation pages are the shared amendment ones, under the {@code
 * outcome} submission context.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class OutcomeSummaryController {
  private static final String SUMMARY_VIEW = "application/outcome-and-awards-summary";
  private static final String DECLARATION = "redirect:/case/outcome-and-awards/declaration";
  // The new application journey's Sign declaration page, shared with the outcome submission.
  private static final String DECLARATION_VIEW =
      "application/sections/application-submit-declaration";
  private static final String DECLARATION_FORM = "summarySubmissionFormData";
  private static final String OUTCOME_DECLARATION_TYPE = "OUTCOME";
  private static final String OUTCOME_AND_AWARDS = "redirect:/case/outcome-and-awards";
  private static final String SUBMISSION_PROGRESS =
      "redirect:/%s/%s/%s"
          .formatted(
              CaseContext.AMENDMENTS.getPathValue(),
              SUBMISSION_SUBMIT_CASE,
              SUBMISSION_CONTEXT_OUTCOME);
  private final CaseOutcomeService caseOutcomeService;
  private final OutcomeSummaryService summaryService;
  private final OutcomeSubmissionService submissionService;
  private final LookupService lookupService;
  private final SubmissionSummaryDisplayMapper submissionSummaryDisplayMapper;
  private final PoaDeclarationSubmissionValidator declarationValidator;
  private final MessageSource messageSource;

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
      final HttpSession session,
      final RedirectAttributes redirect,
      final Locale locale) {
    requireOutcomeSummarySnapshot(currentCase, user, session);
    if (declarationOptions().isEmpty()) {
      // As in legacy PUI, there is nothing to sign, so the outcome is submitted straight away.
      return submitOutcome(currentCase, user, session, redirect, locale);
    }
    return DECLARATION;
  }

  /** Sign Declaration (legacy CCMS_DE01) for the reviewed outcome. */
  @GetMapping("/case/outcome-and-awards/declaration")
  public String showOutcomeDeclaration(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute(DECLARATION_FORM) final SummarySubmissionFormData declarationForm,
      final HttpSession session,
      final Model model,
      final Locale locale) {
    requireOutcomeSummarySnapshot(currentCase, user, session);
    declarationForm.setDeclarationOptions(declarationOptions());
    return declarationView(model, locale);
  }

  /**
   * Submits the outcome once every declaration has been acknowledged. The declarations are reloaded
   * rather than trusted from the request, so the check cannot be bypassed by posting fewer
   * statements.
   */
  @PostMapping("/case/outcome-and-awards/declaration")
  public String submitOutcomeDeclaration(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute(DECLARATION_FORM) final SummarySubmissionFormData declarationForm,
      final BindingResult bindingResult,
      final HttpSession session,
      final RedirectAttributes redirect,
      final Model model,
      final Locale locale) {
    requireOutcomeSummarySnapshot(currentCase, user, session);
    final List<DynamicCheckbox> options = declarationOptions();
    final List<DynamicCheckbox> submitted =
        Objects.requireNonNullElse(declarationForm.getDeclarationOptions(), List.of());
    for (int i = 0; i < options.size(); i++) {
      options.get(i).setChecked(i < submitted.size() && submitted.get(i).isChecked());
    }
    declarationForm.setDeclarationOptions(options);

    declarationValidator.validate(declarationForm, bindingResult);
    if (bindingResult.hasErrors()) {
      return declarationView(model, locale);
    }
    return submitOutcome(currentCase, user, session, redirect, locale);
  }

  /**
   * Case Overview's View Outcome: the read-only summary of the outcome held on the case loaded from
   * EBS. It never reads or stores the local Outcome and Awards draft or its summary snapshot.
   */
  @GetMapping("/case/view-outcome")
  public String viewCaseOutcome(
      @SessionAttribute(CASE) final ApplicationDetail currentCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final Model model) {
    if (currentCase.getAvailableFunctions() == null
        || !currentCase.getAvailableFunctions().contains(FunctionConstants.VIEW_CASE_OUTCOME)) {
      throw new AccessDeniedException("View outcome is not available for this case");
    }
    // The session's active case can belong to a draft opened since this case was selected.
    model.addAttribute(ACTIVE_CASE, ActiveCaseModelAdvice.forCase(currentCase));
    model.addAttribute(
        "outcomeSummary",
        summaryService.buildCaseOutcomeSummary(currentCase, user.getProvider().getId().intValue()));
    return "application/view-outcome";
  }

  /**
   * Sends the outcome to EBS and hands over to the shared submission progress page. All of the
   * draft's proceeding outcomes and awards go in the one update.
   */
  private String submitOutcome(
      final ApplicationDetail currentCase,
      final UserDetail user,
      final HttpSession session,
      final RedirectAttributes redirect,
      final Locale locale) {
    final String caseReference = currentCase.getCaseReferenceNumber();
    if (!claimSubmission(session, caseReference)) {
      // A repeated Continue (e.g. a double click): the first request is already submitting this
      // outcome, so follow its progress rather than sending the draft to EBS a second time.
      return SUBMISSION_PROGRESS;
    }

    try {
      final CaseOutcomeDetail draft =
          caseOutcomeService.requireCaseOutcome(
              caseReference, user.getProvider().getId().intValue());
      // Re-checked here as the draft may have been edited (e.g. in another tab) since Submit.
      final List<String> errors =
          submissionService.awardErrors(draft).stream()
              .map(code -> messageSource.getMessage(code, null, locale))
              .toList();
      if (!errors.isEmpty()) {
        releaseSubmission(session);
        redirect.addFlashAttribute("outcomeSubmissionErrors", errors);
        return OUTCOME_AND_AWARDS;
      }

      final String transactionId = submissionService.submitOutcome(currentCase, draft, user);
      session.removeAttribute(SUBMISSION_RESULT);
      session.removeAttribute(SUBMISSION_POLL_COUNT);
      session.setAttribute(SUBMISSION_TRANSACTION_ID, transactionId);
      return SUBMISSION_PROGRESS;
    } catch (CaabApiClientException | SoaApiClientException | IllegalStateException ex) {
      log.warn("Failed to submit outcome for case {}", caseReference, ex);
      releaseSubmission(session);
      redirect.addFlashAttribute(
          "outcomeSubmissionErrors",
          List.of(messageSource.getMessage("case.outcomeSubmission.submitFailed", null, locale)));
      return OUTCOME_AND_AWARDS;
    } catch (RuntimeException ex) {
      releaseSubmission(session);
      throw ex;
    }
  }

  private String declarationView(final Model model, final Locale locale) {
    model.addAttribute("declarationAction", "/case/outcome-and-awards/declaration");
    model.addAttribute("declarationBackUrl", "/case/outcome-and-awards/summary?mode=RETURN");
    model.addAttribute(
        "declarationBackLinkText", messageSource.getMessage("site.back", null, locale));
    model.addAttribute(
        "declarationCaption",
        messageSource.getMessage("case.outcomeDeclaration.caption", null, locale));
    model.addAttribute(
        "declarationPageTitle",
        messageSource.getMessage("case.outcomeDeclaration.title", null, locale));
    return DECLARATION_VIEW;
  }

  private boolean claimSubmission(final HttpSession session, final String caseReference) {
    synchronized (WebUtils.getSessionMutex(session)) {
      if (caseReference.equals(session.getAttribute(OUTCOME_SUBMISSION_SENT))) {
        return false;
      }
      session.setAttribute(OUTCOME_SUBMISSION_SENT, caseReference);
      return true;
    }
  }

  private void releaseSubmission(final HttpSession session) {
    synchronized (WebUtils.getSessionMutex(session)) {
      session.removeAttribute(OUTCOME_SUBMISSION_SENT);
    }
  }

  private List<DynamicCheckbox> declarationOptions() {
    final DeclarationLookupDetail declarations =
        lookupService
            .getDeclarations(OUTCOME_DECLARATION_TYPE)
            .blockOptional()
            .orElseThrow(
                () -> new IllegalStateException("Outcome declarations could not be retrieved"));
    if (declarations.getContent() == null) {
      return List.of();
    }
    return new ArrayList<>(
        submissionSummaryDisplayMapper.toDeclarationFormDataDynamicOptionList(declarations));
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
