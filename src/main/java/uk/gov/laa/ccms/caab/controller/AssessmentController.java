package uk.gov.laa.ccms.caab.controller;

import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE_DISPLAY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.MEANS_REASSESSMENT_APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getMostRecentAssessmentDetail;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.util.WebUtils;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple3;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.config.UserRole;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentName;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.logging.ChangesData;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.model.assessment.AssessmentSummaryEntityDisplay;
import uk.gov.laa.ccms.caab.opa.context.ContextToken;
import uk.gov.laa.ccms.caab.opa.util.SecurityUtils;
import uk.gov.laa.ccms.caab.security.NotAuthorisedAccessDeniedHandler;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.AssessmentService;
import uk.gov.laa.ccms.caab.service.BillingService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.AssessmentUtil;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupValueDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Controller handling assessment requests. */
@Controller
@RequiredArgsConstructor
@Slf4j
public class AssessmentController {

  private final AssessmentService assessmentService;
  private final ApplicationService applicationService;
  private final BillingService billingService;
  private final LookupService lookupService;
  private final ClientService clientService;
  private final SecurityUtils contextSecurityUtil;
  private final MessageSource messageSource;
  private final SecurityEventLogger securityEventLogger;

  @Value("${laa.ccms.oracle-web-determination-server.url}")
  protected String owdUrl;

  @Value("${laa.ccms.oracle-web-determination-server.resources.interview-styling}")
  protected String interviewStyling;

  @Value("${laa.ccms.oracle-web-determination-server.resources.font-styling}")
  protected String fontStyling;

  @Value("${laa.ccms.oracle-web-determination-server.resources.interview-javascript}")
  protected String interviewJavascript;

  @Value("${laa.ccms.oracle-web-determination-server.resources.interview-jquery}")
  protected String interviewJquery;

  @Value("${laa.ccms.oracle-web-determination-server.redirect.url}")
  protected String owdRedirectUrl;

  private static final String RETURN_URL = "/civil/%s/assessments/confirm";
  private static final String CANCEL_LINK_URL = "/civil/%s/sections";
  private static final String AMENDMENT_CANCEL_LINK_URL = "/civil/amendments/summary";
  private static final String MEANS_REASSESSMENT_INVOKED_FROM = "CCMS_MNA05";
  private static final String MEANS_REASSESSMENT_RETURN_LINK_TEXT = "Return to means reassessment";
  private static final String MEANS_REASSESSMENT_RETURN_URL = "/civil/means-reassessment/summary";

  /** The legacy PUI page id for the "Create a POA - POA details" screen. */
  private static final String POA_INVOKED_FROM = "CCMS_POA01";

  private static final String POA_RETURN_LINK_TEXT = "Return to POA details";
  private static final String POA_RETURN_URL = "/civil/case/billing/poa";

  /** The legacy PUI page id for the "Create a Bill - Bill details" screen. */
  private static final String BILL_INVOKED_FROM = "CCMS_CB03";

  private static final String BILL_RETURN_LINK_TEXT = "Return to bill details";
  private static final String BILL_RETURN_URL = "/civil/case/billing/bill";

  private static final String CHECKPOINT_START = "START";
  private static final String CHECKPOINT_RESUME = "RESUME";

  private static final String PARENT_LOOKUP = "PARENT";
  private static final String CHILD_LOOKUP = "CHILD";

  /**
   * Displays the page to confirm the removal of an assessment.
   *
   * @param caseContext the context for the application (e.g. application or amendments)
   * @param assessment the assessment to remove.
   * @param model the model to populate with data for the view.
   * @return the name of the view to render for removing a prior authority.
   */
  @GetMapping("/{caseContext}/assessments/{assessment}/remove")
  public String assessmentRemove(
      @PathVariable("caseContext") final CaseContext caseContext,
      @PathVariable("assessment") final String assessment,
      final Model model) {

    model.addAttribute("caseContext", caseContext);
    model.addAttribute("assessment", assessment);

    return "application/assessments/assessment-remove";
  }

