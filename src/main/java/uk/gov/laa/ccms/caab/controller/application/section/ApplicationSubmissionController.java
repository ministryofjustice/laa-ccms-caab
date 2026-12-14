package uk.gov.laa.ccms.caab.controller.application.section;

import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.DECLARATION_APPLICATION;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.PRIOR_AUTHORITY_STATUS_GRANT;
import static uk.gov.laa.ccms.caab.constants.CcmsModule.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getAssessmentSafe;
import static uk.gov.laa.ccms.caab.util.AssessmentUtil.getMostRecentAssessmentDetail;

import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.Validator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.function.Tuple4;
import reactor.util.function.Tuple7;
import reactor.util.function.Tuple8;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.bean.opponent.AbstractOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityFlowFormData;
import uk.gov.laa.ccms.caab.bean.validators.application.ProviderDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.CorrespondenceAddressValidator;
import uk.gov.laa.ccms.caab.bean.validators.declaration.DeclarationSubmissionValidator;
import uk.gov.laa.ccms.caab.bean.validators.opponent.IndividualOpponentValidator;
import uk.gov.laa.ccms.caab.bean.validators.opponent.OrganisationOpponentValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityTypeDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingFurtherDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingMatterTypeDetailsValidator;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentName;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentStatus;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.EbsClientDetailMapper;
import uk.gov.laa.ccms.caab.mapper.ProceedingAndCostsMapper;
import uk.gov.laa.ccms.caab.mapper.SubmissionSummaryDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.context.submission.GeneralDetailsSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.mapper.context.submission.OpponentSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.mapper.context.submission.ProceedingSubmissionSummaryMappingContext;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetails;
import uk.gov.laa.ccms.caab.model.PriorAuthorityDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.model.assessment.AssessmentSummaryEntityDisplay;
import uk.gov.laa.ccms.caab.model.summary.GeneralDetailsSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.OpponentsAndOtherPartiesSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.ProceedingAndCostSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.ProviderSubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.model.summary.SubmissionSummaryDisplay;
import uk.gov.laa.ccms.caab.service.AmendmentService;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.AssessmentService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.EvidenceService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.AmendmentUtil;
import uk.gov.laa.ccms.caab.util.SentApplications;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupValueDetail;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.DeclarationLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupDetail;
import uk.gov.laa.ccms.data.model.RelationshipToCaseLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.CaseTransactionResponse;

/** Controller for the application sections. */
@Controller
@RequiredArgsConstructor
@Slf4j
public class ApplicationSubmissionController {

  // services
  private final ApplicationService applicationService;
  private final AssessmentService assessmentService;
  private final LookupService lookupService;
  private final ClientService clientService;
  private final EvidenceService evidenceService;
  private final AmendmentService amendmentService;

  // mappers
  private final EbsClientDetailMapper ebsClientDetailMapper;
  private final SubmissionSummaryDisplayMapper submissionSummaryDisplayMapper;
  private final ProceedingAndCostsMapper proceedingAndCostsMapper;

  // validators
  private final DeclarationSubmissionValidator declarationSubmissionValidator;
  private final ProviderDetailsValidator providerDetailsValidator;
  private final CorrespondenceAddressValidator correspondenceAddressValidator;
  private final ProceedingMatterTypeDetailsValidator matterTypeValidator;
  private final ProceedingDetailsValidator proceedingTypeValidator;
  private final ProceedingFurtherDetailsValidator furtherDetailsValidator;
  private final PriorAuthorityTypeDetailsValidator priorAuthorityTypeValidator;
  private final PriorAuthorityDetailsValidator priorAuthorityDetailsValidator;
  private final OrganisationOpponentValidator organisationOpponentValidator;
  private final IndividualOpponentValidator individualOpponentValidator;

  private final SearchConstants searchConstants;

  private final MessageSource messageSource;

  protected static final String PARENT_LOOKUP = "PARENT";
  protected static final String CHILD_LOOKUP = "CHILD";

  // Model attributes carrying amendment means/merits submit-validation errors.
  protected static final String MEANS_ASSESSMENT_ERRORS = "meansAssessmentErrors";
  protected static final String MERITS_ASSESSMENT_ERRORS = "meritsAssessmentErrors";

  // Model attribute / message key for the "amendment has no changes" submit guard (CCMSPUI-932).
  protected static final String AMENDMENT_NO_CHANGES_ERRORS = "amendmentNoChangesErrors";
  protected static final String AMENDMENT_NO_CHANGES_KEY = "amendment.validation.noChanges";

  // Submit-validation message keys (resolved via MessageSource against messages.properties),
  // mirroring old PUI's errors.Means/MeritsAssessment.* keys.
  protected static final String MEANS_REASSESSMENT_REQUIRED_KEY =
      "amendment.validation.means.reassessmentRequired";
  protected static final String MEANS_ASSESSMENT_INCOMPLETE_KEY =
      "amendment.validation.means.incomplete";
  protected static final String MEANS_ASSESSMENT_ERROR_KEY = "amendment.validation.means.error";
  protected static final String MERITS_REASSESSMENT_REQUIRED_KEY =
      "amendment.validation.merits.reassessmentRequired";
  protected static final String MERITS_ASSESSMENT_INCOMPLETE_KEY =
      "amendment.validation.merits.incomplete";
  protected static final String MERITS_ASSESSMENT_ERROR_KEY = "amendment.validation.merits.error";

  /**
   * Handles the GET request for the abandon application confirmation page.
   *
   * @return The view name for the abandon application confirmation page.
   */
  @GetMapping("/application/abandon")
  public String viewAbandonApplicationConfirmation() {
    return "application/application-abandon-confirmation";
  }

