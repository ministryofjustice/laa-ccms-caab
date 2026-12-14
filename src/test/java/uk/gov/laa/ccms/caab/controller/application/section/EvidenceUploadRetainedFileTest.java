package uk.gov.laa.ccms.caab.controller.application.section;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_DOCUMENT_TYPES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EVIDENCE_REQUIRED;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.bean.evidence.EvidenceRequired;
import uk.gov.laa.ccms.caab.bean.file.RetainedUploads;
import uk.gov.laa.ccms.caab.bean.validators.evidence.EvidenceUploadValidator;
import uk.gov.laa.ccms.caab.mapper.EvidenceMapper;
import uk.gov.laa.ccms.caab.model.EvidenceDocumentDetail;
import uk.gov.laa.ccms.caab.service.AvScanResultHandler;
import uk.gov.laa.ccms.caab.service.AvScanService;
import uk.gov.laa.ccms.caab.service.EvidenceService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.ThymeleafTestUtils;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Runs the real upload validator so the kept file is validated and scanned on resubmission. */
@ExtendWith(MockitoExtension.class)
class EvidenceUploadRetainedFileTest {

  private static final byte[] PDF = "%PDF-1.4\n%test document\n".getBytes();
  private static final Pattern RETAINED_TOKEN =
      Pattern.compile("name=\"retainedFileId\" value=\"([^\"]+)\"");

  @Mock private EvidenceService evidenceService;
  @Mock private AvScanService avScanService;
  @Mock private LookupService lookupService;
  @Mock private EvidenceMapper evidenceMapper;

  private final MockHttpSession session = new MockHttpSession();

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    final EvidenceUploadValidator validator =
        new EvidenceUploadValidator(List.of("pdf"), "8MB", List.of("application/pdf"));
    final EvidenceSectionController controller =
        new EvidenceSectionController(
            evidenceService,
            avScanService,
            new AvScanResultHandler(avScanService),
            lookupService,
            validator,
            evidenceMapper);

    final ThymeleafViewResolver viewResolver = ThymeleafTestUtils.createViewResolver();
    viewResolver.setStaticVariables(
        Map.of(
            "cspNonce", "test-nonce",
            "researchPanelLink", "/research",
            "user", new UserDetail().functions(List.of())));
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setConversionService(getConversionService())
            .setViewResolvers(viewResolver)
            .build();

    session.setAttribute(
        ACTIVE_CASE,
        ActiveCase.builder().applicationId(1).caseReferenceNumber("CASE-1").providerId(2).build());
    session.setAttribute(EVIDENCE_REQUIRED, List.of(new EvidenceRequired("CODE", "Proof")));
    session.setAttribute(
        USER_DETAILS,
        new UserDetail()
            .userId(1)
            .userType("type")
            .loginId("login")
            .provider(new BaseProvider().id(2))
            .functions(List.of()));
  }

  @Test
  void keepsTheChosenFileWhenAnotherFieldFailsAndUploadsItOnResubmission() throws Exception {
    when(lookupService.getCommonValues(COMMON_VALUE_DOCUMENT_TYPES))
        .thenReturn(
            Mono.just(
                new CommonLookupDetail()
                    .addContentItem(
                        new CommonLookupValueDetail().code("BANK").description("Bank statement"))));

    mockMvc.perform(get("/application/evidence/add").session(session)).andExpect(status().isOk());

    final String errorPage =
        mockMvc
            .perform(
                upload(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF))
                    .param("evidenceTypes", "Proof"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(errorPage)
        .contains("<strong>report.pdf</strong>")
        .contains("Choose a different file")
        .containsOnlyOnce("type=\"file\"");
    final Matcher token = RETAINED_TOKEN.matcher(errorPage);
    assertThat(token.find()).isTrue();
    assertThat(retainedFiles()).containsOnlyKeys(token.group(1));

    final List<byte[]> scanned = new ArrayList<>();
    doAnswer(
            invocation -> {
              scanned.add(invocation.<InputStream>getArgument(5).readAllBytes());
              return null;
            })
        .when(avScanService)
        .performAvScan(any(), any(), any(), any(), anyString(), any(InputStream.class));
    when(evidenceService.registerDocument(
            eq("BANK"), eq("pdf"), any(), any(), eq("CASE-1"), eq("login"), eq("type")))
        .thenReturn(Mono.just("REG-1"));
    final EvidenceDocumentDetail saved = new EvidenceDocumentDetail();
    when(evidenceMapper.toEvidenceDocumentDetail(any())).thenReturn(saved);
    when(evidenceService.addDocument(saved, "login")).thenReturn(Mono.just("1"));

    mockMvc
        .perform(
            upload(new MockMultipartFile("file", "", "application/octet-stream", new byte[0]))
                .param("evidenceTypes", "Proof")
                .param("documentType", "BANK")
                .param("retainedFileId", token.group(1)))
        .andExpect(status().is3xxRedirection());

    assertThat(scanned).singleElement().isEqualTo(PDF);
    verify(avScanService)
        .performAvScan(any(), any(), any(), any(), eq("report.pdf"), any(InputStream.class));
    assertThat(retainedFiles()).isEmpty();
  }

  @SuppressWarnings("unchecked")
  private Map<String, ?> retainedFiles() {
    return (Map<String, ?>) session.getAttribute(RetainedUploads.SESSION_KEY);
  }

  private MockMultipartHttpServletRequestBuilder upload(final MockMultipartFile file) {
    return (MockMultipartHttpServletRequestBuilder)
        multipart("/application/evidence/add")
            .file(file)
            .param("documentDescription", "")
            .session(session);
  }
}
