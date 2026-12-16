package uk.gov.laa.ccms.caab.controller.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.ApplicationConstants.APP_TYPE_SUBSTANTIVE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import jakarta.servlet.http.HttpSession;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.WebUtils;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.security.ProviderContextFilter;
import uk.gov.laa.ccms.caab.security.ProviderSessionGeneration;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.util.ApplicationEditorState;
import uk.gov.laa.ccms.data.model.BaseOffice;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.NameDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
@ContextConfiguration
@WebAppConfiguration
class ClientConfirmationControllerTest {

  @Mock private HttpSession httpSession;

  @Mock private ClientService clientService;

  @Mock private ApplicationService applicationService;

  @Mock private ResultDisplayMapper resultDisplayMapper;

  @InjectMocks private ClientConfirmationController clientConfirmationController;

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext webApplicationContext;

  @BeforeEach
  public void setup() {
    mockMvc =
        standaloneSetup(clientConfirmationController)
            .addFilters(new ProviderContextFilter())
            .build();
  }

  @Test
  void testClientConfirm() throws Exception {
    String clientReferenceNumber = "123456";
    UserDetail user = buildUser(); // Assuming buildUser() method creates a UserDetail object
    ClientDetail clientInformation = new ClientDetail(); // Assuming proper initialization

    when(clientService.getClient(clientReferenceNumber)).thenReturn(Mono.just(clientInformation));

    this.mockMvc
        .perform(
            get("/application/client/" + clientReferenceNumber + "/confirm")
                .sessionAttr(
                    USER_DETAILS,
                    user)) // using the constant USER_DETAILS for the session attribute name
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-confirmation"))
        .andExpect(request().sessionAttribute("clientInformation", clientInformation))
        .andExpect(model().attribute("clientReferenceNumber", clientReferenceNumber));
  }

  @Test
  void anOverlappingClientGetCannotRestoreThePreviousProviderUser() throws Exception {
    String clientReferenceNumber = "123456";
    UserDetail providerA = buildUser();
    UserDetail providerB =
        new UserDetail()
            .userId(providerA.getUserId())
            .userType(providerA.getUserType())
            .loginId(providerA.getLoginId())
            .provider(new BaseProvider().id(456));
    ClientDetail clientInformation = new ClientDetail();
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, providerA);
    session.setAttribute(APPLICATION_FORM_DATA, buildApplicationDetails());
    CountDownLatch clientLoadStarted = new CountDownLatch(1);
    CountDownLatch releaseClientLoad = new CountDownLatch(1);
    CountDownLatch providerSwitchAttempted = new CountDownLatch(1);
    CountDownLatch providerSwitchFinished = new CountDownLatch(1);
    AtomicReference<Throwable> requestFailure = new AtomicReference<>();
    when(clientService.getClient(clientReferenceNumber))
        .thenAnswer(
            invocation -> {
              clientLoadStarted.countDown();
              assertTrue(releaseClientLoad.await(5, TimeUnit.SECONDS));
              return Mono.just(clientInformation);
            });