  /**
   * Handles the POST request to abandon an application.
   *
   * @param activeCase The active case details
   * @param user The user requesting the summary.
   * @return Redirect to the home page.
   */
  @PostMapping("/application/abandon/confirmed")
  public String abandonApplication(
      @SessionAttribute(ACTIVE_CASE) final ActiveCase activeCase,
      @SessionAttribute(USER_DETAILS) final UserDetail user) {

    final ApplicationDetail application =
        Optional.ofNullable(
                applicationService
                    .getApplication(String.valueOf(activeCase.getApplicationId()))
                    .block())
            .orElseThrow(
                () -> new CaabApplicationException("Failed to retrieve application detail"));

    applicationService.abandonApplication(application, user);

    return "redirect:/home";
  }

  /**
   * Validates the application details and redirects based on validation results.
   *
   * @param applicationId the ID of the application to validate
   * @param model the model to add validation errors to
   * @return a Mono that emits the view name based on validation outcome
   */
  @GetMapping("/{caseContext}/validate")
  public Mono<String> applicationValidate(
      @SessionAttribute(APPLICATION_ID) final String applicationId,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @SessionAttribute(value = CASE, required = false) final ApplicationDetail caseDetail,
      @PathVariable("caseContext") final CaseContext caseContext,
      final Model model) {
    return Mono.zip(
            applicationService.getMonoProviderDetailsFormData(applicationId),
            applicationService.getMonoCorrespondenceAddressFormData(applicationId),
            applicationService.getApplication(applicationId),
            Mono.fromCallable(() -> applicationService.getOpponents(applicationId))
                .subscribeOn(Schedulers.boundedElastic()))
        .flatMap(
            tuple -> {
              ApplicationFormData providerDetails = tuple.getT1();
              AddressFormData generalDetails = tuple.getT2();
              ApplicationDetail application = tuple.getT3();
              List<AbstractOpponentFormData> opponents = tuple.getT4();

              // Form validation performs blocking lookups - validateOpponents resolves the
              // person-to-case relationships with blockOptional() when the application has an
              // individual opponent - so run it on the bounded-elastic scheduler rather than the
              // event-loop thread, as the opponent fetch above and the amendment assessment
              // validation below already do. Blocking here fails the request outright with
              // "blockOptional() is blocking, which is not supported in thread reactor-http-epoll",
              // and the user is shown a System Error page instead of the submission screens.
              return Mono.fromCallable(
                      () ->
                          processValidations(
                              providerDetails,
                              generalDetails,
                              application,
                              opponents,
                              model,
                              caseContext.isAmendment()))
                  .subscribeOn(Schedulers.boundedElastic())
                  .flatMap(
                      hasFormErrors ->
                          validateProceedings(application.getProceedings(), model)
                              .flatMap(
                                  proceedingsFailed -> {
                                    final boolean baseErrors = hasFormErrors || proceedingsFailed;

                                    // If base form/proceedings validation already failed,
                                    // surface those errors immediately and skip the (blocking,
                                    // SOA-touching) amendment assessment validation - it would only
                                    // add latency and could fail the request for reasons unrelated
                                    // to the errors actually shown to the user.
                                    if (baseErrors) {
                                      model.addAttribute("caseContext", caseContext);
                                      return Mono.just(
                                          "application/application-validation-error-correction");
                                    }

                                    // Amendment assessment validation performs blocking assessment
                                    // lookups, so run it on the bounded-elastic scheduler rather
                                    // than the event-loop thread.
                                    final Mono<Boolean> amendmentErrors =
                                        caseContext.isAmendment()
                                            ? Mono.fromCallable(
                                                    () ->
                                                        validateAmendmentAssessments(
                                                            application, caseDetail, user, model))
                                                .subscribeOn(Schedulers.boundedElastic())
                                            : Mono.just(false);

                                    return amendmentErrors.map(
                                        hasAmendmentErrors -> {
                                          if (hasAmendmentErrors) {
                                            model.addAttribute("caseContext", caseContext);
                                            return "application/application-validation-error-correction";
                                          }
                                          return "redirect:/%s/submit/summary"
                                              .formatted(caseContext.getPathValue());
                                        });
                                  }));
            });
  }

  private boolean processValidations(
      ApplicationFormData providerDetails,
      AddressFormData generalDetails,
      ApplicationDetail application,
      List<AbstractOpponentFormData> opponents,
      Model model,
      boolean isAmendment) {
    boolean hasErrors = false;

    if (validateAndAddErrors(
        providerDetails, providerDetailsValidator, model, "providerDetailsErrors")) {
      model.addAttribute("providerDetailsFormData", providerDetails);
      hasErrors = true;
    }
    if (validateAndAddErrors(
        generalDetails, correspondenceAddressValidator, model, "generalDetailsErrors")) {
      model.addAttribute("generalDetailsFormData", generalDetails);
      hasErrors = true;
    }
    hasErrors |= validateOpponents(opponents, model, isAmendment);
    hasErrors |= validatePriorAuthorities(application.getPriorAuthorities(), model, isAmendment);

    return hasErrors;
  }

  /**
   * Validates the form data and adds any validation errors to the model.
   *
   * @param formData the form data object to validate
   * @param validator the validator used to perform validation
   * @param model the model to add any validation errors to
   * @param errorAttribute the model attribute key under which the errors will be added
   * @return {@code true} if there are validation errors, {@code false} otherwise
   */
  protected boolean validateAndAddErrors(
      final Object formData,
      final Validator validator,
      final Model model,
      final String errorAttribute) {
    return validateAndAddErrors(formData, validator, model, errorAttribute, Collections.emptySet());
  }

