package uk.gov.laa.ccms.caab.controller.submission;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_CLIENT_NAMES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_POLL_COUNT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;

import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.SubmissionConstants;
import uk.gov.laa.ccms.caab.model.BaseClientDetail;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
public class ClientSubmissionsInProgressControllerTest {

  @Mock private ClientService clientService;

  @Mock private SubmissionConstants submissionConstants;

  @Mock private HttpSession session;

  @InjectMocks private ClientSubmissionsInProgressController controller;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setConversionService(getConversionService())
            .build();
  }

  @Test
  void testSubmissionsInProgress_withClientReferenceNumber() throws Exception {
    UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    TransactionStatus clientStatus = new TransactionStatus();
    clientStatus.setReferenceNumber("123456");

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));

    mockMvc
        .perform(
            get("/application/client-create")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create/confirmed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"));
  }

  @Test
  void testSubmissionsInProgress_withoutClientReferenceNumber() throws Exception {
    UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    TransactionStatus clientStatus = new TransactionStatus();

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));

    mockMvc
        .perform(
            get("/application/client-create")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(
            model()
                .attribute("caseContext", uk.gov.laa.ccms.caab.constants.CaseContext.APPLICATION));
  }

  @Test
  void testClientCreateSubmission_missingTransactionDefaultsToFailed() throws Exception {
    mockMvc
        .perform(get("/application/client-create"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create/failed"));

    verify(clientService, never()).getClientStatus(anyString());
  }

  @Test
  void testClientCreateSubmission_missingTransactionUsesFinalSubmissionResult() throws Exception {
    mockMvc
        .perform(get("/application/client-create").sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create/confirmed"));

    verify(clientService, never()).getClientStatus(anyString());
  }

  @Test
  void testSubmissionsInProgress_withPollingThresholdNotReached() throws Exception {
    final UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    final TransactionStatus clientStatus = new TransactionStatus();

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));

    when(submissionConstants.getMaxPollCount()).thenReturn(6);

    // Set the submission poll count below the threshold (6 in your current logic)
    final int submissionPollCount = 3;

    mockMvc
        .perform(
            get("/application/client-create")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user)
                .sessionAttr(SUBMISSION_POLL_COUNT, submissionPollCount))
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(
            model()
                .attribute("caseContext", uk.gov.laa.ccms.caab.constants.CaseContext.APPLICATION));
  }

  @Test
  void testSubmissionsInProgress_withPollingThresholdReached() throws Exception {
    UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    TransactionStatus clientStatus = new TransactionStatus();

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));

    // Set the submission poll count at the threshold (6 in your current logic)
    int submissionPollCount = 6;

    mockMvc
        .perform(
            get("/application/client-create")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user)
                .sessionAttr("submissionPollCount", submissionPollCount))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-create/failed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"))
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_TRANSACTION_ID));
  }

  @Test
  @DisplayName(
      "Test clientUpdateSubmission - Success, removes session attributes and redirects (Application context)")
  void testClientUpdateSubmission_withClientReferenceNumber_Application() throws Exception {
    final UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    final BaseClientDetail baseClient =
        new BaseClientDetail().firstName("testFirstName").surname("testSurname");

    final TransactionStatus clientStatus = new TransactionStatus();
    clientStatus.setReferenceNumber("123456");

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));
    when(clientService.updateClientNames(anyString(), any(), any())).thenReturn(Mono.empty());

    mockMvc
        .perform(
            get("/application/client-update")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user)
                .sessionAttr(APPLICATION_CLIENT_NAMES, baseClient))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client-update/confirmed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(
                    SUBMISSION_POLL_COUNT,
                    SUBMISSION_TRANSACTION_ID,
                    CLIENT_FLOW_FORM_DATA,
                    APPLICATION_CLIENT_NAMES,
                    CASE,
                    ACTIVE_CASE));
  }

  @Test
  @DisplayName(
      "Test clientUpdateSubmitted - Success, removes session attributes and redirects (Amendments context)")
  void testClientUpdateSubmission_withClientReferenceNumber_Amendments() throws Exception {
    final UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    final BaseClientDetail baseClient =
        new BaseClientDetail().firstName("testFirstName").surname("testSurname");

    final TransactionStatus clientStatus = new TransactionStatus();
    clientStatus.setReferenceNumber("123456");

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));
    when(clientService.updateClientNames(anyString(), any(), any())).thenReturn(Mono.empty());

    mockMvc
        .perform(
            get("/amendments/client-update")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user)
                .sessionAttr(CASE, new uk.gov.laa.ccms.caab.model.ApplicationDetail())
                .sessionAttr(APPLICATION_CLIENT_NAMES, baseClient))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/client-update/confirmed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(
                    SUBMISSION_POLL_COUNT,
                    SUBMISSION_TRANSACTION_ID,
                    CLIENT_FLOW_FORM_DATA,
                    APPLICATION_CLIENT_NAMES,
                    CASE));
  }

  @Test
  void testClientUpdateSubmission_missingTransactionDefaultsToFailed() throws Exception {
    mockMvc
        .perform(get("/amendments/client-update"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/client-update/failed"));

    verify(clientService, never()).getClientStatus(anyString());
  }

  @Test
  void testClientUpdateSubmission_missingTransactionUsesFinalSubmissionResult() throws Exception {
    mockMvc
        .perform(get("/amendments/client-update").sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/client-update/confirmed"));

    verify(clientService, never()).getClientStatus(anyString());
  }

  @Test
  void testClientUpdateSubmission_withoutClientReferenceNumber() throws Exception {
    final UserDetail user = new UserDetail();
    user.setLoginId("testLogin");
    user.setUserType("testUserType");

    final BaseClientDetail baseClient =
        new BaseClientDetail().firstName("testFirstName").surname("testSurname");

    final TransactionStatus clientStatus = new TransactionStatus();

    when(clientService.getClientStatus(anyString())).thenReturn(Mono.just(clientStatus));

    mockMvc
        .perform(
            get("/application/client-update")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "123")
                .sessionAttr(USER_DETAILS, user)
                .sessionAttr(APPLICATION_CLIENT_NAMES, baseClient))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(
            model()
                .attribute("caseContext", uk.gov.laa.ccms.caab.constants.CaseContext.APPLICATION));
  }

  @Test
  void testSubmissionFailed_Application_ClientCreate() throws Exception {
    mockMvc
        .perform(post("/application/client-create/failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/client/details"));
  }

  @Test
  void testSubmissionFailed_Application_SubmitCase() throws Exception {
    mockMvc
        .perform(post("/application/submit-case/failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/case-details"));
  }

  @Test
  void testSubmissionFailed_Amendment() throws Exception {
    mockMvc
        .perform(post("/amendments/client-update/failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/case/overview"));
  }

  @Test
  void testSubmissionsFailed_GET() throws Exception {
    mockMvc
        .perform(get("/application/client-create/failed"))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionFailed"))
        .andExpect(model().attribute("submissionType", "client-create"))
        .andExpect(model().attribute("caseContext", CaseContext.APPLICATION))
        .andExpect(model().attribute("failureUrl", "/application/client-create/failed"));
  }

  @Test
  void testUndertakingSubmissionFailed_POST() throws Exception {
    mockMvc
        .perform(
            post("/amendments/submit-case/undertaking/failed")
                .sessionAttr(SUBMISSION_POLL_COUNT, 3)
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(SUBMISSION_RESULT, "old-result"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/case/billing"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(SUBMISSION_POLL_COUNT, SUBMISSION_TRANSACTION_ID));
  }

  @Test
  void testUndertakingSubmissionsFailed_GET() throws Exception {
    mockMvc
        .perform(get("/amendments/submit-case/undertaking/failed"))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionFailed"))
        .andExpect(model().attribute("submissionType", SUBMISSION_SUBMIT_CASE))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS))
        .andExpect(model().attribute("failureUrl", "/amendments/submit-case/undertaking/failed"));
  }

  @Test
  void outcomeSubmissionFailedReturnsToCaseOverview() throws Exception {
    mockMvc
        .perform(
            post("/amendments/submit-case/outcome/failed")
                .sessionAttr(SUBMISSION_POLL_COUNT, 3)
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123"))
        .andExpect(redirectedUrl("/case/overview"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"));
  }

  @Test
  void outcomeSubmissionFailedPageKeepsItsContext() throws Exception {
    mockMvc
        .perform(get("/amendments/submit-case/outcome/failed"))
        .andExpect(view().name("submissions/submissionFailed"))
        .andExpect(model().attribute("failureUrl", "/amendments/submit-case/outcome/failed"));
  }
}
