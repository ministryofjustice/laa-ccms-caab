package uk.gov.laa.ccms.caab.controller.billing;

import static uk.gov.laa.ccms.caab.bean.billing.BillPoaRow.INVOICE_STATUS_DRAFT;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.DECLARATION_BILL;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.SECTION_STATUS_COMPLETE;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.SECTION_STATUS_NOT_STARTED;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.UNDERTAKING_MAXIMUM;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.UNDERTAKING_MINIMUM;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getAssessmentAttribute;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getAssessmentEntitiesForEntityType;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getMostRecentAssessmentDetail;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.WebUtils;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentAttributeDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.billing.BillPoaRow;
import uk.gov.laa.ccms.caab.bean.billing.StatementOfAccountDisplay;
import uk.gov.laa.ccms.caab.bean.billing.UndertakingFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.bean.validators.billing.BillingUndertakingValidator;
import uk.gov.laa.ccms.caab.bean.validators.declaration.PoaDeclarationSubmissionValidator;
import uk.gov.laa.ccms.caab.constants.BillingContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentEntityType;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentStatus;
import uk.gov.laa.ccms.caab.logging.ChangesData;
import uk.gov.laa.ccms.caab.mapper.SubmissionSummaryDisplayMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.service.AmendmentService;
import uk.gov.laa.ccms.caab.service.AssessmentService;
import uk.gov.laa.ccms.caab.service.BillingService;
import uk.gov.laa.ccms.caab.service.BillingSummaryPdfService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.PaginationUtil;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.StatementOfAccountDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Controller responsible for handling requests related to case billing. */
@RequiredArgsConstructor
@Controller
@Slf4j
public class BillingController {

  private static final String STATUTORY_CHARGE_MANUAL_URL =
      "https://assets.publishing.service.gov.uk/media/6a4756b1d200ca05e289e412/The_Statutory_Charge_Manual_July_2026.pdf";

  private final BillingService billingService;
  private static final int MAX_BILLING_PAGE_SIZE = 50;
  private final AmendmentService amendmentService;
  private final AssessmentService assessmentService;
  private final LookupService lookupService;
  private final SubmissionSummaryDisplayMapper submissionSummaryDisplayMapper;
  private final PoaDeclarationSubmissionValidator poaDeclarationValidator;
  private final BillingSummaryPdfService billingSummaryPdfService;
  private final BillingUndertakingValidator billingUndertakingValidator;

  private static final String CASE_STATEMENT_OF_ACCOUNT_URL = "redirect:/case/billing";
  private static final String OPA_BILL_TYPE_ATTRIBUTE = "BILL_TYPE";
  private static final String OPA_COURT_ASSESSED_BILL_ATTRIBUTE = "COURT_ASSESSED_BILL";
  private static final String DECLARATION_VIEW = "application/billing/declaration";
  private static final String CONFIRMATION_VIEW = "application/billing/confirmation";

  /** Session attribute holding the billing submission this session has already sent. */
  private static final String BILLING_SUBMISSION_SENT = "billingSubmissionSent";

  private static final String BILL_SUBMISSION = "bill";
  private static final String POA_SUBMISSION = "poa";

  /**
   * How long a repeat submit waits for the submission already in flight, as attempts x interval.
   */
  private static final int SUBMISSION_WAIT_ATTEMPTS = 100;

  private static final long SUBMISSION_WAIT_INTERVAL_MILLIS = 100L;

  /**
   * Displays the case statement of account (billing) screen. The available billing actions are
   * shown based on the functions the case carries, and the statement of account figures and
   * bills/POA invoices are retrieved from EBS, mirroring the legacy PUI behaviour. The bills/POA
   * table can be long, so it is paginated in line with the other PUI tables.
   *
   * @param ebsCase The case details from EBS.
   * @param user The logged-in user.
   * @param page The requested bills/POA page (zero-based).
   * @param size The number of bills/POA rows per page.
   * @param request The current request, used to build the pagination links.
   * @param model The model used to pass data to the view.
   * @return The case statement of account view.
   */
  @GetMapping("/case/billing")
  public String caseStatementOfAccount(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @RequestParam(value = "page", defaultValue = "0") final int page,
      @RequestParam(value = "size", defaultValue = "10") final int size,
      final HttpServletRequest request,
      final Model model) {

    final Set<String> availableFunctions = availableFunctions(ebsCase);

    final StatementOfAccountDisplay statementOfAccount =
        billingService.getStatementOfAccountDisplay(
            ebsCase.getCaseReferenceNumber(), ebsCase, user);

    final List<BillPoaRow> billsAndPoa =
        statementOfAccount.getBillsAndPoa() == null
            ? List.of()
            : statementOfAccount.getBillsAndPoa();

    model.addAttribute("caseReferenceNumber", ebsCase.getCaseReferenceNumber());
    model.addAttribute("statementOfAccount", statementOfAccount);
    final int effectiveSize = Math.clamp(size, 1, MAX_BILLING_PAGE_SIZE);
    model.addAttribute(
        "billsAndPoaPage",
        billingService.withRetainedTotals(
            ebsCase.getCaseReferenceNumber(),
            PaginationUtil.paginateList(
                Pageable.ofSize(effectiveSize).withPage(page), billsAndPoa)));
    model.addAttribute("paginationSize", effectiveSize);
    model.addAttribute("currentUrl", request.getRequestURL().toString());
    // Return the user to the bills/POA table (below the statement) after paging, rather than the
    // top of the page. The shared pagination fragment appends this as the link's anchor.
    model.addAttribute("paginationAnchor", "bills-and-poa");
    model.addAttribute(
        "showEnterUndertaking", availableFunctions.contains(FunctionConstants.ENTER_UNDERTAKING));
    // A create action is offered only when the case allows it and no draft of that type already
    // exists, since the create screen edits the existing draft rather than adding a second one.
    model.addAttribute(
        "showCreateBill",
        availableFunctions.contains(FunctionConstants.ADD_UPDATE_BILL)
            && !statementOfAccount.isDraftBillExists());
    model.addAttribute(
        "showCreatePoa",
        availableFunctions.contains(FunctionConstants.ADD_UPDATE_POA)
            && !statementOfAccount.isDraftPoaExists());
    // The draft POA's edit and delete links are only offered to a user allowed to maintain a POA,
    // mirroring the legacy PUI, which hides the actions when the function is not on the case.
    model.addAttribute("canMaintainPoa", canMaintainPoa(ebsCase));
    // Likewise for the draft bill's edit and delete links.
    model.addAttribute("canMaintainBill", canMaintainBill(ebsCase));
    // A draft withholds the create action for its own type, and a draft bill also withholds the
    // copy action against a rejected bill, since copying creates a draft bill. Explain that rather
    // than leaving the actions silently absent - the legacy PUI carries a note to the same purpose
    // as static intro text on this screen.
    model.addAttribute(
        "draftInProgress",
        statementOfAccount.isDraftBillExists() || statementOfAccount.isDraftPoaExists());

    return "application/billing/case-statement-of-account";
  }