  /**
   * Validates the form data and adds any validation errors to the model, ignoring errors on the
   * given fields.
   *
   * @param formData the form data object to validate
   * @param validator the validator to apply
   * @param model the model to hold the collected error messages
   * @param errorAttribute the model attribute key under which the errors will be added
   * @param suppressedFields field names whose errors are dropped (used to skip fields old PUI does
   *     not enforce on an amendment)
   * @return {@code true} if there are validation errors, {@code false} otherwise
   */
  protected boolean validateAndAddErrors(
      final Object formData,
      final Validator validator,
      final Model model,
      final String errorAttribute,
      final Set<String> suppressedFields) {
    final BindingResult bindingResult =
        new BeanPropertyBindingResult(formData, formData.getClass().getSimpleName());
    validator.validate(formData, bindingResult);

    final List<String> errors =
        bindingResult.getAllErrors().stream()
            .filter(error -> !isSuppressedField(error, suppressedFields))
            .map(ObjectError::getDefaultMessage)
            .toList();

    if (!errors.isEmpty()) {
      model.addAttribute(errorAttribute, errors);
      return true;
    }
    return false;
  }

  private boolean isSuppressedField(final ObjectError error, final Set<String> suppressedFields) {
    return error instanceof FieldError fieldError
        && suppressedFields.contains(fieldError.getField());
  }

  /**
   * Validates a list of proceedings and adds any errors to the model.
   *
   * @param proceedings the list of proceedings to validate
   * @param model the model to add any validation errors to
   * @return {@code true} if there are validation errors, {@code false} otherwise
   */
  protected Mono<Boolean> validateProceedings(
      final List<ProceedingDetail> proceedings, final Model model) {
    if (proceedings == null || proceedings.isEmpty()) {
      return Mono.just(false);
    }

    final Set<String> proceedingsErrors = new HashSet<>();

    return Flux.fromIterable(proceedings)
        .flatMap(
            proceeding ->
                Optional.ofNullable(proceeding.getTypeOfOrder())
                    .map(StringDisplayValue::getId)
                    .map(lookupService::getOrderTypeDescription)
                    .orElse(Mono.empty())
                    .map(
                        orderTypeDisplayValue ->
                            proceedingAndCostsMapper.toProceedingFlow(
                                proceeding, orderTypeDisplayValue))
                    .flatMap(
                        proceedingDetailsFormData ->
                            Mono.just(
                                    validateAndAddErrors(
                                        proceedingDetailsFormData.getMatterTypeDetails(),
                                        matterTypeValidator,
                                        model,
                                        "proceedingMatterTypeDetails"))
                                .flatMap(
                                    isError -> {
                                      if (isError) {
                                        proceedingsErrors.addAll(
                                            getErrorsFromModel(
                                                model, "proceedingMatterTypeDetails"));
                                      }
                                      return Mono.just(isError);
                                    })
                                .flatMap(
                                    isError -> {
                                      if (!isError) {
                                        return Mono.just(
                                            validateAndAddErrors(
                                                proceedingDetailsFormData.getProceedingDetails(),
                                                proceedingTypeValidator,
                                                model,
                                                "proceedingTypeDetails"));
                                      } else {
                                        return Mono.just(true);
                                      }
                                    })
                                .flatMap(
                                    isError -> {
                                      if (isError) {
                                        proceedingsErrors.addAll(
                                            getErrorsFromModel(model, "proceedingTypeDetails"));
                                      }
                                      return Mono.just(
                                          validateAndAddErrors(
                                              proceedingDetailsFormData,
                                              furtherDetailsValidator,
                                              model,
                                              "proceedingFurtherDetails"));
                                    })
                                .doOnNext(
                                    isError -> {
                                      if (isError) {
                                        proceedingsErrors.addAll(
                                            getErrorsFromModel(model, "proceedingFurtherDetails"));
                                      }
                                    })))
        .then(
            Mono.defer(
                () -> {
                  if (!proceedingsErrors.isEmpty()) {
                    model.addAttribute("proceedingsErrors", proceedingsErrors);
                    return Mono.just(true);
                  }
                  return Mono.just(false);
                }));
  }

  /**
   * Validates a list of prior authorities and adds any errors to the model.
   *
   * @param priorAuthorities the list of prior authorities to validate
   * @param model the model to add any validation errors to
   * @return {@code true} if there are validation errors, {@code false} otherwise
   */
  protected boolean validatePriorAuthorities(
      final List<PriorAuthorityDetail> priorAuthorities,
      final Model model,
      final boolean isAmendment) {
    if (priorAuthorities == null || priorAuthorities.isEmpty()) {
      return false;
    }

    // Old PUI does not enforce the prior authority justification on an amendment
    // (opponentTitleErrorFilter covers PriorAuthority.justification), so existing data with an
    // empty justification does not block the submission.
    final Set<String> suppressedFields =
        isAmendment ? Set.of("justification") : Collections.emptySet();

    final Set<String> priorAuthorityErrors = new HashSet<>();
    for (final PriorAuthorityDetail priorAuthority : priorAuthorities) {
      // Old PUI never re-validates a prior authority the LAA has already granted
      // (PerformFinalValForApplication: `if (!PRIOR_AUTHORITY_STATUS_GRANT.equalsIgnoreCase(
      // priorAuthority.getStatus()))`), so historic reference data cannot block a new submission.
      if (isPriorAuthorityGranted(priorAuthority)) {
        continue;
      }

      final PriorAuthorityFlowFormData priorAuthorityFlow =
          proceedingAndCostsMapper.toPriorAuthorityFlowFormData(priorAuthority);

      if (validateAndAddErrors(
          priorAuthorityFlow.getPriorAuthorityTypeFormData(),
          priorAuthorityTypeValidator,
          model,
          "priorAuthorityType")) {
        priorAuthorityErrors.addAll(getErrorsFromModel(model, "priorAuthorityType"));
      }

      if (validateAndAddErrors(
          priorAuthorityFlow.getPriorAuthorityDetailsFormData(),
          priorAuthorityDetailsValidator,
          model,
          "priorAuthorityDetails",
          suppressedFields)) {
        priorAuthorityErrors.addAll(getErrorsFromModel(model, "priorAuthorityDetails"));
      }
    }

    if (!priorAuthorityErrors.isEmpty()) {
      model.addAttribute("priorAuthorityErrors", priorAuthorityErrors);
      return true;
    }
    return false;
  }

