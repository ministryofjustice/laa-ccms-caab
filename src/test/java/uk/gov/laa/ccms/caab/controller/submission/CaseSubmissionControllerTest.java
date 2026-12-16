package uk.gov.laa.ccms.caab.controller.submission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_COSTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE_REFERENCE_NUMBER;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUBMISSION_SENT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.OUTCOME_SUMMARY;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_POLL_COUNT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_QUICK_EDIT_TYPE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_SUBMIT_CASE;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildUserDetail;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.ActiveCaseModelAdvice;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.OutcomeSubmissionState;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.QuickEditTypeConstants;
import uk.gov.laa.ccms.caab.constants.SubmissionConstants;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.OutcomeSubmissionService;
import uk.gov.laa.ccms.data.model.TransactionStatus;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
class CaseSubmissionControllerTest {

  private MockMvc mockMvc;

  @Mock private ApplicationService applicationService;

  @Mock private OutcomeSubmissionService outcomeSubmissionService;

  @Mock private SubmissionConstants submissionConstants;

  @InjectMocks private CaseSubmissionController caseSubmissionController;

  private ClientSubmissionsInProgressController clientSubmissionsInProgressController;

  @Mock private HttpSession session;

  private ActiveCase activeCase;

  private static final UserDetail userDetail = buildUserDetail();

  @ParameterizedTest
  @CsvSource({"ERROR, /amendments/submit-case/failed", "PENDING, in-progress", ", in-progress"})
  void meansReassessmentDoesNotConfirmAnUnsuccessfulTransaction(
      String transactionStatus, String expectedDestination) throws Exception {
    final ApplicationDetail amendment = new ApplicationDetail().caseReferenceNumber("abc123");
    when(applicationService.getCaseStatus("transaction1"))
        .thenReturn(
            Mono.just(
                new TransactionStatus()
                    .submissionStatus(transactionStatus)
                    .referenceNumber("abc123")));

    final var result =
        mockMvc.perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction1")
                .sessionAttr(SUBMISSION_QUICK_EDIT_TYPE, "MeansReassessment")
                .sessionAttr(APPLICATION, amendment)
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(
                    ACTIVE_CASE, ActiveCase.builder().caseReferenceNumber("abc123").build()));