  /**
   * Handles the removal of an assessment.
   *
   * @param caseContext the context for the application (e.g. application or amendments)
   * @param assessment the assessment to remove.
   * @param user the user making the request.
   * @param activeCase the active case for which the assessment is being removed.
   * @return the name of the view to render after the assessment has been removed.
   */
  @PostMapping("/{caseContext}/assessments/{assessment}/remove")
  public String assessmentRemovePost(
      @PathVariable("caseContext") final CaseContext caseContext,
      @PathVariable("assessment") final String assessment,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @SessionAttribute(ACTIVE_CASE) final ActiveCase activeCase) {

    final List<String> assessmentCategories =
        AssessmentName.findAssessmentNamesByCategory(assessment);

    if (assessmentCategories.isEmpty()) {
      throw new CaabApplicationException("Invalid assessment type");
    } else {
      assessmentService
          .deleteAssessments(user, assessmentCategories, activeCase.getCaseReferenceNumber(), null)
          .block();
    }

    String redirectPath =
        caseContext.isAmendment() ? "/amendments/summary" : "/application/sections";
    return "redirect:" + redirectPath;
  }

  /**
   * Displays the assessment page.
   *
   * @param assessment the assessment to remove.
   * @param invokedFrom the page from which the assessment is being invoked.
   * @param user the user making the request.
   * @param session the session in which the request is being made.
   * @return the view that displays the OPA assessment.
   */
  @ChangesData
  @GetMapping("/{caseContext}/assessments")
  public String assessmentGet(
      @PathVariable("caseContext") final CaseContext caseContext,
      @RequestParam(value = "assessment") final String assessment,
      @RequestParam("invoked-from") final String requestedInvokedFrom,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final HttpSession session,
      final Model model) {

    // get rulebase from the assessment passed as the parameter
    final AssessmentRulebase assessmentRulebase = AssessmentRulebase.findByType(assessment);

    if (assessmentRulebase == null) {
      throw new CaabApplicationException("Invalid assessment type");
    }

    // Whether this is the means reassessment comes from the session, not the request.
    final boolean reassessment =
        assessmentRulebase == AssessmentRulebase.MEANS && holdsReassessment(session);
    if (MEANS_REASSESSMENT_INVOKED_FROM.equals(requestedInvokedFrom) && !reassessment) {
      throw new AccessDeniedException("No means reassessment is open in this session");
    }
    final String invokedFrom =
        reassessment ? MEANS_REASSESSMENT_INVOKED_FROM : requestedInvokedFrom;

    // The billing and POA journeys run against a live case rather than a draft application, so
    // they take the EBS case straight from the session. Amend-case persists a draft and loads it
    // by id; the standalone means reassessment holds its application in memory (no draft until
    // submit), so use the session application when there is no persisted id.
    final ApplicationDetail application =
        assessmentRulebase.isFinancialAssessment()
            ? resolveBillingCase(session, assessmentRulebase, user)
            : resolveAssessmentApplication(session);

    // A means or merits assessment of anything but the open draft works on an open case, which
    // needs VC. The /application form of this URL carries no rule for it, and the request's own
    // invoked-from cannot be what exempts a case from it.
    if (!assessmentRulebase.isFinancialAssessment()
        && !(!Boolean.TRUE.equals(application.getAmendment())
            && isOpenDraftOf(session, application.getCaseReferenceNumber()))
        && !holdsViewCaseDetails(user)) {
      throw new AccessDeniedException(
          "User does not hold the functions needed to assess an open case");
    }

    // An amendment's assessment is part of the Amend Case flow, so it also needs AC. The means
    // reassessment shares this URL but is opened by its own action.
    if (!assessmentRulebase.isFinancialAssessment()
        && Boolean.TRUE.equals(application.getAmendment())
        && !reassessment
        && !Optional.ofNullable(user.getFunctions())
            .orElseGet(List::of)
            .contains(UserRole.AMEND_CASE.getCode())) {
      throw new AccessDeniedException("An amendment's assessment needs the amend case function");
    }

    // The TDS draft application does not carry a computed default cost limitation, which the OPA
    // prepop maps into DEFAULT_COST_LIMITATION and the merits rulebase needs to resolve its
    // completion goal (ASSESS_COMPLETE). Compute it here before building the prepop.
    applicationService.applyCostLimitations(application);

    // For amendments, the TDS draft also does not carry the original case's devolved-powers
    // (delegated functions) details, which the merits prepop maps into DELEGATED_FUNCTIONS_DATE /
    // DEVOLVED_POWERS_CONTRACT_FLAG. Enrich them from the EBS case before building the prepop.
    if (Boolean.TRUE.equals(application.getAmendment())) {
      applicationService.enrichDevolvedPowersFromEbs(application, user);
      applySubmittedApplicationFlag(session, application);
    }

    // A reassessment is always assessed as substantive, whatever the application type on the draft
    // (old PUI StartOpaReassessment, CR217). The type feeds APP_AMEND_TYPE / ECF_FLAG into the
    // rulebase, so it must be set before the prepop is built. In-memory only - the draft is not
    // re-typed.
    if (MEANS_REASSESSMENT_INVOKED_FROM.equals(invokedFrom)) {
      applyReassessmentApplicationType(application);
    }

    // amendment stuff
    // todo - later implementation

    // delete opponents and proceedings that have been removed from the application
    // if not a financial assessment type (aka means or merits)
    if (!assessmentRulebase.isFinancialAssessment()) {
      final AssessmentDetails assessmentDetails =
          assessmentService
              .getAssessments(
                  List.of(assessmentRulebase.getPrePopAssessmentName()),
                  String.valueOf(user.getProvider().getId()),
                  application.getCaseReferenceNumber())
              .block();

      if (assessmentDetails != null && assessmentDetails.getContent() != null) {
        Optional.ofNullable(getMostRecentAssessmentDetail(assessmentDetails.getContent()))
            .ifPresent(
                prepopAssessment -> {
                  // is deletion of checkpoint required
                  if (assessmentService.isAssessmentCheckpointToBeDeleted(
                      application, prepopAssessment)) {
                    if (prepopAssessment.getCheckpoint() != null) {
                      prepopAssessment.setCheckpoint(null);
                    }
                    // cleanup data
                    assessmentService.cleanupData(prepopAssessment, application);
                    // save the assessment
                    assessmentService.saveAssessment(user, prepopAssessment).block();
                  }
                });
      }
    }

    final ClientDetail client =
        clientService.getClient(application.getClient().getReference()).block();

    if (client == null) {
      throw new CaabApplicationException("Failed to retrieve client details");
    }

    // The billing and POA rulebases check the claim against the cost limit allocated to the
    // provider, so ALLOCATED_COST_LIMIT is prepopulated for those journeys only, matching old
    // PUI's separate billing / POA attribute mappers.
    final BigDecimal allocatedCostLimit =
        assessmentRulebase.isFinancialAssessment()
            ? billingService.getAllocatedCostLimit(
                billingService.getStatementOfAccountDisplay(
                    application.getCaseReferenceNumber(), application, user),
                application)
            : null;

    // Required for the connector
    final String ezgovId = UUID.randomUUID().toString();
    synchronized (WebUtils.getSessionMutex(session)) {
      session.setAttribute(
          assessmentLaunchKey(assessmentRulebase, application.getCaseReferenceNumber()), ezgovId);
    }

    // start opa assessment. The standalone means reassessment (CCMS_MNA05) reuses the prior
    // assessment data, so it must not have the "do not reuse" attributes stripped (old PUI's
    // StartOpaReassessment applies no such strip, unlike the amend-case StartOpaAssessment).
    assessmentService.startAssessment(
        application,
        assessmentRulebase,
        client,
        user,
        MEANS_REASSESSMENT_INVOKED_FROM.equals(invokedFrom),
        allocatedCostLimit);

    final AssessmentDetail prepopAssessment =
        Optional.ofNullable(
                assessmentService
                    .getAssessments(
                        List.of(assessmentRulebase.getPrePopAssessmentName()),
                        String.valueOf(user.getProvider().getId()),
                        application.getCaseReferenceNumber())
                    .block())
            .map(AssessmentDetails::getContent)
            .filter(content -> !content.isEmpty())
            .map(AssessmentUtil::getMostRecentAssessmentDetail)
            .orElseThrow(
                () -> new CaabApplicationException("Failed to retrieve assessment details"));

    final String submitReturnUrl = buildSubmitReturnUrl(caseContext);
    final String contextToken =
        contextSecurityUtil.createHubContext(
            application.getCaseReferenceNumber(),
            assessmentRulebase.getId(),
            user.getUsername(),
            user.getProvider().getId().longValue(),
            session.getId(),
            invokedFrom,
            ezgovId,
            submitReturnUrl);

    populateOpaModel(
        caseContext,
        contextToken,
        submitReturnUrl,
        invokedFrom,
        prepopAssessment,
        user,
        assessmentRulebase,
        model);

    return "application/assessments/assessment-get";
  }