  /**
   * Returns whether a prior authority has already been granted by the LAA, in which case its
   * details are historic and are not re-validated at submission.
   */
  private boolean isPriorAuthorityGranted(final PriorAuthorityDetail priorAuthority) {
    return PRIOR_AUTHORITY_STATUS_GRANT.equalsIgnoreCase(priorAuthority.getStatus());
  }

  /**
   * Validates a list of opponents and collects any validation errors.
   *
   * @param opponents the list of opponents to validate
   * @param model the model used to store validation errors
   * @param isAmendment whether the submission being validated is an amendment
   * @return {@code true} if there are validation errors, {@code false} otherwise
   */
  protected boolean validateOpponents(
      final List<AbstractOpponentFormData> opponents,
      final Model model,
      final boolean isAmendment) {
    if (opponents == null || opponents.isEmpty()) {
      return false;
    }

    // Old PUI's amendment error filter (opponentTitleErrorFilter) drops Opponent.title errors as
    // well as PriorAuthority.justification, so an existing opponent recorded without a title does
    // not block an amendment. Only individual opponents carry a title.
    final Set<String> suppressedFields = isAmendment ? Set.of("title") : Collections.emptySet();

    final Set<String> opponentErrors = new HashSet<>();
    final List<RelationshipToCaseLookupValueDetail> personToCaseRelationships =
        opponents.stream().anyMatch(IndividualOpponentFormData.class::isInstance)
            ? lookupService
                .getPersonToCaseRelationships()
                .map(RelationshipToCaseLookupDetail::getContent)
                .blockOptional()
                .orElseThrow(() -> new CaabApplicationException("Failed to retrieve lookup data"))
            : List.of();

    for (final AbstractOpponentFormData opponent : opponents) {
      if (opponent instanceof IndividualOpponentFormData individualOpponent) {
        individualOpponent.setDateOfBirthMandatory(
            isIndividualDateOfBirthMandatory(individualOpponent, personToCaseRelationships));
        if (validateAndAddErrors(
            opponent, individualOpponentValidator, model, "individualOpponent", suppressedFields)) {
          opponentErrors.addAll(getErrorsFromModel(model, "individualOpponent"));
        }
      } else if (opponent instanceof OrganisationOpponentFormData) {
        if (validateAndAddErrors(
            opponent, organisationOpponentValidator, model, "organisationOpponent")) {
          opponentErrors.addAll(getErrorsFromModel(model, "organisationOpponent"));
        }
      }
    }

    if (!opponentErrors.isEmpty()) {
      model.addAttribute("opponentErrors", opponentErrors);
      return true;
    }
    return false;
  }

  private boolean isIndividualDateOfBirthMandatory(
      final IndividualOpponentFormData individualOpponent,
      final List<RelationshipToCaseLookupValueDetail> personToCaseRelationships) {
    final String relationshipToCaseCode = individualOpponent.getRelationshipToCase();
    if (relationshipToCaseCode == null || relationshipToCaseCode.isBlank()) {
      return false;
    }

    return personToCaseRelationships.stream()
        .filter(relationship -> relationshipToCaseCode.equals(relationship.getCode()))
        .findFirst()
        .map(relationship -> Boolean.TRUE.equals(relationship.getDateOfBirthMandatory()))
        .orElseThrow(
            () ->
                new CaabApplicationException(
                    "Failed to find matching relationship to case with code: %s"
                        .formatted(individualOpponent.getRelationshipToCase())));
  }

  /**
   * Retrieves a list of error messages from the model by attribute name.
   *
   * @param model the model containing attributes
   * @param attributeName the name of the attribute to retrieve errors from
   * @return a list of error messages, or an empty list if the attribute is not present
   */
  @SuppressWarnings("unchecked")
  protected List<String> getErrorsFromModel(final Model model, final String attributeName) {
    return model.containsAttribute(attributeName)
        ? (List<String>) model.getAttribute(attributeName)
        : Collections.emptyList();
  }

