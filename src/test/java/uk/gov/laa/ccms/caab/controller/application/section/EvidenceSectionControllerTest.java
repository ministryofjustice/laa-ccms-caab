package uk.gov.laa.ccms.caab.controller.application.section;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasProperty;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.CcmsModule.AMENDMENT;
import static uk.gov.laa.ccms.caab.constants.CcmsModule.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DOCUMENT_TYPES;
import static uk.gov.laa.ccms.caab.constants.SendBy.ELECTRONIC;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EVIDENCE_REQUIRED;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EVIDENCE_UPLOAD_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.Errors;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalExceptionHandler;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.evidence.EvidenceRequired;
import uk.gov.laa.ccms.caab.bean.evidence.EvidenceUploadFormData;
import uk.gov.laa.ccms.caab.bean.validators.evidence.EvidenceUploadValidator;
import uk.gov.laa.ccms.caab.constants.CcmsModule;
import uk.gov.laa.ccms.caab.mapper.EvidenceMapper;
import uk.gov.laa.ccms.caab.model.BaseEvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetails;
import uk.gov.laa.ccms.caab.service.AvScanResultHandler;
import uk.gov.laa.ccms.caab.service.AvScanService;
import uk.gov.laa.ccms.caab.service.EvidenceService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
@ContextConfiguration
@WebAppConfiguration
class EvidenceSectionControllerTest {

  @Mock private EvidenceService evidenceService;

  @Mock private AvScanService avScanService;

  @Mock private AvScanResultHandler avScanResultHandler;

  @Mock private LookupService lookupService;

  @Mock private EvidenceUploadValidator evidenceUploadValidator;

  @Mock private EvidenceMapper evidenceMapper;

  @InjectMocks private EvidenceSectionController controller;

  private MockMvc mockMvc;

