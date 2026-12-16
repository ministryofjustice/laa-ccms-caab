package uk.gov.laa.ccms.caab.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.MEANS_REASSESSMENT_APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.AssessmentModelUtils.buildAssessmentDetail;
import static uk.gov.laa.ccms.caab.util.CaabModelUtils.buildApplicationDetail;
import static uk.gov.laa.ccms.caab.util.EbsModelUtils.buildUserDetail;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.format.support.FormattingConversionService;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalExceptionHandler;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentCheckpointDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetails;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.billing.StatementOfAccountDisplay;
import uk.gov.laa.ccms.caab.config.UserRole;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.constants.FunctionConstants;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRulebase;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.opa.context.ContextToken;
import uk.gov.laa.ccms.caab.opa.util.SecurityUtils;
import uk.gov.laa.ccms.caab.security.RefusedActionSession;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.AssessmentService;
import uk.gov.laa.ccms.caab.service.BillingService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.AssessmentSummaryAttributeLookupValueDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupDetail;
import uk.gov.laa.ccms.data.model.AssessmentSummaryEntityLookupValueDetail;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
@WebAppConfiguration
public class AssessmentControllerTest {

  @Mock private AssessmentService assessmentService;

  @Mock private ApplicationService applicationService;

  @Mock private LookupService lookupService;

  @Mock private ClientService clientService;

  @Mock private BillingService billingService;

  @Mock private SecurityUtils contextSecurityUtil;
  @Mock private MessageSource messageSource;
  @Mock private SecurityEventLogger securityEventLogger;

  @InjectMocks private AssessmentController assessmentController;

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext webApplicationContext;

  @BeforeEach
  public void setup() {
    assessmentController.owdUrl = "http://example.com";
    assessmentController.interviewStyling = "interview-styling.css";
    assessmentController.fontStyling = "font-styling.css";
    assessmentController.interviewJavascript = "interview-javascript.js";
    assessmentController.interviewJquery = "jquery-3.6.3.min.js";
    assessmentController.owdRedirectUrl = "http://localhost:8010";

    final FormattingConversionService conversionService = new FormattingConversionService();
    conversionService.addConverter(String.class, CaseContext.class, CaseContext::fromPathValue);

    this.mockMvc =
        standaloneSetup(assessmentController).setConversionService(conversionService).build();
  }

  /** Holds VC and AC, which a means or merits assessment of an amendment needs. */
  private static final UserDetail userDetails =
      buildUserDetail()
          .functions(List.of(UserRole.VIEW_CASE_DETAILS.getCode(), UserRole.AMEND_CASE.getCode()));

  /** Holds what /case/billing/bill requires, so the bill interview is reachable. */
  private static final UserDetail billUser =
      buildUserDetail().functions(List.of("VC", "CB", FunctionConstants.ADD_UPDATE_BILL));

  /** Holds what /case/billing/poa requires. */
  private static final UserDetail poaUser =
      buildUserDetail().functions(List.of("VC", "CB", FunctionConstants.ADD_UPDATE_POA));

  private static final ActiveCase activeCase =
      ActiveCase.builder().caseReferenceNumber("testCaseReferenceNumber").build();

  @Test
  public void assessmentRemoveDisplaysCorrectView() throws Exception {
    this.mockMvc
        .perform(get("/application/assessments/testCategory/remove"))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-remove"))
        .andExpect(model().attribute("assessment", "testCategory"));
  }

