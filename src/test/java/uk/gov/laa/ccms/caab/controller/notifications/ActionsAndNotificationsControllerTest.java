package uk.gov.laa.ccms.caab.controller.notifications;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.HamcrestCondition.matching;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DOCUMENT_TYPES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.NOTIFICATIONS_SEARCH_RESULTS;
import static uk.gov.laa.ccms.caab.util.ApplicationDetailUtils.buildFullApplicationDetail;

import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.apache.tomcat.util.http.fileupload.impl.FileSizeLimitExceededException;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Errors;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.SessionFlashMapManager;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalBinderAdvice;
import uk.gov.laa.ccms.caab.advice.GlobalExceptionHandler;
import uk.gov.laa.ccms.caab.advice.OidcPrincipalControllerAdvice;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.bean.notification.NotificationAttachmentUploadFormData;
import uk.gov.laa.ccms.caab.bean.notification.NotificationResponseFormData;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationAttachmentUploadValidator;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationResponseValidator;
import uk.gov.laa.ccms.caab.bean.validators.notification.NotificationSearchValidator;
import uk.gov.laa.ccms.caab.bean.validators.request.ProviderRequestDocumentUploadValidator;
import uk.gov.laa.ccms.caab.config.UploadSizeErrorFilter;
import uk.gov.laa.ccms.caab.config.UploadSizeErrorInterceptor;
import uk.gov.laa.ccms.caab.constants.SendBy;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.NotificationAttachmentMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.BaseNotificationAttachmentDetail;
import uk.gov.laa.ccms.caab.model.NotificationAttachmentDetail;
import uk.gov.laa.ccms.caab.model.NotificationAttachmentDetails;
import uk.gov.laa.ccms.caab.model.NotificationSearchOptions;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.ProviderContextFilter;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.AvScanResultHandler;
import uk.gov.laa.ccms.caab.service.AvScanService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.NotificationSearchOptionsCache;
import uk.gov.laa.ccms.caab.service.NotificationService;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.data.model.BaseOffice;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.BaseUser;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.ContactDetail;
import uk.gov.laa.ccms.data.model.Document;
import uk.gov.laa.ccms.data.model.Notification;
import uk.gov.laa.ccms.data.model.NotificationInfo;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.data.model.UserDetails;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

@ExtendWith(MockitoExtension.class)
class ActionsAndNotificationsControllerTest {

  private static final UserDetail userDetails =
      new UserDetail()
          .userId(1)
          .userType("testUserType")
          .loginId("testLoginId")
          .provider(buildBaseProvider());
  @InjectMocks ActionsAndNotificationsController actionsAndNotificationsController;
  @Mock private NotificationService notificationService;
  @Mock private NotificationSearchOptionsCache notificationSearchOptionsCache;
  @Mock private LookupService lookupService;
  @Mock private UserService userService;
  @Mock private NotificationSearchValidator notificationSearchValidator;
  @Mock private NotificationAttachmentMapper notificationAttachmentMapper;
  @Mock private NotificationAttachmentUploadValidator notificationAttachmentUploadValidator;
  @Mock private NotificationResponseValidator notificationResponseValidator;
  @Mock private AvScanService avScanService;
  @Mock private AvScanResultHandler avScanResultHandler;

  private MockMvc oldmockMvc;
  private MockMvcTester mockMvc;

  private static Notifications getNotificationsMock() {
    return new Notifications().addContentItem(buildNotificationInfo());
  }

  private static NotificationInfo buildNotificationInfo() {
    return new NotificationInfo()
        .user(new UserDetail().loginId("user1").userType("user1"))
        .notificationId("234")
        .notificationType("N");
  }

  private static Notification buildNotification() {
    return new Notification()
        .user(new UserDetail().loginId("user1").userType("user1"))
        .notificationId("234")
        .notificationType("N")
        .attachedDocuments(buildAttachedDocuments())
        .uploadedDocuments(buildUploadedDocuments());
  }

  private static List<Document> buildUploadedDocuments() {
    return List.of(new Document().documentId("890").channel("P").documentType("TST_DOC"));
  }

  private static List<uk.gov.laa.ccms.soa.gateway.model.Document> buildUploadedDocumentsSoa() {
    return List.of(
        new uk.gov.laa.ccms.soa.gateway.model.Document()
            .documentId("890")
            .channel("P")
            .documentType("TST_DOC"));
  }

  private static List<Document> buildAttachedDocuments() {
    return List.of(new Document().documentId("567").channel("E").documentType("TST_DOC"));
  }

  private static List<uk.gov.laa.ccms.soa.gateway.model.Document> buildAttachedDocumentsSoa() {
    return List.of(
        new uk.gov.laa.ccms.soa.gateway.model.Document()
            .documentId("567")
            .channel("E")
            .documentType("TST_DOC"));
  }

  private static NotificationSearchCriteria buildNotificationSearchCritieria() {
    NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setNotificationToDate("12/12/2025");
    return criteria;
  }

  private static BaseProvider buildBaseProvider() {
    return new BaseProvider().id(123).addOfficesItem(new BaseOffice().id(1).name("Office 1"));
  }

  @BeforeEach
  void setUp() {
    oldmockMvc =
        standaloneSetup(actionsAndNotificationsController)
            .defaultRequest(get("/").sessionAttr("user", userDetails))
            .build();
    mockMvc =
        MockMvcTester.create(
            MockMvcBuilders.standaloneSetup(actionsAndNotificationsController)
                .defaultRequest(get("/").sessionAttr("user", userDetails))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build());
  }

  @Test
  void forgedProviderCannotChangeDraftAccessOrTheFollowingRequestsProvider() throws Exception {
    UserDetail authenticatedUser =
        new UserDetail().loginId("signed-in-user").userId(1).provider(new BaseProvider().id(10));
    MockHttpSession session = new MockHttpSession();
    session.setAttribute("user", authenticatedUser);
    OidcUser principal = mock(OidcUser.class);
    when(principal.getName()).thenReturn("signed-in-user");
    when(principal.getClaims()).thenReturn(Map.of("sub", "signed-in-user"));
    OAuth2AuthenticationToken authentication =
        new OAuth2AuthenticationToken(principal, List.of(), "test");
    NotificationAttachmentDetails drafts = new NotificationAttachmentDetails();
    BaseNotificationAttachmentDetail draft = new BaseNotificationAttachmentDetail();
    draft.setId(567);
    drafts.setContent(List.of(draft));
    when(notificationService.getDraftNotificationAttachments("234", 10))
        .thenAnswer(
            invocation -> {
              assertThat(ProviderContext.getProviderId()).isEqualTo("10");
              return Mono.just(drafts);
            });
    MockMvc securedMvc =
        standaloneSetup(actionsAndNotificationsController)
            .setControllerAdvice(
                new OidcPrincipalControllerAdvice(userService, mock(SecurityEventLogger.class)),
                new GlobalBinderAdvice(new BaselineTextValidator()))
            .addFilters(new ProviderContextFilter())
            .build();

    securedMvc
        .perform(
            get("/notifications/234/attachments/567/retrieveDraft")
                .session(session)
                .principal(authentication)
                .param("provider.id", "20")
                .param("loginId", "another-user")
                .param("userId", "2"))
        .andExpect(status().is3xxRedirection());

    assertThat(authenticatedUser.getProvider().getId()).isEqualTo(10);
    assertThat(authenticatedUser.getLoginId()).isEqualTo("signed-in-user");
    assertThat(authenticatedUser.getUserId()).isEqualTo(1);
    assertThat(session.getAttribute("user")).isSameAs(authenticatedUser);

    securedMvc
        .perform(
            get("/notifications/234/attachments/567/retrieveDraft")
                .session(session)
                .principal(authentication))
        .andExpect(status().is3xxRedirection());

    verify(notificationService, times(2)).getDraftNotificationAttachments("234", 10);
    verify(notificationService, times(2))
        .retrieveDraftNotificationAttachment("567", "signed-in-user", null);
    verify(notificationService, never()).getDraftNotificationAttachments("234", 20);
  }