  /**
   * Populates the OPA model with assessment and user details.
   *
   * @param caseContext the context for the application (e.g. application or amendments)
   * @param contextToken a unique token representing the session context
   * @param prepopAssessment the assessment details for prepopulation
   * @param user the user details
   * @param assessmentRulebase the rulebase for the assessment
   * @param model the model to populate
   */
  private void populateOpaModel(
      final CaseContext caseContext,
      final String contextToken,
      final String submitReturnUrl,
      final String invokedFrom,
      final AssessmentDetail prepopAssessment,
      final UserDetail user,
      final AssessmentRulebase assessmentRulebase,
      final Model model) {

    model.addAttribute(
        "checkpoint",
        prepopAssessment.getCheckpoint() != null ? CHECKPOINT_RESUME : CHECKPOINT_START);

    model.addAttribute("cancelUrl", getCancelLinkUrl(caseContext, invokedFrom));
    model.addAttribute("owdUrl", owdUrl);
    model.addAttribute("frameTitle", "");
    model.addAttribute("returnLinkText", getReturnLinkText(caseContext, invokedFrom));
    model.addAttribute("deploymentName", assessmentRulebase.getDeploymentName());
    model.addAttribute("interviewsCSS", interviewStyling);
    model.addAttribute("fontsCSS", fontStyling);
    model.addAttribute("interviewsJS", interviewJavascript);
    model.addAttribute("interviewsJQuery", interviewJquery);
    model.addAttribute("params", contextToken);
    model.addAttribute("submitReturnUrl", "%s?val=%s".formatted(submitReturnUrl, contextToken));
    model.addAttribute("username", user.getUsername());
    model.addAttribute("resumeId", prepopAssessment.getId().toString());
    model.addAttribute("assessmentType", assessmentRulebase.getType());
  }