    Thread request =
        new Thread(
            () -> {
              try {
                mockMvc
                    .perform(
                        get("/application/client/" + clientReferenceNumber + "/confirm")
                            .session(session))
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
    assertTrue(clientLoadStarted.await(5, TimeUnit.SECONDS));
    providerSwitch.start();
    assertTrue(providerSwitchAttempted.await(5, TimeUnit.SECONDS));
    assertFalse(providerSwitchFinished.await(100, TimeUnit.MILLISECONDS));
    releaseClientLoad.countDown();
    request.join(5_000);
    providerSwitch.join(5_000);

    assertFalse(request.isAlive());
    assertFalse(providerSwitch.isAlive());
    assertNull(requestFailure.get());
    assertSame(providerB, session.getAttribute(USER_DETAILS));
    assertNull(session.getAttribute(APPLICATION_FORM_DATA));
    assertNull(session.getAttribute("clientInformation"));
  }

  @Test
  void testClientConfirmedSuccess() throws Exception {
    String confirmedClientReference = "12345"; // must match client reference above
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail clientInformation = buildClientInformation();
    UserDetail user = buildUser();

    when(applicationService.createApplication(applicationFormData, clientInformation, user))
        .thenReturn(Mono.empty());

    this.mockMvc
        .perform(
            post("/application/client/confirmed")
                .param("confirmedClientReference", confirmedClientReference)
                .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                .sessionAttr("clientInformation", clientInformation)
                .sessionAttr(USER_DETAILS, user))
        .andReturn();

    verify(applicationService).createApplication(applicationFormData, clientInformation, user);
  }

  @Test
  void delayedClientConfirmationCannotWriteIntoTheNewProviderSession() throws Exception {
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail clientInformation = buildClientInformation();
    UserDetail providerA = buildUser();
    UserDetail providerB =
        new UserDetail()
            .userId(providerA.getUserId())
            .userType(providerA.getUserType())
            .loginId(providerA.getLoginId())
            .provider(new BaseProvider().id(456));
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, providerA);
    session.setAttribute(APPLICATION_FORM_DATA, applicationFormData);
    session.setAttribute("clientInformation", clientInformation);
    Sinks.One<String> applicationId = Sinks.one();
    when(applicationService.createApplication(applicationFormData, clientInformation, providerA))
        .thenReturn(applicationId.asMono());

    MvcResult pending =
        mockMvc
            .perform(
                post("/application/client/confirmed")
                    .param("confirmedClientReference", "12345")
                    .session(session))
            .andReturn();
    assertTrue(pending.getRequest().isAsyncStarted());

    synchronized (WebUtils.getSessionMutex(session)) {
      ProviderSessionGeneration.advance(session);
      ApplicationEditorState.clearOnProviderChange(session);
      session.setAttribute(USER_DETAILS, providerB);
    }
    applicationId.tryEmitValue("67890");

    mockMvc.perform(asyncDispatch(pending)).andExpect(status().isForbidden());

    assertSame(providerB, session.getAttribute(USER_DETAILS));
    assertNull(session.getAttribute(APPLICATION_ID));
    assertNull(session.getAttribute(APPLICATION_FORM_DATA));
    assertNull(session.getAttribute("clientInformation"));
  }

  @Test
  void testClientConfirmedClientMismatchReturnsToConfirmation() throws Exception {
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail clientInformation = buildClientInformation();
    UserDetail user = buildUser();

    MvcResult result =
        this.mockMvc
            .perform(
                post("/application/client/confirmed")
                    .param("confirmedClientReference", "67791402")
                    .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                    .sessionAttr("clientInformation", clientInformation)
                    .sessionAttr(USER_DETAILS, user))
            .andReturn();

    this.mockMvc
        .perform(asyncDispatch(result))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/67791402/confirm"));

    verifyNoInteractions(applicationService);
  }

  @Test
  void testTheRetryAfterAMismatchSucceedsInTheSameSession() throws Exception {
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail sessionClient = buildClientInformation();
    ClientDetail submittedClient = new ClientDetail().clientReferenceNumber("67791402");
    UserDetail user = buildUser();
    MockHttpSession session = new MockHttpSession();

    when(clientService.getClient("67791402")).thenReturn(Mono.just(submittedClient));
    when(applicationService.createApplication(applicationFormData, submittedClient, user))
        .thenReturn(Mono.empty());

    // Submitted for a client the session no longer holds.
    MvcResult mismatch =
        this.mockMvc
            .perform(
                post("/application/client/confirmed")
                    .param("confirmedClientReference", "67791402")
                    .session(session)
                    .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                    .sessionAttr("clientInformation", sessionClient)
                    .sessionAttr(USER_DETAILS, user))
            .andReturn();

    this.mockMvc
        .perform(asyncDispatch(mismatch))
        .andExpect(redirectedUrl("/application/client/67791402/confirm"));

    // Following that redirect must leave the submitted client in the session.
    this.mockMvc
        .perform(get("/application/client/67791402/confirm").session(session))
        .andExpect(status().isOk());

    assertEquals(
        "67791402",
        ((ClientDetail) session.getAttribute("clientInformation")).getClientReferenceNumber());

    // So submitting again goes through.
    MvcResult retry =
        this.mockMvc
            .perform(
                post("/application/client/confirmed")
                    .param("confirmedClientReference", "67791402")
                    .session(session))
            .andReturn();

    this.mockMvc.perform(asyncDispatch(retry)).andExpect(redirectedUrl("/application/agreement"));

    verify(applicationService).createApplication(applicationFormData, submittedClient, user);
  }

  @Test
  void testClientConfirmedRejectsAReferenceUnfitForARedirect() throws Exception {
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail clientInformation = buildClientInformation();
    UserDetail user = buildUser();

    MvcResult result =
        this.mockMvc
            .perform(
                post("/application/client/confirmed")
                    .param("confirmedClientReference", "//evil.example.com/x")
                    .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                    .sessionAttr("clientInformation", clientInformation)
                    .sessionAttr(USER_DETAILS, user))
            .andReturn();

    this.mockMvc
        .perform(asyncDispatch(result))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/search"));

    verifyNoInteractions(applicationService);
  }

  @Test
  void testClientConfirmedWithoutAReferenceDoesNotFail() throws Exception {
    ApplicationFormData applicationFormData = buildApplicationDetails();
    ClientDetail clientInformation = buildClientInformation();
    UserDetail user = buildUser();

    MvcResult result =
        this.mockMvc
            .perform(
                post("/application/client/confirmed")
                    .sessionAttr(APPLICATION_FORM_DATA, applicationFormData)
                    .sessionAttr("clientInformation", clientInformation)
                    .sessionAttr(USER_DETAILS, user))
            .andReturn();

    this.mockMvc
        .perform(asyncDispatch(result))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/search"));

    verifyNoInteractions(applicationService);
  }

  private UserDetail buildUser() {
    return new UserDetail()
        .userId(1)
        .userType("testUserType")
        .loginId("testLoginId")
        .provider(buildProvider());
  }

  private BaseProvider buildProvider() {
    return new BaseProvider().id(123).addOfficesItem(new BaseOffice().id(1).name("Office 1"));
  }

  private ApplicationFormData buildApplicationDetails() {
    ApplicationFormData applicationFormData = new ApplicationFormData();
    applicationFormData.setOfficeId(1);
    applicationFormData.setCategoryOfLawId("COL");
    applicationFormData.setExceptionalFunding(false);
    applicationFormData.setApplicationTypeCategory(APP_TYPE_SUBSTANTIVE);
    applicationFormData.setDelegatedFunctions(true);
    applicationFormData.setDelegatedFunctionUsedDate("01/01/2022");
    return applicationFormData;
  }

  public ClientDetail buildClientInformation() {
    String clientReferenceNumber = "12345";
    return new ClientDetail().clientReferenceNumber(clientReferenceNumber).name(new NameDetail());
  }
}