  /**
   * Handles the GET request for the application summary page.
   *
   * @param user The user requesting the summary.
   * @param activeCase The active case details
   * @param session The session
   * @param model The model
   * @return The view name for the application summary page.
   */
  @GetMapping("/{caseContext}/submit/summary")
  public String applicationSummary(
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @SessionAttribute(value = ACTIVE_CASE, required = false) final ActiveCase activeCase,
      @PathVariable("caseContext") final CaseContext caseContext,
      final HttpSession session,
      final Model model) {

    if (isAlreadySubmitted(session, activeCase)) {
      final String returnUrl = caseContext.isApplication() ? "/home" : "/case/overview";
      return "redirect:/submissions/alreadySubmitted?returnUrl=" + returnUrl;
    }

    // Pre-processing data - application data
    final Mono<ApplicationDetail> applicationMono =
        applicationService.getApplication(String.valueOf(activeCase.getApplicationId()));

    // Pre-processing data - means and merits assessment data
    final Mono<AssessmentDetails> assessmentDetailsMono =
        assessmentService.getAssessments(
            List.of(AssessmentRulebase.MEANS.getName(), AssessmentRulebase.MERITS.getName()),
            activeCase.getProviderId().toString(),
            activeCase.getCaseReferenceNumber());

    // Pre-processing data - assessment parent summary lookups
    final Mono<List<AssessmentSummaryEntityLookupValueDetail>> parentMono =
        lookupService
            .getAssessmentSummaryAttributes(PARENT_LOOKUP)
            .map(AssessmentSummaryEntityLookupDetail::getContent);

    // Pre-processing data - assessment child summary lookups
    final Mono<List<AssessmentSummaryEntityLookupValueDetail>> childMono =
        lookupService
            .getAssessmentSummaryAttributes(CHILD_LOOKUP)
            .map(AssessmentSummaryEntityLookupDetail::getContent);

    // Pre-processing data - client data
    final Mono<ClientDetail> clientMono =
        clientService.getClient(activeCase.getClientReferenceNumber());

    // Pre-processing data - proceeding context data
    final Mono<ProceedingSubmissionSummaryMappingContext> proceedingContextMono =
        lookupService.getProceedingSubmissionMappingContext();

    // Pre-processing data - opponent context data
    final Mono<OpponentSubmissionSummaryMappingContext> opponentContextMono =
        lookupService.getOpponentSubmissionMappingContext();

    // Pre-processing data - general details context data
    final Mono<GeneralDetailsSubmissionSummaryMappingContext> generalDetailsContextMono =
        lookupService.getGeneralDetailsSubmissionMappingContext();

    final Tuple8<
            AssessmentDetails,
            List<AssessmentSummaryEntityLookupValueDetail>,
            List<AssessmentSummaryEntityLookupValueDetail>,
            ClientDetail,
            ApplicationDetail,
            ProceedingSubmissionSummaryMappingContext,
            OpponentSubmissionSummaryMappingContext,
            GeneralDetailsSubmissionSummaryMappingContext>
        preprocessingData =
            Mono.zip(
                    assessmentDetailsMono,
                    parentMono,
                    childMono,
                    clientMono,
                    applicationMono,
                    proceedingContextMono,
                    opponentContextMono,
                    generalDetailsContextMono)
                .blockOptional()
                .orElseThrow(
                    () -> new CaabApplicationException("Failed to pre-process summary data"));

    final AssessmentDetail meansAssessmentDetail =
        getAssessmentSafe(preprocessingData.getT1(), AssessmentRulebase.MEANS);

    final AssessmentDetail meritsAssessmentDetail =
        getAssessmentSafe(preprocessingData.getT1(), AssessmentRulebase.MERITS);

    final List<AssessmentSummaryEntityLookupValueDetail> parentSummaryLookups =
        preprocessingData.getT2();
    final List<AssessmentSummaryEntityLookupValueDetail> childSummaryLookups =
        preprocessingData.getT3();

    final ClientFlowFormData clientFlowFormData =
        ebsClientDetailMapper.toClientFlowFormData(preprocessingData.getT4());

    final ApplicationDetail application = preprocessingData.getT5();

    // Post-processing data - means assessment summary data
    final Mono<List<AssessmentSummaryEntityDisplay>> meansAssessmentSummaryMono =
        Mono.fromCallable(
                () ->
                    assessmentService.getAssessmentSummaryToDisplay(
                        meansAssessmentDetail, parentSummaryLookups, childSummaryLookups))
            .subscribeOn(Schedulers.boundedElastic());

    // Post-processing data - merits assessment summary data
    final Mono<List<AssessmentSummaryEntityDisplay>> meritsAssessmentSummaryMono =
        Mono.fromCallable(
                () ->
                    assessmentService.getAssessmentSummaryToDisplay(
                        meritsAssessmentDetail, parentSummaryLookups, childSummaryLookups))
            .subscribeOn(Schedulers.boundedElastic());

    // Post-processing data - provider summary data
    final Mono<ProviderSubmissionSummaryDisplay> providerSummaryMono =
        Mono.fromCallable(
                () -> submissionSummaryDisplayMapper.toProviderSummaryDisplay(application))
            .subscribeOn(Schedulers.boundedElastic());

    // Post-processing data - client summary data
    final Mono<HashMap<String, CommonLookupValueDetail>> clientSummaryLookupsMono =
        lookupService.getClientSummaryListLookups(clientFlowFormData);

    // Post-processing data - general details summary data
    final Mono<GeneralDetailsSubmissionSummaryDisplay> generalDetailsSummaryMono =
        Mono.fromCallable(
                () ->
                    submissionSummaryDisplayMapper.toGeneralDetailsSummaryDisplay(
                        application, preprocessingData.getT8()))
            .subscribeOn(Schedulers.boundedElastic());

    // Post-processing data - proceedings and costs summary data
    final Mono<ProceedingAndCostSubmissionSummaryDisplay> proceedingAndCostSummaryMono =
        Mono.fromCallable(
                () ->
                    submissionSummaryDisplayMapper.toProceedingAndCostSummaryDisplay(
                        application, preprocessingData.getT6()))
            .subscribeOn(Schedulers.boundedElastic());

    // Post-processing data - opponents and other parties summary data
    final Mono<OpponentsAndOtherPartiesSubmissionSummaryDisplay>
        opponentsAndOtherPartiesSummaryMono =
            Mono.fromCallable(
                    () ->
                        submissionSummaryDisplayMapper.toOpponentsAndOtherPartiesSummaryDisplay(
                            application, preprocessingData.getT7()))
                .subscribeOn(Schedulers.boundedElastic());

    final Tuple7<
            List<AssessmentSummaryEntityDisplay>,
            List<AssessmentSummaryEntityDisplay>,
            HashMap<String, CommonLookupValueDetail>,
            GeneralDetailsSubmissionSummaryDisplay,
            ProviderSubmissionSummaryDisplay,
            ProceedingAndCostSubmissionSummaryDisplay,
            OpponentsAndOtherPartiesSubmissionSummaryDisplay>
        postProcessingData =
            Mono.zip(
                    meansAssessmentSummaryMono,
                    meritsAssessmentSummaryMono,
                    clientSummaryLookupsMono,
                    generalDetailsSummaryMono,
                    providerSummaryMono,
                    proceedingAndCostSummaryMono,
                    opponentsAndOtherPartiesSummaryMono)
                .blockOptional()
                .orElseThrow(
                    () -> new CaabApplicationException("Failed to post-process summary data"));

    // create final summary object
    final SubmissionSummaryDisplay submissionSummary =
        SubmissionSummaryDisplay.builder()
            .client(clientFlowFormData)
            .meansAssessment(postProcessingData.getT1())
            .meritsAssessment(postProcessingData.getT2())
            .clientLookups(postProcessingData.getT3())
            .generalDetails(postProcessingData.getT4())
            .providerDetails(postProcessingData.getT5())
            .proceedingsAndCosts(postProcessingData.getT6())
            .opponentsAndOtherParties(postProcessingData.getT7())
            .build();

    session.setAttribute(SUBMISSION_SUMMARY, submissionSummary);
    model.addAttribute("submissionSummary", submissionSummary);
    model.addAttribute("summarySubmissionFormData", new SummarySubmissionFormData());
    model.addAttribute("caseContext", caseContext);

    return "application/sections/application-summary-complete";
  }