  @Nested
  @DisplayName("GET: /notifications/search")
  class GetNotificationsSearchTests {

    @BeforeEach
    void setUp() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
    }

    @Test
    @DisplayName("Should redirect to search results with notifications")
    void shouldRedirectToSearchResultsWithNotifications() {

      assertThat(
              mockMvc.perform(
                  get("/notifications/search?notification_type=N").flashAttr("user", userDetails)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/search-results?page=0&refresh=true");
    }

    @Test
    @DisplayName("Should redirect to search results with all types of notifications")
    void shouldRedirectToSearchResultsWithAllTypesOfNotifications() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      assertThat(
              mockMvc.perform(
                  get("/notifications/search?notification_type=all").flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/search-results?page=0&refresh=true");
    }

    @Test
    @DisplayName("Should clear the case context when searching all notifications")
    void shouldClearCaseContextWhenSearchingAllNotifications() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      criteria.setOriginatesFromCase(true);
      criteria.setPrimaryContactName("Provider Contact");
      criteria.setAssignedToUserId("5");
      // A case search turns this on
      criteria.setIncludeClosed(true);

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      assertThat(
              mockMvc.perform(
                  get("/notifications/search?notification_type=all").flashAttrs(flashMap)))
          .hasStatus3xxRedirection();

      assertThat(criteria.isOriginatesFromCase()).isFalse();
      assertThat(criteria.getPrimaryContactName()).isEmpty();
      assertThat(criteria.getAssignedToUserId()).isEqualTo(userDetails.getLoginId());
      assertThat(criteria.isIncludeClosed()).isFalse();
    }

    @Test
    @DisplayName("Should preserve the case's assignee when returning to a case's results")
    void shouldPreserveCaseAssigneeWhenReturningToCaseResults() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      criteria.setOriginatesFromCase(true);
      criteria.setAssignedToUserId("5");

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      assertThat(
              mockMvc.perform(
                  get("/notifications/search?notification_type=N").flashAttrs(flashMap)))
          .hasStatus3xxRedirection();

      assertThat(criteria.getAssignedToUserId()).isEqualTo("5");
    }

    @Test
    @DisplayName("Should return expected view when no criteria passed")
    void shouldReturnExpectedViewWhenNoCriteriaPassed() {

      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      List<ContactDetail> feeEarners = buildFeeEarners();

      CommonLookupDetail notificationTypes = new CommonLookupDetail();
      notificationTypes.addContentItem(
          new CommonLookupValueDetail().type("N").code("code n").description("description"));

      UserDetails baseUsers =
          new UserDetails()
              .addContentItem(
                  new BaseUser().userId(123).userType("type1").loginId(userDetails.getLoginId()));

      stubSearchOptions(feeEarners, notificationTypes.getContent(), baseUsers.getContent(), true);

      assertThat(mockMvc.perform(get("/notifications/search").flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/actions-and-notifications-search");

      @SuppressWarnings("unchecked")
      List<BaseUser> users =
          (List<BaseUser>)
              mockMvc
                  .perform(get("/notifications/search").flashAttrs(flashMap))
                  .getMvcResult()
                  .getModelAndView()
                  .getModel()
                  .get("users");

      assertThat(users).extracting("loginId").contains(userDetails.getLoginId());
    }

    @Test
    @DisplayName("Should return expected view when no criteria passed alternative")
    void shouldReturnExpectedViewWhenNoCriteriaPassedAlternative() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      List<ContactDetail> feeEarners = buildFeeEarners();

      CommonLookupDetail notificationTypes = new CommonLookupDetail();
      notificationTypes.addContentItem(
          new CommonLookupValueDetail().type("N").code("code n").description("description"));

      UserDetails baseUsers =
          new UserDetails()
              .addContentItem(
                  new BaseUser()
                      .userId(123)
                      .userType("type1")
                      .loginId("login1")
                      .username("login1"));

      stubSearchOptions(feeEarners, notificationTypes.getContent(), baseUsers.getContent(), true);
      assertThat(mockMvc.perform(get("/notifications/search").flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/actions-and-notifications-search")
          .model()
          .containsEntry("notificationSearchCriteria", criteria);
    }

    @Test
    @DisplayName("Should return expected view even when dropdown services fail")
    void shouldReturnExpectedViewWhenDropdownServicesFail() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      stubSearchOptions(
          Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), false);

      assertThat(mockMvc.perform(get("/notifications/search").flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/actions-and-notifications-search")
          .model()
          .containsEntry("feeEarners", Collections.emptyList())
          .containsEntry("feeEarnersUnavailable", true)
          .containsEntry("notificationTypes", Collections.emptyList())
          .containsEntry("notificationTypesUnavailable", true)
          .containsEntry("users", Collections.emptyList())
          .containsEntry("usersUnavailable", true);
    }
  }

  @Nested
  @DisplayName("POST: /notifications/search")
  class PostNotificationSearchTests {

    @BeforeEach
    void setUp() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
    }

    @Test
    @DisplayName("Should have validation errors when date larger than 3 years")
    void shouldHaveValidationErrorswhenDateLargerThan3Years() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      List<ContactDetail> feeEarners = buildFeeEarners();

      CommonLookupDetail notificationTypes = new CommonLookupDetail();
      notificationTypes.addContentItem(
          new CommonLookupValueDetail().type("N").code("code n").description("description"));
      UserDetails baseUsers =
          new UserDetails()
              .addContentItem(
                  new BaseUser()
                      .userId(123)
                      .userType("type1")
                      .loginId("login1")
                      .username("login1"));

      stubSearchOptions(feeEarners, notificationTypes.getContent(), baseUsers.getContent(), true);

      doAnswer(
              invocation -> {
                Errors errors = (Errors) invocation.getArguments()[1];
                errors.rejectValue(
                    "notificationToDate",
                    "validation.date.range-exceeds-three-years.error-text",
                    "Your date range is invalid.");
                return null;
              })
          .when(notificationSearchValidator)
          .validate(any(), any());

      assertThat(mockMvc.perform(post("/notifications/search").flashAttrs(flashMap)))
          .hasForwardedUrl("notifications/actions-and-notifications-search")
          .model()
          .hasErrors()
          .containsEntry("notificationSearchCriteria", criteria);
    }

    @Test
    @DisplayName("Should redirect to search results")
    void shouldRedirectToSearchResults() throws Exception {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      assertThat(mockMvc.perform(post("/notifications/search").flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/search-results?page=0&refresh=true");
    }
  }

  @Nested
  @DisplayName("GET: /notifications/search-options/prefetch")
  class PrefetchNotificationSearchOptionsTests {

    @Test
    @DisplayName("Should warm options for the session provider without binding request parameters")
    void shouldWarmOptionsForSessionProviderWithoutBindingRequestParameters() {
      stubSearchOptions(
          Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), true);
      Integer providerId = userDetails.getProvider().getId();

      assertThat(
              mockMvc.perform(
                  get("/notifications/search-options/prefetch")
                      .sessionAttr("user", userDetails)
                      .flashAttr("user", userDetails)
                      .param("provider.id", "999999")))
          .hasStatus(204);

      assertThat(userDetails.getProvider().getId()).isEqualTo(providerId);
      verify(notificationSearchOptionsCache).get(providerId);
    }
  }

  @Nested
  @DisplayName("GET: /notifications/case-search")
  class GetNotificationCaseSearchTests {

    @Test
    @DisplayName("Should redirect to search results with notifications")
    void shouldRedirectToSearchResultsWithNotifications() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      Notifications notificationsMock = getNotificationsMock();

      when(notificationSearchValidator.supports(any())).thenReturn(true);
      ApplicationDetail ebsCase = buildFullApplicationDetail();
      stubProviderUsers(ebsCase, new BaseUser().loginId("SOMEONE.ELSE@TEST.COM"));
      assertThat(
              mockMvc.perform(
                  get("/notifications/case-search")
                      .sessionAttr(CASE, ebsCase)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/search-results?page=0&refresh=true")
          .debug();
      assertThat(criteria.isOriginatesFromCase()).isTrue();
      assertThat(criteria.getCaseReference()).isEqualTo(ebsCase.getCaseReferenceNumber());
    }

    @Test
    @DisplayName("Should discard filters from an earlier search in the session")
    void shouldDiscardFiltersFromEarlierSearch() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      criteria.setClientSurname("Stale");
      criteria.setProviderCaseReference("STALE-REF");
      criteria.setFeeEarnerId(99);
      criteria.setNotificationFromDate("01/01/2024");

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      when(notificationSearchValidator.supports(any())).thenReturn(true);
      ApplicationDetail ebsCase = caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe");
      stubProviderUsers(ebsCase, new BaseUser().loginId("JANE.DOE@EXAMPLE.COM"));

      assertThat(
              mockMvc.perform(
                  get("/notifications/case-search")
                      .sessionAttr(CASE, ebsCase)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection();

      assertThat(criteria.getClientSurname()).isEmpty();
      assertThat(criteria.getProviderCaseReference()).isEmpty();
      assertThat(criteria.getFeeEarnerId()).isNull();
      assertThat(criteria.getNotificationFromDate()).isEmpty();
      assertThat(criteria.getNotificationToDate()).isEmpty();
    }

    @Test
    @DisplayName("Should include the case's closed notifications")
    void shouldIncludeClosedNotifications() {
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe"),
              new BaseUser().loginId("JANE.DOE@EXAMPLE.COM"));

      assertThat(criteria.isIncludeClosed()).isTrue();
    }

    @Test
    @DisplayName("Should not filter the case's notifications by type")
    void shouldNotFilterByNotificationType() {
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe"),
              new BaseUser().loginId("JANE.DOE@EXAMPLE.COM"));

      assertThat(criteria.getNotificationType()).isEmpty();
    }

    @Test
    @DisplayName("Should default assigned to filter to the primary contact's login ID")
    void shouldDefaultAssignedToFilterToPrimaryContactLoginId() {
      BaseUser providerUser = new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Jane Doe");
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe"), providerUser);

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JANE.DOE@EXAMPLE.COM");
      assertThat(criteria.getPrimaryContactName()).isEqualTo("Jane Doe");
      verify(userService)
          .getUserByProviderAndLoginId(userDetails.getProvider().getId(), "JANE.DOE@EXAMPLE.COM");
      verify(userService, never()).getUsers(userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should fall back to the login ID for display when the contact has no username")
    void shouldFallBackToLoginIdForDisplayWhenNoUsername() {
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe"),
              new BaseUser().loginId("JANE.DOE@EXAMPLE.COM"));

      assertThat(criteria.getPrimaryContactName()).isEqualTo("JANE.DOE@EXAMPLE.COM");
    }

    @Test
    @DisplayName("Should resolve the primary contact when the case only records their username")
    void shouldResolvePrimaryContactFromUsernameOnly() {
      // EBS may populate only the username against the case, leaving the login ID blank
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact(null, "JANE.DOE@EXAMPLE.COM"),
              new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Jane Doe"));

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JANE.DOE@EXAMPLE.COM");
    }

    @Test
    @DisplayName("Should resolve the primary contact's login ID by matching on username")
    void shouldResolvePrimaryContactLoginIdByUsername() {
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact(null, "JANE.DOE@EXAMPLE.COM"),
              new BaseUser().loginId("JDOE").username("JANE.DOE@EXAMPLE.COM"));

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JDOE");
      assertThat(criteria.getPrimaryContactName()).isEqualTo("JANE.DOE@EXAMPLE.COM");
    }

    @Test
    @DisplayName("Should search all assignees when the primary contact is not a provider user")
    void shouldSearchAllAssigneesWhenPrimaryContactNotAProviderUser() {
      NotificationSearchCriteria criteria =
          performCaseSearch(
              caseWithPrimaryContact("5", "Provider Contact"),
              new BaseUser().loginId("SOMEONE.ELSE@TEST.COM").username("Someone Else"));

      assertThat(criteria.getAssignedToUserId()).isEmpty();
      assertThat(criteria.getPrimaryContactName()).isEmpty();
    }

    @Test
    @DisplayName("Should fall back to all provider users when the targeted lookup fails")
    void shouldFallBackToAllProviderUsersWhenTargetedLookupFails() {
      ApplicationDetail ebsCase = caseWithPrimaryContact("JANE.DOE@EXAMPLE.COM", "Jane Doe");
      BaseUser providerUser = new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Jane Doe");
      when(userService.getUserByProviderAndLoginId(
              userDetails.getProvider().getId(), "JANE.DOE@EXAMPLE.COM"))
          .thenReturn(Mono.error(new RuntimeException("Unavailable")));
      when(userService.getUsers(userDetails.getProvider().getId()))
          .thenReturn(Mono.just(new UserDetails().addContentItem(providerUser)));

      NotificationSearchCriteria criteria = performCaseSearchWithoutStubbing(ebsCase);

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JANE.DOE@EXAMPLE.COM");
      verify(userService).getUsers(userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should use the full user list when exact login lookup misses on casing")
    void shouldUseFullUserListWhenExactLoginLookupMissesOnCasing() {
      String caseLoginId = "jane.doe@example.com";
      ApplicationDetail ebsCase = caseWithPrimaryContact(caseLoginId, "Jane Doe");
      BaseUser providerUser = new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Jane Doe");
      when(userService.getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId))
          .thenReturn(Mono.just(new UserDetails()));
      when(userService.getUsers(userDetails.getProvider().getId()))
          .thenReturn(Mono.just(new UserDetails().addContentItem(providerUser)));

      NotificationSearchCriteria criteria = performCaseSearchWithoutStubbing(ebsCase);

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JANE.DOE@EXAMPLE.COM");
      verify(userService)
          .getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId);
      verify(userService).getUsers(userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should fall back when targeted user has a differently cased login ID")
    void shouldFallBackWhenTargetedUserLoginIdDiffersByCase() {
      String caseLoginId = "jane.doe@example.com";
      ApplicationDetail ebsCase = caseWithPrimaryContact(caseLoginId, "Jane Doe");
      BaseUser targetedUser =
          new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Incorrect targeted user");
      BaseUser fallbackUser = new BaseUser().loginId("JANE.DOE@EXAMPLE.COM").username("Jane Doe");
      when(userService.getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId))
          .thenReturn(Mono.just(new UserDetails().addContentItem(targetedUser)));
      when(userService.getUsers(userDetails.getProvider().getId()))
          .thenReturn(Mono.just(new UserDetails().addContentItem(fallbackUser)));

      NotificationSearchCriteria criteria = performCaseSearchWithoutStubbing(ebsCase);

      assertThat(criteria.getAssignedToUserId()).isEqualTo("JANE.DOE@EXAMPLE.COM");
      assertThat(criteria.getPrimaryContactName()).isEqualTo("Jane Doe");
      verify(userService)
          .getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId);
      verify(userService).getUsers(userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should fall back when targeted user has an unrelated login ID")
    void shouldFallBackWhenTargetedUserLoginIdIsUnrelated() {
      String caseLoginId = "jane.doe@example.com";
      ApplicationDetail ebsCase = caseWithPrimaryContact(caseLoginId, "Jane Doe");
      BaseUser targetedUser =
          new BaseUser().loginId("someone.else@example.com").username("Jane Doe");
      BaseUser fallbackUser = new BaseUser().loginId(caseLoginId).username("Actual Jane");
      when(userService.getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId))
          .thenReturn(Mono.just(new UserDetails().addContentItem(targetedUser)));
      when(userService.getUsers(userDetails.getProvider().getId()))
          .thenReturn(Mono.just(new UserDetails().addContentItem(fallbackUser)));

      NotificationSearchCriteria criteria = performCaseSearchWithoutStubbing(ebsCase);

      assertThat(criteria.getAssignedToUserId()).isEqualTo(caseLoginId);
      assertThat(criteria.getPrimaryContactName()).isEqualTo("Actual Jane");
      verify(userService)
          .getUserByProviderAndLoginId(userDetails.getProvider().getId(), caseLoginId);
      verify(userService).getUsers(userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should search all assignees when the case has no primary contact")
    void shouldSearchAllAssigneesWhenCaseHasNoPrimaryContact() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      when(notificationSearchValidator.supports(any())).thenReturn(true);

      ApplicationDetail ebsCase = buildFullApplicationDetail();
      ebsCase.getProviderDetails().setProviderContact(null);

      assertThat(
              mockMvc.perform(
                  get("/notifications/case-search")
                      .sessionAttr(CASE, ebsCase)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection();

      assertThat(criteria.getAssignedToUserId()).isEmpty();
      assertThat(criteria.getPrimaryContactName()).isEmpty();
      verify(userService, never()).getUsers(any());
    }

    private ApplicationDetail caseWithPrimaryContact(String loginId, String username) {
      ApplicationDetail ebsCase = buildFullApplicationDetail();
      ebsCase
          .getProviderDetails()
          .setProviderContact(new StringDisplayValue().id(loginId).displayValue(username));
      return ebsCase;
    }

    private NotificationSearchCriteria performCaseSearch(
        ApplicationDetail ebsCase, BaseUser... providerUsers) {
      stubProviderUsers(ebsCase, providerUsers);
      return performCaseSearchWithoutStubbing(ebsCase);
    }

    private NotificationSearchCriteria performCaseSearchWithoutStubbing(ApplicationDetail ebsCase) {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);

      when(notificationSearchValidator.supports(any())).thenReturn(true);

      assertThat(
              mockMvc.perform(
                  get("/notifications/case-search")
                      .sessionAttr(CASE, ebsCase)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection();

      return criteria;
    }

    private void stubProviderUsers(ApplicationDetail ebsCase, BaseUser... providerUsers) {
      UserDetails users = new UserDetails();
      for (BaseUser providerUser : providerUsers) {
        users.addContentItem(providerUser);
      }

      String loginId = ebsCase.getProviderDetails().getProviderContact().getId();
      if (StringUtils.hasText(loginId)) {
        UserDetails targetedUsers = new UserDetails();
        for (BaseUser providerUser : providerUsers) {
          if (loginId.equalsIgnoreCase(providerUser.getLoginId())) {
            targetedUsers.addContentItem(providerUser);
          }
        }
        when(userService.getUserByProviderAndLoginId(userDetails.getProvider().getId(), loginId))
            .thenReturn(Mono.just(targetedUsers));
        if (targetedUsers.getContent().isEmpty()) {
          when(userService.getUsers(userDetails.getProvider().getId()))
              .thenReturn(Mono.just(users));
        }
      } else {
        when(userService.getUsers(userDetails.getProvider().getId())).thenReturn(Mono.just(users));
      }
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}")
  class GetNotification {

    @BeforeEach
    void setUp() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
    }

    @Test
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult() throws Exception {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notification notification = buildNotification();
      Notifications notificationsMock = getNotificationsMock();

      when(notificationService.getNotification(
              "234", userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notification));

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);

      assertThat(mockMvc.perform(get("/notifications/234").flashAttrs(flashMap)))
          .hasViewName("notifications/notification")
          .hasStatusOk()
          .model()
          .containsEntry("notification", notification);
      oldmockMvc
          .perform(get("/notifications/234").flashAttrs(flashMap))
          .andDo(print())
          .andExpect(status().isOk())
          .andExpect(model().attributeExists("notification"));
    }

    @Test
    @DisplayName("Should throw exception when notification not found")
    void shouldThrowExceptionWhenNotificationNotFound() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);
      when(notificationService.getNotification(
              "123", userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.empty());
      Exception exception =
          assertThrows(
              Exception.class,
              () -> oldmockMvc.perform(get("/notifications/123").flashAttrs(flashMap)));
      assertInstanceOf(CaabApplicationException.class, exception.getCause());
      assertEquals("Notification with id 123 not found", exception.getCause().getMessage());

      assertThat(mockMvc.perform(get("/notifications/123").flashAttrs(flashMap)))
          .failure()
          .isInstanceOf(CaabApplicationException.class)
          .hasMessage("Notification with id 123 not found");
    }

    @Test
    @DisplayName("Should populate document URLs")
    void shouldPopulateDocumentUrls() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Notification notification = buildNotification();
      when(notificationService.getNotification(
              "234", userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notification));
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);

      List<Document> documents = buildAttachedDocuments();

      when(notificationService.getDocumentLinks(documents)).thenReturn(Map.of("567", "doc-url"));

      assertThat(mockMvc.perform(get("/notifications/234").flashAttrs(flashMap)))
          .hasStatusOk()
          .model()
          .hasEntrySatisfying("documentLinks", matching(hasEntry("567", "doc-url")))
          .containsKey("notification");
    }

    @Test
    @DisplayName("Should sort attached documents by ID then text")
    void shouldSortAttachedDocuments() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();

      // Create documents in unsorted order
      Document doc1 = new Document().documentId("100").text("Z description");
      Document doc2 = new Document().documentId("50").text("A description");
      Document doc3 = new Document().documentId(null).text("M description");
      Document doc4 = new Document().documentId(null).text("B description");

      List<Document> attachedDocuments = new ArrayList<>(List.of(doc1, doc2, doc3, doc4));
      Notification notification =
          new Notification()
              .user(new UserDetail().loginId("user1").userType("user1"))
              .notificationId("234")
              .attachedDocuments(attachedDocuments);

      when(notificationService.getNotification(
              "234", userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notification));

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);

      // We expect order:
      // doc2 (ID 50)
      // doc1 (ID 100)
      // doc4 (ID null, text B)
      // doc3 (ID null, text M)

      assertThat(mockMvc.perform(get("/notifications/234").flashAttrs(flashMap)))
          .hasStatusOk()
          .model()
          .extracting(m -> m.get("notification"), as(type(Notification.class)))
          .extracting(Notification::getAttachedDocuments)
          .asInstanceOf(InstanceOfAssertFactories.LIST)
          .containsExactly(doc2, doc1, doc4, doc3);
    }
  }

  @Nested
  @DisplayName("GET: /notifications")
  class GetNotificationsTests {

    @BeforeEach
    void setUp() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
    }

    @Test
    @DisplayName("Should return expected result")
    void testReturnToNotifications_Data_RedirectsToResultsPage() throws Exception {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("notificationSearchCriteria", criteria);
      assertThat(
              mockMvc.perform(
                  get("/notifications")
                      .sessionAttr(NOTIFICATIONS_SEARCH_RESULTS, notificationsMock)
                      .sessionAttr("user", userDetails)
                      .flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/actions-and-notifications");
    }

    @Test
    @DisplayName("Should redirect to results page when no data")
    void testReturnToNotifications_noData_redirectsToResultsPage() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("notificationSearchCriteria", criteria);
      assertThat(
              mockMvc.perform(
                  get("/notifications").sessionAttr("user", userDetails).flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/search?notification_type=all");
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/attachments/{attachment-id}/retrieve")
  class GetRetrieveAttachmentTests {

    @Test
    @DisplayName("Should redirect to notification page")
    void shouldRedirectToNotificationPage() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);
      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/567/retrieve")
                      .sessionAttr("user", userDetails)
                      .header(HttpHeaders.REFERER, "/notifications/234")
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234");
    }

    @Test
    @DisplayName("Should redirect to provide document or evidence page")
    void shouldRedirectToProvideDocumentOrEvidencePage() {
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);
      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/567/retrieve")
                      .sessionAttr("user", userDetails)
                      .header(
                          HttpHeaders.REFERER, "/notifications/234/provide-documents-or-evidence")
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/attachments/{attachment-id}/remove")
  class RemoveAttachmentTests {

    @Test
    @DisplayName("Should redirect to provide documents or evidence page")
    void shouldRedirectToProvideDocumentOrEvidencePage() {

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);

      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/567/remove")
                      .sessionAttr("user", userDetails)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");

      verify(notificationService)
          .removeDraftNotificationAttachment(
              "234", 567, userDetails.getLoginId(), userDetails.getProvider().getId());
    }
  }

  @Nested
  @DisplayName("GET: /notifications/234/attachments/567/retrieveDraft")
  class GetRetrieveDraftTests {

    @Test
    @DisplayName("Should redirect to provide documents or evidence page")
    void shouldRedirectToProvideDocumentOrEvidencePage() {
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(
              Mono.just(
                  new NotificationAttachmentDetails()
                      .content(List.of(new BaseNotificationAttachmentDetail().id(567)))));
      NotificationSearchCriteria criteria = buildNotificationSearchCritieria();
      Notifications notificationsMock = getNotificationsMock();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("notificationSearchCriteria", criteria);
      flashMap.put("notificationsSearchResults", notificationsMock);
      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/567/retrieveDraft")
                      .sessionAttr("user", userDetails)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");
    }

    @Test
    void anotherFirmsDraftIsNotLoadedIntoTheDocumentCache() {
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(new NotificationAttachmentDetails().content(List.of())));

      assertThrows(
          CaabApplicationException.class,
          () ->
              actionsAndNotificationsController.retrieveDraftNotificationAttachment(
                  userDetails, "234", 567));

      verify(notificationService, never()).retrieveDraftNotificationAttachment(any(), any(), any());
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/attachments/{attachment-id}/edit")
  class GetEditAttachmentTests {

    @Test
    @DisplayName("Should redirect to upload page")
    void shouldRedirectToUploadPage() throws Exception {
      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/567/edit").flashAttr("user", userDetails)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/attachments/upload?attachmentId=567");
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/attachments/upload")
  class GetUploadAttachmentTests {

    @Test
    void mvcSizeFailureRedirectsBackToSavedDraft() throws Exception {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setDocumentId(567);
      form.setSendBy(SendBy.ELECTRONIC);
      NotificationAttachmentDetails drafts = new NotificationAttachmentDetails();
      BaseNotificationAttachmentDetail scopedDraft = new BaseNotificationAttachmentDetail();
      scopedDraft.setId(567);
      drafts.setContent(List.of(scopedDraft));
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(drafts));
      doThrow(new MaxUploadSizeExceededException(8 * 1024 * 1024))
          .when(notificationAttachmentUploadValidator)
          .validate(any(), any());

      MvcResult failed =
          oldmockMvc
              .perform(
                  post("/notifications/234/attachments/upload")
                      .queryParam("sendBy", "ELECTRONIC")
                      .queryParam("attachmentId", "567")
                      .sessionAttr("notification", buildNotification())
                      .flashAttr("user", userDetails)
                      .flashAttr("attachmentUploadFormData", form))
              .andExpect(status().is3xxRedirection())
              .andReturn();
      String redirect = failed.getResponse().getRedirectedUrl();
      assertTrue(
          redirect.matches(
              "/notifications/234/attachments/upload\\?sendBy=ELECTRONIC"
                  + "&attachmentId=567&uploadSizeErrorToken=[0-9a-f-]{36}"));
      URI uri = URI.create(redirect);
      MockHttpServletRequest redirectedRequest = new MockHttpServletRequest("GET", uri.getPath());
      redirectedRequest.setQueryString(uri.getRawQuery());
      redirectedRequest.setSession((MockHttpSession) failed.getRequest().getSession());
      assertTrue(
          new SessionFlashMapManager()
              .retrieveAndUpdate(redirectedRequest, new MockHttpServletResponse())
              .containsValue(Boolean.TRUE));
    }

    @Test
    void reloadsDraftAfterOversizedReplacementAndUpdatesOnRetry() throws Exception {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
      NotificationAttachmentDetail draft = new NotificationAttachmentDetail();
      draft.setId(567);
      draft.setSendBy("E");
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setDocumentId(567);
      form.setSendBy(SendBy.ELECTRONIC);
      form.setDocumentDescription("Saved description");
      NotificationAttachmentDetail updated = new NotificationAttachmentDetail();
      updated.setId(567);

      NotificationAttachmentDetails drafts = new NotificationAttachmentDetails();
      BaseNotificationAttachmentDetail scopedDraft = new BaseNotificationAttachmentDetail();
      scopedDraft.setId(567);
      drafts.setContent(List.of(scopedDraft));
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(drafts));
      when(notificationService.getDraftNotificationAttachment(567)).thenReturn(Mono.just(draft));
      when(notificationAttachmentMapper.toNotificationAttachmentUploadFormData(draft))
          .thenReturn(form);
      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(new CommonLookupDetail()));
      when(notificationAttachmentMapper.toNotificationAttachmentDetail(form)).thenReturn(updated);

      MockHttpSession session = new MockHttpSession();
      session.setAttribute("notification", buildNotification());
      session.setAttribute("user", userDetails);
      MockHttpServletRequest oversizedPost =
          new MockHttpServletRequest("POST", "/civil/notifications/234/attachments/upload");
      oversizedPost.setContextPath("/civil");
      oversizedPost.setQueryString("sendBy=ELECTRONIC&attachmentId=567");
      oversizedPost.setSession(session);
      MockHttpServletResponse oversizedResponse = new MockHttpServletResponse();
      new UploadSizeErrorFilter(
              org.mockito.Mockito.mock(uk.gov.laa.ccms.caab.security.SecurityEventLogger.class))
          .doFilter(
              oversizedPost,
              oversizedResponse,
              (request, response) -> {
                throw new InvalidParameterException(
                    new FileSizeLimitExceededException("too large", 8_388_609, 8_388_608));
              });
      assertTrue(
          oversizedResponse
              .getRedirectedUrl()
              .matches(
                  "/civil/notifications/234/attachments/upload\\?sendBy=ELECTRONIC"
                      + "&attachmentId=567&uploadSizeErrorToken=[0-9a-f-]{36}"));
      String token =
          UriComponentsBuilder.fromUriString(oversizedResponse.getRedirectedUrl())
              .build()
              .getQueryParams()
              .getFirst("uploadSizeErrorToken");
      MockMvc uploadMvc =
          standaloneSetup(actionsAndNotificationsController)
              .setControllerAdvice(new SessionUserAdvice())
              .addInterceptors(
                  new UploadSizeErrorInterceptor(
                      new ProviderRequestDocumentUploadValidator(
                          List.of("pdf"), "8MB", List.of("application/pdf"))))
              .build();

      MvcResult result =
          uploadMvc
              .perform(
                  get("/civil/notifications/234/attachments/upload")
                      .contextPath("/civil")
                      .queryParam("sendBy", "ELECTRONIC")
                      .queryParam("attachmentId", "567")
                      .queryParam("uploadSizeErrorToken", token)
                      .session(session)
                      .flashAttr("user", userDetails))
              .andReturn();

      ModelAndView view = result.getModelAndView();
      NotificationAttachmentUploadFormData reloaded =
          (NotificationAttachmentUploadFormData) view.getModel().get("attachmentUploadFormData");
      BindingResult errors =
          (BindingResult)
              view.getModel().get(BindingResult.MODEL_KEY_PREFIX + "attachmentUploadFormData");
      assertEquals(567, reloaded.getDocumentId());
      assertEquals("Saved description", reloaded.getDocumentDescription());
      assertEquals("validation.error.maxFileSize", errors.getFieldError("file").getCode());
      assertEquals("notifications/upload-notification-attachment", view.getViewName());

      MvcResult refreshed =
          uploadMvc
              .perform(
                  get("/civil/notifications/234/attachments/upload")
                      .contextPath("/civil")
                      .queryParam("attachmentId", "567")
                      .session(session)
                      .flashAttr("user", userDetails))
              .andReturn();
      assertEquals(
          567,
          ((NotificationAttachmentUploadFormData)
                  refreshed.getModelAndView().getModel().get("attachmentUploadFormData"))
              .getDocumentId());
      assertFalse(
          ((BindingResult)
                  refreshed
                      .getModelAndView()
                      .getModel()
                      .get(BindingResult.MODEL_KEY_PREFIX + "attachmentUploadFormData"))
              .hasErrors());

      uploadMvc
          .perform(
              post("/civil/notifications/234/attachments/upload")
                  .contextPath("/civil")
                  .queryParam("sendBy", "ELECTRONIC")
                  .queryParam("attachmentId", "567")
                  .session(session)
                  .flashAttr("user", userDetails)
                  .flashAttr("attachmentUploadFormData", reloaded))
          .andExpect(status().is3xxRedirection());
      verify(notificationService)
          .updateDraftNotificationAttachment(updated, userDetails.getLoginId());
      verify(notificationService, never()).addDraftNotificationAttachment(any(), any());
    }

    @ControllerAdvice
    static class SessionUserAdvice {
      @ModelAttribute
      public void populateUser(Model model, HttpSession session) {
        model.addAttribute("user", session.getAttribute("user"));
      }
    }

    @Test
    void rejectsDraftOutsideCurrentNotification() {
      NotificationAttachmentDetails drafts = new NotificationAttachmentDetails();
      drafts.setContent(List.of());
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(drafts));
      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      assertThrows(
          CaabApplicationException.class,
          () ->
              actionsAndNotificationsController.uploadNotificationAttachment(
                  userDetails,
                  buildNotification(),
                  "234",
                  SendBy.ELECTRONIC,
                  567,
                  new NotificationAttachmentUploadFormData(),
                  new ExtendedModelMap()));
      verify(notificationService, never()).getDraftNotificationAttachment(567);
    }

    @Test
    void rejectsMissingDraftInsteadOfShowingNewUploadForm() {
      NotificationAttachmentDetails drafts = new NotificationAttachmentDetails();
      BaseNotificationAttachmentDetail scopedDraft = new BaseNotificationAttachmentDetail();
      scopedDraft.setId(567);
      drafts.setContent(List.of(scopedDraft));
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(drafts));
      when(notificationService.getDraftNotificationAttachment(567)).thenReturn(Mono.empty());
      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(new CommonLookupDetail()));

      assertThrows(
          CaabApplicationException.class,
          () ->
              actionsAndNotificationsController.uploadNotificationAttachment(
                  userDetails,
                  buildNotification(),
                  "234",
                  SendBy.ELECTRONIC,
                  567,
                  new NotificationAttachmentUploadFormData(),
                  new ExtendedModelMap()));
    }