  private String buildSubmitReturnUrl(final CaseContext caseContext) {
    final String returnPath = RETURN_URL.formatted(caseContext.getPathValue());
    if (owdRedirectUrl.endsWith("/")) {
      return owdRedirectUrl.substring(0, owdRedirectUrl.length() - 1) + returnPath;
    }
    return owdRedirectUrl + returnPath;
  }

  /**
   * Types the application as substantive for a reassessment, so the rulebase assesses it as one.
   *
   * @param application the application the assessment will be prepopulated from
   */
  private void applyReassessmentApplicationType(final ApplicationDetail application) {
    if (application.getApplicationType() == null) {
      application.setApplicationType(new ApplicationType());
    }

    application.getApplicationType().setId(APP_TYPE_SUBSTANTIVE);
    application.getApplicationType().setDisplayValue(APP_TYPE_SUBSTANTIVE_DISPLAY);
  }

  /**
   * Resolves the application the assessment is run against. The amend-case journey persists a draft
   * and loads it fresh by id; the standalone means reassessment holds its (unpersisted) application
   * in the session.
   *
   * @param session the HTTP session
   * @return the application to prepopulate the assessment from
   */
  /**
   * Copies the case's "submitted application" flag (all its proceedings still draft) onto the
   * amendment draft, which caab-api does not persist. The merits prepop needs it to send
   * NEW_APPL_OR_AMENDMENT as APPLICATION for an application that is not yet a case, as old PUI does
   * from the session case.
   *
   * @param session the session holding the case being amended
   * @param application the amendment draft
   */
  private void applySubmittedApplicationFlag(
      final HttpSession session, final ApplicationDetail application) {
    final ApplicationDetail currentCase = (ApplicationDetail) session.getAttribute(CASE);
    if (application.getSubmitted() == null
        && currentCase != null
        && Objects.equals(
            currentCase.getCaseReferenceNumber(), application.getCaseReferenceNumber())) {
      application.setSubmitted(currentCase.getSubmitted());
    }
  }

