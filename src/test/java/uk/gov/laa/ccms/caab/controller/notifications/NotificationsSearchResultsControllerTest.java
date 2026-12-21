package uk.gov.laa.ccms.caab.controller.notifications;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.NotificationConstants.SORT_DIRECTION;
import static uk.gov.laa.ccms.caab.constants.NotificationConstants.SORT_FIELD;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.NOTIFICATIONS_SEARCH_RESULTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.NOTIFICATION_SEARCH_CRITERIA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.WebUtils;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.NotificationsActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.NotificationSearchCriteria;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.security.ProviderContextFilter;
import uk.gov.laa.ccms.caab.service.NotificationService;
import uk.gov.laa.ccms.caab.util.ApplicationEditorState;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.NotificationInfo;
import uk.gov.laa.ccms.data.model.Notifications;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
@ContextConfiguration
@WebAppConfiguration
class NotificationsSearchResultsControllerTest {

  @InjectMocks NotificationsSearchResultsController notificationsSearchResultsController;
  @Mock private NotificationService notificationService;
  @Mock private uk.gov.laa.ccms.caab.security.SecurityEventLogger securityEventLogger;

  @Autowired private WebApplicationContext webApplicationContext;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc =
        standaloneSetup(notificationsSearchResultsController)
            .addFilters(new ProviderContextFilter())
            .build();
  }

  @Test
  void criteriaBindingUpdatesCaseReferenceWithoutOverwritingPagination() {
    final NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setCaseReference("300000000001");
    criteria.setSort("dateAssigned,asc");
    criteria.setPage(2);
    criteria.setSize(10);

    final WebDataBinder binder = new WebDataBinder(criteria, NOTIFICATION_SEARCH_CRITERIA);
    notificationsSearchResultsController.initNotificationCriteriaBinder(binder);
    binder.bind(
        new MutablePropertyValues(
            Map.of(
                "caseReference", "300000000002",
                "sort", "caseReference,desc",
                "page", "5",
                "size", "20")));

    assertAll(
        () -> assertEquals("300000000002", criteria.getCaseReference()),
        () -> assertEquals("dateAssigned,asc", criteria.getSort()),
        () -> assertEquals(2, criteria.getPage()),
        () -> assertEquals(10, criteria.getSize()));
  }

  @Test
  void aNotificationSearchIsAuditedWithTheCriteriaNamesNotTheirValues() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr("notificationSearchCriteria", buildNotificationSearchCriteria()))
        .andExpect(status().isOk());

    verify(securityEventLogger)
        .searched(
            eq("NOTIFICATION"),
            eq(java.util.List.of("includeClosed=false", "notificationToDate")),
            eq(1),
            eq(0),
            eq(true),
            org.mockito.ArgumentMatchers.isNull());
  }

  @Test
  void aFailedNotificationSearchIsAuditedAsAFailureAndStillFails() {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.error(new IllegalStateException("boom")));

    org.junit.jupiter.api.Assertions.assertThrows(
        Exception.class,
        () ->
            this.mockMvc.perform(
                get("/notifications/search-results")
                    .sessionAttr("user", userDetails)
                    .queryParam("page", "0")
                    .queryParam("size", "10")
                    .queryParam("pageSort", "dateAssigned,asc")
                    .sessionAttr("notificationSearchCriteria", buildNotificationSearchCriteria())));

    verify(securityEventLogger)
        .searched(
            eq("NOTIFICATION"),
            eq(java.util.List.of("includeClosed=false", "notificationToDate")),
            org.mockito.ArgumentMatchers.isNull(),
            eq(0),
            eq(false),
            eq("IllegalStateException"));
  }

  @Test
  void resultsServedFromTheCacheAreNotAuditedAsASearch() throws Exception {
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setPage(2);
    criteria.setSize(10);
    criteria.setSort("dateAssigned,asc");

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "2")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr("notificationSearchCriteria", criteria)
                .sessionAttr("notificationsSearchResults", getNotificationsMock()))
        .andExpect(status().isOk());

    org.mockito.Mockito.verifyNoInteractions(securityEventLogger);
    org.mockito.Mockito.verifyNoInteractions(notificationService);
  }

  @Test
  void fieldsTheControllersFillInThemselvesAreNotAuditedAsUserCriteria() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setLoginId("user1");
    criteria.setUserType("EXTERNAL");
    criteria.setPrimaryContactName("Jane Doe");
    criteria.setOriginatesFromCase(true);

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr("notificationSearchCriteria", criteria))
        .andExpect(status().isOk());

    verify(securityEventLogger)
        .searched(
            eq("NOTIFICATION"),
            eq(java.util.List.of("includeClosed=false", "notificationToDate")),
            eq(1),
            eq(0),
            eq(true),
            org.mockito.ArgumentMatchers.isNull());
  }

  @Test
  void anEmptyResponseIsAuditedAsAFailureAndNeverAsASuccess() {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.empty());

    org.junit.jupiter.api.Assertions.assertThrows(
        Exception.class,
        () ->
            this.mockMvc.perform(
                get("/notifications/search-results")
                    .sessionAttr("user", userDetails)
                    .queryParam("page", "0")
                    .queryParam("size", "10")
                    .queryParam("pageSort", "dateAssigned,asc")
                    .sessionAttr("notificationSearchCriteria", buildNotificationSearchCriteria())));

    verify(securityEventLogger)
        .searched(
            eq("NOTIFICATION"),
            any(),
            org.mockito.ArgumentMatchers.isNull(),
            eq(0),
            eq(false),
            eq("CaabApplicationException"));
    verify(securityEventLogger, org.mockito.Mockito.never())
        .searched(any(), any(), any(), any(), eq(true), any());
  }

  @Test
  void testGetSearchResults_returnsData() throws Exception {
    Notifications notificationsMock = getNotificationsMock();

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(notificationsMock));

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr("notificationSearchCriteria", buildNotificationSearchCriteria()))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications"));
  }

  @Test
  void anOverlappingNotificationGetCannotRestoreThePreviousProviderUser() throws Exception {
    UserDetail providerA =
        new UserDetail()
            .loginId("testLoginId")
            .provider(new BaseProvider().id(1))
            .userType("testUserType");
    UserDetail providerB =
        new UserDetail()
            .loginId("testLoginId")
            .provider(new BaseProvider().id(2))
            .userType("testUserType");
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, providerA);
    session.setAttribute(NOTIFICATION_SEARCH_CRITERIA, buildNotificationSearchCriteria());
    session.setAttribute(NOTIFICATIONS_SEARCH_RESULTS, getNotificationsMock());
    CountDownLatch searchStarted = new CountDownLatch(1);
    CountDownLatch releaseSearch = new CountDownLatch(1);
    CountDownLatch providerSwitchAttempted = new CountDownLatch(1);
    CountDownLatch providerSwitchFinished = new CountDownLatch(1);
    AtomicReference<Throwable> requestFailure = new AtomicReference<>();
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenAnswer(
            invocation -> {
              searchStarted.countDown();
              assertTrue(releaseSearch.await(5, TimeUnit.SECONDS));
              return Mono.just(getNotificationsMock());
            });

    Thread request =
        new Thread(
            () -> {
              try {
                mockMvc
                    .perform(
                        get("/notifications/search-results")
                            .session(session)
                            .queryParam("page", "0")
                            .queryParam("size", "10")
                            .queryParam("pageSort", "dateAssigned,asc"))
                    .andReturn();
              } catch (Throwable e) {
                requestFailure.set(e);
              }
            });
    Thread providerSwitch =
        new Thread(
            () -> {
              providerSwitchAttempted.countDown();
              synchronized (WebUtils.getSessionMutex(session)) {
                ApplicationEditorState.clearOnProviderChange(session);
                session.setAttribute(USER_DETAILS, providerB);
                providerSwitchFinished.countDown();
              }
            });

    request.start();
    assertTrue(searchStarted.await(5, TimeUnit.SECONDS));
    providerSwitch.start();
    assertTrue(providerSwitchAttempted.await(5, TimeUnit.SECONDS));
    assertFalse(providerSwitchFinished.await(100, TimeUnit.MILLISECONDS));
    releaseSearch.countDown();
    request.join(5_000);
    providerSwitch.join(5_000);

    assertFalse(request.isAlive());
    assertFalse(providerSwitch.isAlive());
    assertNull(requestFailure.get());
    assertSame(providerB, session.getAttribute(USER_DETAILS));
    assertNull(session.getAttribute(NOTIFICATION_SEARCH_CRITERIA));
    assertNull(session.getAttribute(NOTIFICATIONS_SEARCH_RESULTS));
  }

  @Test
  void testGetSearchResults_noData() throws Exception {
    Notifications notificationsMock = new Notifications().content(new ArrayList<>());

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(notificationsMock));

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr("notificationSearchCriteria", buildNotificationSearchCriteria()))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications-no-results"));
  }

  @Test
  void testSearchResults_WithoutAssignedUser_AndNoContent_ThrowsException() {
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setAssignedToUserId("mildew@rot.com");

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.empty());

    Exception exception =
        assertThrows(
            Exception.class,
            () ->
                this.mockMvc.perform(
                    get("/notifications/search-results")
                        .queryParam("page", "0")
                        .queryParam("size", "10")
                        .queryParam("pageSort", "dateAssigned,asc")
                        .sessionAttr(USER_DETAILS, userDetails)
                        .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, criteria)));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Error retrieving notifications", exception.getCause().getMessage());
  }

  @Test
  void testGetSearchResults_SortIsApplied() throws Exception {
    Notifications notificationsMock = getNotificationsMock();

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(notificationsMock));

    NotificationSearchCriteria searchCriteria = buildNotificationSearchCriteria();
    searchCriteria.setSort("assignedDate,asc");

    ArgumentCaptor<NotificationSearchCriteria> criteriaArg =
        ArgumentCaptor.forClass(NotificationSearchCriteria.class);

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("pageSort", "assignedDate,asc")
                .sessionAttr("notificationSearchCriteria", searchCriteria))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications"));

    verify(notificationService).getNotifications(criteriaArg.capture(), anyInt(), any(), any());

    assertEquals("assignedDate,asc", criteriaArg.getValue().getSort());
  }

  @Test
  void testGetSearchResults_WhenSortCriteriaChanged_ResetPage() throws Exception {
    Notifications notificationsMock = getNotificationsMock();

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(notificationsMock));

    NotificationSearchCriteria searchCriteria = buildNotificationSearchCriteria();
    searchCriteria.setSort("assignedDate,asc");

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "2")
                .queryParam("size", "10")
                .queryParam("pageSort", "assignedDate,desc")
                .sessionAttr("notificationSearchCriteria", searchCriteria))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications"));

    verify(notificationService).getNotifications(any(), anyInt(), eq(0), eq(10));
  }

  @Test
  void testGetSearchResults_UsesCachedResults_WhenParamsMissing_Redirects() throws Exception {
    Notifications cachedNotifications = getNotificationsMock();
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setPage(2);
    criteria.setSize(10);
    criteria.setSort("dateAssigned,asc");

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                // No query parameters -> should redirect
                .sessionAttr("notificationSearchCriteria", criteria)
                .sessionAttr("notificationsSearchResults", cachedNotifications))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            redirectedUrl(
                "/notifications/search-results?page=2&size=10&pageSort=dateAssigned,asc"));
  }

  @Test
  void testGetSearchResults_Redirects_WhenParamsMissing() throws Exception {
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setPage(3);
    criteria.setSize(20);
    criteria.setSort("caseReference,desc");

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .sessionAttr("notificationSearchCriteria", criteria))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            redirectedUrl(
                "/notifications/search-results?page=3&size=20&pageSort=caseReference,desc"));
  }

  @Test
  void testGetSearchResults_WithEmptySortParam_DoesNotThrowException() throws Exception {
    Notifications cachedNotifications = getNotificationsMock();
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setSort("otherField,asc"); // Different from default
    criteria.setPage(0);
    criteria.setSize(10);

    // Default to dateAssigned,asc when empty
    Notifications defaultSortNotifications = getNotificationsMock();
    defaultSortNotifications.getContent().get(0).setNotificationId("default-sort-id");

    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(defaultSortNotifications));

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam(
                    "pageSort", "") // Invalid sort in request -> will default to dateAssigned,asc
                .queryParam("page", "0")
                .queryParam("size", "10")
                .sessionAttr("notificationSearchCriteria", criteria))
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications"))
        .andExpect(model().attribute(SORT_FIELD, "dateAssigned"))
        .andExpect(model().attribute(SORT_DIRECTION, "asc"))
        .andExpect(model().attribute(NOTIFICATIONS_SEARCH_RESULTS, defaultSortNotifications));

    verify(notificationService).getNotifications(any(), anyInt(), any(), any());
  }

  @Test
  void testGetSearchResults_FetchesNewResults_WhenPageChanges() throws Exception {
    Notifications cachedNotifications = getNotificationsMock();
    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setPage(0);
    criteria.setSize(10);
    criteria.setSort("dateAssigned,asc");

    Notifications nextPageNotifications = getNotificationsMock();
    nextPageNotifications.getContent().get(0).setNotificationId("next-page-id");

    // Expect call for page 1
    when(notificationService.getNotifications(any(), anyInt(), eq(1), eq(10)))
        .thenReturn(Mono.just(nextPageNotifications));

    // Clear session criteria to simulate fresh binding with new page 1
    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "1") // Change page to 1
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                // By providing a criteria with page 0, and a request with page 1,
                // the controller should detect the change even if Spring binds page=1 into
                // criteria.
                .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, criteria)
                .sessionAttr("notificationsSearchResults", cachedNotifications))
        .andExpect(status().isOk())
        .andExpect(view().name("notifications/actions-and-notifications"))
        .andExpect(model().attribute(NOTIFICATIONS_SEARCH_RESULTS, nextPageNotifications));

    verify(notificationService).getNotifications(any(), anyInt(), eq(1), eq(10));
  }

  @Test
  void testGetSearchResults_WhenAssigneeEmpty_DefaultsToLoggedInUser() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));

    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setAssignedToUserId("");

    ArgumentCaptor<NotificationSearchCriteria> criteriaArg =
        ArgumentCaptor.forClass(NotificationSearchCriteria.class);

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, criteria))
        .andExpect(status().isOk());

    verify(notificationService).getNotifications(criteriaArg.capture(), anyInt(), any(), any());

    assertEquals("testLoginId", criteriaArg.getValue().getAssignedToUserId());
  }

  @Test
  void testGetSearchResults_WhenAssigneeEmptyAndFromCase_SearchesAllAssignees() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));

    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setAssignedToUserId("");
    criteria.setOriginatesFromCase(true);

    ArgumentCaptor<NotificationSearchCriteria> criteriaArg =
        ArgumentCaptor.forClass(NotificationSearchCriteria.class);

    this.mockMvc
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, criteria))
        .andExpect(status().isOk());

    verify(notificationService).getNotifications(criteriaArg.capture(), anyInt(), any(), any());

    assertEquals("", criteriaArg.getValue().getAssignedToUserId());
  }

  @Test
  void testGetSearchResults_WhenFromCase_AddsCaseContextToHeader() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));

    NotificationSearchCriteria criteria = buildNotificationSearchCriteria();
    criteria.setOriginatesFromCase(true);

    ActiveCase activeCase =
        ActiveCase.builder().caseReferenceNumber("300000000001").client("Jane Doe").build();

    standaloneSetup(notificationsSearchResultsController)
        .setControllerAdvice(new NotificationsActiveCaseModelAdvice())
        .build()
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, criteria))
        .andExpect(status().isOk())
        .andExpect(model().attribute(ACTIVE_CASE, activeCase));
  }

  @Test
  void testGetSearchResults_WhenGeneralSearch_DoesNotAddCaseContextToHeader() throws Exception {
    when(notificationService.getNotifications(any(), anyInt(), any(), any()))
        .thenReturn(Mono.just(getNotificationsMock()));

    ActiveCase activeCase =
        ActiveCase.builder().caseReferenceNumber("300000000001").client("Jane Doe").build();

    standaloneSetup(notificationsSearchResultsController)
        .setControllerAdvice(new NotificationsActiveCaseModelAdvice())
        .build()
        .perform(
            get("/notifications/search-results")
                .sessionAttr("user", userDetails)
                .queryParam("page", "0")
                .queryParam("size", "10")
                .queryParam("pageSort", "dateAssigned,asc")
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(NOTIFICATION_SEARCH_CRITERIA, buildNotificationSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(model().attributeDoesNotExist(ACTIVE_CASE));
  }

  private static Notifications getNotificationsMock() {
    return new Notifications()
        .addContentItem(
            new NotificationInfo()
                .user(new UserDetail().loginId("user1").userType("user1"))
                .notificationId("234")
                .notificationType("N"));
  }

  private static final UserDetail userDetails =
      new UserDetail()
          .userId(1)
          .provider(new BaseProvider().id(10))
          .userType("testUserType")
          .loginId("testLoginId")
          .provider(new BaseProvider().id(1));

  private static NotificationSearchCriteria buildNotificationSearchCriteria() {
    NotificationSearchCriteria criteria = new NotificationSearchCriteria();
    criteria.setNotificationToDate("12/12/2022");
    return criteria;
  }
}