    @Test
    void oversizedNotificationAttachmentRedirectsWithoutLosingDraftId() throws Exception {
      MockHttpServletRequest request =
          new MockHttpServletRequest("POST", "/civil/notifications/234/attachments/upload");
      request.setContextPath("/civil");
      request.setQueryString("sendBy=ELECTRONIC&attachmentId=567");
      MockHttpServletResponse response =
          new MockHttpServletResponse() {
            @Override
            public String encodeRedirectURL(String url) {
              return url + ";jsessionid=synthetic";
            }
          };

      actionsAndNotificationsController.handleAttachmentTooLarge(request, response);

      assertTrue(
          response
              .getRedirectedUrl()
              .matches(
                  "/civil/notifications/234/attachments/upload\\?sendBy=ELECTRONIC"
                      + "&attachmentId=567&uploadSizeErrorToken=[0-9a-f-]{36}"));
    }

    @Test
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);

      CommonLookupValueDetail documentType =
          new CommonLookupValueDetail()
              .type(COMMON_VALUE_DOCUMENT_TYPES)
              .code("TST_DOC")
              .description("Test Document");

      CommonLookupDetail documentTypes = new CommonLookupDetail();
      documentTypes.addContentItem(documentType);

      List<String> validExtensions = List.of("ext");
      String maxFileSize = "8MB";

      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(documentTypes));
      when(notificationAttachmentUploadValidator.getValidExtensions()).thenReturn(validExtensions);
      when(notificationAttachmentUploadValidator.getMaxFileSize()).thenReturn(maxFileSize);

      Notification notification = buildNotification();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);

      assertThat(
              mockMvc.perform(
                  get("/notifications/234/attachments/upload")
                      .sessionAttr("notification", notification)
                      .queryParam("sendBy", "ELECTRONIC")
                      .flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/upload-notification-attachment")
          .model()
          .containsEntry("documentTypes", documentTypes.getContent())
          .containsEntry("validExtensions", validExtensions.getFirst())
          .containsEntry("maxFileSize", maxFileSize);
    }
  }

  @Nested
  @DisplayName("POST: /notifications/{notification-id}/attachments/upload")
  class PostUploadAttachmentTests {

    @Test
    @DisplayName("Should retrieve draft notification and redirect to provide documents page")
    void shouldRetrieveDraftNotificationAndRedirectToProvideDocumentsPge() throws Exception {

      NotificationAttachmentUploadFormData attachmentUploadFormData =
          new NotificationAttachmentUploadFormData();
      attachmentUploadFormData.setSendBy(SendBy.POSTAL);

      NotificationAttachmentDetail notificationAttachment = new NotificationAttachmentDetail();
      notificationAttachment.setSendBy("P");
      notificationAttachment.setProviderId("999");
      notificationAttachment.setNotificationReference("other-notification");

      BaseNotificationAttachmentDetail baseNotificationAttachment =
          new BaseNotificationAttachmentDetail();
      baseNotificationAttachment.setSendBy("P");

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(List.of(baseNotificationAttachment));

      when(notificationAttachmentMapper.toNotificationAttachmentDetail(attachmentUploadFormData))
          .thenReturn(notificationAttachment);
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));

      Notification notification = buildNotification();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("attachmentUploadFormData", attachmentUploadFormData);

      assertThat(
              mockMvc.perform(
                  post("/notifications/234/attachments/upload")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");

      verify(notificationService)
          .addDraftNotificationAttachment(notificationAttachment, userDetails.getLoginId());
      assertEquals("123", notificationAttachment.getProviderId());
      assertEquals("234", notificationAttachment.getNotificationReference());
    }

    @Test
    @DisplayName(
        "Should redirect back to provide documents or evidence page when edit post " + "attachment")
    void shouldRedirectToProviderDocumentsPageWhenEditPostAttachment() throws Exception {

      NotificationAttachmentUploadFormData attachmentUploadFormData =
          new NotificationAttachmentUploadFormData();
      attachmentUploadFormData.setSendBy(SendBy.POSTAL);
      attachmentUploadFormData.setDocumentId(123);
      attachmentUploadFormData.setProviderId(999);
      attachmentUploadFormData.setNotificationReference("other-notification");
      attachmentUploadFormData.setNumber(99L);
      attachmentUploadFormData.setStatus("tampered");

      NotificationAttachmentDetail notificationAttachment = new NotificationAttachmentDetail();
      notificationAttachment.setId(123);
      notificationAttachment.setSendBy("P");
      notificationAttachment.setProviderId("999");
      notificationAttachment.setNotificationReference("other-notification");
      notificationAttachment.setNumber(99L);
      notificationAttachment.setStatus("tampered");

      BaseNotificationAttachmentDetail baseNotificationAttachment =
          new BaseNotificationAttachmentDetail();
      baseNotificationAttachment.setId(123);
      baseNotificationAttachment.setSendBy("P");
      baseNotificationAttachment.setNumber(7L);
      baseNotificationAttachment.setStatus("Ready to Submit");

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(List.of(baseNotificationAttachment));

      when(notificationAttachmentMapper.toNotificationAttachmentDetail(attachmentUploadFormData))
          .thenReturn(notificationAttachment);
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));

      Notification notification = buildNotification();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("attachmentUploadFormData", attachmentUploadFormData);

      assertThat(
              mockMvc.perform(
                  post("/notifications/234/attachments/upload")
                      .queryParam("attachmentId", "123")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");

      verify(notificationService)
          .updateDraftNotificationAttachment(notificationAttachment, userDetails.getLoginId());
      assertEquals("123", notificationAttachment.getProviderId());
      assertEquals("234", notificationAttachment.getNotificationReference());
      assertEquals(7L, notificationAttachment.getNumber());
      assertEquals("Ready to Submit", notificationAttachment.getStatus());
    }

    @Test
    void rejectsMismatchedDraftIdsBeforeUpdating() {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setSendBy(SendBy.POSTAL);
      form.setDocumentId(123);

      assertThrows(CaabApplicationException.class, () -> submitDraft(form, 456));

      verify(notificationService, never()).getDraftNotificationAttachments(any(), any());
      verify(notificationService, never()).updateDraftNotificationAttachment(any(), any());
      verify(notificationService, never()).addDraftNotificationAttachment(any(), any());
      verify(avScanResultHandler, never()).isScanRejected(any(), any(), any());
    }

    @Test
    void rejectsDraftIdMissingFromUrl() {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setSendBy(SendBy.POSTAL);
      form.setDocumentId(123);

      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setParameter("attachmentId", "123");
      assertThrows(CaabApplicationException.class, () -> submitDraft(form, request));

      verify(notificationService, never()).updateDraftNotificationAttachment(any(), any());
      verify(notificationService, never()).addDraftNotificationAttachment(any(), any());
    }

    @Test
    void rejectsDraftIdMissingFromForm() {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setSendBy(SendBy.POSTAL);

      assertThrows(CaabApplicationException.class, () -> submitDraft(form, 123));

      verify(notificationService, never()).updateDraftNotificationAttachment(any(), any());
      verify(notificationService, never()).addDraftNotificationAttachment(any(), any());
    }

    @Test
    void rejectsDraftOutsideCurrentNotification() {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setSendBy(SendBy.POSTAL);
      form.setDocumentId(123);
      NotificationAttachmentDetails scopedDrafts = new NotificationAttachmentDetails();
      BaseNotificationAttachmentDetail otherDraft = new BaseNotificationAttachmentDetail();
      otherDraft.setId(456);
      scopedDrafts.setContent(List.of(otherDraft));
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(scopedDrafts));

      assertThrows(CaabApplicationException.class, () -> submitDraft(form, 123));

      verify(notificationService, never()).updateDraftNotificationAttachment(any(), any());
      verify(notificationService, never()).addDraftNotificationAttachment(any(), any());
      verify(avScanResultHandler, never()).isScanRejected(any(), any(), any());
    }

    @Test
    void rejectsAmbiguousQueryIds() {
      NotificationAttachmentUploadFormData form = new NotificationAttachmentUploadFormData();
      form.setSendBy(SendBy.POSTAL);
      form.setDocumentId(123);
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setQueryString("attachmentId=123&attachmentId=456");

      assertThrows(CaabApplicationException.class, () -> submitDraft(form, request));

      verify(notificationService, never()).updateDraftNotificationAttachment(any(), any());
    }

    private void submitDraft(NotificationAttachmentUploadFormData form, Integer attachmentId) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      if (attachmentId != null) {
        request.setQueryString("attachmentId=" + attachmentId);
      }
      submitDraft(form, request);
    }

    private void submitDraft(
        NotificationAttachmentUploadFormData form, MockHttpServletRequest request) {
      actionsAndNotificationsController.uploadNotificationAttachment(
          userDetails,
          buildNotification(),
          "234",
          request,
          form,
          new BeanPropertyBindingResult(form, "attachmentUploadFormData"),
          new ExtendedModelMap());
    }

    @Test
    @DisplayName("Should upload and perform virus scan then redirect to provide documents page")
    void shouldUploadAndPerformVirusScanThenRedirectToProvideDocumentsPage() throws Exception {

      String filename = "filename";
      byte[] content = "content".getBytes();

      MockMultipartFile file = new MockMultipartFile("name", filename, null, content);

      NotificationAttachmentUploadFormData attachmentUploadFormData =
          new NotificationAttachmentUploadFormData();
      attachmentUploadFormData.setSendBy(SendBy.ELECTRONIC);
      attachmentUploadFormData.setFile(file);
      attachmentUploadFormData.setSanitisedFileName(filename);

      NotificationAttachmentDetail notificationAttachment = new NotificationAttachmentDetail();
      notificationAttachment.setSendBy("E");

      BaseNotificationAttachmentDetail baseNotificationAttachment =
          new BaseNotificationAttachmentDetail();
      baseNotificationAttachment.setSendBy("E");

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(List.of(baseNotificationAttachment));

      when(notificationAttachmentMapper.toNotificationAttachmentDetail(attachmentUploadFormData))
          .thenReturn(notificationAttachment);
      when(notificationService.getDraftNotificationAttachments(
              "234", userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));
      when(avScanResultHandler.isScanRejected(any(), any(), any())).thenReturn(false);

      Notification notification = buildNotification();
      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      flashMap.put("attachmentUploadFormData", attachmentUploadFormData);

      assertThat(
              mockMvc.perform(
                  post("/notifications/234/attachments/upload")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");

      verify(avScanResultHandler).isScanRejected(any(), any(), any());
      verify(notificationService)
          .addDraftNotificationAttachment(notificationAttachment, userDetails.getLoginId());
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/provide-documents-or-evidence")
  class GetProvideDocumentsOrEvidencePageTests {

    @BeforeEach
    void setUp() {
      when(notificationSearchValidator.supports(any())).thenReturn(true);
    }

    @Test
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult() {

      Notification notification = buildNotification();

      BaseNotificationAttachmentDetail baseNotificationAttachment =
          new BaseNotificationAttachmentDetail();
      baseNotificationAttachment.setSendBy("E");

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(List.of(baseNotificationAttachment));

      Map<String, String> draftDocumentLinks = Map.of("draft doc 1", "link 1");
      Map<String, String> documentLinks = Map.of("uploaded doc 1", "link 1");

      CommonLookupValueDetail documentType =
          new CommonLookupValueDetail()
              .type(COMMON_VALUE_DOCUMENT_TYPES)
              .code("TST_DOC")
              .description("Test Document");

      CommonLookupDetail documentTypes = new CommonLookupDetail();
      documentTypes.addContentItem(documentType);

      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(documentTypes));

      when(notificationService.getDraftNotificationAttachments(
              notification.getNotificationId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));
      when(notificationService.getDraftDocumentLinks(List.of(baseNotificationAttachment)))
          .thenReturn(draftDocumentLinks);
      when(notificationService.getDocumentLinks(notification.getUploadedDocuments()))
          .thenReturn(documentLinks);
      when(notificationAttachmentMapper.toBaseNotificationAttachmentDetail(
              any(uk.gov.laa.ccms.soa.gateway.model.Document.class), eq("Test Document")))
          .thenReturn(new BaseNotificationAttachmentDetail());

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);

      assertThat(
              mockMvc.perform(
                  get("/notifications/234/provide-documents-or-evidence")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/provide-documents-or-evidence")
          .model()
          .hasEntrySatisfying("notificationAttachments", matching(hasSize(2)))
          .hasEntrySatisfying("documentLinks", matching(hasEntry("draft doc 1", "link 1")))
          .hasEntrySatisfying("documentLinks", matching(hasEntry("uploaded doc 1", "link 1")));

      verify(notificationService)
          .getDraftNotificationAttachments(
              notification.getNotificationId(), userDetails.getProvider().getId());
      verify(notificationService).getDraftDocumentLinks(List.of(baseNotificationAttachment));
      verify(notificationService).getDocumentLinks(notification.getUploadedDocuments());
    }
  }

  @Nested
  @DisplayName("GET: /notifications/{notification-id}/provide-documents-or-evidence")
  class PostProvideDocumentsOrEvidenceTests {

    @Test
    @DisplayName("Should submit draft attachment and redirect to confirm page")
    void shouldSubmitAndRedirectToConfirmedPage() throws Exception {

      Notification notification = buildNotification();

      BaseNotificationAttachmentDetail baseNotificationAttachment =
          new BaseNotificationAttachmentDetail();
      baseNotificationAttachment.setSendBy("E");

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(List.of(baseNotificationAttachment));

      when(notificationService.getDraftNotificationAttachments(
              notification.getNotificationId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);

      assertThat(
              mockMvc.perform(
                  post("/notifications/234/provide-documents-or-evidence")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/application/notification-attachments/confirmed");

      verify(notificationService)
          .submitNotificationAttachments(
              notification.getNotificationId(),
              userDetails.getLoginId(),
              userDetails.getUserType(),
              userDetails.getProvider().getId());
    }

    @Test
    @DisplayName("Should have error when no documents submitted")
    void shouldHaveErrorWhenNoDocumentsSubmitted() {

      Notification notification = buildNotification();

      NotificationAttachmentDetails notificationAttachmentDetails =
          new NotificationAttachmentDetails();
      notificationAttachmentDetails.setContent(Collections.emptyList());

      CommonLookupValueDetail documentType =
          new CommonLookupValueDetail()
              .type(COMMON_VALUE_DOCUMENT_TYPES)
              .code("TST_DOC")
              .description("Test Document");

      CommonLookupDetail documentTypes = new CommonLookupDetail();
      documentTypes.addContentItem(documentType);

      when(notificationSearchValidator.supports(any())).thenReturn(true);

      when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
          .thenReturn(Mono.just(documentTypes));

      when(notificationService.getDraftNotificationAttachments(
              notification.getNotificationId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notificationAttachmentDetails));
      when(notificationAttachmentMapper.toBaseNotificationAttachmentDetail(
              any(uk.gov.laa.ccms.soa.gateway.model.Document.class), eq("Test Document")))
          .thenReturn(new BaseNotificationAttachmentDetail());

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);

      assertThat(
              mockMvc.perform(
                  post("/notifications/234/provide-documents-or-evidence")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasViewName("notifications/provide-documents-or-evidence")
          .model()
          .containsKey("errorMessage");

      verify(notificationService, times(2))
          .getDraftNotificationAttachments(
              notification.getNotificationId(), userDetails.getProvider().getId());
    }
  }

  @Nested
  @DisplayName("POST: /application/notification-attachments/confirmed")
  class PostNotificationAttachmentConfirmTests {

    @Test
    @DisplayName("Should redirect to provide documents page")
    void shouldRedirectToProvideDocumentsPage() {

      Notification notification = buildNotification();

      Map<String, Object> flashMap = new HashMap<>();
      flashMap.put("user", userDetails);
      when(notificationService.getNotification(
              "234", userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notification));

      assertThat(
              mockMvc.perform(
                  post("/application/notification-attachments/confirmed")
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/notifications/234/provide-documents-or-evidence");
    }
  }

  @Nested
  @DisplayName("POST: /notifications/{notification-id}")
  class PostNotificationTests {

    @Test
    @DisplayName("Should return expected view")
    void testSubmitNotificationResponse_success() throws Exception {
      Map<String, Object> flashMap = new HashMap<>();

      NotificationResponseFormData formData = new NotificationResponseFormData();
      formData.setAction("action");
      formData.setMessage("message");

      flashMap.put("user", userDetails);
      flashMap.put("notificationResponseFormData", formData);

      Notification notification = buildNotification();

      String notificationId = "12345";

      when(notificationSearchValidator.supports(any())).thenReturn(true);

      when(notificationService.submitNotificationResponse(
              notificationId,
              formData.getAction(),
              formData.getMessage(),
              userDetails.getLoginId(),
              userDetails.getUserType()))
          .thenReturn(Mono.just(new ClientTransactionResponse()));

      when(notificationService.getNotification(
              notificationId, userDetails.getUserId(), userDetails.getProvider().getId()))
          .thenReturn(Mono.just(notification));

      assertThat(
              mockMvc.perform(
                  post("/notifications/" + notificationId)
                      .sessionAttr("user", userDetails)
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/notification");

      verify(notificationService)
          .submitNotificationResponse(
              notificationId,
              formData.getAction(),
              formData.getMessage(),
              userDetails.getLoginId(),
              userDetails.getUserType());
    }

    @Test
    @DisplayName("Should throw exception")
    void testSubmitNotificationResponse_throwsException_whenSubmitNotificationFails() {
      Map<String, Object> flashMap = new HashMap<>();

      NotificationResponseFormData formData = new NotificationResponseFormData();
      formData.setAction("action");
      formData.setMessage("message");

      flashMap.put("user", userDetails);
      flashMap.put("notificationResponseFormData", formData);

      Notification notification = buildNotification();

      String notificationId = "12345";

      when(notificationService.submitNotificationResponse(
              notificationId,
              formData.getAction(),
              formData.getMessage(),
              userDetails.getLoginId(),
              userDetails.getUserType()))
          .thenReturn(Mono.empty());

      assertThat(
              mockMvc.perform(
                  post("/notifications/" + notificationId)
                      .sessionAttr("user", userDetails)
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .failure()
          .isInstanceOf(CaabApplicationException.class)
          .hasMessage("Failed to submit notification response");
    }

    @Test
    @DisplayName("Should handle validation errors")
    void shouldHandleValidationError() {
      Map<String, Object> flashMap = new HashMap<>();

      NotificationResponseFormData formData = new NotificationResponseFormData();

      flashMap.put("user", userDetails);
      flashMap.put("notificationResponseFormData", formData);

      Notification notification = buildNotification();

      String notificationId = "12345";

      when(notificationSearchValidator.supports(any())).thenReturn(true);

      doAnswer(
              invocation -> {
                Errors errors = (Errors) invocation.getArguments()[1];

                errors.rejectValue(
                    "action", "required.action", "Please complete 'Notification response action'.");
                return null;
              })
          .when(notificationResponseValidator)
          .validate(any(), any());

      assertThat(
              mockMvc.perform(
                  post("/notifications/" + notificationId)
                      .sessionAttr("user", userDetails)
                      .sessionAttr("notification", notification)
                      .flashAttrs(flashMap)))
          .hasStatusOk()
          .hasViewName("notifications/notification")
          .model()
          .hasErrors()
          .hasAttributeErrors("notificationResponseFormData");

      verify(notificationService, never())
          .submitNotificationResponse(any(), any(), any(), any(), any());
    }
  }

  private List<ContactDetail> buildFeeEarners() {
    List<ContactDetail> feeEarners = new ArrayList<>();
    feeEarners.add(new ContactDetail().id(1).name("FeeEarner1"));
    feeEarners.add(new ContactDetail().id(2).name("FeeEarner2"));
    return feeEarners;
  }

  private void stubSearchOptions(
      List<ContactDetail> feeEarners,
      List<CommonLookupValueDetail> notificationTypes,
      List<BaseUser> users,
      boolean fullyAvailable) {
    when(notificationSearchOptionsCache.get(userDetails.getProvider().getId()))
        .thenReturn(
            Mono.just(
                new NotificationSearchOptions(
                    userDetails.getProvider().getId(),
                    feeEarners,
                    notificationTypes,
                    users,
                    fullyAvailable)));
  }
}