  /**
   * Handles the GET request for the printable application summary page.
   *
   * @param submissionSummary the summary information for the application.
   * @param model The model
   * @return The view name for the application summary page.
   */
  @GetMapping("/application/summary/print")
  public String applicationSummaryPrint(
      @SessionAttribute(SUBMISSION_SUMMARY) final SubmissionSummaryDisplay submissionSummary,
      final Model model) {

    model.addAttribute("submissionSummary", submissionSummary);
    return "application/sections/application-summary-complete-printable";
  }

  /**
   * Handles POST requests to submit the application summary form.
   *
   * @param submissionSummary the summary of the submission stored in the session
   * @param summarySubmissionFormData the form data for the summary submission
   * @param bindingResult validation results for the form data
   * @param model the model to hold attributes for rendering views
   * @return the view to render or a redirect to the declaration page
   */
  @PostMapping("/{caseContext}/submit/summary")
  public String applicationSummaryPost(
      @SessionAttribute(SUBMISSION_SUMMARY) final SubmissionSummaryDisplay submissionSummary,
      @PathVariable("caseContext") final CaseContext caseContext,
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      @SessionAttribute(value = APPLICATION_ID, required = false) final String applicationId,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @SessionAttribute(value = ACTIVE_CASE, required = false) final ActiveCase activeCase,
      final BindingResult bindingResult,
      final Model model,
      final HttpSession session) {

    if (isAlreadySubmitted(session, activeCase)
        || (caseContext.isAmendment() && applicationId == null)) {
      final String returnUrl = caseContext.isApplication() ? "/home" : "/case/overview";
      return "redirect:/submissions/alreadySubmitted?returnUrl=" + returnUrl;
    }

    model.addAttribute("caseContext", caseContext);
    model.addAttribute("submissionSummary", submissionSummary);

    if (bindingResult.hasErrors()) {
      return "application/sections/application-summary-complete";
    }

    if (caseContext.isAmendment()) {
      final ApplicationDetail amendment =
          applicationService
              .getApplication(applicationId)
              .blockOptional()
              .orElseThrow(
                  () ->
                      new CaabApplicationException(
                          "Failed to retrieve amendment application detail"));

      final String response = amendmentService.submitAmendment(amendment, user);

      session.setAttribute(SUBMISSION_TRANSACTION_ID, response);
      session.removeAttribute(SUBMISSION_RESULT);

      return "redirect:/amendments/%s".formatted(SUBMISSION_SUBMIT_CASE);
    }

    return "redirect:/application/declaration";
  }

  /**
   * Handles GET requests to display the application declaration page.
   *
   * @param summarySubmissionFormData the form data for the summary submission
   * @param model the model to hold attributes for rendering views
   * @return the view to render for the declaration page
   */
  @GetMapping("/application/declaration")
  public String applicationDeclaration(
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      final Model model) {

    return applicationDeclarationDetails(model, summarySubmissionFormData);
  }

  /**
   * Handles POST requests to submit the application declaration form.
   *
   * @param summarySubmissionFormData the form data for the summary submission
   * @param bindingResult validation results for the form data
   * @param model the model to hold attributes for rendering views
   * @return the view to render or a redirect after successful submission
   */
  @PostMapping("/application/declaration")
  public String applicationDeclarationPost(
      @ModelAttribute("summarySubmissionFormData")
          final SummarySubmissionFormData summarySubmissionFormData,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      @SessionAttribute(ACTIVE_CASE) final ActiveCase activeCase,
      final BindingResult bindingResult,
      final Model model,
      final HttpSession session) {

    declarationSubmissionValidator.validate(summarySubmissionFormData, bindingResult);

    if (bindingResult.hasErrors()) {
      return applicationDeclarationDetails(model, summarySubmissionFormData);
    }

    final EvidenceDocumentDetails evidenceDocumentDetails =
        evidenceService
            .getEvidenceDocumentsForCase(activeCase.getCaseReferenceNumber(), APPLICATION)
            .block();

    // register previously uploaded documents
    evidenceService.registerPreviouslyUploadedDocuments(evidenceDocumentDetails, user);

    evidenceService
        .uploadAndUpdateDocuments(
            evidenceDocumentDetails, activeCase.getCaseReferenceNumber(), null, user)
        .block();

    // map application to case
    final Mono<ApplicationDetail> applicationMono =
        applicationService.getApplication(String.valueOf(activeCase.getApplicationId()));

    final Mono<AssessmentDetails> meansAssessmentsMono =
        assessmentService.getAssessments(
            List.of(AssessmentRulebase.MEANS.getName()),
            user.getProvider().getId().toString(),
            activeCase.getCaseReferenceNumber());

    final Mono<AssessmentDetails> meritsAssessmentsMono =
        assessmentService.getAssessments(
            List.of(AssessmentRulebase.MERITS.getName()),
            user.getProvider().getId().toString(),
            activeCase.getCaseReferenceNumber());

    final Mono<List<BaseEvidenceDocumentDetail>> caseDocsMono =
        evidenceService.getRegisteredDocumentsForSubmission(
            String.valueOf(activeCase.getApplicationId()),
            activeCase.getCaseReferenceNumber(),
            APPLICATION);

    final Tuple4<
            ApplicationDetail,
            AssessmentDetails,
            AssessmentDetails,
            List<BaseEvidenceDocumentDetail>>
        applicationMonos =
            Mono.zip(applicationMono, meansAssessmentsMono, meritsAssessmentsMono, caseDocsMono)
                .blockOptional()
                .orElseThrow(
                    () ->
                        new CaabApplicationException(
                            "Failed to retrieve application and assessment data"));

    final ApplicationDetail application = applicationMonos.getT1();

    final AssessmentDetail meansAssessment =
        getMostRecentAssessmentDetail(applicationMonos.getT2().getContent());

    final AssessmentDetail meritsAssessment =
        getMostRecentAssessmentDetail(applicationMonos.getT3().getContent());

    final List<BaseEvidenceDocumentDetail> caseDocs = applicationMonos.getT4();

    final CaseTransactionResponse response =
        applicationService.createCase(
            user, application, meansAssessment, meritsAssessment, caseDocs);

    session.removeAttribute(SUBMISSION_RESULT);
    session.setAttribute(SUBMISSION_TRANSACTION_ID, response.getTransactionId());
    SentApplications.record(session, activeCase.getApplicationId(), response.getTransactionId());
    // A sent application is no longer a draft, whether or not its polling is seen through.
    activeCase.setDraftApplication(false);
    session.setAttribute(ACTIVE_CASE, activeCase);

    return "redirect:/application/%s".formatted(SUBMISSION_SUBMIT_CASE);
  }