  static String assessmentLaunchKey(
      final AssessmentRulebase assessmentRulebase, final String caseReferenceNumber) {
    return "assessmentLaunch." + assessmentRulebase.name() + "." + caseReferenceNumber;
  }

  /**
   * Whether this confirmation is for the interview launch currently open for the case, identified
   * by the launch id (ezgovId) its context token carries. A confirmation reloaded after the
   * interview was reopened carries an older launch id, so it cannot release a checkpoint holding
   * answers given since. The launch id stays recorded until a newer launch replaces it, so each
   * INCOMPLETE submit of the same interview releases its checkpoint.
   *
   * @param session the session the launch id was recorded in
   * @param assessmentRulebase the rulebase that was submitted
   * @param caseReferenceNumber the case the assessment belongs to
   * @param launchId the launch id from the confirmation's context token
   * @return true while the launch is the current one
   */
  private boolean isCurrentAssessmentLaunch(
      final HttpSession session,
      final AssessmentRulebase assessmentRulebase,
      final String caseReferenceNumber,
      final String launchId) {
    return launchId != null
        && launchId.equals(
            session.getAttribute(assessmentLaunchKey(assessmentRulebase, caseReferenceNumber)));
  }

  private ApplicationDetail resolveAssessmentApplication(final HttpSession session) {
    if (session.getAttribute(APPLICATION_ID) != null) {
      final String applicationId = String.valueOf(session.getAttribute(APPLICATION_ID));
      return Optional.ofNullable(applicationService.getApplication(applicationId).block())
          .orElseThrow(() -> new CaabApplicationException("Failed to retrieve application"));
    }

    final ApplicationDetail application =
        Optional.ofNullable((ApplicationDetail) session.getAttribute(APPLICATION))
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve application"));

    // The in-memory reassessment application must belong to the case being viewed - guard against a
    // stale session application left over from another case the user switched away from.
    final ApplicationDetail currentCase = (ApplicationDetail) session.getAttribute(CASE);
    if (currentCase == null
        || !Objects.equals(
            currentCase.getCaseReferenceNumber(), application.getCaseReferenceNumber())) {
      throw new CaabApplicationException("Session application does not match the current case");
    }

    return application;
  }

  /**
   * Whether the session holds a means reassessment: the application its journey put in the session,
   * still the session's application and with no persisted {@code APPLICATION_ID}. The case overview
   * also keeps an amendment in {@code APPLICATION}, so that alone is not enough.
   */
  private static boolean holdsReassessment(final HttpSession session) {
    final Object application = session.getAttribute(APPLICATION);
    return session.getAttribute(APPLICATION_ID) == null
        && application instanceof ApplicationDetail
        && application == session.getAttribute(MEANS_REASSESSMENT_APPLICATION);
  }