  @ParameterizedTest
  @CsvSource({"merits", "means"})
  public void assessmentRemovePostRedirectsToSummaryWhenAssessmentExists(final String category)
      throws Exception {
    when(assessmentService.deleteAssessments(any(), any(), any(), any())).thenReturn(Mono.empty());

    this.mockMvc
        .perform(
            post("/application/assessments/%s/remove".formatted(category))
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andDo(print())
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/sections"));
  }

  @Test
  public void assessmentGet_validAssessment() throws Exception {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));

    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);

    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn("returnLinkText");

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    mockMvc
        .perform(request)
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-get"))
        .andExpect(model().attributeExists("checkpoint"))
        .andExpect(model().attributeExists("cancelUrl"))
        .andExpect(model().attributeExists("owdUrl"))
        .andExpect(model().attributeExists("frameTitle"))
        .andExpect(model().attributeExists("returnLinkText"))
        .andExpect(model().attributeExists("deploymentName"))
        .andExpect(model().attributeExists("interviewsCSS"))
        .andExpect(model().attributeExists("fontsCSS"))
        .andExpect(model().attributeExists("interviewsJS"))
        .andExpect(model().attributeExists("interviewsJQuery"))
        .andExpect(model().attributeExists("params"))
        .andExpect(model().attributeExists("submitReturnUrl"))
        .andExpect(model().attributeExists("username"))
        .andExpect(model().attributeExists("resumeId"))
        .andExpect(model().attributeExists("assessmentType"));
  }

  @Test
  public void assessmentGet_recordsTheLaunchIdItGivesTheConnector() throws Exception {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn("returnLinkText");

    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));

    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, userDetails);
    session.setAttribute(APPLICATION_ID, "applicationId");
    session.setAttribute(ACTIVE_CASE, activeCase);

    mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "means")
                .param("invoked-from", "summary")
                .session(session))
        .andExpect(status().isOk());

    final ArgumentCaptor<String> launchId = ArgumentCaptor.forClass(String.class);
    verify(contextSecurityUtil)
        .createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            launchId.capture(),
            anyString());
    assertEquals(
        launchId.getValue(),
        session.getAttribute(
            AssessmentController.assessmentLaunchKey(AssessmentRulebase.MEANS, "1")));
  }

  @Test
  public void assessmentGet_resumesTheMostRecentPrepopSession() throws Exception {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn("returnLinkText");

    // An abandoned attempt leaves more than one prepop session on the case. The stale one is
    // returned first here, so resuming whichever came back first would pick the wrong session.
    final AssessmentDetail stale =
        buildAssessmentDetail(Date.from(Instant.parse("2026-01-01T00:00:00Z")));
    stale.setId(1L);
    final AssessmentDetail mostRecent =
        buildAssessmentDetail(Date.from(Instant.parse("2026-06-01T00:00:00Z")));
    mostRecent.setId(2L);

    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(
            Mono.just(new AssessmentDetails().addContentItem(stale).addContentItem(mostRecent)));

    mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "means")
                .param("invoked-from", "summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION_ID, "applicationId")
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(model().attribute("resumeId", "2"));
  }

  @Test
  public void assessmentGet_meansReassessment_usesInMemorySessionApplication() throws Exception {
    // The means reassessment holds its application in memory (no persisted draft / no id), so the
    // assessment uses the session application. The emergency application is re-typed as substantive
    // and the reassessment flag is passed true (old PUI StartOpaReassessment, CR217).
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    application.setCaseReferenceNumber("CASE123");
    application.setApplicationType(new ApplicationType().id("EMER").displayValue("Emergency"));

    final ApplicationDetail ebsCase = new ApplicationDetail().caseReferenceNumber("CASE123");

    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));

    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));

    mockMvc
        .perform(
            get("/amendments/assessments")
                .param("assessment", "means")
                .param("invoked-from", "CCMS_MNA05")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION, application)
                .sessionAttr(MEANS_REASSESSMENT_APPLICATION, application)
                .sessionAttr(CASE, ebsCase)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk());

    // The in-memory application is used (no getApplication call), re-typed as substantive, and the
    // reassessment flag is passed true so the "do not reuse" strip is skipped.
    final ArgumentCaptor<ApplicationDetail> captor =
        ArgumentCaptor.forClass(ApplicationDetail.class);
    verify(assessmentService)
        .startAssessment(captor.capture(), any(), any(), any(), eq(true), isNull());
    assertEquals("SUB", captor.getValue().getApplicationType().getId());
    verify(applicationService, never()).getApplication(anyString());
  }

  @ParameterizedTest(name = "draft submitted={0}, session case={1} -> {2}")
  @CsvSource({
    // caab-api does not persist submitted, so a matching session case supplies it
    ",1,true",
    // a value the draft already carries is kept
    "false,1,false",
    // a session case for another case reference must not supply it
    ",2,"
  })
  void assessmentGet_amendment_takesSubmittedFlagFromMatchingSessionCase(
      final Boolean draftSubmitted, final String sessionCaseReference, final Boolean expected)
      throws Exception {
    final ApplicationDetail draft = buildApplicationDetail(1, true, new Date());
    draft.setSubmitted(draftSubmitted);
    when(applicationService.getApplication(anyString())).thenReturn(Mono.just(draft));

    final ApplicationDetail sessionCase =
        new ApplicationDetail().caseReferenceNumber(sessionCaseReference).submitted(true);

    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));

    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));

    mockMvc
        .perform(
            get("/amendments/assessments")
                .param("assessment", "merits")
                .param("invoked-from", "summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION_ID, "applicationId")
                .sessionAttr(CASE, sessionCase)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk());

    final ArgumentCaptor<ApplicationDetail> captor =
        ArgumentCaptor.forClass(ApplicationDetail.class);
    verify(assessmentService)
        .startAssessment(captor.capture(), any(), any(), any(), eq(false), isNull());
    assertEquals(expected, captor.getValue().getSubmitted());
  }

  @Test
  @DisplayName("An amendment the case overview left in the session is not a reassessment")
  void assessmentGet_caseOverviewAmendmentIsNotAReassessment() throws Exception {
    final ApplicationDetail amendment =
        buildApplicationDetail(1, true, new Date()).caseReferenceNumber("CASE123").amendment(true);

    assertRefusedLikeTheRouteRules(
        get("/amendments/assessments")
            .param("assessment", "means")
            .param("invoked-from", "CCMS_MNA05")
            .sessionAttr(
                USER_DETAILS,
                buildUserDetail().functions(List.of(UserRole.VIEW_CASE_DETAILS.getCode())))
            .sessionAttr(APPLICATION, amendment)
            .sessionAttr(CASE, new ApplicationDetail().caseReferenceNumber("CASE123"))
            .sessionAttr(ACTIVE_CASE, activeCase));
    verify(assessmentService, never())
        .startAssessment(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  @DisplayName("A persisted application cannot be assessed as a means reassessment")
  void assessmentGet_claimedReassessmentWithoutOneOpenIsRefused() throws Exception {
    assertRefusedLikeTheRouteRules(
        get("/amendments/assessments")
            .param("assessment", "means")
            .param("invoked-from", "CCMS_MNA05")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase));
    verify(assessmentService, never())
        .startAssessment(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  @DisplayName("A held means reassessment is run as one whatever the request's invoked-from")
  void assessmentGet_heldReassessmentIgnoresTheRequestedInvokedFrom() throws Exception {
    final ApplicationDetail application = buildApplicationDetail(1, true, new Date());
    application.setCaseReferenceNumber("CASE123");
    application.setApplicationType(new ApplicationType().id("EMER").displayValue("Emergency"));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            eq("CCMS_MNA05"),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));

    mockMvc
        .perform(
            get("/amendments/assessments")
                .param("assessment", "means")
                .param("invoked-from", "summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION, application)
                .sessionAttr(MEANS_REASSESSMENT_APPLICATION, application)
                .sessionAttr(CASE, new ApplicationDetail().caseReferenceNumber("CASE123"))
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk());

    final ArgumentCaptor<ApplicationDetail> captor =
        ArgumentCaptor.forClass(ApplicationDetail.class);
    verify(assessmentService)
        .startAssessment(captor.capture(), any(), any(), any(), eq(true), isNull());
    assertEquals("SUB", captor.getValue().getApplicationType().getId());
  }

  @Test
  public void assessmentGet_meansReassessment_rejectsStaleSessionApplication() {
    // A session application left over from a different case must not be used.
    final ApplicationDetail application =
        buildApplicationDetail(1, true, new Date()).caseReferenceNumber("OTHER-CASE");
    final ApplicationDetail ebsCase = new ApplicationDetail().caseReferenceNumber("CASE123");

    final MockHttpServletRequestBuilder request =
        get("/amendments/assessments")
            .param("assessment", "means")
            .param("invoked-from", "CCMS_MNA05")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION, application)
            .sessionAttr(MEANS_REASSESSMENT_APPLICATION, application)
            .sessionAttr(CASE, ebsCase)
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals(
        "Session application does not match the current case", exception.getCause().getMessage());
    verify(assessmentService, never()).startAssessment(any(), any(), any(), any(), anyBoolean());
  }

  @Test
  public void assessmentGet_applicationNotFound() {
    when(applicationService.getApplication(anyString())).thenReturn(Mono.empty());

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve application", exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_billing_runsAgainstTheEbsCaseAndResumesTheCopiedPrepopulation()
      throws Exception {
    final ApplicationDetail ebsCase =
        buildApplicationDetail(1, true, new Date())
            .caseReferenceNumber("CASE123")
            .availableFunctions(List.of(FunctionConstants.ADD_UPDATE_BILL));

    final StatementOfAccountDisplay statementOfAccount = new StatementOfAccountDisplay();
    when(billingService.getStatementOfAccountDisplay(eq("CASE123"), any(), any()))
        .thenReturn(statementOfAccount);
    when(billingService.getAllocatedCostLimit(eq(statementOfAccount), any()))
        .thenReturn(new BigDecimal("1750.00"));

    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));

    final AssessmentDetail copiedPrepop = buildAssessmentDetail(new Date());
    copiedPrepop.setId(4242L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(copiedPrepop)));

    mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "billing")
                .param("invoked-from", "CCMS_CB03")
                .sessionAttr(USER_DETAILS, billUser)
                .sessionAttr(CASE, ebsCase)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-get"))
        .andExpect(model().attribute("assessmentType", "BILLING"))
        .andExpect(model().attribute("cancelUrl", "/civil/case/billing/bill"))
        .andExpect(model().attribute("returnLinkText", "Return to bill details"))
        .andExpect(model().attribute("resumeId", "4242"));

    verify(applicationService, never()).getApplication(anyString());
    verify(assessmentService)
        .startAssessment(
            any(),
            eq(AssessmentRulebase.BILLING),
            any(),
            any(),
            eq(false),
            eq(new BigDecimal("1750.00")));
  }

  @Test
  public void assessmentGet_poa_runsAgainstTheEbsCaseAndPrepopulatesTheAllocatedCostLimit()
      throws Exception {
    // The POA journey is started from the case statement of account, so it runs against the EBS
    // case held in the session rather than against a draft application, and it feeds the
    // allocated cost limit into the rulebase.
    final ApplicationDetail ebsCase =
        buildApplicationDetail(1, true, new Date())
            .caseReferenceNumber("CASE123")
            .availableFunctions(List.of(FunctionConstants.ADD_UPDATE_POA));

    final StatementOfAccountDisplay statementOfAccount = new StatementOfAccountDisplay();
    when(billingService.getStatementOfAccountDisplay(eq("CASE123"), any(), any()))
        .thenReturn(statementOfAccount);
    when(billingService.getAllocatedCostLimit(eq(statementOfAccount), any()))
        .thenReturn(new BigDecimal("2500.00"));

    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));

    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));

    mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "poa")
                .param("invoked-from", "CCMS_POA01")
                .sessionAttr(USER_DETAILS, poaUser)
                .sessionAttr(CASE, ebsCase)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-get"))
        .andExpect(model().attribute("assessmentType", "POA"))
        // The interview returns the user to the POA details screen, not to an application.
        .andExpect(model().attribute("cancelUrl", "/civil/case/billing/poa"))
        .andExpect(model().attribute("returnLinkText", "Return to POA details"));

    // No draft application is loaded - the EBS case is used directly.
    verify(applicationService, never()).getApplication(anyString());
    verify(assessmentService)
        .startAssessment(
            any(),
            eq(AssessmentRulebase.POA),
            any(),
            any(),
            eq(false),
            eq(new BigDecimal("2500.00")));
  }

  @Test
  public void assessmentGet_poa_rejectedWhenTheCaseDoesNotCarryThePoaFunction() {
    // The interview URL is reachable directly, so it must re-check the case function itself.
    final ApplicationDetail ebsCase =
        buildApplicationDetail(1, true, new Date())
            .caseReferenceNumber("CASE123")
            .availableFunctions(List.of(FunctionConstants.BILLING));

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "poa")
            .param("invoked-from", "CCMS_POA01")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(CASE, ebsCase)
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals(
        "User is not authorised to run the POA assessment for this case",
        exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_billing_rejectedWhenTheUserDoesNotHoldTheBillFunction()
      throws Exception {
    // The case supports billing, but this user does not hold it. The interview sits under
    // /application, which carries no user-function rule, so without this check a user with only
    // VC could start it.
    final ApplicationDetail ebsCase =
        buildApplicationDetail(1, true, new Date())
            .caseReferenceNumber("CASE123")
            .availableFunctions(List.of(FunctionConstants.ADD_UPDATE_BILL));

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "billing")
            .param("invoked-from", "CCMS_CB03")
            .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of("VC")))
            .sessionAttr(CASE, ebsCase)
            .sessionAttr(ACTIVE_CASE, activeCase);

    assertRefusedLikeTheRouteRules(request);
  }

  @Test
  public void assessmentGet_poa_rejectedWhenTheUserDoesNotHoldCaseBills() throws Exception {
    final ApplicationDetail ebsCase =
        buildApplicationDetail(1, true, new Date())
            .caseReferenceNumber("CASE123")
            .availableFunctions(List.of(FunctionConstants.ADD_UPDATE_POA));

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "poa")
            .param("invoked-from", "CCMS_POA01")
            .sessionAttr(
                USER_DETAILS,
                buildUserDetail().functions(List.of("VC", FunctionConstants.ADD_UPDATE_POA)))
            .sessionAttr(CASE, ebsCase)
            .sessionAttr(ACTIVE_CASE, activeCase);

    assertRefusedLikeTheRouteRules(request);
  }

  @Test
  public void assessmentGet_unknownAssessment() {
    // The assessment type is validated before any data is loaded, so no application is fetched.
    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "unknown")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Invalid assessment type", exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_clientNotFound() {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.empty());
    when(clientService.getClient(anyString())).thenReturn(Mono.empty());

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve client details", exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_assessmentDetailsNotFound() {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.empty());

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve assessment details", exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_cleansAndSavesPrepopAssessmentWhenCheckpointResetRequired()
      throws Exception {
    final ApplicationDetail applicationDetail = buildApplicationDetail(1, true, new Date());
    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(123L);
    assessmentDetail.setCheckpoint(new AssessmentCheckpointDetail());

    when(applicationService.getApplication(anyString())).thenReturn(Mono.just(applicationDetail));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));
    when(assessmentService.isAssessmentCheckpointToBeDeleted(any(), any())).thenReturn(true);
    when(assessmentService.saveAssessment(any(), any())).thenReturn(Mono.empty());
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn("returnLinkText");

    this.mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "merits")
                .param("invoked-from", "summary")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION_ID, "applicationId")
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-get"));

    verify(assessmentService).cleanupData(assessmentDetail, applicationDetail);
    verify(assessmentService).saveAssessment(userDetails, assessmentDetail);
  }

  @Test
  public void assessmentGet_prepopAssessmentNotFound() {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date())));
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails()));

    final MockHttpServletRequestBuilder request =
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase);

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve assessment details", exception.getCause().getMessage());
  }

  @ParameterizedTest
  @CsvSource({
    "application,/confirm",
    "application,/confirm/caseSummary.do",
    "amendments,/confirm",
    "amendments,/confirm/caseSummary.do"
  })
  public void assessmentConfirmDisplaysCorrectView(String caseContext, String suffix)
      throws Exception {
    final String token = "someToken";
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-1");

    // Setup mock data for parent summary lookups
    final AssessmentSummaryEntityLookupValueDetail parentSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    parentSummaryLookup.setName("PROCEEDING");
    parentSummaryLookup.setDisplayName("Proceeding");
    parentSummaryLookup.setEntityLevel(1);
    parentSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("PROCEEDING_NAME")
            .displayName("Proceeding Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> parentSummaryLookups =
        List.of(parentSummaryLookup);

    // Setup mock data for child summary lookups
    final AssessmentSummaryEntityLookupValueDetail childSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    childSummaryLookup.setName("CHILD_ENTITY");
    childSummaryLookup.setDisplayName("Child Entity");
    childSummaryLookup.setEntityLevel(2);
    childSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("CHILD_NAME")
            .displayName("Child Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> childSummaryLookups =
        List.of(childSummaryLookup);

    final AssessmentSummaryEntityLookupDetail parentSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    parentSummaryLookupDetail.setContent(parentSummaryLookups);

    final AssessmentSummaryEntityLookupDetail childSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    childSummaryLookupDetail.setContent(childSummaryLookups);

    // Mock the necessary methods to return expected values
    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(parentSummaryLookupDetail));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(childSummaryLookupDetail));

    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(
            Mono.just(new AssessmentDetails().addContentItem(buildAssessmentDetail(new Date()))));
    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(new ArrayList<>());

    final MockHttpServletRequestBuilder request =
        get("/" + caseContext + "/assessments" + suffix)
            .param("val", token)
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase)
            .sessionAttr(
                AssessmentController.assessmentLaunchKey(
                    AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
                "launch-1");

    this.mockMvc
        .perform(request)
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-confirm"))
        .andExpect(model().attributeExists("summary"));
    verify(assessmentService)
        .getAssessments(
            anyList(),
            eq(String.valueOf(userDetails.getProvider().getId())),
            eq(activeCase.getCaseReferenceNumber()));
  }

  @Test
  void financialConfirmationAllowsTheActingProviderToDifferFromTheCaseOwner() throws Exception {
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(3L);
    contextToken.setProviderId(String.valueOf(billUser.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("billing-launch");

    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(lookupService.getAssessmentSummaryAttributes(anyString()))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(
            Mono.just(new AssessmentDetails().addContentItem(buildAssessmentDetail(new Date()))));
    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(new ArrayList<>());

    final ActiveCase caseOwnedByAnotherProvider =
        ActiveCase.builder()
            .caseReferenceNumber(activeCase.getCaseReferenceNumber())
            .providerId(billUser.getProvider().getId() + 1)
            .build();

    mockMvc
        .perform(
            get("/application/assessments/confirm")
                .param("val", "token")
                .header("Sec-Fetch-Mode", "cors")
                .sessionAttr(USER_DETAILS, billUser)
                .sessionAttr(ACTIVE_CASE, caseOwnedByAnotherProvider)
                .sessionAttr(
                    AssessmentController.assessmentLaunchKey(
                        AssessmentRulebase.BILLING, activeCase.getCaseReferenceNumber()),
                    "billing-launch"))
        .andExpect(status().isOk())
        .andExpect(view().name("application/assessments/assessment-confirm"));

    verify(assessmentService)
        .getAssessments(
            anyList(),
            eq(String.valueOf(billUser.getProvider().getId())),
            eq(activeCase.getCaseReferenceNumber()));
  }

  static Stream<Arguments> refusedConfirmations() {
    return Stream.of(
            "/application/assessments/confirm",
            "/application/assessments/confirm/caseSummary.do",
            "/amendments/assessments/confirm",
            "/amendments/assessments/confirm/caseSummary.do")
        .flatMap(
            path ->
                Stream.of(
                        "provider",
                        "case",
                        "blankProvider",
                        "blankCase",
                        "missingUser",
                        "missingActiveCase",
                        "missingProvider",
                        "missingProviderId",
                        "blankActiveCase",
                        "staleProviderCase",
                        "nullToken",
                        "nullRulebase",
                        "invalidToken",
                        "rulebase",
                        "missingLaunch",
                        "staleLaunch")
                    .map(reason -> Arguments.of(path, reason)));
  }

  @ParameterizedTest
  @MethodSource("refusedConfirmations")
  void assessmentConfirmRejectsUnboundTokensBeforeAnyDataCalls(String path, String reason)
      throws Exception {
    ContextToken token = new ContextToken();
    token.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    token.setCaseId(activeCase.getCaseReferenceNumber());
    token.setRulebaseId(1L);
    token.setEzgovId("launch-1");
    switch (reason) {
      case "provider" -> token.setProviderId("another-provider");
      case "case" -> token.setCaseId("another-case");
      case "blankProvider" -> token.setProviderId("");
      case "blankCase" -> token.setCaseId("");
      case "rulebase" -> token.setRulebaseId(999L);
      case "nullRulebase" -> token.setRulebaseId(null);
      case "missingLaunch" -> token.setEzgovId(null);
      case "staleLaunch" -> token.setEzgovId("launch-0");
      default -> {}
    }
    if ("invalidToken".equals(reason)) {
      when(contextSecurityUtil.createContextToken(anyString()))
          .thenThrow(new CaabApplicationException("Failed to process assessment token"));
    } else {
      when(contextSecurityUtil.createContextToken(anyString()))
          .thenReturn("nullToken".equals(reason) ? null : token);
    }
    var request = get(path).param("val", "sensitive-token").header("Sec-Fetch-Mode", "cors");
    if (!"missingUser".equals(reason)) {
      UserDetail sessionUser =
          switch (reason) {
            case "missingProvider" -> new UserDetail();
            case "missingProviderId" -> new UserDetail().provider(new BaseProvider());
            default -> userDetails;
          };
      request.sessionAttr(USER_DETAILS, sessionUser);
    }
    if (!"missingActiveCase".equals(reason)) {
      ActiveCase sessionCase =
          switch (reason) {
            case "blankActiveCase" -> ActiveCase.builder().caseReferenceNumber("").build();
            case "staleProviderCase" ->
                ActiveCase.builder()
                    .caseReferenceNumber(activeCase.getCaseReferenceNumber())
                    .providerId(456)
                    .build();
            default -> activeCase;
          };
      request.sessionAttr(ACTIVE_CASE, sessionCase);
    }
    request.sessionAttr(
        AssessmentController.assessmentLaunchKey(
            AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
        "launch-1");
    mockMvc.perform(request).andExpect(status().isForbidden());
    verifyNoInteractions(assessmentService, lookupService);
    verify(securityEventLogger).authorisationDenied(any());
  }

  @Test
  public void assessmentConfirm_confirmsAgainstTheMostRecentAssessment() throws Exception {
    final String token = "token";
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-2");

    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);

    final AssessmentDetail stale =
        buildAssessmentDetail(Date.from(Instant.parse("2026-01-01T00:00:00Z")));
    stale.setId(1L);
    final AssessmentDetail mostRecent =
        buildAssessmentDetail(Date.from(Instant.parse("2026-06-01T00:00:00Z")));
    mostRecent.setId(2L);

    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(
            Mono.just(new AssessmentDetails().addContentItem(stale).addContentItem(mostRecent)));
    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(new ArrayList<>());

    final MockHttpSession session = confirmSession("launch-2");

    // The confirmation is loaded twice, as by a browser refresh.
    for (int i = 0; i < 2; i++) {
      this.mockMvc
          .perform(
              get("/application/assessments/confirm/caseSummary.do")
                  .param("val", token)
                  .session(session))
          .andExpect(status().isOk());
    }

    final ArgumentCaptor<AssessmentDetail> captor = ArgumentCaptor.forClass(AssessmentDetail.class);
    verify(assessmentService, times(2))
        .getAssessmentSummaryToDisplay(captor.capture(), any(), any());
    assertThat(captor.getValue().getId()).isEqualTo(2L);

    // Each confirmation of the current launch releases, against the most recent assessment and as
    // the session user, as a second INCOMPLETE submit of the same interview also needs.
    verify(assessmentService, times(2))
        .clearCheckpointAfterIncompleteSubmit(
            eq(AssessmentRulebase.MEANS), eq(mostRecent), eq(userDetails.getLoginId()));
  }

  @Test
  public void assessmentConfirm_confirmationOfAnEarlierLaunchIsRefusedBeforeDataCalls()
      throws Exception {
    // An old confirmation reloaded after the interview was reopened: the session now records the
    // newer launch, whose checkpoint holds the answers given since.
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(2L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-1");

    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);

    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, userDetails);
    session.setAttribute(ACTIVE_CASE, activeCase);
    session.setAttribute(
        AssessmentController.assessmentLaunchKey(
            AssessmentRulebase.MERITS, activeCase.getCaseReferenceNumber()),
        "launch-2");

    this.mockMvc
        .perform(
            get("/application/assessments/confirm/caseSummary.do")
                .param("val", "token")
                .header("Sec-Fetch-Mode", "cors")
                .session(session))
        .andExpect(status().isForbidden());

    verifyNoInteractions(assessmentService, lookupService);
    verify(securityEventLogger).authorisationDenied(any());
    assertEquals(
        "launch-2",
        session.getAttribute(
            AssessmentController.assessmentLaunchKey(
                AssessmentRulebase.MERITS, activeCase.getCaseReferenceNumber())));
  }

  @Test
  void assessmentConfirm_rechecksLaunchBeforeReleasingCheckpoint() throws Exception {
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-1");
    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));

    final MockHttpSession session = confirmSession("launch-1");
    final AssessmentDetail assessment = buildAssessmentDetail(new Date());
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenAnswer(
            invocation -> {
              session.setAttribute(
                  AssessmentController.assessmentLaunchKey(
                      AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
                  "launch-2");
              return Mono.just(new AssessmentDetails().addContentItem(assessment));
            });

    mockMvc
        .perform(
            get("/application/assessments/confirm")
                .param("val", "token")
                .header("Sec-Fetch-Mode", "cors")
                .session(session))
        .andExpect(status().isForbidden());

    verify(assessmentService, never()).clearCheckpointAfterIncompleteSubmit(any(), any(), any());
    verify(securityEventLogger).authorisationDenied(any());
  }

  @Test
  public void assessmentConfirm_aReleaseThatFailsCanBeRetriedByReloading() throws Exception {
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-2");

    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);

    final AssessmentDetail assessment = buildAssessmentDetail(new Date());
    assessment.setId(1L);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessment)));
    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(new ArrayList<>());
    doThrow(new CaabApplicationException("assessment-api unavailable"))
        .doNothing()
        .when(assessmentService)
        .clearCheckpointAfterIncompleteSubmit(any(), any(), any());

    final MockHttpSession session = confirmSession("launch-2");
    final String launchKey =
        AssessmentController.assessmentLaunchKey(
            AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber());
    final MockHttpServletRequestBuilder request =
        get("/application/assessments/confirm/caseSummary.do")
            .param("val", "token")
            .session(session);

    assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    // The checkpoint was not released, so the launch is still the current one.
    assertEquals("launch-2", session.getAttribute(launchKey));

    this.mockMvc.perform(request).andExpect(status().isOk());

    verify(assessmentService, times(2)).clearCheckpointAfterIncompleteSubmit(any(), any(), any());
    assertEquals("launch-2", session.getAttribute(launchKey));
  }

  private static MockHttpSession confirmSession(final String currentLaunchId) {
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(USER_DETAILS, userDetails);
    session.setAttribute(APPLICATION_ID, "applicationId");
    session.setAttribute(ACTIVE_CASE, activeCase);
    session.setAttribute(
        AssessmentController.assessmentLaunchKey(
            AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
        currentLaunchId);
    return session;
  }

  @ParameterizedTest
  @CsvSource({
    "3, , VC CB",
    "4, , VC CB " + FunctionConstants.ADD_UPDATE_BILL,
    "1, CCMS_MNA05, YCA",
    "2, , YCA",
    "2, , VC"
  })
  @DisplayName("The answers page rechecks the functions the interview needed")
  void assessmentConfirmRechecksFunctions(
      final long rulebaseId, final String invokedFrom, final String functions) throws Exception {
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(rulebaseId);
    contextToken.setInvokedForm(invokedFrom);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId("testCaseReferenceNumber");
    contextToken.setEzgovId("launch-1");
    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);

    assertRefusedLikeTheRouteRules(
        get("/application/assessments/confirm")
            .param("val", "token")
            .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of(functions.split(" "))))
            .sessionAttr(ACTIVE_CASE, activeCase)
            .sessionAttr(
                AssessmentController.assessmentLaunchKey(
                    AssessmentRulebase.findById(rulebaseId), activeCase.getCaseReferenceNumber()),
                "launch-1"));
    verifyNoInteractions(assessmentService);
  }

  @Test
  @DisplayName("The open draft's answers page needs no VC")
  void assessmentConfirmAllowsOpenDraftWithoutViewCase() throws Exception {
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId("draftReference");
    contextToken.setEzgovId("launch-1");
    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(lookupService.getAssessmentSummaryAttributes(anyString()))
        .thenReturn(Mono.just(new AssessmentSummaryEntityLookupDetail()));
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(
            Mono.just(
                new AssessmentDetails()
                    .addContentItem(buildAssessmentDetail(Date.from(Instant.now())))));
    when(assessmentService.getAssessmentSummaryToDisplay(any(), any(), any()))
        .thenReturn(new ArrayList<>());

    this.mockMvc
        .perform(
            get("/application/assessments/confirm")
                .param("val", "token")
                .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of("YCA")))
                .sessionAttr(
                    ACTIVE_CASE,
                    ActiveCase.builder()
                        .caseReferenceNumber("draftReference")
                        .draftApplication(true)
                        .build())
                .sessionAttr(
                    AssessmentController.assessmentLaunchKey(
                        AssessmentRulebase.MEANS, "draftReference"),
                    "launch-1"))
        .andExpect(status().isOk());
  }

  @Test
  public void assessmentConfirm_throwsExceptionWhenAssessmentDetailsNotFound() {
    final String token = "someToken";
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-1");

    // Setup mock data for parent summary lookups
    final AssessmentSummaryEntityLookupValueDetail parentSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    parentSummaryLookup.setName("PROCEEDING");
    parentSummaryLookup.setDisplayName("Proceeding");
    parentSummaryLookup.setEntityLevel(1);
    parentSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("PROCEEDING_NAME")
            .displayName("Proceeding Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> parentSummaryLookups =
        List.of(parentSummaryLookup);

    // Setup mock data for child summary lookups
    final AssessmentSummaryEntityLookupValueDetail childSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    childSummaryLookup.setName("CHILD_ENTITY");
    childSummaryLookup.setDisplayName("Child Entity");
    childSummaryLookup.setEntityLevel(2);
    childSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("CHILD_NAME")
            .displayName("Child Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> childSummaryLookups =
        List.of(childSummaryLookup);

    final AssessmentSummaryEntityLookupDetail parentSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    parentSummaryLookupDetail.setContent(parentSummaryLookups);

    final AssessmentSummaryEntityLookupDetail childSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    childSummaryLookupDetail.setContent(childSummaryLookups);

    // Mock the necessary methods to return expected values
    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(parentSummaryLookupDetail));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(childSummaryLookupDetail));

    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(Mono.empty());

    final MockHttpServletRequestBuilder request =
        get("/application/assessments/confirm/caseSummary.do")
            .param("val", token)
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase)
            .sessionAttr(
                AssessmentController.assessmentLaunchKey(
                    AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
                "launch-1");

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve assessment data", exception.getCause().getMessage());
  }

  @Test
  public void assessmentRemovePostRedirectsToAmendmentsSummaryWhenInAmendmentsContext()
      throws Exception {
    when(assessmentService.deleteAssessments(any(), any(), any(), any())).thenReturn(Mono.empty());

    this.mockMvc
        .perform(
            post("/amendments/assessments/means/remove")
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andDo(print())
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/amendments/summary"));
  }

  @Test
  public void assessmentGetPopulatesCorrectModelForAmendments() throws Exception {
    final String assessment = "means";
    final String invokedFrom = "summary";
    final String contextToken = "someContextToken";
    final String submitReturnUrl =
        "http://localhost:8010/civil/amendments/assessments/confirm?val=" + contextToken;
    final String cancelUrl = "/civil/amendments/summary";
    final String returnLinkText = "Return to amendment summary";

    final ApplicationDetail applicationDetail = buildApplicationDetail(1, true, new Date());
    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(123L);
    assessmentDetail.setCheckpoint(new AssessmentCheckpointDetail());

    when(applicationService.getApplication(anyString())).thenReturn(Mono.just(applicationDetail));
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn(contextToken);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn(returnLinkText);

    this.mockMvc
        .perform(
            get("/amendments/assessments")
                .param("assessment", assessment)
                .param("invoked-from", invokedFrom)
                .sessionAttr(USER_DETAILS, userDetails)
                .sessionAttr(APPLICATION_ID, "applicationId"))
        .andDo(print())
        .andExpect(status().isOk())
        .andExpect(model().attribute("submitReturnUrl", submitReturnUrl))
        .andExpect(model().attribute("cancelUrl", cancelUrl))
        .andExpect(model().attribute("returnLinkText", returnLinkText));

    verify(contextSecurityUtil)
        .createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            eq("http://localhost:8010/civil/amendments/assessments/confirm"));
  }

  @Test
  public void assessmentConfirm_throwsExceptionWhenAssessmentDetailNotFound() {
    final String token = "someToken";
    final ContextToken contextToken = new ContextToken();
    contextToken.setRulebaseId(1L);
    contextToken.setProviderId(String.valueOf(userDetails.getProvider().getId()));
    contextToken.setCaseId(activeCase.getCaseReferenceNumber());
    contextToken.setEzgovId("launch-1");

    // Setup mock data for parent summary lookups
    final AssessmentSummaryEntityLookupValueDetail parentSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    parentSummaryLookup.setName("PROCEEDING");
    parentSummaryLookup.setDisplayName("Proceeding");
    parentSummaryLookup.setEntityLevel(1);
    parentSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("PROCEEDING_NAME")
            .displayName("Proceeding Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> parentSummaryLookups =
        List.of(parentSummaryLookup);

    // Setup mock data for child summary lookups
    final AssessmentSummaryEntityLookupValueDetail childSummaryLookup =
        new AssessmentSummaryEntityLookupValueDetail();
    childSummaryLookup.setName("CHILD_ENTITY");
    childSummaryLookup.setDisplayName("Child Entity");
    childSummaryLookup.setEntityLevel(2);
    childSummaryLookup.addAttributesItem(
        new AssessmentSummaryAttributeLookupValueDetail()
            .name("CHILD_NAME")
            .displayName("Child Name"));

    final List<AssessmentSummaryEntityLookupValueDetail> childSummaryLookups =
        List.of(childSummaryLookup);

    final AssessmentSummaryEntityLookupDetail parentSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    parentSummaryLookupDetail.setContent(parentSummaryLookups);

    final AssessmentSummaryEntityLookupDetail childSummaryLookupDetail =
        new AssessmentSummaryEntityLookupDetail();
    childSummaryLookupDetail.setContent(childSummaryLookups);

    // Mock the necessary methods to return expected values
    when(lookupService.getAssessmentSummaryAttributes("PARENT"))
        .thenReturn(Mono.just(parentSummaryLookupDetail));
    when(lookupService.getAssessmentSummaryAttributes("CHILD"))
        .thenReturn(Mono.just(childSummaryLookupDetail));

    when(contextSecurityUtil.createContextToken(anyString())).thenReturn(contextToken);
    when(assessmentService.getAssessments(anyList(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails())); // Empty AssessmentDetails

    final MockHttpServletRequestBuilder request =
        get("/application/assessments/confirm/caseSummary.do")
            .param("val", token)
            .sessionAttr(USER_DETAILS, userDetails)
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase)
            .sessionAttr(
                AssessmentController.assessmentLaunchKey(
                    AssessmentRulebase.MEANS, activeCase.getCaseReferenceNumber()),
                "launch-1");

    final Exception exception = assertThrows(Exception.class, () -> this.mockMvc.perform(request));

    assertInstanceOf(CaabApplicationException.class, exception.getCause());
    assertEquals("Failed to retrieve assessment details", exception.getCause().getMessage());
  }

  @Test
  public void assessmentGet_amendmentMeans_refusedWithoutViewCaseDetails() throws Exception {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date()).amendment(true)));

    assertRefusedLikeTheRouteRules(
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of()))
            .sessionAttr(APPLICATION_ID, "applicationId"));
  }

  @Test
  @DisplayName("An amendment's assessment is part of Amend Case, so it needs AC")
  void assessmentGet_amendmentRefusedWithoutAmendCase() throws Exception {
    when(applicationService.getApplication(anyString()))
        .thenReturn(Mono.just(buildApplicationDetail(1, true, new Date()).amendment(true)));

    assertRefusedLikeTheRouteRules(
        get("/amendments/assessments")
            .param("assessment", "merits")
            .param("invoked-from", "CCMS_AC01")
            .sessionAttr(
                USER_DETAILS,
                buildUserDetail().functions(List.of(UserRole.VIEW_CASE_DETAILS.getCode())))
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, activeCase));
    verify(assessmentService, never())
        .startAssessment(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  public void assessmentGet_meansReassessment_refusedWithoutViewCaseDetails() throws Exception {
    assertRefusedLikeTheRouteRules(
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "CCMS_MNA05")
            .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of()))
            .sessionAttr(APPLICATION_ID, "applicationId"));
  }

  @Test
  public void assessmentGet_retainedReassessmentSession_cannotSkipTheCheckByChangingInvokedFrom()
      throws Exception {
    // VC was refreshed away while the reassessment's session was kept. Asking for the same
    // assessment under another invoked-from must not turn the check off.
    final ApplicationDetail liveCase = buildApplicationDetail(1, false, new Date());
    liveCase.setCaseReferenceNumber("CASE123");
    when(applicationService.getApplication(anyString())).thenReturn(Mono.just(liveCase));

    assertRefusedLikeTheRouteRules(
        get("/application/assessments")
            .param("assessment", "means")
            .param("invoked-from", "summary")
            .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of()))
            .sessionAttr(APPLICATION_ID, "applicationId")
            .sessionAttr(ACTIVE_CASE, ActiveCase.builder().caseReferenceNumber("CASE123").build()));

    verify(assessmentService, never())
        .startAssessment(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  public void assessmentGet_openDraft_needsNoViewCaseDetails() throws Exception {
    final ApplicationDetail draft = buildApplicationDetail(1, false, new Date());
    draft.setCaseReferenceNumber("DRAFT123");
    when(applicationService.getApplication(anyString())).thenReturn(Mono.just(draft));
    when(contextSecurityUtil.createHubContext(
            anyString(),
            anyLong(),
            anyString(),
            anyLong(),
            anyString(),
            anyString(),
            anyString(),
            anyString()))
        .thenReturn("contextToken");
    when(clientService.getClient(anyString())).thenReturn(Mono.just(new ClientDetail()));
    final AssessmentDetail assessmentDetail = buildAssessmentDetail(new Date());
    assessmentDetail.setId(1L);
    when(assessmentService.getAssessments(any(), anyString(), anyString()))
        .thenReturn(Mono.just(new AssessmentDetails().addContentItem(assessmentDetail)));
    when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
        .thenReturn("returnLinkText");

    mockMvc
        .perform(
            get("/application/assessments")
                .param("assessment", "means")
                .param("invoked-from", "summary")
                .sessionAttr(USER_DETAILS, buildUserDetail().functions(List.of()))
                .sessionAttr(APPLICATION_ID, "applicationId")
                .sessionAttr(
                    ACTIVE_CASE,
                    ActiveCase.builder()
                        .draftApplication(true)
                        .caseReferenceNumber("DRAFT123")
                        .build()))
        .andExpect(status().isOk());
  }

  /** The refusal is handled as the route rules handle one: back to a page, with the message. */
  private void assertRefusedLikeTheRouteRules(final MockHttpServletRequestBuilder request)
      throws Exception {
    final FormattingConversionService conversionService = new FormattingConversionService();
    conversionService.addConverter(String.class, CaseContext.class, CaseContext::fromPathValue);
    final MockMvc withExceptionAdvice =
        standaloneSetup(assessmentController)
            .setConversionService(conversionService)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    final MvcResult result = withExceptionAdvice.perform(request).andReturn();

    assertEquals("/home", result.getResponse().getRedirectedUrl());
    assertTrue(RefusedActionSession.consumeNotAuthorised(result.getRequest().getSession()));
  }
}