  /**
   * Displays the enter undertaking screen and clears any previously cached undertaking range values
   * from the session.
   *
   * @param model The model used to pass form data to the view.
   * @param session The current HTTP session.
   * @return The enter undertaking view.
   */
  @GetMapping("/case/billing/undertaking")
  public String enterUndertaking(final Model model, final HttpSession session) {
    session.removeAttribute(UNDERTAKING_MINIMUM);
    session.removeAttribute(UNDERTAKING_MAXIMUM);
    model.addAttribute("statutoryChargeManualUrl", STATUTORY_CHARGE_MANUAL_URL);
    model.addAttribute("undertakingFormData", new UndertakingFormData());
    return "application/billing/enter-undertaking";
  }

  /**
   * Validates and submits an undertaking amount as a quick amendment.
   *
   * <p>The valid undertaking range runs from the provider's billed total to its certificate cost
   * limitation (the case's granted limit when EBS holds no limitation for the provider). It is
   * cached in the session for redisplay when validation fails.
   *
   * @param ebsCase The case details from EBS.
   * @param user The logged-in user.
   * @param undertakingFormData The undertaking form payload.
   * @param bindingResult Validation errors for the form.
   * @param model The model used to pass form data back to the view.
   * @param session The current HTTP session.
   * @return The enter undertaking view when validation fails; otherwise a redirect to submit the
   *     amendment.
   */
  @PostMapping("/case/billing/undertaking")
  public String submitUndertaking(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute("undertakingFormData") final UndertakingFormData undertakingFormData,
      final BindingResult bindingResult,
      final Model model,
      HttpSession session) {

    BigDecimal undertakingMinimum = (BigDecimal) session.getAttribute(UNDERTAKING_MINIMUM);
    BigDecimal undertakingMaximum = (BigDecimal) session.getAttribute(UNDERTAKING_MAXIMUM);

    if (undertakingMinimum == null || undertakingMaximum == null) {
      final StatementOfAccountDetail statementOfAccount =
          billingService.getCurrentProviderStatement(
              ebsCase.getCaseReferenceNumber(), ebsCase, user);
      if (statementOfAccount != null) {
        if (statementOfAccount.getBills() != null) {
          undertakingMinimum = statementOfAccount.getBills().getTotalAmount();
        }
        if (statementOfAccount.getCostLimitation() != null) {
          undertakingMaximum = statementOfAccount.getCostLimitation().getCertificateAmount();
        }
      }

      undertakingMinimum = undertakingMinimum == null ? BigDecimal.ZERO : undertakingMinimum;
      if (undertakingMaximum == null) {
        undertakingMaximum =
            Optional.ofNullable(ebsCase.getCosts())
                .map(CostStructureDetail::getGrantedCostLimitation)
                .orElse(BigDecimal.ZERO);
      }
    }

    undertakingFormData.setUndertakingMinimumAmount(undertakingMinimum);
    undertakingFormData.setUndertakingMaximumAmount(undertakingMaximum);

    // validate
    billingUndertakingValidator.validate(undertakingFormData, bindingResult);

    if (bindingResult.hasErrors()) {
      session.setAttribute(UNDERTAKING_MINIMUM, undertakingMinimum);
      session.setAttribute(UNDERTAKING_MAXIMUM, undertakingMaximum);
      model.addAttribute("statutoryChargeManualUrl", STATUTORY_CHARGE_MANUAL_URL);
      model.addAttribute("undertakingFormData", undertakingFormData);
      return "application/billing/enter-undertaking";
    }

    final String transactionId =
        amendmentService.submitQuickAmendmentUndertaking(
            undertakingFormData, ebsCase.getCaseReferenceNumber(), user);

    session.setAttribute(SUBMISSION_TRANSACTION_ID, transactionId);
    session.removeAttribute(SUBMISSION_RESULT);
    session.removeAttribute(UNDERTAKING_MINIMUM);
    session.removeAttribute(UNDERTAKING_MAXIMUM);
    model.addAttribute("undertakingFormData", new UndertakingFormData());
    return "redirect:/amendments/submit-case/undertaking";
  }

