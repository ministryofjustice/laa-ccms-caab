package uk.gov.laa.ccms.caab.controller.notifications;

import static uk.gov.laa.ccms.caab.config.UploadSizeErrorFilter.redirectToUploadForm;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DOCUMENT_TYPES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.NOTIFICATIONS_SEARCH_RESULTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.NOTIFICATION_SEARCH_CRITERIA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.DisplayUtil.getCommaDelimitedString;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.bean.file.RetainedUploads;
import uk.gov.laa.ccms.caab.bean.notification.NotificationAttachmentUploadFormData;
import uk.gov.laa.ccms.caab.bean.notification.NotificationResponseFormData;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationAttachmentUploadValidator;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationResponseValidator;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationSearchValidator;
import uk.gov.laa.ccms.caab.builders.DropdownBuilder;
import uk.gov.laa.ccms.caab.constants.SendBy;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.logging.ChangesData;
import uk.gov.laa.ccms.caab.mapper.NotificationAttachmentMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationProviderDetails;
import uk.gov.laa.ccms.caab.model.BaseNotificationAttachmentDetail;
import uk.gov.laa.ccms.caab.model.NotificationAttachmentDetail;
import uk.gov.laa.ccms.caab.model.NotificationAttachmentDetails;
import uk.gov.laa.ccms.caab.model.NotificationSearchOptions;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.service.AvScanResultHandler;
import uk.gov.laa.ccms.caab.service.AvScanService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.NotificationSearchOptionsCache;
import uk.gov.laa.ccms.caab.service.NotificationService;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.caab.util.DateUtils;
import uk.gov.laa.ccms.data.model.BaseUser;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.Notification;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.Document;

/** Controller for handling requests for actions and notifications. */
@Controller
@RequiredArgsConstructor
@Slf4j
@SessionAttributes(value = {NOTIFICATION_SEARCH_CRITERIA, NOTIFICATIONS_SEARCH_RESULTS})
public class ActionsAndNotificationsController {

  public static final String NOTIFICATION = "notification";
  public static final String NOTIFICATION_ID = "notification_id";
  public static final String ATTACHMENT_ID = "attachment_id";
  private final LookupService lookupService;
  private final NotificationSearchValidator notificationSearchValidator;
  private final NotificationAttachmentMapper notificationAttachmentMapper;
  private final UserService userService;
  private final NotificationService notificationService;
  private final NotificationSearchOptionsCache notificationSearchOptionsCache;
  private final NotificationAttachmentUploadValidator attachmentUploadValidator;
  private final NotificationResponseValidator notificationResponseValidator;
  private final AvScanService avScanService;
  private final AvScanResultHandler avScanResultHandler;

  public static final String STATUS_READY_TO_SUBMIT = "Ready to Submit";

