package uk.gov.laa.ccms.caab.util.view;

import java.util.LinkedList;
import java.util.List;
import org.springframework.web.util.UriComponentsBuilder;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.AvailableAction;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ProceedingOutcomeDetail;

/** Utility class for managing and retrieving available actions for a case. */
public class ActionViewHelper {

  private static final List<AvailableAction> AVAILABLE_ACTION_LIST =
      List.of(
          new AvailableAction(
              FunctionConstants.AMEND_CLIENT,
              "action.amendClient.name",
              "action.amendClient.description",
              "/" + CaseContext.AMENDMENTS.getPathValue() + "/sections/client/details/summary"),
          new AvailableAction(
              FunctionConstants.BILLING,
              "action.billing.name",
              "action.billing.description",
              "/case/billing"),
          new AvailableAction(
              FunctionConstants.OUTCOME_WITH_DISCHARGE,
              "action.recordOutcome.name",
              "action.recordOutcome.description",
              "/case/outcome-and-awards"),
          new AvailableAction(
              FunctionConstants.OUTCOME_NO_DISCHARGE,
              "action.recordOutcome.name",
              "action.recordOutcome.description",
              "/case/outcome-and-awards"),
          new AvailableAction(
              FunctionConstants.SUBMIT_CASE_REQUEST,
              "action.submitCaseQuery.name",
              "action.submitCaseQuery.description",
              "/case-provider-requests/types"),
          new AvailableAction(
              FunctionConstants.VIEW_CASE,
              "action.viewCase.name",
              "action.viewCase.description",
              "/case/details"),
          new AvailableAction(
              FunctionConstants.NOTIFICATIONS,
              "action.viewNotifications.name",
              "action.viewNotifications.description",
              "/notifications/case-search"),
          new AvailableAction(
              FunctionConstants.VIEW_CASE_OUTCOME,
              "action.viewOutcome.name",
              "action.viewOutcome.description",
              "/case/view-outcome"),
          new AvailableAction(
              FunctionConstants.EDIT_PROVIDER,
              "action.amendProviderDetails.name",
              "action.amendProviderDetails.description",
              "/" + CaseContext.AMENDMENTS.getPathValue() + "/sections/provider-details"),
          new AvailableAction(
              FunctionConstants.CASE_CORRESPONDENCE_PREFERENCE,
              "action.amendCorrespondenceAddress.name",
              "action.amendCorrespondenceAddress.description",
              "/" + CaseContext.AMENDMENTS.getPathValue() + "/sections/correspondence-address"),
          new AvailableAction(
              FunctionConstants.ALLOCATE_COST_LIMIT,
              "action.allocateCostLimit.name",
              "action.allocateCostLimit.description",
              "/allocate-cost-limit"),
          new AvailableAction(
              FunctionConstants.MEANS_REASSESSMENT,
              "action.completeMeansReassessment.name",
              "action.completeMeansReassessment.description",
              "/means-reassessment"));

  /**
   * Retrieves a list of available actions, including an amendment action based on the amendment
   * state.
   *
   * @param openAmendment Indicates if the amendment is open.
   * @return List of available actions.
   */
  public static List<AvailableAction> getAllAvailableActions(boolean openAmendment) {

    AvailableAction amendmentAction =
        openAmendment
            ? new AvailableAction(
                FunctionConstants.AMEND_CASE,
                "action.amendCase.continue.name",
                "action.amendCase.continue.description",
                "/" + CaseContext.AMENDMENTS.getPathValue() + "/summary")
            : new AvailableAction(
                FunctionConstants.AMEND_CASE,
                "action.amendCase.new.name",
                "action.amendCase.new.description",
                "/" + CaseContext.AMENDMENTS.getPathValue() + "/new");

    LinkedList<AvailableAction> availableActions = new LinkedList<>(AVAILABLE_ACTION_LIST);
    availableActions.addFirst(amendmentAction);
    return availableActions;
  }

  /**
   * Enhances the url and appends the case reference number as an optional parameter where
   * necessary.
   *
   * @param action The action
   * @param caseReferenceNumber The case reference number
   * @return Available action
   */
  public static AvailableAction enhanceActionUrl(
      AvailableAction action, String caseReferenceNumber) {

    if (FunctionConstants.VIEW_CASE_OUTCOME.equals(action.actionCode())) {
      if (caseReferenceNumber == null) {
        return action;
      }
      return new AvailableAction(
          action.actionCode(),
          action.actionKey(),
          action.descriptionKey(),
          UriComponentsBuilder.fromPath(action.link())
              .queryParam("caseReferenceNumber", "{caseReferenceNumber}")
              .encode()
              .buildAndExpand(caseReferenceNumber)
              .toUriString());
    }

    if (!FunctionConstants.SUBMIT_CASE_REQUEST.equals(action.actionCode())) {
      return action;
    }

    String url = "/case-provider-requests/types";

    if (caseReferenceNumber != null) {
      url += "?caseReferenceNumber=" + caseReferenceNumber;
    }

    return new AvailableAction(
        action.actionCode(), action.actionKey(), action.descriptionKey(), url);
  }

  /**
   * Determines whether the clear outcome action should be shown for a proceeding.
   *
   * @param proceeding the proceeding to evaluate.
   * @param outcome the resolved outcome for the proceeding (may differ from proceeding.getOutcome()
   *     when the display list is built independently of the session object).
   * @return true when the proceeding can clear its outcome.
   */
  public static boolean isClearOutcomeAllowed(
      final ProceedingDetail proceeding, final ProceedingOutcomeDetail outcome) {
    return proceeding != null
        && proceeding.getAvailableFunctions() != null
        && proceeding.getAvailableFunctions().contains(FunctionConstants.CLEAR_RECORDED_OUTCOME)
        && outcome != null
        && outcome.getId() != null;
  }

  /**
   * Determines whether the clear outcome action should be shown for a proceeding.
   *
   * @param proceeding the proceeding to evaluate.
   * @return true when the proceeding can clear its outcome.
   */
  public static boolean isClearOutcomeAllowed(ProceedingDetail proceeding) {
    return isClearOutcomeAllowed(proceeding, proceeding != null ? proceeding.getOutcome() : null);
  }

  /**
   * Determines whether outcome document actions (upload/remove) should be shown for a case.
   *
   * @param ebsCase the case to evaluate.
   * @return true when the case allows outcome document actions.
   */
  public static boolean isOutcomeDocumentActionAllowed(final ApplicationDetail ebsCase) {
    return ebsCase != null
        && ebsCase.getAvailableFunctions() != null
        && (ebsCase.getAvailableFunctions().contains(FunctionConstants.OUTCOME_WITH_DISCHARGE)
            || ebsCase.getAvailableFunctions().contains(FunctionConstants.OUTCOME_NO_DISCHARGE));
  }
}