  /**
   * Resolves the live case a billing assessment runs against. The POA and bill journeys are started
   * from the case statement of account, which works on the EBS case held in the session rather than
   * on a draft application.
   *
   * @param session the HTTP session
   * @return the case to prepopulate the assessment from
   */
  private ApplicationDetail resolveBillingCase(
      final HttpSession session,
      final AssessmentRulebase assessmentRulebase,
      final UserDetail user) {
    final ApplicationDetail ebsCase =
        Optional.ofNullable((ApplicationDetail) session.getAttribute(CASE))
            .orElseThrow(() -> new CaabApplicationException("Failed to retrieve case"));

    // The interview URL is reachable directly, so the case must be re-checked for the billing
    // function here and not only on the screen that links to it (old PUI gates the equivalent
    // StartOpaAssessment step with TestUserAuthorizedFunction).
    final String requiredFunction = billingFunction(assessmentRulebase);

    if (ebsCase.getAvailableFunctions() == null
        || !ebsCase.getAvailableFunctions().contains(requiredFunction)) {
      throw new CaabApplicationException(
          "User is not authorised to run the %s assessment for this case"
              .formatted(assessmentRulebase.getType()));
    }

    // The case supporting the action says nothing about whether this user holds it: available
    // functions are a property of the case, as BillingController reads them to decide whether
    // billing is offered at all. This interview sits under /application, which carries no
    // user-function rule, so the functions /case/billing/** requires are checked here too.
    requireBillingFunctions(assessmentRulebase, user);

    return ebsCase;
  }

  private static String billingFunction(final AssessmentRulebase assessmentRulebase) {
    return assessmentRulebase == AssessmentRulebase.POA
        ? FunctionConstants.ADD_UPDATE_POA
        : FunctionConstants.ADD_UPDATE_BILL;
  }

  private static void requireBillingFunctions(
      final AssessmentRulebase assessmentRulebase, final UserDetail user) {
    final List<String> userFunctions = Optional.ofNullable(user.getFunctions()).orElseGet(List::of);
    if (!userFunctions.containsAll(
        List.of(
            UserRole.VIEW_CASE_DETAILS.getCode(),
            UserRole.VIEW_CASE_BILL.getCode(),
            billingFunction(assessmentRulebase)))) {
      throw new AccessDeniedException(
          "User does not hold the functions needed to run the %s assessment"
              .formatted(assessmentRulebase.getType()));
    }
  }

  /**
   * The answers page is reached from a link OPA hands back, so the functions the interview needed
   * are checked again: billing's for a bill or POA, and VC for anything but the open draft.
   */
  private static void requireConfirmFunctions(
      final AssessmentRulebase assessmentRulebase,
      final ContextToken contextToken,
      final UserDetail user,
      final HttpSession session) {
    if (assessmentRulebase.isFinancialAssessment()) {
      requireBillingFunctions(assessmentRulebase, user);
      return;
    }
    final boolean reassessment =
        MEANS_REASSESSMENT_INVOKED_FROM.equals(contextToken.getInvokedForm());
    final boolean openDraft = !reassessment && isOpenDraftOf(session, contextToken.getCaseId());
    if (!openDraft && !holdsViewCaseDetails(user)) {
      throw new AccessDeniedException(
          "User does not hold the functions needed to view this assessment");
    }
    // Anything else on an open case is an amendment's assessment, part of Amend Case.
    if (!openDraft
        && !reassessment
        && !Optional.ofNullable(user.getFunctions())
            .orElseGet(List::of)
            .contains(UserRole.AMEND_CASE.getCode())) {
      throw new AccessDeniedException("An amendment's assessment needs the amend case function");
    }
  }

  /** Whether the session's active case is the draft application for this case. */
  private static boolean isOpenDraftOf(
      final HttpSession session, final String caseReferenceNumber) {
    return session.getAttribute(ACTIVE_CASE) instanceof ActiveCase activeCase
        && activeCase.isDraftApplication()
        && Objects.equals(activeCase.getCaseReferenceNumber(), caseReferenceNumber);
  }

  private static boolean holdsViewCaseDetails(final UserDetail user) {
    return Optional.ofNullable(user.getFunctions())
        .orElseGet(List::of)
        .contains(UserRole.VIEW_CASE_DETAILS.getCode());
  }