  /**
   * Provides an instance of {@link NotificationSearchCriteria} for use in the model.
   *
   * @return an instance of {@link NotificationSearchCriteria}.
   */
  @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA)
  public NotificationSearchCriteria notificationSearchCriteria() {
    return new NotificationSearchCriteria();
  }

  @InitBinder(NOTIFICATION_SEARCH_CRITERIA)
  protected void initBinder(WebDataBinder binder) {
    binder.addValidators(notificationSearchValidator);
  }

  /**
   * Endpoint to return the user to the Notifications Search Results.
   *
   * @param notifications the Notifications search results.
   * @param user the logged-in user
   * @param criteria the search criteria object
   * @param model the model
   * @return the user to the results page or the full list if the results are null.
   */
  @GetMapping("/notifications")
  public String returnToNotifications(
      @SessionAttribute(value = NOTIFICATIONS_SEARCH_RESULTS, required = false)
          Notifications notifications,
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA) NotificationSearchCriteria criteria,
      Model model) {
    if (notifications == null) {
      model.addAttribute(USER_DETAILS, user);
      model.addAttribute(NOTIFICATION_SEARCH_CRITERIA, criteria);
      return "redirect:/notifications/search?notification_type=all";
    }
    model.addAttribute(NOTIFICATIONS_SEARCH_RESULTS, notifications);
    return "notifications/actions-and-notifications";
  }

  /**
   * Loads the Notifications Search Page and populates the dropdowns.
   *
   * @param user current user details.
   * @param criteria the search criteria object in the model.
   * @param notificationType the notification type
   * @param model the model.
   * @return the notifications search view.
   */
  @GetMapping("/notifications/search")
  public String notificationsSearch(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA) NotificationSearchCriteria criteria,
      @RequestParam(value = "notification_type", required = false) String notificationType,
      Model model) {
    if (StringUtils.hasText(notificationType)) {
      criteria.setNotificationType("all".equals(notificationType) ? "" : notificationType);
      if ("all".equals(notificationType)) {
        NotificationSearchCriteria.reset(criteria);
      }
      criteria.setLoginId(user.getLoginId());
      criteria.setUserType(user.getUserType());
      // Preserve the case-specific assignee default when returning to a case's results
      if (!criteria.isOriginatesFromCase()) {
        criteria.setAssignedToUserId(user.getLoginId());
      }
      model.addAttribute(NOTIFICATION_SEARCH_CRITERIA, criteria);
      return "redirect:/notifications/search-results?page=0&refresh=true";
    }

    populateDropdowns(user, model, criteria);
    return "notifications/actions-and-notifications-search";
  }

  /**
   * Warms notification search options for the current provider without delaying results rendering.
   *
   * @param user current user details
   * @return an empty successful response
   */
  @GetMapping("/notifications/search-options/prefetch")
  public ResponseEntity<Void> prefetchNotificationSearchOptions(
      @SessionAttribute(USER_DETAILS) UserDetail user) {
    notificationSearchOptionsCache.get(user.getProvider().getId()).block();
    return ResponseEntity.noContent().build();
  }

  /**
   * Processes the search form from the Notifications Search page.
   *
   * @param user current user details.
   * @param criteria the search criteria object in the model.
   * @param model the model.
   * @param bindingResult Validation result of the search criteria form.
   * @return Either redirects to the search results or reloads the form with validation errors.
   */
  @PostMapping("/notifications/search")
  public String notificationsSearch(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @Validated @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA) NotificationSearchCriteria criteria,
      BindingResult bindingResult,
      Model model) {

    criteria.setNotificationFromDate(
        DateUtils.normaliseComponentDateIfValid(criteria.getNotificationFromDate()));
    criteria.setNotificationToDate(
        DateUtils.normaliseComponentDateIfValid(criteria.getNotificationToDate()));

    if (bindingResult.hasErrors()) {
      populateDropdowns(user, model, criteria);
      return "notifications/actions-and-notifications-search";
    }

    return "redirect:/notifications/search-results?page=0&refresh=true";
  }

  /**
   * Handles the endpoint for searching notifications related to a specific case. It updates the
   * notification search criteria based on the current user and case details, and then redirects to
   * the search results page.
   *
   * <p>The "assigned to" filter defaults to the case's primary contact rather than the logged-in
   * user, so that users with cross-office access still see the case's notifications. If the case
   * has no primary contact, the filter is left blank so that all assignees are searched.
   *
   * <p>Any criteria from an earlier search in this session are discarded first. No notification
   * type or open-only filter is applied. Dates are left blank for the data API's initial rolling
   * 36-month window; users can enter dates in Refine search to retrieve older notifications.
   *
   * @param ebsCase the application details of the current case
   * @param user the details of the currently logged-in user
   * @param criteria the notification search criteria to be populated
   * @param model the model object used to pass attributes to the view
   * @return the redirect URL to the notifications search results page
   */
  @GetMapping("/notifications/case-search")
  public String notificationsCase(
      @SessionAttribute(CASE) ApplicationDetail ebsCase,
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA) NotificationSearchCriteria criteria,
      Model model) {

    Optional<BaseUser> primaryContact = findPrimaryContact(ebsCase, user);
    String primaryContactLoginId = primaryContact.map(BaseUser::getLoginId).orElse("");

    // Start from a clean slate, otherwise filters from an earlier search in this session, such as a
    // client surname or a date range, are still applied on top of the case.
    NotificationSearchCriteria.reset(criteria);

    // The type is left unset so that the case's actions are listed alongside its notifications,
    // rather than being hidden by a filter the user did not choose.
    criteria.setLoginId(user.getLoginId());
    criteria.setUserType(user.getUserType());
    criteria.setAssignedToUserId(primaryContactLoginId);
    criteria.setPrimaryContactName(
        primaryContact
            .map(BaseUser::getUsername)
            .filter(StringUtils::hasText)
            .orElse(primaryContactLoginId));
    criteria.setOriginatesFromCase(true);
    criteria.setCaseReference(ebsCase.getCaseReferenceNumber());
    // Show the case's closed notifications too rather than silently hiding them.
    criteria.setIncludeClosed(true);
    model.addAttribute(NOTIFICATION_SEARCH_CRITERIA, criteria);
    return "redirect:/notifications/search-results?page=0&refresh=true";
  }

  /**
   * Find a case's primary (provider) contact among the provider's users, so that their login ID can
   * drive the "assigned to" filter and their username can be shown to the user.
   *
   * <p>A case identifies its primary contact by login ID or by username, and only one of the two is
   * necessarily populated. The "assigned to" filter is keyed on login ID, so the contact is matched
   * against the provider's users on either value to find it.
   *
   * @param ebsCase the case to get the primary contact for.
   * @param user the logged-in user, used to identify the provider.
   * @return the primary contact, or empty if they cannot be determined, so that all assignees are
   *     searched rather than none.
   */
  private Optional<BaseUser> findPrimaryContact(ApplicationDetail ebsCase, UserDetail user) {
    Optional<StringDisplayValue> providerContact =
        Optional.ofNullable(ebsCase.getProviderDetails())
            .map(ApplicationProviderDetails::getProviderContact);
    List<String> primaryContactIdentifiers =
        providerContact.stream()
            .flatMap(contact -> Stream.of(contact.getId(), contact.getDisplayValue()))
            .filter(StringUtils::hasText)
            .toList();

    if (primaryContactIdentifiers.isEmpty()) {
      return Optional.empty();
    }

    Optional<BaseUser> targetedContact =
        providerContact
            .map(StringDisplayValue::getId)
            .filter(StringUtils::hasText)
            .flatMap(loginId -> getProviderUser(user, loginId))
            .filter(providerUser -> matchesAny(providerUser, primaryContactIdentifiers));
    if (targetedContact.isPresent()) {
      return targetedContact;
    }

    return getProviderUsers(user).stream()
        .filter(providerUser -> matchesAny(providerUser, primaryContactIdentifiers))
        .filter(providerUser -> StringUtils.hasText(providerUser.getLoginId()))
        .findFirst();
  }

  private boolean matchesAny(BaseUser providerUser, List<String> identifiers) {
    return identifiers.stream()
        .anyMatch(
            identifier ->
                identifier.equalsIgnoreCase(providerUser.getLoginId())
                    || identifier.equalsIgnoreCase(providerUser.getUsername()));
  }

  private Optional<BaseUser> getProviderUser(UserDetail user, String loginId) {
    return userService
        .getUserByProviderAndLoginId(user.getProvider().getId(), loginId)
        .flatMapIterable(
            details -> Optional.ofNullable(details.getContent()).orElse(Collections.emptyList()))
        .filter(providerUser -> loginId.equals(providerUser.getLoginId()))
        .next()
        .onErrorResume(
            e -> {
              log.error("Failed to retrieve provider user", e);
              return Mono.empty();
            })
        .blockOptional();
  }

  private List<BaseUser> getProviderUsers(UserDetail user) {
    return userService
        .getUsers(user.getProvider().getId())
        .map(details -> Optional.ofNullable(details.getContent()).orElse(Collections.emptyList()))
        .onErrorResume(
            e -> {
              log.error("Failed to retrieve users", e);
              return Mono.just(Collections.emptyList());
            })
        .blockOptional()
        .orElse(Collections.emptyList());
  }

  /**
   * Get the required notification from the SOA Gateway response object.
   *
   * @param user current user details.
   * @param criteria the search criteria object in the model.
   * @param notifications the notifications response from the prior call to SOA.
   * @param notificationId the ID of the notification to retrieve.
   * @param model the model.
   * @param session the session.
   * @return the notification display page or an error if not found.
   */
  @GetMapping("/notifications/{notification_id}")
  public String getNotification(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @ModelAttribute(NOTIFICATION_SEARCH_CRITERIA) NotificationSearchCriteria criteria,
      @ModelAttribute(NOTIFICATIONS_SEARCH_RESULTS) Notifications notifications,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      Model model,
      HttpSession session) {

    Notification notification =
        notificationService
            .getNotification(notificationId, user.getUserId(), user.getProvider().getId())
            .blockOptional()
            .orElseThrow(
                () ->
                    new CaabApplicationException(
                        "Notification with id %s not found".formatted(notificationId)));

    session.setAttribute(NOTIFICATION_ID, notificationId);

    return prepareNotificationPageModel(
        notification, new NotificationResponseFormData(), model, session);
  }

  /**
   * Submit a response to a notification.
   *
   * @param user current user details.
   * @param notification the current notification.
   * @param notificationId the ID of the notification to submit a response for.
   * @param model the model.
   * @param session the session.
   * @return the notification display page or an error if not found.
   */
  @PostMapping("/notifications/{notification_id}")
  public String submitNotificationResponse(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @SessionAttribute(NOTIFICATION) Notification notification,
      @ModelAttribute(value = "notificationResponseFormData")
          NotificationResponseFormData notificationResponseFormData,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      BindingResult bindingResult,
      Model model,
      HttpSession session) {

    notificationResponseValidator.validate(notificationResponseFormData, bindingResult);

    if (bindingResult.hasErrors()) {
      prepareNotificationPageModel(notification, notificationResponseFormData, model, session);
      return "notifications/notification";
    }

    notificationService
        .submitNotificationResponse(
            notificationId,
            notificationResponseFormData.getAction(),
            notificationResponseFormData.getMessage(),
            user.getLoginId(),
            user.getUserType())
        .blockOptional()
        .orElseThrow(() -> new CaabApplicationException("Failed to submit notification response"));

    Notification updatedNotification =
        notificationService
            .getNotification(notificationId, user.getUserId(), user.getProvider().getId())
            .blockOptional()
            .orElseThrow(
                () ->
                    new CaabApplicationException(
                        "Notification with id %s not found".formatted(notificationId)));

    return prepareNotificationPageModel(
        updatedNotification, new NotificationResponseFormData(), model, session);
  }

  private String prepareNotificationPageModel(
      Notification notification,
      NotificationResponseFormData notificationResponseFormData,
      Model model,
      HttpSession session) {

    sortAttachedDocuments(notification);

    Map<String, String> documentLinks =
        notificationService.getDocumentLinks(notification.getAttachedDocuments());

    model.addAttribute("notificationResponseFormData", notificationResponseFormData);
    model.addAttribute("documentLinks", documentLinks);
    model.addAttribute(NOTIFICATION, notification);
    session.setAttribute(NOTIFICATION, notification);
    return "notifications/notification";
  }

  /**
   * Sorts the attached documents for a notification.
   *
   * @param notification the notification containing the documents to sort.
   */
  private void sortAttachedDocuments(Notification notification) {
    if (notification.getAttachedDocuments() != null) {
      List<uk.gov.laa.ccms.data.model.Document> attachedDocuments =
          new ArrayList<>(notification.getAttachedDocuments());
      attachedDocuments.sort(
          Comparator.comparing(
                  (uk.gov.laa.ccms.data.model.Document doc) ->
                      Optional.ofNullable(doc.getDocumentId())
                          .map(
                              id -> {
                                try {
                                  return Integer.parseInt(id);
                                } catch (NumberFormatException e) {
                                  return null;
                                }
                              })
                          .orElse(null),
                  Comparator.nullsLast(Comparator.naturalOrder()))
              .thenComparing(
                  uk.gov.laa.ccms.data.model.Document::getText,
                  Comparator.nullsLast(Comparator.naturalOrder())));
      notification.setAttachedDocuments(attachedDocuments);
    }
  }

  /**
   * If the notification attachment does not exist in S3, retrieve it from EBS then upload to S3.
   *
   * @param user current user details.
   * @param notificationId the ID of the notification of which the attachment belongs to.
   * @param attachmentId the ID of the notification attachment to retrieve.
   * @return the notification page.
   */
  @GetMapping("/notifications/{notification_id}/attachments/{attachment_id}/retrieve")
  public String retrieveNotificationAttachment(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @PathVariable(ATTACHMENT_ID) String attachmentId,
      HttpServletRequest request) {

    String redirectUrl = "redirect:/notifications/%s".formatted(notificationId);
    String origin = request.getHeader(HttpHeaders.REFERER);

    if (origin != null && origin.contains("provide-documents-or-evidence")) {
      redirectUrl += "/provide-documents-or-evidence";
    }

    notificationService.retrieveNotificationAttachment(
        attachmentId, user.getLoginId(), user.getUserType());

    return redirectUrl;
  }

  /**
   * If the notification attachment does not exist in S3, retrieve it from TDS then upload to S3.
   *
   * @param user current user details.
   * @param notificationId the ID of the notification of which the attachment belongs to.
   * @param attachmentId the ID of the notification attachment to retrieve.
   * @return the notification page.
   */
  @GetMapping("/notifications/{notification_id}/attachments/{attachment_id}/retrieveDraft")
  public String retrieveDraftNotificationAttachment(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @PathVariable(ATTACHMENT_ID) Integer attachmentId) {

    validateDraftNotificationAttachment(notificationId, user, attachmentId);
    notificationService.retrieveDraftNotificationAttachment(
        String.valueOf(attachmentId), user.getLoginId(), user.getUserType());

    return "redirect:/notifications/%s/provide-documents-or-evidence".formatted(notificationId);
  }

  /**
   * If the cover sheet does not exist in S3, retrieve it from EBS then upload to S3.
   *
   * @param user current user details.
   * @param notificationId the ID of the notification of which the attachment belongs to.
   * @param attachmentId the ID of the notification attachment to retrieve.
   * @return the notification page.
   */
  @GetMapping("/notifications/{notification_id}/attachments/{attachment_id}/retrieveCoverSheet")
  public String retrieveCoverSheet(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @PathVariable(ATTACHMENT_ID) Integer attachmentId) {

    notificationService.retrieveCoverSheet(
        String.valueOf(attachmentId), user.getLoginId(), user.getUserType());

    return "redirect:/notifications/%s/provide-documents-or-evidence".formatted(notificationId);
  }

  /**
   * Remove a draft notification attachment from TDS and S3.
   *
   * @param user the currently logged-in user.
   * @param notificationId the ID of the notification.
   * @param attachmentId the ID of the notification attachment to remove.
   * @return the provide documents or evidence page.
   */
  @ChangesData
  @GetMapping("/notifications/{notification_id}/attachments/{attachment_id}/remove")
  public String removeDraftNotificationAttachment(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @PathVariable(ATTACHMENT_ID) Integer attachmentId) {

    notificationService.removeDraftNotificationAttachment(
        notificationId, attachmentId, user.getLoginId(), user.getProvider().getId());
    return "redirect:/notifications/%s/provide-documents-or-evidence".formatted(notificationId);
  }

  /**
   * Display the edit notification attachment screen.
   *
   * @param notificationId the ID of the notification.
   * @param attachmentId the ID of the notification attachment.
   * @return the edit notification attachment screen.
   */
  @GetMapping("/notifications/{notification_id}/attachments/{attachment_id}/edit")
  public String editDraftNotificationAttachment(
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @PathVariable(ATTACHMENT_ID) Integer attachmentId) {
    return "redirect:/notifications/%s/attachments/upload?attachmentId=%s"
        .formatted(notificationId, attachmentId);
  }

  /**
   * Display the provide documents or evidence screen, with all uploaded and draft notification
   * attachments.
   *
   * @param user the currently logged-in user.
   * @param notificationId the ID of the notification.
   * @param notification the notification object.
   * @param model the view model.
   * @return the provide documents or evidence page.
   */
  @GetMapping("/notifications/{notification_id}/provide-documents-or-evidence")
  public String provideDocumentsOrEvidence(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @SessionAttribute(NOTIFICATION) Notification notification,
      Model model) {

    populateModelWithNotificationAttachmentDetails(user, notificationId, notification, model);

    return "notifications/provide-documents-or-evidence";
  }

  /**
   * Submit all draft notification attachments to EBS.
   *
   * @param user the currently logged-in user.
   * @param notificationId the ID of the notification.
   * @return the provide documents or evidence page.
   */
  @PostMapping("/notifications/{notification_id}/provide-documents-or-evidence")
  public String submitDraftNotificationAttachments(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @SessionAttribute(NOTIFICATION) Notification notification,
      Model model) {

    NotificationAttachmentDetails notificationAttachmentDetails =
        notificationService
            .getDraftNotificationAttachments(notificationId, user.getProvider().getId())
            .block();

    if (notificationAttachmentDetails.getContent().isEmpty()) {
      populateModelWithNotificationAttachmentDetails(user, notificationId, notification, model);
      String errorMessage =
          "You have not provided any documents for this notification that are "
              + "ready to be submitted. Please click the relevant link to add a document then try "
              + "again.";
      model.addAttribute("errorMessage", errorMessage);
      return "notifications/provide-documents-or-evidence";
    }

    notificationService.submitNotificationAttachments(
        notificationId, user.getLoginId(), user.getUserType(), user.getProvider().getId());

    return "redirect:/application/notification-attachments/confirmed";
  }

  /**
   * Submission confirmation for notification attachments.
   *
   * @param user the currently logged-in user.
   * @param notification the notification.
   * @return a redirect to the provide documents or evidence page.
   */
  @PostMapping("/application/notification-attachments/confirmed")
  public String notificationAttachmentsSubmitted(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @SessionAttribute(NOTIFICATION) Notification notification,
      HttpSession session) {

    String notificationId = notification.getNotificationId();
    Notification updatedNotification =
        notificationService
            .getNotification(notificationId, user.getUserId(), user.getProvider().getId())
            .blockOptional()
            .orElseThrow(
                () ->
                    new CaabApplicationException(
                        "Notification with id %s not found".formatted(notificationId)));
    session.setAttribute(NOTIFICATION, updatedNotification);

    return "redirect:/notifications/%s/provide-documents-or-evidence".formatted(notificationId);
  }

  /**
   * Display the notification attachment upload screen.
   *
   * @param user the currently logged-in user.
   * @param notificationId the ID of the notification.
   * @param sendBy how the notification will be sent, e.g. by post or electronically.
   * @param model the view model.
   * @return the upload notification attachment page.
   */
  @GetMapping("/notifications/{notification_id}/attachments/upload")
  public String uploadNotificationAttachment(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @SessionAttribute(NOTIFICATION) Notification notification,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      @RequestParam(value = "sendBy", required = false) SendBy sendBy,
      @RequestParam(value = "attachmentId", required = false) Integer attachmentId,
      NotificationAttachmentUploadFormData attachmentUploadFormData,
      Model model) {

    populateNotificationAttachmentModel(model);

    if (attachmentId != null) {
      validateDraftNotificationAttachment(notificationId, user, attachmentId);

      NotificationAttachmentDetail draft =
          notificationService
              .getDraftNotificationAttachment(attachmentId)
              .blockOptional()
              .orElseThrow(
                  () ->
                      new CaabApplicationException(
                          "Invalid notification attachment id: %s".formatted(attachmentId)));
      attachmentUploadFormData =
          notificationAttachmentMapper.toNotificationAttachmentUploadFormData(draft);
      if (!attachmentId.equals(attachmentUploadFormData.getDocumentId())) {
        throw new CaabApplicationException(
            "Invalid notification attachment id: %s".formatted(attachmentId));
      }
    } else if (sendBy != null) {
      attachmentUploadFormData.setSendBy(sendBy);
    } else {
      throw new CaabApplicationException("Missing sendBy for new notification attachment");
    }
    model.addAttribute("attachmentUploadFormData", attachmentUploadFormData);
    model.addAttribute("notificationId", notificationId);
    return "notifications/upload-notification-attachment";
  }

  private BaseNotificationAttachmentDetail validateDraftNotificationAttachment(
      String notificationId, UserDetail user, Integer attachmentId) {
    return notificationService
        .getDraftNotificationAttachments(notificationId, user.getProvider().getId())
        .map(NotificationAttachmentDetails::getContent)
        .blockOptional()
        .orElseThrow(() -> new CaabApplicationException("Failed to retrieve draft attachments"))
        .stream()
        .filter(attachment -> attachmentId.equals(attachment.getId()))
        .findFirst()
        .orElseThrow(
            () ->
                new CaabApplicationException(
                    "Invalid notification attachment id: %s".formatted(attachmentId)));
  }

  private Integer attachmentIdFromQuery(HttpServletRequest request) {
    if (request.getQueryString() == null) {
      return null;
    }
    List<String> values =
        UriComponentsBuilder.fromPath("/")
            .query(request.getQueryString())
            .build()
            .getQueryParams()
            .get("attachmentId");
    if (values == null) {
      return null;
    }
    if (values.size() != 1) {
      throw new CaabApplicationException("Invalid notification attachment id");
    }
    try {
      return Integer.valueOf(values.getFirst());
    } catch (NumberFormatException exception) {
      throw new CaabApplicationException("Invalid notification attachment id", exception);
    }
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public void handleAttachmentTooLarge(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    redirectToUploadForm(request, response);
  }

  /**
   * Upload a notification attachment to TDS.
   *
   * @param user the currently logged-in user.
   * @param notificationId the ID of the notification.
   * @param attachmentUploadFormData the attachment upload form data object.
   * @param bindingResult validation result of the attachment upload form.
   * @param model the view model.
   * @return the provide documents or evidence page.
   */
  @PostMapping("/notifications/{notification_id}/attachments/upload")
  public String uploadNotificationAttachment(
      @SessionAttribute(USER_DETAILS) UserDetail user,
      @SessionAttribute(NOTIFICATION) Notification notification,
      @PathVariable(NOTIFICATION_ID) String notificationId,
      HttpServletRequest request,
      @ModelAttribute(value = "attachmentUploadFormData")
          NotificationAttachmentUploadFormData attachmentUploadFormData,
      BindingResult bindingResult,
      Model model) {

    Integer attachmentId = attachmentIdFromQuery(request);
    Integer documentId = attachmentUploadFormData.getDocumentId();
    BaseNotificationAttachmentDetail existingAttachment = null;
    if (attachmentId != null || documentId != null) {
      if (attachmentId == null || !attachmentId.equals(documentId)) {
        throw new CaabApplicationException("Mismatched notification attachment id");
      }
      existingAttachment = validateDraftNotificationAttachment(notificationId, user, attachmentId);
    }

    RetainedUploads.restore(request, attachmentUploadFormData);
    attachmentUploadValidator.validate(attachmentUploadFormData, bindingResult);
    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, attachmentUploadFormData, bindingResult);

    if (bindingResult.hasErrors()) {
      populateNotificationAttachmentModel(model);

      model.addAttribute("attachmentUploadFormData", attachmentUploadFormData);
      model.addAttribute("notificationId", notificationId);
      return "notifications/upload-notification-attachment";
    }

    // Carry out AV scan for electronic documents
    if (attachmentUploadFormData.getSendBy().equals(SendBy.ELECTRONIC)) {
      if (avScanResultHandler.isScanRejected(
          attachmentUploadFormData.getSanitisedFileName(),
          attachmentUploadFormData.getFile(),
          bindingResult)) {

        populateNotificationAttachmentModel(model);

        attachmentUploadFormData.setFile(null);
        RetainedUploads.discard(request, attachmentUploadFormData);

        model.addAttribute("attachmentUploadFormData", attachmentUploadFormData);
        model.addAttribute("notificationId", notificationId);
        return "notifications/upload-notification-attachment";
      }
    }

    NotificationAttachmentDetail notificationAttachmentDetail =
        notificationAttachmentMapper.toNotificationAttachmentDetail(attachmentUploadFormData);
    notificationAttachmentDetail.setProviderId(String.valueOf(user.getProvider().getId()));
    notificationAttachmentDetail.setNotificationReference(notificationId);

    if (attachmentId != null) {
      if (!attachmentId.equals(notificationAttachmentDetail.getId())) {
        throw new CaabApplicationException("Mismatched notification attachment id");
      }
      notificationAttachmentDetail.setNumber(existingAttachment.getNumber());
      notificationAttachmentDetail.setStatus(existingAttachment.getStatus());
      notificationService.updateDraftNotificationAttachment(
          notificationAttachmentDetail, user.getLoginId());
    } else {
      if (notificationAttachmentDetail.getId() != null) {
        throw new CaabApplicationException("Mismatched notification attachment id");
      }
      Long attachmentNumber = getNextAttachmentNumber(notification, user.getProvider().getId());
      notificationAttachmentDetail.setStatus(STATUS_READY_TO_SUBMIT);
      notificationAttachmentDetail.setNumber(attachmentNumber);
      notificationService.addDraftNotificationAttachment(
          notificationAttachmentDetail, user.getLoginId());
    }
    RetainedUploads.discard(request, attachmentUploadFormData);

    return "redirect:/notifications/%s/provide-documents-or-evidence".formatted(notificationId);
  }

  /**
   * Get the next attachment number by incrementing the number of the attachment last added.
   *
   * @param notification the notification.
   * @param providerId the active provider firm ID.
   * @return the next attachment number.
   */
  private Long getNextAttachmentNumber(Notification notification, Integer providerId) {
    int numberOfUploadedDocs = notification.getUploadedDocuments().size();
    int numberOfDraftDocs =
        notificationService
            .getDraftNotificationAttachments(notification.getNotificationId(), providerId)
            .map(notificationAttachmentDetails -> notificationAttachmentDetails.getContent().size())
            .blockOptional()
            .orElseThrow(
                () -> new CaabApplicationException("Failed to retrieve attachment numbers"));

    return numberOfUploadedDocs + numberOfDraftDocs + 1L;
  }

  private void populateDropdowns(
      UserDetail user, Model model, NotificationSearchCriteria criteria) {
    NotificationSearchOptions options =
        notificationSearchOptionsCache.get(user.getProvider().getId()).block();
    if (options == null) {
      throw new CaabApplicationException("Failed to retrieve notification search options");
    }

    model.addAttribute("feeEarners", options.feeEarners());
    model.addAttribute("feeEarnersUnavailable", options.feeEarners().isEmpty());
    model.addAttribute("notificationTypes", options.notificationTypes());
    model.addAttribute("notificationTypesUnavailable", options.notificationTypes().isEmpty());
    model.addAttribute("users", options.users());
    model.addAttribute("usersUnavailable", options.users().isEmpty());
    model.addAttribute("notificationSearchCriteria", criteria);
  }

  private void populateNotificationAttachmentModel(Model model) {
    new DropdownBuilder(model)
        .addDropdown("documentTypes", lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .build();
    model.addAttribute(
        "validExtensions", getCommaDelimitedString(attachmentUploadValidator.getValidExtensions()));
    model.addAttribute("maxFileSize", attachmentUploadValidator.getMaxFileSize());
  }

  /**
   * Populate the view model with notification attachment details and S3 links.
   *
   * @param user the logged-in user.
   * @param notificationId the ID of the notification.
   * @param notification the notification object.
   * @param model the model to populate.
   */
  private void populateModelWithNotificationAttachmentDetails(
      UserDetail user, String notificationId, Notification notification, Model model) {
    // Get document type display values
    Map<String, String> documentTypes = getDocumentTypes();

    List<BaseNotificationAttachmentDetail> uploadedNotificationAttachments =
        getSubmittedAttachments(notification, documentTypes);

    setSequences(uploadedNotificationAttachments);

    List<BaseNotificationAttachmentDetail> draftNotificationAttachments =
        notificationService
            .getDraftNotificationAttachments(notificationId, user.getProvider().getId())
            .block()
            .getContent();

    // Combine uploaded and draft documents to display
    List<BaseNotificationAttachmentDetail> allDocuments = new ArrayList<>();
    allDocuments.addAll(uploadedNotificationAttachments);
    allDocuments.addAll(draftNotificationAttachments);

    // <Document ID, S3 Link>
    Map<String, String> documentLinks = new HashMap<>();
    documentLinks.putAll(notificationService.getDraftDocumentLinks(draftNotificationAttachments));
    documentLinks.putAll(notificationService.getDocumentLinks(notification.getUploadedDocuments()));

    model.addAttribute(NOTIFICATION, notification);
    model.addAttribute("notificationId", notificationId);
    model.addAttribute("notificationAttachments", allDocuments);
    model.addAttribute("documentLinks", documentLinks);
  }

  /**
   * Get all notification attachments that have been submitted.
   *
   * @param notification the notification to get attachments for.
   * @param documentTypes a lookup of document types.
   * @return a list of all the notification attachments that have been submitted, mapped to {@link
   *     BaseNotificationAttachmentDetail}.
   */
  private List<BaseNotificationAttachmentDetail> getSubmittedAttachments(
      Notification notification, Map<String, String> documentTypes) {
    return notification.getUploadedDocuments().stream()
        .map(
            document ->
                new Document()
                    .documentId(document.getDocumentId())
                    .channel(document.getChannel())
                    .documentLink(document.getDocumentLink())
                    .fileData(document.getFileData())
                    .status(document.getStatus())
                    .statusDescription(document.getStatusDescription())
                    .fileExtension(document.getFileExtension())
                    .text(document.getText())
                    .documentType(document.getDocumentType()))
        .map(
            document ->
                notificationAttachmentMapper.toBaseNotificationAttachmentDetail(
                    document, documentTypes.get(document.getDocumentType())))
        .map(notificationAttachment -> notificationAttachment.status("Submitted"))
        .toList();
  }

  /**
   * Fetch document types mapped to code / display value pairs.
   *
   * @return document types mapped to code / display value pairs.
   */
  private Map<String, String> getDocumentTypes() {
    return lookupService
        .getCommonValues(COMMON_VALUE_DOCUMENT_TYPES)
        .map(CommonLookupDetail::getContent)
        .blockOptional()
        .map(
            lookupDetails ->
                lookupDetails.stream()
                    .collect(
                        Collectors.toMap(
                            CommonLookupValueDetail::getCode,
                            CommonLookupValueDetail::getDescription)))
        .orElseThrow(
            () -> new CaabApplicationException("Failed to retrieve notification type lookup"));
  }

  /**
   * Set sequences on the given list of notification attachments, starting from 1 and incrementing.
   *
   * @param notificationAttachments the list of notification attachments.
   */
  private void setSequences(List<BaseNotificationAttachmentDetail> notificationAttachments) {
    long number = 0L;
    for (BaseNotificationAttachmentDetail baseNotificationAttachmentDetail :
        notificationAttachments) {
      baseNotificationAttachmentDetail.number(++number);
    }
  }
}