  private final UserDetail user =
      new UserDetail()
          .userId(1)
          .userType("testUserType")
          .loginId("testLoginId")
          .provider(new BaseProvider().id(789).name("Firm 789"));

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .setConversionService(getConversionService())
            .build();
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void viewEvidenceRequired(String caseContext) throws Exception {
    ActiveCase activeCase = buildActiveCase(caseContext);

    when(evidenceService.getDocumentsRequired(
            String.valueOf(activeCase.getApplicationId()),
            activeCase.getCaseReferenceNumber(),
            activeCase.getProviderId()))
        .thenReturn(Mono.just(Collections.emptyList()));

    when(evidenceService.getEvidenceDocumentsForCase(
            activeCase.getCaseReferenceNumber(), expectedModule(caseContext)))
        .thenReturn(Mono.just(new EvidenceDocumentDetails()));

    when(evidenceMapper.toEvidenceRequiredList(anyList(), anyList()))
        .thenReturn(Collections.emptyList());

    mockMvc
        .perform(
            get("/%s/sections/evidence".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(view().name("application/sections/evidence-section"));

    verify(evidenceService)
        .getDocumentsRequired(
            String.valueOf(activeCase.getApplicationId()),
            activeCase.getCaseReferenceNumber(),
            activeCase.getProviderId());

    verify(evidenceService)
        .getEvidenceDocumentsForCase(
            activeCase.getCaseReferenceNumber(), expectedModule(caseContext));

    verify(evidenceMapper).toEvidenceRequiredList(anyList(), anyList());
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void viewAddEvidenceScreen(String caseContext) throws Exception {
    ActiveCase activeCase = buildActiveCase(caseContext);

    List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    CommonLookupDetail documentTypesLookup =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());
    when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(Mono.just(documentTypesLookup));

    mockMvc
        .perform(
            get("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk())
        .andExpect(model().attributeExists(EVIDENCE_UPLOAD_FORM_DATA))
        .andExpect(
            model()
                .attribute(
                    EVIDENCE_UPLOAD_FORM_DATA,
                    hasProperty("ccmsModule", equalTo(expectedModule(caseContext)))))
        .andExpect(model().attribute(EVIDENCE_REQUIRED, evidenceRequired))
        .andExpect(model().attribute("evidenceTypes", documentTypesLookup.getContent()))
        .andExpect(view().name("application/evidence/evidence-add"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceTakesModuleFromRouteNotRequest(String caseContext) throws Exception {
    EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    formData.setCcmsModule(expectedModule(caseContext) == APPLICATION ? AMENDMENT : APPLICATION);

    doAnswer(
            invocation -> {
              Errors errors = (Errors) invocation.getArguments()[1];
              errors.rejectValue("file", "required.file", "Please choose a file.");
              return null;
            })
        .when(evidenceUploadValidator)
        .validate(any(), any());
    when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(Mono.just(new CommonLookupDetail()));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, List.of())
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk());

    verify(evidenceUploadValidator)
        .validate(
            argThat(
                form ->
                    ((EvidenceUploadFormData) form).getCcmsModule() == expectedModule(caseContext)),
            any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceScreenValidationFailureReturnsToUploadScreen(String caseContext)
      throws Exception {
    EvidenceUploadFormData formData = buildEvidenceUploadFormData();

    doAnswer(
            invocation -> {
              Errors errors = (Errors) invocation.getArguments()[1];
              errors.rejectValue("file", "required.file", "Please choose a file.");
              return null;
            })
        .when(evidenceUploadValidator)
        .validate(any(), any());

    List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    CommonLookupDetail documentTypesLookup =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());
    when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(Mono.just(documentTypesLookup));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk())
        .andExpect(model().attributeExists(EVIDENCE_UPLOAD_FORM_DATA))
        .andExpect(model().attribute(EVIDENCE_REQUIRED, evidenceRequired))
        .andExpect(model().attribute("evidenceTypes", documentTypesLookup.getContent()))
        .andExpect(view().name("application/evidence/evidence-add"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceScreenAvScanFailureReturnsToUploadScreen(String caseContext)
      throws Exception {
    EvidenceUploadFormData formData = buildEvidenceUploadFormData();

    when(avScanResultHandler.isScanRejected(any(EvidenceUploadFormData.class), any()))
        .thenReturn(true);

    List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    CommonLookupDetail documentTypesLookup =
        new CommonLookupDetail().addContentItem(new CommonLookupValueDetail());
    when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(Mono.just(documentTypesLookup));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk())
        .andExpect(model().attributeExists(EVIDENCE_UPLOAD_FORM_DATA))
        .andExpect(model().attribute(EVIDENCE_REQUIRED, evidenceRequired))
        .andExpect(model().attribute("evidenceTypes", documentTypesLookup.getContent()))
        .andExpect(view().name("application/evidence/evidence-add"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceScreenRegisterDocumentFailThrowsException(String caseContext)
      throws Exception {
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final String filename = formData.getFile().getOriginalFilename();

    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    when(evidenceService.registerDocument(
            formData.getDocumentType(),
            filename.substring(filename.lastIndexOf('.') + 1),
            formData.getDocumentDescription(),
            ELECTRONIC.getCode(),
            formData.getCaseReferenceNumber(),
            user.getLoginId(),
            user.getUserType()))
        .thenReturn(Mono.empty());

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().isOk())
        .andExpect(view().name("error"));

    verify(evidenceService, never())
        .addDocument(any(EvidenceDocumentDetail.class), any(String.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceScreenRegisterDocumentSuccessAddsDocumentToTds(String caseContext)
      throws Exception {
    final String registeredDocumentId = "238476";
    final String tdsId = "123";
    final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();

    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final String filename = formData.getFile().getOriginalFilename();

    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    when(evidenceService.registerDocument(
            formData.getDocumentType(),
            filename.substring(filename.lastIndexOf('.') + 1),
            formData.getDocumentDescription(),
            ELECTRONIC.getCode(),
            formData.getCaseReferenceNumber(),
            user.getLoginId(),
            user.getUserType()))
        .thenReturn(Mono.just(registeredDocumentId));

    when(evidenceMapper.toEvidenceDocumentDetail(any(EvidenceUploadFormData.class)))
        .thenReturn(evidenceDocumentDetail);

    when(evidenceService.addDocument(evidenceDocumentDetail, user.getLoginId()))
        .thenReturn(Mono.just(tdsId));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl(expectedRedirect(caseContext)));

    // Update the formData now, for comparison purposes
    formData.setRegisteredDocumentId(registeredDocumentId);

    verify(evidenceMapper).toEvidenceDocumentDetail(formData);
    verify(evidenceService).addDocument(evidenceDocumentDetail, user.getLoginId());
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceRestampsTamperedSessionFormFieldsFromAuthoritativeSession(String caseContext)
      throws Exception {
    final String registeredDocumentId = "238476";
    final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final ActiveCase activeCase = buildActiveCase(caseContext);
    final UserDetail providerUser =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId("authoritativeUser")
            .provider(new BaseProvider().id(789).name("Firm 789"));
    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    when(evidenceService.registerDocument(
            formData.getDocumentType(),
            "pdf",
            formData.getDocumentDescription(),
            ELECTRONIC.getCode(),
            activeCase.getCaseReferenceNumber(),
            providerUser.getLoginId(),
            providerUser.getUserType()))
        .thenReturn(Mono.just(registeredDocumentId));
    when(evidenceMapper.toEvidenceDocumentDetail(any(EvidenceUploadFormData.class)))
        .thenReturn(evidenceDocumentDetail);
    when(evidenceService.addDocument(evidenceDocumentDetail, providerUser.getLoginId()))
        .thenReturn(Mono.just("123"));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, providerUser)
                .param("providerId", "99999")
                .param("caseReferenceNumber", "TAMPERED_CASE")
                .param("applicationOrOutcomeId", "99999")
                .param("documentSender", "attacker")
                .param("registeredDocumentId", "TAMPERED_DOC"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl(expectedRedirect(caseContext)));

    final ArgumentCaptor<EvidenceUploadFormData> captor =
        ArgumentCaptor.forClass(EvidenceUploadFormData.class);
    verify(evidenceMapper).toEvidenceDocumentDetail(captor.capture());
    assertThat(captor.getValue().getProviderId()).isEqualTo(789);
    assertThat(captor.getValue().getCaseReferenceNumber()).isEqualTo("caseRef");
    assertThat(captor.getValue().getApplicationOrOutcomeId()).isEqualTo("123");
    assertThat(captor.getValue().getDocumentSender()).isEqualTo("authoritativeUser");
    assertThat(captor.getValue().getCcmsModule()).isEqualTo(expectedModule(caseContext));
    assertThat(captor.getValue().getRegisteredDocumentId()).isEqualTo(registeredDocumentId);
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceRejectsWhenActiveCaseBelongsToDifferentProvider(String caseContext)
      throws Exception {
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final ActiveCase activeCase = buildActiveCase(caseContext);
    final UserDetail switchedFirmUser =
        new UserDetail()
            .userId(1)
            .userType("testUserType")
            .loginId("switchedUser")
            .provider(new BaseProvider().id(111).name("Different Firm"));
    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, switchedFirmUser))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            result -> assertInstanceOf(AccessDeniedException.class, result.getResolvedException()));

    verify(evidenceService, never())
        .registerDocument(any(), any(), any(), any(), any(), any(), any());
    verify(evidenceService, never())
        .addDocument(any(EvidenceDocumentDetail.class), any(String.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceRejectsWhenUserHasNoProvider(String caseContext) throws Exception {
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final ActiveCase activeCase = buildActiveCase(caseContext);
    final UserDetail userWithoutProvider =
        new UserDetail().userId(1).userType("testUserType").loginId("noProviderUser");
    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, userWithoutProvider))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            result -> assertInstanceOf(AccessDeniedException.class, result.getResolvedException()));

    verify(evidenceService, never())
        .registerDocument(any(), any(), any(), any(), any(), any(), any());
    verify(evidenceService, never())
        .addDocument(any(EvidenceDocumentDetail.class), any(String.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void postAddEvidenceRejectsWhenActiveCaseHasNoProvider(String caseContext) throws Exception {
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    final ActiveCase activeCase = buildActiveCase(caseContext);
    activeCase.setProviderId(null);
    final List<EvidenceRequired> evidenceRequired = List.of(new EvidenceRequired("code", "desc"));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(EVIDENCE_REQUIRED, evidenceRequired)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            result -> assertInstanceOf(AccessDeniedException.class, result.getResolvedException()));

    verify(evidenceService, never())
        .registerDocument(any(), any(), any(), any(), any(), any(), any());
    verify(evidenceService, never())
        .addDocument(any(EvidenceDocumentDetail.class), any(String.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  @DisplayName("An upload is filed against the open case, whatever the form says")
  void postAddEvidenceIgnoresPostedCaseIdentity(String caseContext) throws Exception {
    final EvidenceUploadFormData formData = buildEvidenceUploadFormData();
    formData.setCaseReferenceNumber("otherCase");
    formData.setApplicationOrOutcomeId("999");
    formData.setProviderId(1);
    final EvidenceDocumentDetail evidenceDocumentDetail = new EvidenceDocumentDetail();
    when(evidenceService.registerDocument(
            any(), any(), any(), any(), eq("caseRef"), eq(user.getLoginId()), any()))
        .thenReturn(Mono.just("238476"));
    when(evidenceMapper.toEvidenceDocumentDetail(any(EvidenceUploadFormData.class)))
        .thenReturn(evidenceDocumentDetail);
    when(evidenceService.addDocument(evidenceDocumentDetail, user.getLoginId()))
        .thenReturn(Mono.just("1"));

    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(caseContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, formData)
                .sessionAttr(EVIDENCE_REQUIRED, List.of(new EvidenceRequired("code", "desc")))
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection());

    verify(evidenceService, never())
        .registerDocument(any(), any(), any(), any(), eq("otherCase"), any(), any());
    assertEquals("123", formData.getApplicationOrOutcomeId());
    assertEquals(789, formData.getProviderId());
    assertEquals(expectedModule(caseContext), formData.getCcmsModule());
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void removeEvidenceRemovesDocument(String caseContext) throws Exception {
    final Integer tdsId = 123;
    final ActiveCase activeCase = buildActiveCase(caseContext);

    mockMvc
        .perform(
            get("/%s/evidence/{evidence-document-id}/remove".formatted(caseContext), tdsId)
                .sessionAttr(ACTIVE_CASE, activeCase)
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl(expectedRedirect(caseContext)));

    verify(evidenceService)
        .removeDocument(
            String.valueOf(activeCase.getApplicationId()),
            tdsId,
            expectedModule(caseContext),
            user.getLoginId());
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void viewEvidenceDocumentStreamsContentInline(String caseContext) throws Exception {
    final Integer tdsId = 123;
    final ActiveCase activeCase = buildActiveCase(caseContext);
    final EvidenceDocumentDetail document =
        new EvidenceDocumentDetail()
            .fileName("originalName.pdf")
            .fileExtension("pdf")
            .fileData(
                Base64.getEncoder()
                    .encodeToString("the file data".getBytes(StandardCharsets.UTF_8)));

    // The document belongs to the active case, so it is authorised.
    when(evidenceService.getEvidenceDocumentsForCase(
            activeCase.getCaseReferenceNumber(), expectedModule(caseContext)))
        .thenReturn(
            Mono.just(
                new EvidenceDocumentDetails()
                    .addContentItem(new BaseEvidenceDocumentDetail().id(tdsId))));
    when(evidenceService.getEvidenceDocument(tdsId)).thenReturn(Mono.just(document));

    final String expectedDisposition =
        ContentDisposition.inline()
            .filename("originalName.pdf", StandardCharsets.UTF_8)
            .build()
            .toString();

    mockMvc
        .perform(
            get("/%s/evidence/{evidence-document-id}/view".formatted(caseContext), tdsId)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_PDF))
        .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, expectedDisposition))
        .andExpect(content().bytes("the file data".getBytes(StandardCharsets.UTF_8)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void viewEvidenceDocumentRejectsDocumentNotInActiveCase(String caseContext) throws Exception {
    final Integer tdsId = 123;
    final ActiveCase activeCase = buildActiveCase(caseContext);

    // The active case only contains a different document id, so the requested id must be rejected
    // before the file content is ever fetched.
    when(evidenceService.getEvidenceDocumentsForCase(
            activeCase.getCaseReferenceNumber(), expectedModule(caseContext)))
        .thenReturn(
            Mono.just(
                new EvidenceDocumentDetails()
                    .addContentItem(new BaseEvidenceDocumentDetail().id(999))));

    mockMvc
        .perform(
            get("/%s/evidence/{evidence-document-id}/view".formatted(caseContext), tdsId)
                .sessionAttr(ACTIVE_CASE, activeCase))
        .andExpect(view().name("error"));

    verify(evidenceService, never()).getEvidenceDocument(any());
  }

  private String expectedRedirect(String caseContext) {
    return "amendments".equals(caseContext)
        ? "/amendments/summary"
        : "/%s/sections/evidence".formatted(caseContext);
  }

  private CcmsModule expectedModule(String caseContext) {
    return "amendments".equals(caseContext) ? AMENDMENT : APPLICATION;
  }

  private ActiveCase buildActiveCase(String caseContext) {
    return ActiveCase.builder()
        .applicationId(123)
        .caseReferenceNumber("caseRef")
        .providerId(789)
        .amendment("amendments".equals(caseContext))
        .build();
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  @DisplayName("An evidence route for the other kind of case is refused")
  void evidenceRouteMustMatchTheActiveCase(String caseContext) throws Exception {
    final String otherContext = "amendments".equals(caseContext) ? "application" : "amendments";

    // The refusal is handled like any other: back to a page the user may see.
    mockMvc
        .perform(
            post("/%s/evidence/add".formatted(caseContext))
                .sessionAttr(ACTIVE_CASE, buildActiveCase(otherContext))
                .flashAttr(EVIDENCE_UPLOAD_FORM_DATA, buildEvidenceUploadFormData())
                .sessionAttr(EVIDENCE_REQUIRED, List.of())
                .sessionAttr(USER_DETAILS, user))
        .andExpect(status().is3xxRedirection());

    verify(evidenceService, never())
        .registerDocument(any(), any(), any(), any(), any(), any(), any());
  }

  private EvidenceUploadFormData buildEvidenceUploadFormData() {
    EvidenceUploadFormData formData = new EvidenceUploadFormData();
    formData.setApplicationOrOutcomeId("123");
    formData.setCaseReferenceNumber("caseRef");
    formData.setCcmsModule(CcmsModule.APPLICATION);
    formData.setDocumentDescription("doc desc");
    formData.setDocumentSender("doc sender");
    formData.setDocumentType("docType");
    formData.setDocumentTypeDisplayValue("doc type");
    formData.setEvidenceTypes(List.of("type 1", "type 2"));
    formData.setFile(
        new MockMultipartFile(
            "theFile", "originalName.pdf", "contentType", "the file data".getBytes()));
    formData.setProviderId(789);
    formData.setRegisteredDocumentId("regId");
    formData.setSanitisedFileName(formData.getFile().getOriginalFilename());
    return formData;
  }
}