  /**
   * Prepares the model for displaying the application declaration details.
   *
   * @param model the model to hold attributes for rendering views
   * @param summarySubmissionFormData the form data for the summary submission
   * @return the view to render for the declaration details page
   */
  private String applicationDeclarationDetails(
      final Model model, final SummarySubmissionFormData summarySubmissionFormData) {
    final DeclarationLookupDetail declarations =
        lookupService.getDeclarations(DECLARATION_APPLICATION).block();
    final List<DynamicCheckbox> declarationOptions =
        submissionSummaryDisplayMapper.toDeclarationFormDataDynamicOptionList(declarations);
    summarySubmissionFormData.setDeclarationOptions(declarationOptions);
    model.addAttribute("summarySubmissionFormData", summarySubmissionFormData);
    return "application/sections/application-submit-declaration";
  }

  /**
   * Validates the means and merits assessments when submitting a case amendment. This mirrors old
   * PUI's {@code PerformFinalValForApplication.checkAssessmentCompleted}: each assessment has a
   * reassessment-required gate and a completeness gate, the means completeness gate only applying
   * when the means legal amendment (MNLA) function is available (i.e. ECF cases).
   *
   * @param amendment the amendment application being submitted
   * @param caseDetail the original case (used to resolve the available functions when the amendment
   *     does not carry them)
   * @param user the user submitting the amendment
   * @param model the model to populate with any validation errors
   * @return {@code true} if either assessment failed validation
   */
  private boolean validateAmendmentAssessments(
      final ApplicationDetail amendment,
      final ApplicationDetail caseDetail,
      final UserDetail user,
      final Model model) {

    if (amendment == null || user == null || user.getProvider() == null) {
      return false;
    }

    final List<String> availableFunctions =
        amendment.getAvailableFunctions() == null || amendment.getAvailableFunctions().isEmpty()
            ? (caseDetail != null ? caseDetail.getAvailableFunctions() : null)
            : amendment.getAvailableFunctions();
    final boolean meansLegalAmendmentAvailable =
        availableFunctions != null
            && availableFunctions.contains(FunctionConstants.MEANS_ASSESSMENT_LEGAL_AMENDMENT);

    // Recompute the assessment amended flags/statuses on the freshly-fetched amendment before the
    // gates run. They are recomputed-but-not-persisted (so they are unset here), and the
    // reassessment-required check (getMeritsComparisonDate) compares the latest key change against
    // the amendment draft's creation date unless the amended flag is set - which would keep
    // demanding a reassessment even after a completed one. This mirrors the amend-case screen load.
    final AssessmentDetail means =
        getLatestAmendmentAssessment(AssessmentName.MEANS, amendment, user);
    final AssessmentDetail merits =
        getLatestAmendmentAssessment(AssessmentName.MERITS, amendment, user);
    assessmentService.calculateAssessmentStatuses(amendment, means, merits, user);

    // calculateAssessmentStatuses may persist a new status (REQUIRED/UNCHANGED) via the assessment
    // API without updating the objects above, which therefore still hold the pre-patch status. The
    // gates must see what was written, so re-read both here: this is a read-after-write, not a
    // redundant fetch, and passing `means`/`merits` in instead would let a blocked amendment
    // through. Read once and share, so a single pass cannot see two different means statuses.
    final AssessmentDetail meansAfterStatusUpdate =
        getLatestAmendmentAssessment(AssessmentName.MEANS, amendment, user);
    final AssessmentDetail meritsAfterStatusUpdate =
        getLatestAmendmentAssessment(AssessmentName.MERITS, amendment, user);

    // Block an amendment that has not actually changed anything (CCMSPUI-932, scenario 5). Old PUI
    // permits an empty amendment; the new PUI surfaces a validation error instead.
    boolean hasErrors = validateAmendmentHasChanges(amendment, caseDetail, model);
    hasErrors |=
        validateMeansAssessment(
            amendment, meansAfterStatusUpdate, user, meansLegalAmendmentAvailable, model);
    hasErrors |=
        validateMeritsAssessment(
            amendment, meansAfterStatusUpdate, meritsAfterStatusUpdate, user, model);
    return hasErrors;
  }

