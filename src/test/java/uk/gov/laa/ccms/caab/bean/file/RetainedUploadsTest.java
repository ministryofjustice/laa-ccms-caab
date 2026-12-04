package uk.gov.laa.ccms.caab.bean.file;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;
import uk.gov.laa.ccms.caab.bean.evidence.EvidenceUploadFormData;

class RetainedUploadsTest {

  private static final byte[] CONTENT = "%PDF-1.4 content".getBytes();

  private final MockHttpSession session = new MockHttpSession();
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  RetainedUploadsTest() {
    request.setSession(session);
  }

  @Test
  void keepsTheFileWhenOnlyAnotherFieldFailed() throws Exception {
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, form, errorOn(form, "documentType"));

    final RetainedMultipartFile retained = sessionFile();
    assertThat(retained.getOriginalFilename()).isEqualTo("report.pdf");
    assertThat(retained.getContentType()).isEqualTo("application/pdf");
    assertThat(retained.getBytes()).isEqualTo(CONTENT);
    assertThat(form.getRetainedFileId()).isEqualTo(retained.getId());
    assertThat(form.getRetainedFileName()).isEqualTo("report.pdf");
  }

  @Test
  void dropsTheFileWhenTheFileItselfFailed() {
    session.setAttribute(RetainedUploads.SESSION_KEY, retainedFile());
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, form, errorOn(form, "file"));

    assertThat(session.getAttribute(RetainedUploads.SESSION_KEY)).isNull();
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void keepsNothingWhenValidationPassed() {
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(
        request, form, new BeanPropertyBindingResult(form, "form"));

    assertThat(session.getAttribute(RetainedUploads.SESSION_KEY)).isNull();
  }

  @Test
  void restoresTheFileWhenResubmittedWithItsTokenAndNoNewFile() {
    final RetainedMultipartFile retained = retainedFile();
    session.setAttribute(RetainedUploads.SESSION_KEY, retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(retained);
    assertThat(form.getRetainedFileName()).isEqualTo("report.pdf");
  }

  @Test
  void prefersANewlyChosenFile() {
    final RetainedMultipartFile retained = retainedFile();
    session.setAttribute(RetainedUploads.SESSION_KEY, retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final MockMultipartFile chosen = chosenFile();
    final EvidenceUploadFormData form = formWith(chosen);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(chosen);
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void leavesAChosenEmptyFileForValidationToReject() {
    final RetainedMultipartFile retained = retainedFile();
    session.setAttribute(RetainedUploads.SESSION_KEY, retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final MockMultipartFile chosenEmpty =
        new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
    final EvidenceUploadFormData form = formWith(chosenEmpty);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(chosenEmpty);
  }

  @Test
  void ignoresARetainedFileThePageDidNotShow() {
    session.setAttribute(RetainedUploads.SESSION_KEY, retainedFile());
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile().isEmpty()).isTrue();
  }

  @Test
  void ignoresATokenHeldOnlyBySessionScopedForm() {
    final RetainedMultipartFile retained = retainedFile();
    session.setAttribute(RetainedUploads.SESSION_KEY, retained);
    final EvidenceUploadFormData form = formWith(emptyFilePart());
    form.setRetainedFileId(retained.getId());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isNotSameAs(retained);
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void dropsAFileLeftOnSessionScopedFormFromAnEarlierRestore() {
    final RetainedMultipartFile retained = retainedFile();
    session.setAttribute(RetainedUploads.SESSION_KEY, retained);
    final EvidenceUploadFormData form = new EvidenceUploadFormData();
    form.setFile(retained);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isNull();
  }

  @Test
  void ignoresATokenForADifferentFile() {
    session.setAttribute(RetainedUploads.SESSION_KEY, retainedFile());
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, "another-id");
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile().isEmpty()).isTrue();
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void discardRemovesTheFileFromSessionAndForm() {
    session.setAttribute(RetainedUploads.SESSION_KEY, retainedFile());
    final EvidenceUploadFormData form = formWith(chosenFile());
    form.setRetainedFileId("id");
    form.setRetainedFileName("report.pdf");

    RetainedUploads.discard(request, form);

    assertThat(session.getAttribute(RetainedUploads.SESSION_KEY)).isNull();
    assertThat(form.getFile()).isNull();
    assertThat(form.getRetainedFileId()).isNull();
    assertThat(form.getRetainedFileName()).isNull();
  }

  @Test
  void discardWithoutASessionDoesNotCreateOne() {
    final MockHttpServletRequest noSession = new MockHttpServletRequest();

    RetainedUploads.discard(noSession, null);

    assertThat(noSession.getSession(false)).isNull();
  }

  private RetainedMultipartFile sessionFile() {
    return (RetainedMultipartFile) session.getAttribute(RetainedUploads.SESSION_KEY);
  }

  private static RetainedMultipartFile retainedFile() {
    try {
      return RetainedMultipartFile.copyOf(chosenFile());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static MockMultipartFile chosenFile() {
    return new MockMultipartFile("file", "report.pdf", "application/pdf", CONTENT);
  }

  private static MockMultipartFile emptyFilePart() {
    return new MockMultipartFile("file", "", "application/octet-stream", new byte[0]);
  }

  private static EvidenceUploadFormData formWith(final MockMultipartFile file) {
    final EvidenceUploadFormData form = new EvidenceUploadFormData();
    form.setFile(file);
    return form;
  }

  private static Errors errorOn(final EvidenceUploadFormData form, final String field) {
    final Errors errors = new BeanPropertyBindingResult(form, "form");
    errors.rejectValue(field, "required");
    return errors;
  }
}
