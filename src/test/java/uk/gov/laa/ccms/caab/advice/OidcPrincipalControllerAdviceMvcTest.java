package uk.gov.laa.ccms.caab.advice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_SEARCH_CRITERIA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_SEARCH_RESULTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.CaseSearchCriteria;
import uk.gov.laa.ccms.caab.bean.validators.application.CaseSearchCriteriaValidator;
import uk.gov.laa.ccms.caab.controller.application.search.ApplicationSearchController;
import uk.gov.laa.ccms.caab.feature.FeatureService;
import uk.gov.laa.ccms.caab.mapper.EbsApplicationMapper;
import uk.gov.laa.ccms.caab.model.BaseApplicationDetail;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.service.ProviderService;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.CaseStatusLookupDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
class OidcPrincipalControllerAdviceMvcTest {

  @Mock private ProviderService providerService;
  @Mock private FeatureService featureService;
  @Mock private LookupService lookupService;
  @Mock private ApplicationService applicationService;
  @Mock private EbsApplicationMapper applicationMapper;
  @Mock private CaseSearchCriteriaValidator validator;
  @Mock private UserService userService;
  @Mock private SecurityEventLogger securityEventLogger;
  @Mock private OidcUser principal;
  @InjectMocks private ApplicationSearchController controller;

  private MockMvc mockMvc;
  private MockHttpSession session;
  private UserDetail previous;
  private UserDetail current;
  private OAuth2AuthenticationToken authentication;
  private final List<BaseApplicationDetail> previousResults =
      List.of(new BaseApplicationDetail().caseReferenceNumber("previous-user-case"));

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(
                new OidcPrincipalControllerAdvice(userService, securityEventLogger),
                new GlobalExceptionHandler())
            .build();
    previous = new UserDetail().loginId("previous-user").provider(new BaseProvider().id(10));
    current = new UserDetail().loginId("current-user").provider(new BaseProvider().id(10));
    session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, previous);
    session.setAttribute(CASE_SEARCH_RESULTS, previousResults);
    CaseSearchCriteria criteria = new CaseSearchCriteria();
    criteria.setCaseReference("previous-user-case");
    session.setAttribute(CASE_SEARCH_CRITERIA, criteria);
    when(principal.getName()).thenReturn("current-user");
    when(principal.getClaims()).thenReturn(Map.of("sub", "current-user"));
    authentication = new OAuth2AuthenticationToken(principal, List.of(), "test");
  }

  @AfterEach
  void cleanUp() {
    ProviderContext.clear();
    SecurityContextHolder.clearContext();
  }

  @Test
  void changedUserCannotRenderOrRestoreInheritedSearchResults() throws Exception {
    when(userService.getUserByLoginId("current-user")).thenReturn(Mono.just(current));

    mockMvc
        .perform(get("/application/search/results").session(session).principal(authentication))
        .andExpect(view().name("error"))
        .andExpect(model().attributeDoesNotExist(CASE_SEARCH_RESULTS, CASE_SEARCH_CRITERIA));

    assertThat(session.getAttribute(CASE_SEARCH_RESULTS)).isNull();
    assertThat(session.getAttribute(CASE_SEARCH_CRITERIA)).isNull();
    assertThat(session.getAttribute(USER_DETAILS)).isSameAs(current);
    verifyNoInteractions(applicationMapper, applicationService);
  }

  @Test
  void changedUserGetsFreshCriteriaAndDiscardsIncomingFlashData() throws Exception {
    when(userService.getUserByLoginId("current-user")).thenReturn(Mono.just(current));
    stubSearchForm();

    MvcResult result =
        mockMvc
            .perform(
                get("/application/search")
                    .session(session)
                    .principal(authentication)
                    .flashAttr(CASE_SEARCH_RESULTS, previousResults)
                    .flashAttr("previousFlashMessage", "previous-user-data"))
            .andExpect(status().isOk())
            .andExpect(view().name("application/application-search"))
            .andExpect(model().attributeDoesNotExist(CASE_SEARCH_RESULTS, "previousFlashMessage"))
            .andReturn();

    assertThat((CaseSearchCriteria) session.getAttribute(CASE_SEARCH_CRITERIA))
        .extracting(CaseSearchCriteria::getCaseReference)
        .isNull();
    assertThat(session.getAttribute(CASE_SEARCH_RESULTS)).isNull();
    assertThat(result.getRequest().getAttribute(DispatcherServlet.INPUT_FLASH_MAP_ATTRIBUTE))
        .isNull();
  }

  @Test
  void changedUserCannotConsumePreviousUsersPendingRedirectLater() throws Exception {
    when(userService.getUserByLoginId("current-user")).thenReturn(Mono.just(current));
    stubSearchForm();
    savePendingResults();

    mockMvc
        .perform(get("/application/search").session(session).principal(authentication))
        .andExpect(status().isOk());

    assertThat(pendingResults()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"current-user", "CURRENT-USER", "Current-User"})
  void sameUserKeepsCachedSearchResults(String sessionLoginId) throws Exception {
    previous.setLoginId(sessionLoginId);
    when(validator.supports(any())).thenReturn(true);

    mockMvc
        .perform(get("/application/search/results").session(session).principal(authentication))
        .andExpect(view().name("application/application-search-results"))
        .andExpect(model().attribute(CASE_SEARCH_RESULTS, previousResults));

    assertThat(session.getAttribute(CASE_SEARCH_RESULTS)).isSameAs(previousResults);
    verify(applicationMapper).toApplicationDetails(any());
    verifyNoInteractions(userService);
  }

  @Test
  void sameUserKeepsPendingRedirects() throws Exception {
    previous.setLoginId("current-user");
    stubSearchForm();
    savePendingResults();

    mockMvc
        .perform(get("/application/search").session(session).principal(authentication))
        .andExpect(status().isOk());

    assertThat(pendingResults()).containsEntry(CASE_SEARCH_RESULTS, previousResults);
    verifyNoInteractions(userService);
  }

  private void stubSearchForm() {
    when(validator.supports(any())).thenReturn(true);
    when(providerService.getFeeEarners(10)).thenReturn(Mono.just(List.of()));
    when(lookupService.getCaseStatusValues()).thenReturn(Mono.just(new CaseStatusLookupDetail()));
  }

  private void savePendingResults() {
    FlashMap flashMap = new FlashMap();
    flashMap.put(CASE_SEARCH_RESULTS, previousResults);
    flashMap.setTargetRequestPath("/application/search/results");
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);
    new SessionFlashMapManager()
        .saveOutputFlashMap(flashMap, request, new MockHttpServletResponse());
  }

  private Map<String, Object> pendingResults() {
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/application/search/results");
    request.setSession(session);
    return new SessionFlashMapManager().retrieveAndUpdate(request, new MockHttpServletResponse());
  }
}