  private String getCancelLinkUrl(final CaseContext caseContext, final String invokedFrom) {
    if (MEANS_REASSESSMENT_INVOKED_FROM.equals(invokedFrom)) {
      return MEANS_REASSESSMENT_RETURN_URL;
    }

    // The POA interview is entered from, and returns to, the POA details screen, which sits under
    // the case rather than under an application or amendment.
    if (POA_INVOKED_FROM.equals(invokedFrom)) {
      return POA_RETURN_URL;
    }

    // As does the bill interview, entered from and returning to the bill details screen.
    if (BILL_INVOKED_FROM.equals(invokedFrom)) {
      return BILL_RETURN_URL;
    }

    return caseContext.isAmendment()
        ? AMENDMENT_CANCEL_LINK_URL
        : CANCEL_LINK_URL.formatted(caseContext.getPathValue());
  }

  private String getReturnLinkText(final CaseContext caseContext, final String invokedFrom) {
    if (MEANS_REASSESSMENT_INVOKED_FROM.equals(invokedFrom)) {
      return MEANS_REASSESSMENT_RETURN_LINK_TEXT;
    }

    if (POA_INVOKED_FROM.equals(invokedFrom)) {
      return POA_RETURN_LINK_TEXT;
    }

    if (BILL_INVOKED_FROM.equals(invokedFrom)) {
      return BILL_RETURN_LINK_TEXT;
    }

    return messageSource.getMessage(
        caseContext.isAmendment() ? "site.returnToAmendmentSummary" : "site.returnToApplication",
        null,
        Locale.getDefault());
  }