    if ("in-progress".equals(expectedDestination)) {
      result.andExpect(status().isOk()).andExpect(view().name("submissions/submissionInProgress"));
    } else {
      result
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl(expectedDestination))
          .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"));
    }
    result.andExpect(request().sessionAttribute(APPLICATION, amendment));
    verify(applicationService, never()).removeSubmittedAmendment(any(), any(), any());
    verify(applicationService, never()).getCase(any(), anyLong(), any());
  }

  @Mock private Model model;

  @Mock private ClientService clientService;

  @BeforeEach
  void setUp() {
    clientSubmissionsInProgressController =
        new ClientSubmissionsInProgressController(submissionConstants, clientService);
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                caseSubmissionController, clientSubmissionsInProgressController)
            .setConversionService(getConversionService())
            .setControllerAdvice(new ActiveCaseModelAdvice())
            .build();

    activeCase =
        ActiveCase.builder()
            .providerId(1)
            .applicationId(1)
            .caseReferenceNumber("abc123")
            .clientReferenceNumber("xyz123")
            .build();
  }

  @Test
  @DisplayName("Test addCaseSubmission - Case confirmed")
  void testAddCaseSubmission_CaseConfirmed() throws Exception {

    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber("ref123");
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/%s/confirmed".formatted(SUBMISSION_SUBMIT_CASE)))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"));

    verify(applicationService, times(1)).getCaseStatus(anyString());
    // New (non-amendment) case submission must not remove an amendment draft.
    verify(applicationService, never()).removeSubmittedAmendment(anyString(), any(), any());
    // The confirmed application's spent TDS draft must be removed, otherwise it is left behind in
    // XXCCMS_APPLICATION (mirrors old PUI's ClearSubmittedData).
    verify(applicationService, times(1)).removeSubmittedApplication("ref123", userDetail);
  }

  @Test
  @DisplayName("A confirmed submission leaves a different draft opened since then as a draft")
  void confirmedSubmissionLeavesAnotherDraftAlone() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber("ref123");
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));
    final ActiveCase otherDraft =
        ActiveCase.builder().caseReferenceNumber("other").draftApplication(true).build();

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(ACTIVE_CASE, otherDraft))
        .andExpect(status().is3xxRedirection());

    assertTrue(otherDraft.isDraftApplication());
  }

  @Test
  @DisplayName("A confirmed application's active case is no longer marked as a draft")
  void confirmedApplicationIsNoLongerADraft() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber("ref123");
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));
    final ActiveCase draft =
        ActiveCase.builder().caseReferenceNumber("ref123").draftApplication(true).build();

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(ACTIVE_CASE, draft))
        .andExpect(status().is3xxRedirection());

    assertFalse(draft.isDraftApplication());
  }

  @Test
  @DisplayName("Test addCaseSubmission - Amendment confirmed")
  void testAddCaseSubmission_AmendmentConfirmed() throws Exception {
    final String refNumber = "ref123";
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber(refNumber);
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    final ApplicationDetail mockCase = new ApplicationDetail();
    mockCase.setCaseReferenceNumber(refNumber);
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(mockCase);

    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/%s/confirmed".formatted(SUBMISSION_SUBMIT_CASE)))
        .andExpect(request().sessionAttribute(CASE, mockCase))
        .andExpect(request().sessionAttribute(CASE_REFERENCE_NUMBER, refNumber))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"))
        .andExpect(request().sessionAttributeDoesNotExist(ACTIVE_CASE))
        .andExpect(request().sessionAttributeDoesNotExist(APPLICATION_SUMMARY))
        .andExpect(request().sessionAttributeDoesNotExist(APPLICATION))
        .andExpect(request().sessionAttributeDoesNotExist(APPLICATION_DETAILS))
        .andExpect(request().sessionAttributeDoesNotExist(APPLICATION_COSTS))
        .andExpect(request().sessionAttributeDoesNotExist(APPLICATION_FORM_DATA));

    verify(applicationService, times(1)).getCaseStatus(anyString());
    verify(applicationService, times(1)).getCase(anyString(), anyLong(), anyString());
    // The confirmed amendment's spent TDS draft must be removed (mirrors old PUI cleanup). A full
    // case amendment has no quick edit type.
    verify(applicationService, times(1)).removeSubmittedAmendment(refNumber, userDetail, null);
  }

  @Test
  @DisplayName("Test addCaseSubmission - Undertaking amendment confirmed")
  void testAddCaseSubmission_UndertakingAmendmentConfirmed() throws Exception {
    final String refNumber = "ref123";
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber(refNumber);
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    final ApplicationDetail mockCase = new ApplicationDetail();
    mockCase.setCaseReferenceNumber(refNumber);
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(mockCase);

    mockMvc
        .perform(
            get("/amendments/submit-case/undertaking")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/submit-case/undertaking/confirmed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"))
        .andExpect(request().sessionAttribute(CASE, mockCase))
        .andExpect(request().sessionAttribute(CASE_REFERENCE_NUMBER, refNumber))
        .andExpect(request().sessionAttributeDoesNotExist(ACTIVE_CASE))
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_TRANSACTION_ID));

    verify(applicationService, times(1)).getCaseStatus("transaction123");
    verify(applicationService, times(1)).getCase(anyString(), anyLong(), anyString());
    verify(applicationService, times(1)).removeSubmittedAmendment(refNumber, userDetail, null);
  }

  @Test
  @DisplayName("Test addCaseSubmission - Means reassessment confirmed passes its quick edit type")
  void testAddCaseSubmission_MeansReassessmentConfirmed() throws Exception {
    final String refNumber = "ref123";
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber(refNumber);
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    final ApplicationDetail mockCase = new ApplicationDetail();
    mockCase.setCaseReferenceNumber(refNumber);
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(mockCase);

    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(
                    SUBMISSION_QUICK_EDIT_TYPE,
                    QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_QUICK_EDIT_TYPE));

    // The cleanup must know a means reassessment was submitted: the type is not persisted against
    // the TDS draft, so it can only come from the session.
    verify(applicationService, times(1))
        .removeSubmittedAmendment(
            refNumber, userDetail, QuickEditTypeConstants.MESSAGE_TYPE_MEANS_REASSESSMENT);
  }

  @Test
  @DisplayName("Test addCaseSubmission - Missing transaction continues polling")
  void testAddCaseSubmission_MissingTransactionContinuesPolling() throws Exception {
    mockMvc
        .perform(get("/amendments/submit-case").sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS));

    verify(applicationService, never()).getCaseStatus(anyString());
  }

  @Test
  @DisplayName("Test addCaseSubmission - Missing transaction uses final submission result")
  void testAddCaseSubmission_MissingTransactionUsesFinalSubmissionResult() throws Exception {
    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/%s/confirmed".formatted(SUBMISSION_SUBMIT_CASE)));

    verify(applicationService, never()).getCaseStatus(anyString());
  }

  @Test
  @DisplayName("Test undertaking submission preserves its context while in progress")
  void testUndertakingSubmissionPreservesContextWhileInProgress() throws Exception {
    mockMvc
        .perform(get("/amendments/submit-case/undertaking").sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS))
        .andExpect(model().attribute("submissionType", SUBMISSION_SUBMIT_CASE))
        .andExpect(model().attribute("submissionStatusUrl", "/amendments/submit-case/undertaking"))
        .andExpect(request().sessionAttribute(SUBMISSION_POLL_COUNT, 1));
  }

  @Test
  @DisplayName("Test confirmed undertaking submission preserves its context")
  void testConfirmedUndertakingSubmissionPreservesContext() throws Exception {
    mockMvc
        .perform(
            get("/amendments/submit-case/undertaking")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/submit-case/undertaking/confirmed"));

    verify(applicationService, never()).getCaseStatus(anyString());
  }

  @Test
  @DisplayName("Test failed undertaking submission preserves its context")
  void testFailedUndertakingSubmissionPreservesContext() throws Exception {
    mockMvc
        .perform(
            get("/amendments/submit-case/undertaking")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(SUBMISSION_RESULT, "failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/submit-case/undertaking/failed"));

    verify(applicationService, never()).getCaseStatus(anyString());
  }

  @Test
  @DisplayName("Test addCaseSubmission - Case not confirmed, poll continues")
  void testAddCaseSubmission_CaseNotConfirmed() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus(); // No reference number set
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("caseContext", CaseContext.APPLICATION));

    verify(applicationService, times(1)).getCaseStatus(anyString());
    verify(session, times(0)).removeAttribute(SUBMISSION_TRANSACTION_ID);
  }

  @Test
  @DisplayName(
      "Test addCaseSubmission - Application poll max reached but case exists, marks confirmed")
  void testAddCaseSubmission_PollMaxReachedButCaseExists() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus();
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));
    when(submissionConstants.getMaxPollCount()).thenReturn(5);

    final ApplicationDetail createdCase = new ApplicationDetail();
    createdCase.setCaseReferenceNumber(activeCase.getCaseReferenceNumber());
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(createdCase);

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(SUBMISSION_POLL_COUNT, 5)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/%s/confirmed".formatted(SUBMISSION_SUBMIT_CASE)))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"));

    verify(applicationService, times(1)).getCaseStatus(anyString());
    verify(applicationService, times(1)).getCase(anyString(), anyLong(), anyString());
    // The fallback confirms the same submission, so it must clean up the draft too.
    verify(applicationService, times(1))
        .removeSubmittedApplication(activeCase.getCaseReferenceNumber(), userDetail);
  }

  @Test
  @DisplayName("Test addCaseSubmission - Amendment confirmed does not remove an application draft")
  void testAddCaseSubmission_AmendmentConfirmedDoesNotRemoveApplication() throws Exception {
    final String refNumber = "ref123";
    final TransactionStatus mockStatus = new TransactionStatus();
    mockStatus.setSubmissionStatus("SUCCESS");
    mockStatus.setReferenceNumber(refNumber);
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    final ApplicationDetail mockCase = new ApplicationDetail();
    mockCase.setCaseReferenceNumber(refNumber);
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(mockCase);

    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection());

    // An amendment has its own cleanup: the new-application cleanup must not also run.
    verify(applicationService, never()).removeSubmittedApplication(anyString(), any());
  }

  @Test
  @DisplayName("Test addCaseSubmission - Case not confirmed does not remove the draft")
  void testAddCaseSubmission_CaseNotConfirmedDoesNotRemoveApplication() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus(); // No reference number set
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    mockMvc
        .perform(
            get("/application/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk());

    // The submission is still in flight - the draft must survive until EBS confirms the case.
    verify(applicationService, never()).removeSubmittedApplication(anyString(), any());
  }

  @Test
  @DisplayName("Test addCaseSubmission - Amendment not confirmed, poll continues")
  void testAddCaseSubmission_AmendmentNotConfirmed() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus(); // No reference number set
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS))
        .andExpect(model().attribute(ACTIVE_CASE, activeCase));

    verify(applicationService, times(1)).getCaseStatus(anyString());
    verify(session, times(0)).removeAttribute(SUBMISSION_TRANSACTION_ID);
  }

  @Test
  @DisplayName("Test addCaseSubmission - Undertaking not confirmed, poll continues")
  void testAddCaseSubmission_UndertakingNotConfirmed() throws Exception {
    final TransactionStatus mockStatus = new TransactionStatus();
    when(applicationService.getCaseStatus(anyString())).thenReturn(Mono.just(mockStatus));

    mockMvc
        .perform(
            get("/amendments/submit-case/undertaking")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS))
        .andExpect(model().attribute("submissionStatusUrl", "/amendments/submit-case/undertaking"))
        .andExpect(request().sessionAttribute(SUBMISSION_POLL_COUNT, 1))
        .andExpect(request().sessionAttribute(SUBMISSION_TRANSACTION_ID, "transaction123"));

    verify(applicationService, times(1)).getCaseStatus("transaction123");
    verify(applicationService, never()).removeSubmittedAmendment(anyString(), any(), any());
  }

  @Test
  @DisplayName("Test clientUpdateSubmitted - Removes session attributes and redirects to home")
  void testClientUpdateSubmitted() throws Exception {
    mockMvc
        .perform(post("/application/submit-case/confirmed").sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/home"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(
                    APPLICATION,
                    APPLICATION_DETAILS,
                    APPLICATION_SUMMARY,
                    APPLICATION_COSTS,
                    APPLICATION_FORM_DATA,
                    CASE,
                    ACTIVE_CASE,
                    APPLICATION_ID));
  }

  @Test
  @DisplayName(
      "Test clientUpdateSubmitted - Removes session attributes and redirects to case overview")
  void testCaseSubmittedRedirectToCaseOverview() throws Exception {
    mockMvc
        .perform(post("/amendments/submit-case/confirmed").sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/case/overview"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(
                    APPLICATION,
                    APPLICATION_DETAILS,
                    APPLICATION_SUMMARY,
                    APPLICATION_COSTS,
                    APPLICATION_FORM_DATA))
        .andExpect(request().sessionAttribute(ACTIVE_CASE, activeCase));
  }

  private static final OutcomeSubmissionState SENT_OUTCOME =
      new OutcomeSubmissionState("ref123", 123, "transaction123", 42, List.of(7));

  @Test
  @DisplayName("Confirmed outcome removes what was sent and refreshes the case for the overview")
  void confirmedOutcomeRemovesItsDraftAndRefreshesTheCase() throws Exception {
    final TransactionStatus status =
        new TransactionStatus().submissionStatus("SUCCESS").referenceNumber("ref123");
    when(applicationService.getCaseStatus("transaction123")).thenReturn(Mono.just(status));
    final ApplicationDetail refreshedCase = new ApplicationDetail().caseReferenceNumber("ref123");
    when(applicationService.getCase(anyString(), anyLong(), anyString())).thenReturn(refreshedCase);

    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(OUTCOME_SUMMARY, new Object())
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/submit-case/outcome/confirmed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "confirmed"))
        .andExpect(request().sessionAttribute(CASE, refreshedCase))
        .andExpect(
            request().sessionAttributeDoesNotExist(OUTCOME_SUBMISSION_SENT, OUTCOME_SUMMARY));

    verify(outcomeSubmissionService).removeSubmittedOutcome(SENT_OUTCOME, userDetail);
    // An outcome is not an amendment draft, so the amendment cleanup must not run.
    verify(applicationService, never()).removeSubmittedAmendment(any(), any(), any());
  }

  @Test
  @DisplayName("Outcome progress ignores the transaction of another submission journey")
  void outcomeProgressIgnoresTheSharedSubmissionTransaction() throws Exception {
    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "amendment-transaction")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, OutcomeSubmissionState.claimed("ref123", 123))
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(request().sessionAttribute(SUBMISSION_TRANSACTION_ID, "amendment-transaction"));

    verify(applicationService, never()).getCaseStatus(any());
    verify(outcomeSubmissionService, never()).removeSubmittedOutcome(any(), any());
  }

  @Test
  @DisplayName("Another journey's confirmed amendment leaves an outcome in progress untouched")
  void confirmedAmendmentLeavesTheOutcomeSubmission() throws Exception {
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(
            Mono.just(
                new TransactionStatus().submissionStatus("SUCCESS").referenceNumber("ref123")));
    when(applicationService.getCase(anyString(), anyLong(), anyString()))
        .thenReturn(new ApplicationDetail().caseReferenceNumber("ref123"));

    mockMvc
        .perform(
            get("/amendments/submit-case")
                .sessionAttr(SUBMISSION_TRANSACTION_ID, "transaction123")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(redirectedUrl("/amendments/submit-case/confirmed"))
        .andExpect(request().sessionAttribute(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME));

    verify(outcomeSubmissionService, never()).removeSubmittedOutcome(any(), any());
  }

  @Test
  @DisplayName("Outcome confirmed for another case is not cleaned up")
  void outcomeConfirmedForAnotherCaseIsNotCleanedUp() throws Exception {
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(
            Mono.just(
                new TransactionStatus().submissionStatus("SUCCESS").referenceNumber("other")));

    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(redirectedUrl("/amendments/submit-case/outcome/failed"));

    verify(outcomeSubmissionService, never()).removeSubmittedOutcome(any(), any());
  }

  @Test
  @DisplayName("Another provider's outcome submission is not followed")
  void anotherProvidersOutcomeSubmissionIsNotFollowed() throws Exception {
    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(
                    OUTCOME_SUBMISSION_SENT,
                    new OutcomeSubmissionState("ref123", 999, "transaction123", 42, List.of()))
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isConflict());

    verify(applicationService, never()).getCaseStatus(any());
  }

  @Test
  @DisplayName("Confirmed outcome is still confirmed when its draft cannot be removed")
  void confirmedOutcomeIsConfirmedEvenIfDraftCleanupFails() throws Exception {
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(
            Mono.just(
                new TransactionStatus().submissionStatus("SUCCESS").referenceNumber("ref123")));
    when(applicationService.getCase(anyString(), anyLong(), anyString()))
        .thenReturn(new ApplicationDetail().caseReferenceNumber("ref123"));
    doThrow(new IllegalStateException("down"))
        .when(outcomeSubmissionService)
        .removeSubmittedOutcome(SENT_OUTCOME, userDetail);

    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(redirectedUrl("/amendments/submit-case/outcome/confirmed"));
  }

  @Test
  @DisplayName("Failed outcome keeps its draft and is released so it can be submitted again")
  void failedOutcomeKeepsItsDraft() throws Exception {
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(Mono.just(new TransactionStatus().submissionStatus("ERROR")));

    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(redirectedUrl("/amendments/submit-case/outcome/failed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"))
        .andExpect(request().sessionAttributeDoesNotExist(OUTCOME_SUBMISSION_SENT));

    verify(outcomeSubmissionService, never()).removeSubmittedOutcome(any(), any());
  }

  @Test
  @DisplayName("Timed out outcome stays claimed so its progress can be followed again")
  void timedOutOutcomeStaysClaimed() throws Exception {
    when(submissionConstants.getMaxPollCount()).thenReturn(5);
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(Mono.just(new TransactionStatus().submissionStatus("PENDING")));

    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(SUBMISSION_POLL_COUNT, 5)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(redirectedUrl("/amendments/submit-case/outcome/failed"))
        .andExpect(request().sessionAttribute(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME))
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_POLL_COUNT));
  }

  @Test
  @DisplayName("Outcome submission in progress keeps polling its own status url")
  void outcomeSubmissionInProgressPollsItsOwnStatusUrl() throws Exception {
    when(applicationService.getCaseStatus("transaction123"))
        .thenReturn(Mono.just(new TransactionStatus().submissionStatus("PENDING")));
    mockMvc
        .perform(
            get("/amendments/submit-case/outcome")
                .sessionAttr(OUTCOME_SUBMISSION_SENT, SENT_OUTCOME)
                .sessionAttr(USER_DETAILS, userDetail))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionInProgress"))
        .andExpect(model().attribute("submissionStatusUrl", "/amendments/submit-case/outcome"));
  }

  @Test
  @DisplayName("Next on the outcome confirmation returns to the case overview")
  void outcomeSubmittedReturnsToCaseOverview() throws Exception {
    mockMvc
        .perform(
            post("/amendments/submit-case/outcome/confirmed")
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(redirectedUrl("/case/overview"))
        .andExpect(request().sessionAttributeDoesNotExist(SUBMISSION_RESULT));
  }

  @Test
  @DisplayName("Test clientUpdateSubmitted - Undertaking redirects to billing")
  void testUndertakingSubmittedRedirectsToBilling() throws Exception {
    mockMvc
        .perform(
            post("/amendments/submit-case/undertaking/confirmed")
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(APPLICATION, new Object())
                .sessionAttr(APPLICATION_DETAILS, new Object())
                .sessionAttr(APPLICATION_SUMMARY, new Object())
                .sessionAttr(APPLICATION_COSTS, new Object())
                .sessionAttr(APPLICATION_FORM_DATA, new Object())
                .sessionAttr(SUBMISSION_RESULT, "confirmed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/case/billing"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(
                    APPLICATION,
                    APPLICATION_DETAILS,
                    APPLICATION_SUMMARY,
                    APPLICATION_COSTS,
                    APPLICATION_FORM_DATA,
                    SUBMISSION_RESULT))
        .andExpect(request().sessionAttribute(ACTIVE_CASE, activeCase));
  }

  @Test
  @DisplayName("Test viewIncludingPollCount - Poll count within limit")
  void testViewIncludingPollCount_WithinLimit() {
    when(session.getAttribute(SUBMISSION_POLL_COUNT)).thenReturn(1);
    when(submissionConstants.getMaxPollCount()).thenReturn(5);

    final String view =
        caseSubmissionController.viewIncludingPollCount(
            session, CaseContext.APPLICATION, null, model);

    assertEquals("submissions/submissionInProgress", view);
    verify(session, times(1)).setAttribute(SUBMISSION_POLL_COUNT, 2);
    verify(model, times(1)).addAttribute("caseContext", CaseContext.APPLICATION);
  }

  @Test
  @DisplayName("Test viewIncludingPollCount - Poll count exceeded")
  void testViewIncludingPollCount_ExceededLimit() {
    when(session.getAttribute(SUBMISSION_POLL_COUNT)).thenReturn(5);
    when(submissionConstants.getMaxPollCount()).thenReturn(5);

    final String view =
        caseSubmissionController.viewIncludingPollCount(
            session, CaseContext.APPLICATION, null, model);

    assertEquals("redirect:/application/%s/failed".formatted(SUBMISSION_SUBMIT_CASE), view);
    verify(session, times(1)).removeAttribute(SUBMISSION_POLL_COUNT);
    verify(session, times(1)).removeAttribute(SUBMISSION_TRANSACTION_ID);
    verify(session, times(1)).setAttribute(SUBMISSION_RESULT, "failed");
  }

  @Test
  @DisplayName("Test undertaking poll limit redirects to its custom failed endpoint")
  void testUndertakingPollLimitRedirectsToCustomFailedEndpoint() throws Exception {
    when(submissionConstants.getMaxPollCount()).thenReturn(5);

    mockMvc
        .perform(
            get("/amendments/submit-case/undertaking")
                .sessionAttr(USER_DETAILS, userDetail)
                .sessionAttr(SUBMISSION_POLL_COUNT, 5))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/submit-case/undertaking/failed"))
        .andExpect(request().sessionAttribute(SUBMISSION_RESULT, "failed"))
        .andExpect(
            request()
                .sessionAttributeDoesNotExist(SUBMISSION_POLL_COUNT, SUBMISSION_TRANSACTION_ID));
  }

  @Test
  @DisplayName("Test viewIncludingPollCount - Poll count starts from zero")
  void testViewIncludingPollCount_StartFromZero() {
    when(session.getAttribute(SUBMISSION_POLL_COUNT)).thenReturn(null);

    final String view =
        caseSubmissionController.viewIncludingPollCount(
            session, CaseContext.APPLICATION, null, model);

    assertEquals("submissions/submissionInProgress", view);
    verify(session, times(1)).setAttribute(SUBMISSION_POLL_COUNT, 1);
    verify(model, times(1)).addAttribute("caseContext", CaseContext.APPLICATION);
  }

  @Test
  @DisplayName("Test submissionFailed - Application context - Submit Case")
  void testSubmissionFailed_Application_SubmitCase() throws Exception {
    mockMvc
        .perform(post("/application/submit-case/failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/case-details"));
  }

  @Test
  @DisplayName("Test submissionFailed - Amendment context")
  void testSubmissionFailed_Amendment() throws Exception {
    mockMvc
        .perform(post("/amendments/submit-case/failed"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/case/overview"));
  }

  @Test
  @DisplayName("Test submissionFailed - Undertaking redirects to billing")
  void testSubmissionFailed_Undertaking() throws Exception {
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
  @DisplayName("Test submissionsFailed GET")
  void testSubmissionsFailed() throws Exception {
    mockMvc
        .perform(get("/application/submit-case/failed"))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionFailed"))
        .andExpect(model().attribute("submissionType", SUBMISSION_SUBMIT_CASE))
        .andExpect(model().attribute("caseContext", CaseContext.APPLICATION))
        .andExpect(model().attribute("failureUrl", "/application/submit-case/failed"));
  }

  @Test
  @DisplayName("Test undertaking submissionsFailed GET uses its custom failure action")
  void testUndertakingSubmissionsFailed() throws Exception {
    mockMvc
        .perform(get("/amendments/submit-case/undertaking/failed"))
        .andExpect(status().isOk())
        .andExpect(view().name("submissions/submissionFailed"))
        .andExpect(model().attribute("submissionType", SUBMISSION_SUBMIT_CASE))
        .andExpect(model().attribute("caseContext", CaseContext.AMENDMENTS))
        .andExpect(model().attribute("failureUrl", "/amendments/submit-case/undertaking/failed"));
  }
}