  /**
   * Displays the "Create a POA - POA details" screen, the entry point to the POA billing journey.
   *
   * <p>This ports the legacy PUI {@code CCMS_POA01}: entering the screen creates the draft payment
   * on account if the provider does not already have one ({@code AddPaymentOnAccount}), and the
   * screen then shows the status of the POA assessment ({@code PreparePOADetails}). Selecting "POA
   * details" starts the OPA interview; once it is complete a "POA summary" link is offered, exactly
   * as the legacy screen did.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param model the model used to pass data to the view.
   * @return the POA details view.
   */
  @ChangesData
  @GetMapping(value = "/case/billing/poa", params = "!billing-id")
  public String createPoa(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final Model model) {

    if (!canMaintainPoa(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    billingService.createDraftPaymentOnAccountIfAbsent(
        ebsCase.getCaseReferenceNumber(), providerId(user), user);

    final AssessmentDetail poaAssessment =
        getLatestAssessment(ebsCase, user, AssessmentRulebase.POA);
    final boolean assessmentComplete = isComplete(poaAssessment);

    model.addAttribute("assessmentStatus", displayStatus(poaAssessment));
    model.addAttribute("assessmentComplete", assessmentComplete);
    // The legacy PUI only reveals the "POA summary" link once the assessment is complete.
    model.addAttribute("summaryAvailable", assessmentComplete);

    return "application/billing/poa-details";
  }

  /**
   * Displays the "Create a Bill - Bill details" screen, the entry point to the bill billing
   * journey.
   *
   * <p>This ports the legacy PUI {@code CCMS_CB03}: entering the screen creates the draft bill if
   * the provider does not already have one ({@code AddBill}), and the screen then shows the status
   * of the billing assessment ({@code PrepareBillClaimSummary}). Selecting "Bill details" starts
   * the OPA interview; once it is complete a "Bill summary" link is offered, exactly as the legacy
   * screen did.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param model the model used to pass data to the view.
   * @return the bill details view.
   */
  @ChangesData
  @GetMapping(value = "/case/billing/bill", params = "!billing-id")
  public String createBill(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final Model model) {

    if (!canMaintainBill(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    billingService.createDraftBillIfAbsent(
        ebsCase.getCaseReferenceNumber(), providerId(user), user);

    final AssessmentDetail billingAssessment =
        getLatestAssessment(ebsCase, user, AssessmentRulebase.BILLING);
    final boolean assessmentComplete = isComplete(billingAssessment);

    model.addAttribute("assessmentStatus", displayStatus(billingAssessment));
    model.addAttribute("assessmentComplete", assessmentComplete);
    // The legacy PUI only reveals the "Bill summary" link once the assessment is complete.
    model.addAttribute("summaryAvailable", assessmentComplete);

    return "application/billing/bill-details";
  }

  @GetMapping(value = "/case/billing/{billingContext:bill|poa}", params = "billing-id")
  public String submittedDetails(
      @PathVariable final BillingContext billingContext,
      @RequestParam("billing-id") final String billingId,
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final Model model) {
    final String denied = notAuthorised(billingContext, ebsCase);
    if (denied != null) {
      return denied;
    }
    final SubmittedInvoice selected = submittedInvoice(billingContext, billingId, ebsCase, user);
    submittedModel(model, selected);
    return "application/billing/" + billingContext.getPathValue() + "-details";
  }

  @GetMapping(value = "/case/billing/{billingContext:bill|poa}/summary", params = "billing-id")
  public ResponseEntity<byte[]> submittedSummary(
      @PathVariable final BillingContext billingContext,
      @RequestParam("billing-id") final String billingId,
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {
    final String denied = notAuthorised(billingContext, ebsCase);
    if (denied != null) {
      return summaryUnavailable();
    }
    final SubmittedInvoice selected = submittedInvoice(billingContext, billingId, ebsCase, user);
    if (selected.assessment() == null) {
      return ResponseEntity.status(HttpStatus.FOUND)
          .location(
              UriComponentsBuilder.fromPath("/case/billing/" + billingContext.getPathValue())
                  .queryParam("billing-id", billingId)
                  .build()
                  .encode()
                  .toUri())
          .build();
    }
    return summaryPdf(
        billingContext.getPathValue() + "-summary.pdf",
        (statement, allocatedCostLimit) ->
            billingContext.isBill()
                ? billingSummaryPdfService.generateBillSummary(
                    ebsCase,
                    providerName(user),
                    selected.assessment(),
                    statement,
                    allocatedCostLimit,
                    selected.row().status())
                : billingSummaryPdfService.generatePoaSummary(
                    ebsCase,
                    providerName(user),
                    selected.assessment(),
                    statement,
                    allocatedCostLimit,
                    selected.row().status()),
        selected.statement(),
        ebsCase);
  }

  private record SubmittedInvoice(
      StatementOfAccountDisplay statement, BillPoaRow row, AssessmentDetail assessment) {}

  private SubmittedInvoice submittedInvoice(
      final BillingContext billingContext,
      final String billingId,
      final ApplicationDetail ebsCase,
      final UserDetail user) {
    final SubmittedInvoice unavailable = new SubmittedInvoice(null, null, null);
    final long id;
    try {
      if (billingId == null || !billingId.matches("[0-9]+")) {
        log.warn("Invalid historical billing selection");
        return unavailable;
      }
      id = Long.parseLong(billingId);
    } catch (final NumberFormatException e) {
      log.warn("Historical billing selection exceeds the supported identifier range");
      return unavailable;
    }
    if (id <= 0) {
      log.warn("Invalid non-positive historical billing selection");
      return unavailable;
    }
    final StatementOfAccountDisplay statement =
        billingService.getStatementOfAccountDisplay(
            ebsCase.getCaseReferenceNumber(), ebsCase, user);
    final BillPoaRow row =
        Optional.ofNullable(statement.getBillsAndPoa()).orElse(List.of()).stream()
            .filter(
                candidate ->
                    !candidate.draft()
                        && candidate.hasBillingIncidentId()
                        && candidate.billingIncidentId() == id
                        && candidate.billingContext() == billingContext)
            .findFirst()
            .orElse(null);
    if (row == null) {
      log.warn("Historical billing selection is not in the permitted statement");
      return unavailable;
    }
    return new SubmittedInvoice(
        statement,
        row,
        billingService
            .getSubmittedAssessment(ebsCase.getCaseReferenceNumber(), row.billingIncidentId())
            .orElse(null));
  }

  private void submittedModel(final Model model, final SubmittedInvoice selected) {
    model.addAttribute("readOnly", true);
    model.addAttribute("detailsUnavailable", selected.assessment() == null);
    model.addAttribute(
        "billingId", selected.row() == null ? null : selected.row().billingIncidentId().toString());
    model.addAttribute("assessmentStatus", selected.row() == null ? null : selected.row().status());
    model.addAttribute("summaryAvailable", selected.assessment() != null);
  }

  /**
   * Copies a rejected bill onto a new draft and opens the bill details screen for it.
   *
   * <p>This ports the legacy PUI {@code CopyBill}. A case carries at most one draft bill, and
   * copying creates one, so the copy is refused while a draft is already in progress - the same
   * rule that withholds the action in the bills/POA table, applied here so it cannot be worked
   * around by coming straight to this URL.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param billingId the billing incident id of the bill to copy.
   * @param session the HTTP session, used to serialise concurrent copies.
   * @return a redirect to the bill details screen, or back to the statement when it cannot be
   *     copied.
   */
  @PostMapping("/case/billing/bill/copy")
  public String copyBill(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @RequestParam("billing-id") final String billingId,
      final HttpSession session) {

    // Nothing can be fetched from EBS without an invoice to address, so refuse rather than asking
    // it for a blank one. The action is already withheld from rows carrying no billing incident
    // id; this covers the URL being reached directly.
    if (!canMaintainBill(ebsCase) || billingId == null || billingId.isBlank()) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    synchronized (WebUtils.getSessionMutex(session)) {
      final StatementOfAccountDisplay statementOfAccount =
          billingService.getStatementOfAccountDisplay(
              ebsCase.getCaseReferenceNumber(), ebsCase, user);
      if (statementOfAccount.isDraftBillExists() || !isCopyable(statementOfAccount, billingId)) {
        return CASE_STATEMENT_OF_ACCOUNT_URL;
      }

      billingService.copyBill(ebsCase, providerId(user), billingId, statementOfAccount, user);
    }

    return "redirect:/case/billing/bill";
  }

  private boolean isCopyable(
      final StatementOfAccountDisplay statementOfAccount, final String billingId) {

    return Optional.ofNullable(statementOfAccount.getBillsAndPoa()).orElse(List.of()).stream()
        .anyMatch(
            row ->
                row.copyable()
                    && row.billingIncidentId() != null
                    && billingId.equals(row.billingIncidentId().toString()));
  }

  /**
   * Displays the "Delete bill" confirmation screen.
   *
   * @param ebsCase the case details from EBS.
   * @return the delete bill confirmation view.
   */
  @GetMapping("/case/billing/bill/remove")
  public String removeBillConfirmation(@SessionAttribute(CASE) final ApplicationDetail ebsCase) {
    if (!canMaintainBill(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    return "application/billing/bill-remove";
  }

  /**
   * Deletes the provider's draft bill and the billing assessment data that went with it, then
   * returns to the case statement of account.
   *
   * <p>This ports the legacy PUI {@code RemoveBill}, which deletes the bill held for the case and
   * provider and removes the billing OPA sessions, including the pre-population session, so a later
   * bill starts from scratch rather than resuming the deleted one.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @return a redirect to the case statement of account.
   */
  @PostMapping("/case/billing/bill/remove")
  public String removeBill(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {

    if (!canMaintainBill(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    billingService.deleteDraftBill(ebsCase.getCaseReferenceNumber(), providerId(user), user);

    deleteBillingAssessments(ebsCase, user);

    return CASE_STATEMENT_OF_ACCOUNT_URL;
  }

  private void deleteBillingAssessments(final ApplicationDetail ebsCase, final UserDetail user) {
    deleteAssessments(AssessmentRulebase.BILLING, ebsCase, user);
  }

  /**
   * Removes a rulebase's OPA sessions, including its pre-population, so a later submission starts
   * afresh - the legacy post-submission cleanup.
   */
  private void deleteAssessments(
      final AssessmentRulebase rulebase, final ApplicationDetail ebsCase, final UserDetail user) {
    assessmentService
        .deleteAssessments(
            user,
            List.of(rulebase.getName(), rulebase.getPrePopAssessmentName()),
            ebsCase.getCaseReferenceNumber(),
            null)
        .block();
  }

  /**
   * Displays the declaration a provider must acknowledge before a bill or payment on account is
   * sent to EBS.
   *
   * <p>Shared by both, as the legacy PUI shares it: {@code RetrieveDeclarationText} looks the
   * statements up for the bill declaration type, qualified by the assessment's {@code BILL_TYPE},
   * and only which assessment supplies that differs between a bill and a POA.
   *
   * @param billingContext whether a bill or a payment on account is being submitted.
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param summarySubmissionFormData the declaration form data.
   * @param model the model used to pass data to the view.
   * @return the declaration view, or a redirect when there is nothing to declare or submit.
   */
  @GetMapping("/case/billing/{billingContext}/declaration")
  public String declaration(
      @PathVariable("billingContext") final BillingContext billingContext,
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      final Model model) {

    final String notAllowed = notAuthorised(billingContext, ebsCase);
    if (notAllowed != null) {
      return notAllowed;
    }

    final AssessmentDetail assessment =
        getLatestAssessment(ebsCase, user, billingContext.getRulebase());

    final String blocked = submissionBlocked(billingContext, assessment, model);
    if (blocked != null) {
      return blocked;
    }

    final List<DynamicCheckbox> options = declarationOptions(assessment);
    if (options.isEmpty()) {
      // Nothing to acknowledge, so there is no declaration to show. Reached directly rather than
      // through Submit, so send the user back rather than submitting on a GET.
      return "redirect:" + billingContext.getDetailsUrl();
    }

    return declarationDetails(billingContext, model, summarySubmissionFormData, options);
  }

  /**
   * Handles Submit on the bill or POA details screen, showing the declaration when there is one to
   * acknowledge and submitting straight away when there is not.
   *
   * <p>This is the legacy PUI's submit chain: the final validation runs first, then {@code
   * RetrieveDeclarationText} decides whether a declaration exists for this bill type. When none is
   * configured it sets {@code SHOW_DECLARATION} to false and the chain goes directly to {@code
   * PerformSubmission}, rather than showing an empty declaration screen.
   *
   * @param billingContext whether a bill or a payment on account is being submitted.
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param summarySubmissionFormData the declaration form data.
   * @param model the model used to pass data to the view.
   * @param session the HTTP session, used to carry the submission reference to the confirmation.
   * @return the declaration view, or a redirect to the confirmation when there is no declaration.
   */
  @PostMapping("/case/billing/{billingContext}/submit")
  public String submit(
      @PathVariable("billingContext") final BillingContext billingContext,
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      final Model model,
      final HttpSession session) {

    final String notAllowed = notAuthorised(billingContext, ebsCase);
    if (notAllowed != null) {
      return notAllowed;
    }

    final AssessmentDetail assessment =
        getLatestAssessment(ebsCase, user, billingContext.getRulebase());

    final String blocked = submissionBlocked(billingContext, assessment, model);
    if (blocked != null) {
      return blocked;
    }

    final List<DynamicCheckbox> options = declarationOptions(assessment);
    if (!options.isEmpty()) {
      return declarationDetails(billingContext, model, summarySubmissionFormData, options);
    }

    return submitAndConfirm(billingContext, ebsCase, user, assessment, session);
  }

  /**
   * Submits the provider's draft bill or payment on account to EBS once the declaration is
   * acknowledged, and shows the submission confirmation.
   *
   * <p>This ports the legacy submit chain from the declaration onwards: the final validation is
   * re-run so the declaration cannot be posted around it, the declaration must be accepted in full,
   * and the draft and its completed assessment are then sent to EBS. The OPA sessions (including
   * the pre-population) are removed afterwards so a later submission starts afresh, as the legacy
   * post-submission cleanup does.
   *
   * @param billingContext whether a bill or a payment on account is being submitted.
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param summarySubmissionFormData the declaration form data.
   * @param bindingResult the validation result for the declaration.
   * @param model the model used to pass data to the view.
   * @param session the HTTP session, used to carry the submission reference to the confirmation.
   * @return a redirect to the confirmation, or the declaration view when validation fails.
   */
  @PostMapping("/case/billing/{billingContext}/declaration")
  public String declarationPost(
      @PathVariable("billingContext") final BillingContext billingContext,
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      final BindingResult bindingResult,
      final Model model,
      final HttpSession session) {

    final String notAllowed = notAuthorised(billingContext, ebsCase);
    if (notAllowed != null) {
      return notAllowed;
    }

    final AssessmentDetail assessment =
        getLatestAssessment(ebsCase, user, billingContext.getRulebase());

    final String blocked = submissionBlocked(billingContext, assessment, model);
    if (blocked != null) {
      return blocked;
    }

    // Every statement must be accepted, for a bill as well as a payment on account.
    poaDeclarationValidator.validate(summarySubmissionFormData, bindingResult);
    if (bindingResult.hasErrors()) {
      return declarationDetails(
          billingContext, model, summarySubmissionFormData, declarationOptions(assessment));
    }

    return submitAndConfirm(billingContext, ebsCase, user, assessment, session);
  }

  /**
   * Displays the submission confirmation, showing the reference EBS returned.
   *
   * @param billingContext whether a bill or a payment on account was submitted.
   * @param transactionId the submission reference carried from the submit step.
   * @param session the HTTP session, which the reference is cleared from.
   * @param model the model used to pass data to the view.
   * @return the confirmation view, or a redirect when there is no submission to confirm.
   */
  @GetMapping("/case/billing/{billingContext}/confirmation")
  public String confirmation(
      @PathVariable("billingContext") final BillingContext billingContext,
      @SessionAttribute(name = SUBMISSION_TRANSACTION_ID, required = false)
          final String transactionId,
      final HttpSession session,
      final Model model) {

    if (transactionId == null) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    session.removeAttribute(SUBMISSION_TRANSACTION_ID);
    releaseSubmission(session);
    model.addAttribute("transactionId", transactionId);
    model.addAttribute("billingContext", billingContext);
    return CONFIRMATION_VIEW;
  }

  /**
   * Re-renders the bill details screen carrying a final validation failure, which is where the
   * legacy PUI leaves the user when the bill cannot be submitted.
   */
  private String billDetailsWithError(
      final Model model, final AssessmentDetail billingAssessment, final String errorMessageCode) {

    final boolean assessmentComplete = isComplete(billingAssessment);
    model.addAttribute("assessmentStatus", displayStatus(billingAssessment));
    model.addAttribute("assessmentComplete", assessmentComplete);
    model.addAttribute("summaryAvailable", assessmentComplete);
    model.addAttribute("submissionError", errorMessageCode);

    return "application/billing/bill-details";
  }

  /**
   * Displays the "Delete payment on account" confirmation screen.
   *
   * @param ebsCase the case details from EBS.
   * @return the delete POA confirmation view.
   */
  @GetMapping("/case/billing/poa/remove")
  public String removePoaConfirmation(@SessionAttribute(CASE) final ApplicationDetail ebsCase) {
    if (!canMaintainPoa(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    return "application/billing/poa-remove";
  }

  /**
   * Deletes the provider's draft payment on account and the POA assessment data that went with it,
   * then returns to the case statement of account.
   *
   * <p>This ports the legacy PUI {@code RemovePaymentOfAccount}, which deletes the POA held for the
   * case and provider and removes the POA OPA sessions, including the pre-population session, so a
   * later POA starts from scratch rather than resuming the deleted one.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @return a redirect to the case statement of account.
   */
  @PostMapping("/case/billing/poa/remove")
  public String removePoa(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {

    if (!canMaintainPoa(ebsCase)) {
      return CASE_STATEMENT_OF_ACCOUNT_URL;
    }

    billingService.deleteDraftPaymentsOnAccount(
        ebsCase.getCaseReferenceNumber(), providerId(user), user);

    assessmentService
        .deleteAssessments(
            user,
            List.of(
                AssessmentRulebase.POA.getName(), AssessmentRulebase.POA.getPrePopAssessmentName()),
            ebsCase.getCaseReferenceNumber(),
            null)
        .block();

    return CASE_STATEMENT_OF_ACCOUNT_URL;
  }

  /**
   * Streams the POA summary report as a PDF, generated from the completed POA assessment. This
   * ports the legacy PUI {@code GetPoaSummary}: the report shows the claim lines the OPA interview
   * captured, and is only reachable once the assessment is complete. It is generated on demand and
   * served inline (opened in a new tab by the summary link) rather than stored, as the legacy PUI
   * did, since it is a stateless view of the current assessment.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @return the PDF response, or a redirect when the POA summary cannot be shown.
   */
  @GetMapping(value = "/case/billing/poa/summary", params = "!billing-id")
  public ResponseEntity<byte[]> poaSummary(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {

    final AssessmentDetail poaAssessment =
        getLatestAssessment(ebsCase, user, AssessmentRulebase.POA);
    if (!canMaintainPoa(ebsCase) || !isComplete(poaAssessment)) {
      return summaryUnavailable();
    }

    return summaryPdf(
        "poa-summary.pdf",
        (statement, allocatedCostLimit) ->
            billingSummaryPdfService.generatePoaSummary(
                ebsCase,
                providerName(user),
                poaAssessment,
                statement,
                allocatedCostLimit,
                INVOICE_STATUS_DRAFT),
        ebsCase,
        user);
  }

  /**
   * Streams the bill summary report as a PDF, generated from the completed billing assessment. This
   * ports the legacy PUI {@code GetBillSummary}, which is its {@code GetPoaSummary} bar the report
   * title and the assessment it reads, so both run through the same generator here too.
   *
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @return the PDF response, or a redirect when the bill summary cannot be shown.
   */
  @GetMapping(value = "/case/billing/bill/summary", params = "!billing-id")
  public ResponseEntity<byte[]> billSummary(
      @SessionAttribute(CASE) final ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {

    final AssessmentDetail billingAssessment =
        getLatestAssessment(ebsCase, user, AssessmentRulebase.BILLING);
    if (!canMaintainBill(ebsCase) || !isComplete(billingAssessment)) {
      return summaryUnavailable();
    }

    return summaryPdf(
        "bill-summary.pdf",
        (statement, allocatedCostLimit) ->
            billingSummaryPdfService.generateBillSummary(
                ebsCase,
                providerName(user),
                billingAssessment,
                statement,
                allocatedCostLimit,
                INVOICE_STATUS_DRAFT),
        ebsCase,
        user);
  }

  /**
   * Gathers the cost figures both summary reports need, renders one, and serves it inline so the
   * summary link opens it in a new tab.
   */
  private ResponseEntity<byte[]> summaryPdf(
      final String filename,
      final BiFunction<StatementOfAccountDisplay, BigDecimal, byte[]> render,
      final ApplicationDetail ebsCase,
      final UserDetail user) {

    final StatementOfAccountDisplay statement =
        billingService.getStatementOfAccountDisplay(
            ebsCase.getCaseReferenceNumber(), ebsCase, user);
    return summaryPdf(filename, render, statement, ebsCase);
  }

  private ResponseEntity<byte[]> summaryPdf(
      final String filename,
      final BiFunction<StatementOfAccountDisplay, BigDecimal, byte[]> render,
      final StatementOfAccountDisplay statement,
      final ApplicationDetail ebsCase) {
    final BigDecimal allocatedCostLimit = billingService.getAllocatedCostLimit(statement, ebsCase);

    final String contentDisposition =
        ContentDisposition.inline().filename(filename, StandardCharsets.UTF_8).build().toString();

    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition)
        .body(render.apply(statement, allocatedCostLimit));
  }

  private ResponseEntity<byte[]> summaryUnavailable() {
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/case/billing")).build();
  }

  /**
   * Looks up the declaration statements the provider must acknowledge for an assessment's bill
   * type. An empty list means none is configured, which the legacy PUI treats as "do not show the
   * declaration" rather than as an empty screen. An assessment carrying no bill type is treated the
   * same way, since the statements cannot be narrowed to the bill being submitted.
   */
  private List<DynamicCheckbox> declarationOptions(final AssessmentDetail assessment) {
    final String billType = billType(assessment);
    if (billType == null) {
      // The lookup narrows to the bill type, and without one it answers with every bill type's
      // statements at once. Nothing can be meaningfully acknowledged, so treat it as "none
      // configured" rather than showing statements that belong to some other kind of bill.
      log.warn("No {} on the assessment; skipping the declaration", OPA_BILL_TYPE_ATTRIBUTE);
      return List.of();
    }

    final DeclarationLookupDetail declarations =
        lookupService.getDeclarations(DECLARATION_BILL, billType).block();
    final List<DynamicCheckbox> options =
        submissionSummaryDisplayMapper.toDeclarationFormDataDynamicOptionList(declarations);
    return options == null ? List.of() : options;
  }

  /**
   * The bill type qualifies the declaration lookup. It is produced by the assessment and held on
   * the global entity, mirroring the legacy PUI, which reads the {@code BILL_TYPE} attribute from
   * the assessment session to key the declaration retrieval.
   *
   * @return the bill type, or null when the assessment carries none or carries a blank one.
   */
  private String billType(final AssessmentDetail assessment) {
    return getAssessmentEntitiesForEntityType(assessment, AssessmentEntityType.GLOBAL).stream()
        .map(entity -> getAssessmentAttribute(entity, OPA_BILL_TYPE_ATTRIBUTE))
        .filter(attribute -> attribute != null && attribute.getValue() != null)
        .map(AssessmentAttributeDetail::getValue)
        // A blank cannot narrow the lookup any more than a missing one can, so it is reported the
        // same way rather than being passed on as though it were a bill type.
        .filter(value -> !value.isBlank())
        .findFirst()
        .orElse(null);
  }

  /**
   * Runs the legacy PUI's final validation for a bill ({@code PerformFinalValForBill}) and returns
   * the message code of the first failure, or {@code null} when the bill may be submitted.
   *
   * <p>Two conditions block submission: the bill details must be complete, and a claim the provider
   * has said needs court assessment must actually have been assessed. The court answer is absent
   * for bills that never went near a court, which the legacy treats as assessed rather than as a
   * failure.
   */
  private String billFinalValidationError(final AssessmentDetail billingAssessment) {
    if (!isComplete(billingAssessment)) {
      return "billing.bill.error.notComplete";
    }

    return isCourtAssessed(billingAssessment) ? null : "billing.bill.error.notAssessed";
  }

  private boolean isCourtAssessed(final AssessmentDetail billingAssessment) {
    return getAssessmentEntitiesForEntityType(billingAssessment, AssessmentEntityType.GLOBAL)
        .stream()
        .map(entity -> getAssessmentAttribute(entity, OPA_COURT_ASSESSED_BILL_ATTRIBUTE))
        .filter(attribute -> attribute != null && attribute.getValue() != null)
        .map(AssessmentAttributeDetail::getValue)
        .findFirst()
        .map(Boolean::parseBoolean)
        .orElse(true);
  }

  private Set<String> availableFunctions(final ApplicationDetail ebsCase) {
    return ebsCase.getAvailableFunctions() == null
        ? Collections.emptySet()
        : Set.copyOf(ebsCase.getAvailableFunctions());
  }

  private boolean canMaintainPoa(final ApplicationDetail ebsCase) {
    return availableFunctions(ebsCase).contains(FunctionConstants.ADD_UPDATE_POA);
  }

  private boolean canMaintainBill(final ApplicationDetail ebsCase) {
    return availableFunctions(ebsCase).contains(FunctionConstants.ADD_UPDATE_BILL);
  }

  private String providerId(final UserDetail user) {
    return String.valueOf(user.getProvider().getId());
  }

  private String providerName(final UserDetail user) {
    return user.getProvider() == null ? null : user.getProvider().getName();
  }

  private AssessmentDetail getLatestAssessment(
      final ApplicationDetail ebsCase, final UserDetail user, final AssessmentRulebase rulebase) {
    final AssessmentDetails assessmentDetails =
        assessmentService
            .getAssessments(
                List.of(rulebase.getName()), providerId(user), ebsCase.getCaseReferenceNumber())
            .block();

    if (assessmentDetails == null || assessmentDetails.getContent() == null) {
      return null;
    }

    return getMostRecentAssessmentDetail(assessmentDetails.getContent());
  }

  private boolean isComplete(final AssessmentDetail assessment) {
    return assessment != null
        && AssessmentStatus.COMPLETE.getStatus().equalsIgnoreCase(assessment.getStatus());
  }

  private String displayStatus(final AssessmentDetail assessment) {
    if (assessment == null || assessment.getStatus() == null) {
      return SECTION_STATUS_NOT_STARTED;
    }

    return AssessmentStatus.COMPLETE.getStatus().equalsIgnoreCase(assessment.getStatus())
        ? SECTION_STATUS_COMPLETE
        : assessment.getStatus();
  }

  /** Whether the case allows this submission at all, checked before any assessment is read. */
  private String notAuthorised(
      final BillingContext billingContext, final ApplicationDetail ebsCase) {

    final boolean allowed =
        billingContext.isBill() ? canMaintainBill(ebsCase) : canMaintainPoa(ebsCase);
    return allowed ? null : CASE_STATEMENT_OF_ACCOUNT_URL;
  }

  /**
   * Returns the view to show instead of submitting, or {@code null} when the submission may go
   * ahead. A bill re-runs its final validation and explains the failure on the details screen; a
   * POA needs its assessment to be complete, the condition the details screen uses to reveal
   * Submit.
   */
  private String submissionBlocked(
      final BillingContext billingContext, final AssessmentDetail assessment, final Model model) {

    if (billingContext.isBill()) {
      final String validationError = billFinalValidationError(assessment);
      return validationError == null
          ? null
          : billDetailsWithError(model, assessment, validationError);
    }

    return isComplete(assessment) ? null : CASE_STATEMENT_OF_ACCOUNT_URL;
  }

  /** Renders the declaration screen from statements that have already been looked up. */
  private String declarationDetails(
      final BillingContext billingContext,
      final Model model,
      final SummarySubmissionFormData summarySubmissionFormData,
      final List<DynamicCheckbox> declarationOptions) {

    if (summarySubmissionFormData.getDeclarationOptions() == null
        || summarySubmissionFormData.getDeclarationOptions().isEmpty()) {
      summarySubmissionFormData.setDeclarationOptions(declarationOptions);
    }
    model.addAttribute("summarySubmissionFormData", summarySubmissionFormData);
    model.addAttribute("billingContext", billingContext);
    return DECLARATION_VIEW;
  }

  /**
   * Sends the draft bill or payment on account to EBS and hands the user to the confirmation.
   * Shared by the declaration POST and by Submit on the details screen, which skips the declaration
   * when none is configured.
   *
   * @param billingContext whether a bill or a payment on account is being submitted.
   * @param ebsCase the case details from EBS.
   * @param user the logged-in user.
   * @param assessment the completed assessment backing the submission.
   * @param session the HTTP session, used to carry the submission reference to the confirmation.
   * @return a redirect to the confirmation.
   */
  private String submitAndConfirm(
      final BillingContext billingContext,
      final ApplicationDetail ebsCase,
      final UserDetail user,
      final AssessmentDetail assessment,
      final HttpSession session) {

    if (!claimSubmission(session, billingContext.getPathValue())) {
      // A second submit, which a double-clicked button sends before the first has finished. Both
      // would read the same draft before either removed it, so EBS would take two identical
      // submissions, so this one must not submit. The browser follows THIS response rather than
      // the first request's, so wait for that one to record its reference first - redirecting
      // straight to the confirmation would arrive before there is anything to show, bouncing the
      // user to the statement of account without ever seeing their submission reference.
      awaitSubmissionInFlight(session);
      return billingContext.getConfirmationRedirect();
    }

    final String transactionId;
    try {
      transactionId =
          billingContext.isBill()
              ? billingService.submitBill(
                  ebsCase.getCaseReferenceNumber(), providerId(user), assessment, user)
              : billingService.submitPaymentOnAccount(
                  ebsCase.getCaseReferenceNumber(), providerId(user), assessment, user);
    } catch (final RuntimeException e) {
      // Nothing reached EBS, so let the user try again in this session.
      releaseSubmission(session);
      throw e;
    }

    deleteAssessments(billingContext.getRulebase(), ebsCase, user);

    session.setAttribute(SUBMISSION_TRANSACTION_ID, transactionId);

    return billingContext.getConfirmationRedirect();
  }

  /**
   * Waits, briefly, for a submission already in flight in this session to record its reference.
   *
   * <p>Returns as soon as the reference appears, or as soon as the claim is released - which is
   * what a failed submission does, and means there will be no reference to wait for. Gives up after
   * {@value #SUBMISSION_WAIT_ATTEMPTS} attempts so a slow or hung submission cannot hold this
   * request indefinitely; the user then lands on the statement of account, as they did before,
   * rather than being blocked.
   *
   * @param session the current session.
   */
  private void awaitSubmissionInFlight(final HttpSession session) {
    for (int attempt = 0; attempt < SUBMISSION_WAIT_ATTEMPTS; attempt++) {
      if (session.getAttribute(SUBMISSION_TRANSACTION_ID) != null
          || session.getAttribute(BILLING_SUBMISSION_SENT) == null) {
        return;
      }

      try {
        Thread.sleep(SUBMISSION_WAIT_INTERVAL_MILLIS);
      } catch (final InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }

  /**
   * Claims the single submission a declaration screen is allowed to make, returning {@code false}
   * when this session has already made it.
   *
   * <p>A double-clicked submit button sends two requests that run at the same time. Without this,
   * both read the same draft before either removes it and EBS accepts both, which is how one bill
   * was submitted twice for the same amount. The check and the claim are done under the session
   * mutex so two concurrent requests cannot both win it.
   *
   * @param session the current session.
   * @param submission which declaration is being submitted.
   * @return {@code true} if this request may submit, {@code false} if it is a repeat.
   */
  private boolean claimSubmission(final HttpSession session, final String submission) {
    synchronized (WebUtils.getSessionMutex(session)) {
      if (submission.equals(session.getAttribute(BILLING_SUBMISSION_SENT))) {
        return false;
      }
      session.setAttribute(BILLING_SUBMISSION_SENT, submission);
      return true;
    }
  }

  /**
   * Releases the submission claim, so the next bill or payment on account in this session can be
   * submitted. Called once the submission has been confirmed to the user, and when a submission
   * failed without reaching EBS.
   *
   * @param session the current session.
   */
  private void releaseSubmission(final HttpSession session) {
    synchronized (WebUtils.getSessionMutex(session)) {
      session.removeAttribute(BILLING_SUBMISSION_SENT);
    }
  }
}