  /**
   * Confirms the assessment.
   *
   * @param caseContext the context for the application (e.g. application or amendments)
   * @param token the context token
   * @param model the model to populate
   * @return the view that displays the confirmation of the assessment, listing the answers to the
   *     questions the user has provided.
   */
  // The OPA "submit & redirect" button appends "/caseSummary.do" to the
  // _SYSTEM_PUI_URL (the context token returnUrl, see buildSubmitReturnUrl /
  // RETURN_URL). That suffix is baked into the deployed rulebase (it is the old
  // PUI return endpoint), so OPA returns the browser to
  // /{caseContext}/assessments/confirm/caseSummary.do.
  // Both paths are mapped during transition: once live, the rulebase return URL
  // can be switched to the clean "/confirm" path and the "/caseSummary.do"
  // mapping removed.
  @GetMapping({
    "/{caseContext}/assessments/confirm",
    "/{caseContext}/assessments/confirm/caseSummary.do"
  })
  public String assessmentConfirm(
      @PathVariable("caseContext") final CaseContext caseContext,
      @RequestParam(value = "val") final String token,
      @SessionAttribute(value = USER_DETAILS, required = false) final UserDetail user,
      @SessionAttribute(value = ACTIVE_CASE, required = false) final ActiveCase activeCase,
      final HttpSession session,
      final Model model) {
    final ContextToken contextToken;
    try {
      contextToken = contextSecurityUtil.createContextToken(token);
    } catch (CaabApplicationException exception) {
      throw new AccessDeniedException("Invalid assessment confirmation token", exception);
    }
    final Long rulebaseId = contextToken == null ? null : contextToken.getRulebaseId();
    if (rulebaseId == null) {
      throw new AccessDeniedException("Invalid assessment rulebase");
    }
    final AssessmentRulebase assessmentRulebase = AssessmentRulebase.findById(rulebaseId);
    if (assessmentRulebase == null) {
      throw new AccessDeniedException("Invalid assessment rulebase");
    }
    if (contextToken == null
        || user == null
        || user.getProvider() == null
        || user.getProvider().getId() == null
        || activeCase == null
        || (!assessmentRulebase.isFinancialAssessment()
            && activeCase.getProviderId() != null
            && !user.getProvider().getId().equals(activeCase.getProviderId()))
        || !StringUtils.hasText(activeCase.getCaseReferenceNumber())
        || !StringUtils.hasText(contextToken.getProviderId())
        || !StringUtils.hasText(contextToken.getCaseId())
        || !String.valueOf(user.getProvider().getId()).equals(contextToken.getProviderId())
        || !activeCase.getCaseReferenceNumber().equals(contextToken.getCaseId())) {
      throw new AccessDeniedException(
          "Assessment token does not match the current provider and case");
    }
    final String providerId = String.valueOf(user.getProvider().getId());
    final String caseReferenceNumber = activeCase.getCaseReferenceNumber();

    if (!isCurrentAssessmentLaunch(
        session, assessmentRulebase, caseReferenceNumber, contextToken.getEzgovId())) {
      throw new AccessDeniedException(
          "Assessment token does not match the current assessment launch");
    }
    requireConfirmFunctions(assessmentRulebase, contextToken, user, session);

    // get the assessment details mono
    final Mono<AssessmentDetails> assessmentDetailsMono =
        assessmentService.getAssessments(
            List.of(assessmentRulebase.getName()), providerId, caseReferenceNumber);

    // get the parent and child lookups
    final Mono<List<AssessmentSummaryEntityLookupValueDetail>> parentMono =
        lookupService
            .getAssessmentSummaryAttributes(PARENT_LOOKUP)
            .map(AssessmentSummaryEntityLookupDetail::getContent);
    final Mono<List<AssessmentSummaryEntityLookupValueDetail>> childMono =
        lookupService
            .getAssessmentSummaryAttributes(CHILD_LOOKUP)
            .map(AssessmentSummaryEntityLookupDetail::getContent);

    // zip all the data monos
    final Tuple3<
            AssessmentDetails,
            List<AssessmentSummaryEntityLookupValueDetail>,
            List<AssessmentSummaryEntityLookupValueDetail>>
        assessmentDataMonos =
            Mono.zip(assessmentDetailsMono, parentMono, childMono)
                .blockOptional()
                .orElseThrow(
                    () -> new CaabApplicationException("Failed to retrieve assessment data"));

    final AssessmentDetail assessment =
        Optional.ofNullable(getMostRecentAssessmentDetail(assessmentDataMonos.getT1().getContent()))
            .orElseThrow(
                () -> new CaabApplicationException("Failed to retrieve assessment details"));

    synchronized (WebUtils.getSessionMutex(session)) {
      if (!isCurrentAssessmentLaunch(
          session, assessmentRulebase, caseReferenceNumber, contextToken.getEzgovId())) {
        throw new AccessDeniedException(
            "Assessment token is no longer the current assessment launch");
      }
      assessmentService.clearCheckpointAfterIncompleteSubmit(
          assessmentRulebase, assessment, user.getLoginId());
    }

    final List<AssessmentSummaryEntityLookupValueDetail> parentSummaryLookups =
        assessmentDataMonos.getT2();
    final List<AssessmentSummaryEntityLookupValueDetail> childSummaryLookups =
        assessmentDataMonos.getT3();

    // need to make sure the assessment is saved before we can display the confirmation screen
    final List<AssessmentSummaryEntityDisplay> assessmentSummaryToDisplay =
        assessmentService.getAssessmentSummaryToDisplay(
            assessment, parentSummaryLookups, childSummaryLookups);

    model.addAttribute("caseContext", caseContext);
    model.addAttribute("summary", assessmentSummaryToDisplay);
    model.addAttribute(
        "returnUrl",
        MEANS_REASSESSMENT_INVOKED_FROM.equals(contextToken.getInvokedForm())
            ? MEANS_REASSESSMENT_RETURN_URL
            : getCancelLinkUrl(caseContext, contextToken.getInvokedForm()));
    model.addAttribute(
        "returnLinkText",
        MEANS_REASSESSMENT_INVOKED_FROM.equals(contextToken.getInvokedForm())
            ? MEANS_REASSESSMENT_RETURN_LINK_TEXT
            : getReturnLinkText(caseContext, contextToken.getInvokedForm()));

    return "application/assessments/assessment-confirm";
  }

  @ExceptionHandler(AccessDeniedException.class)
  public void assessmentDenied(
      AccessDeniedException exception, HttpServletRequest request, HttpServletResponse response)
      throws IOException, ServletException {
    securityEventLogger.authorisationDenied(request);
    new NotAuthorisedAccessDeniedHandler().handle(request, response, exception);
  }
}