  private boolean validateAmendmentHasChanges(
      final ApplicationDetail amendment, final ApplicationDetail caseDetail, final Model model) {
    if (AmendmentUtil.hasChanges(amendment, caseDetail)) {
      return false;
    }
    model.addAttribute(
        AMENDMENT_NO_CHANGES_ERRORS, List.of(resolveMessage(AMENDMENT_NO_CHANGES_KEY)));
    return true;
  }

  private boolean validateMeansAssessment(
      final ApplicationDetail amendment,
      final AssessmentDetail meansAssessment,
      final UserDetail user,
      final boolean meansLegalAmendmentAvailable,
      final Model model) {

    final String status = assessmentStatus(meansAssessment);

    // Gate A: a reassessment is required (only meaningful when not already incomplete/not started).
    if (notIncompleteOrNotStarted(status)
        && assessmentService.isMeansReassessmentRequired(amendment, meansAssessment, user)) {
      model.addAttribute(
          MEANS_ASSESSMENT_ERRORS, List.of(resolveMessage(MEANS_REASSESSMENT_REQUIRED_KEY)));
      return true;
    }

    // Gate B: completeness. Means completeness is only enforced when the MNLA (ECF) function is
    // available - otherwise the means assessment is not part of this amendment. As with merits, the
    // in-scope check derives from a started status (present, non-"not started") as well as the
    // amended flag, since standard amendments created via AmendmentService do not initialise that
    // flag and nothing recomputes it before submit-validation.
    if ((!Boolean.TRUE.equals(amendment.getAmendment())
            || Boolean.TRUE.equals(amendment.getMeansAssessmentAmended())
            || hasBeenStarted(status))
        && meansLegalAmendmentAvailable
        && !AssessmentStatus.COMPLETE.getStatus().equalsIgnoreCase(status)) {
      model.addAttribute(
          MEANS_ASSESSMENT_ERRORS,
          List.of(
              resolveMessage(
                  AssessmentStatus.ERROR.getStatus().equalsIgnoreCase(status)
                      ? MEANS_ASSESSMENT_ERROR_KEY
                      : MEANS_ASSESSMENT_INCOMPLETE_KEY)));
      return true;
    }

    return false;
  }

  private boolean validateMeritsAssessment(
      final ApplicationDetail amendment,
      final AssessmentDetail meansAssessment,
      final AssessmentDetail meritsAssessment,
      final UserDetail user,
      final Model model) {

    final String status = assessmentStatus(meritsAssessment);

    // Gate A: a reassessment is required. The means assessment is passed so that a means-only
    // change does not demand a merits reassessment (old PUI's !meansLast guard).
    if (notIncompleteOrNotStarted(status)
        && assessmentService.isMeritsReassessmentRequired(
            amendment, meansAssessment, meritsAssessment, user)) {
      model.addAttribute(
          MERITS_ASSESSMENT_ERRORS, List.of(resolveMessage(MERITS_REASSESSMENT_REQUIRED_KEY)));
      return true;
    }

    // Gate B: completeness. Merits completeness is enforced when the assessment is in scope for
    // this
    // submission: a non-amendment, an amendment whose merits was flagged amended, or - because the
    // amended flag is not reliably persisted before submit-validation - any amendment whose merits
    // assessment has actually been started (a present, non-"not started" status). In old PUI a
    // started assessment always has its amended flag set, so deriving scope from the status only
    // blocks states old PUI also blocks, while closing the gap where the flag is missing.
    if ((!Boolean.TRUE.equals(amendment.getAmendment())
            || Boolean.TRUE.equals(amendment.getMeritsAssessmentAmended())
            || hasBeenStarted(status))
        && !AssessmentStatus.COMPLETE.getStatus().equalsIgnoreCase(status)) {
      model.addAttribute(
          MERITS_ASSESSMENT_ERRORS,
          List.of(
              resolveMessage(
                  AssessmentStatus.ERROR.getStatus().equalsIgnoreCase(status)
                      ? MERITS_ASSESSMENT_ERROR_KEY
                      : MERITS_ASSESSMENT_INCOMPLETE_KEY)));
      return true;
    }

    return false;
  }

  private AssessmentDetail getLatestAmendmentAssessment(
      final AssessmentName assessmentName,
      final ApplicationDetail amendment,
      final UserDetail user) {
    return assessmentService
        .getAssessments(
            List.of(assessmentName.getName()),
            user.getProvider().getId().toString(),
            amendment.getCaseReferenceNumber())
        .mapNotNull(details -> getMostRecentAssessmentDetail(details.getContent()))
        .blockOptional()
        .orElse(null);
  }

  /**
   * Returns the raw status of the assessment, or {@code null} when there is no assessment. A null
   * status (no assessment yet) is treated as "neither incomplete nor not started", matching old
   * PUI's {@code getStatusAsString}.
   */
  private String assessmentStatus(final AssessmentDetail assessment) {
    return assessment != null ? assessment.getStatus() : null;
  }

  private boolean notIncompleteOrNotStarted(final String status) {
    return !AssessmentStatus.INCOMPLETE.getStatus().equalsIgnoreCase(status)
        && !AssessmentStatus.NOT_STARTED.getStatus().equalsIgnoreCase(status);
  }

  /**
   * Returns whether an assessment has actually been started, i.e. it exists and is not in the "not
   * started" state. Used to enforce completeness independently of the (not always populated)
   * amended flag.
   */
  private boolean hasBeenStarted(final String status) {
    return status != null && !AssessmentStatus.NOT_STARTED.getStatus().equalsIgnoreCase(status);
  }

  private String resolveMessage(final String key) {
    return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
  }

  private boolean isAlreadySubmitted(final HttpSession session, final ActiveCase activeCase) {
    return "confirmed".equals(session.getAttribute(SUBMISSION_RESULT)) || activeCase == null;
  }
}
