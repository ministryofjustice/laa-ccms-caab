package uk.gov.laa.ccms.caab.bean.file;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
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

    final RetainedMultipartFile retained = (RetainedMultipartFile) form.getFile();
    assertThat(RetainedUploads.retainedIds(session)).containsExactly(retained.getId());
    assertThat(retained.getOriginalFilename()).isEqualTo("report.pdf");
    assertThat(retained.getContentType()).isEqualTo("application/pdf");
    assertThat(retained.getBytes()).isEqualTo(CONTENT);
    assertThat(form.getRetainedFileId()).isEqualTo(retained.getId());
    assertThat(form.getRetainedFileName()).isEqualTo("report.pdf");
  }

  @Test
  void dropsTheFileWhenTheFileItselfFailed() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, form, errorOn(form, "file"));

    assertThat(RetainedUploads.retainedIds(session)).isEmpty();
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void keepsNothingWhenValidationPassed() {
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(
        request, form, new BeanPropertyBindingResult(form, "form"));

    assertThat(RetainedUploads.retainedIds(session)).isEmpty();
  }

  @Test
  void restoresTheFileWhenResubmittedWithItsTokenAndNoNewFile() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(retained);
    assertThat(form.getRetainedFileName()).isEqualTo("report.pdf");
  }

  @Test
  void prefersANewlyChosenFile() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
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
    keep(retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final MockMultipartFile chosenEmpty =
        new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
    final EvidenceUploadFormData form = formWith(chosenEmpty);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(chosenEmpty);
  }

  @Test
  void leavesAChosenBlankNamedFileForValidationToReject() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final MockMultipartFile blankName =
        new MockMultipartFile("file", "   ", "application/pdf", CONTENT);
    final EvidenceUploadFormData form = formWith(blankName);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isSameAs(blankName);
  }

  @Test
  void ignoresARetainedFileThePageDidNotShow() {
    keep(retainedFile());
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile().isEmpty()).isTrue();
  }

  @Test
  void ignoresATokenHeldOnlyBySessionScopedForm() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    final EvidenceUploadFormData form = formWith(emptyFilePart());
    form.setRetainedFileId(retained.getId());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isNotSameAs(retained);
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void dropsAFileLeftOnSessionScopedFormFromAnEarlierRestore() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    final EvidenceUploadFormData form = new EvidenceUploadFormData();
    form.setFile(retained);

    RetainedUploads.restore(request, form);

    assertThat(form.getFile()).isNull();
  }

  @Test
  void ignoresATokenForADifferentFile() {
    keep(retainedFile());
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, "another-id");
    final EvidenceUploadFormData form = formWith(emptyFilePart());

    RetainedUploads.restore(request, form);

    assertThat(form.getFile().isEmpty()).isTrue();
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void discardRemovesTheFileFromSessionAndForm() {
    final RetainedMultipartFile retained = retainedFile();
    keep(retained);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, retained.getId());
    final EvidenceUploadFormData form = formWith(chosenFile());
    form.setRetainedFileName("report.pdf");

    RetainedUploads.discard(request, form);

    assertThat(RetainedUploads.retainedIds(session)).isEmpty();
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

  @Test
  void eachPageKeepsItsOwnFile() {
    final EvidenceUploadFormData firstTab = formWith(chosenFile());
    RetainedUploads.retainIfOnlyOtherFieldsFailed(
        request, firstTab, errorOn(firstTab, "documentType"));
    final EvidenceUploadFormData secondTab = formWith(chosenFile());
    RetainedUploads.retainIfOnlyOtherFieldsFailed(
        requestOnSession(), secondTab, errorOn(secondTab, "documentType"));

    request.setParameter(RetainedUploads.TOKEN_PARAMETER, firstTab.getRetainedFileId());
    final EvidenceUploadFormData resubmitted = formWith(emptyFilePart());
    RetainedUploads.restore(request, resubmitted);

    assertThat(resubmitted.getRetainedFileId()).isEqualTo(firstTab.getRetainedFileId());
    assertThat(RetainedUploads.retainedIds(session))
        .containsExactlyInAnyOrder(firstTab.getRetainedFileId(), secondTab.getRetainedFileId());
  }

  @Test
  void keepsOnlyTheMostRecentFiles() {
    String oldest = null;
    for (int i = 0; i <= RetainedUploads.MAX_RETAINED; i++) {
      final EvidenceUploadFormData form = formWith(chosenFile());
      RetainedUploads.retainIfOnlyOtherFieldsFailed(
          requestOnSession(), form, errorOn(form, "documentType"));
      if (oldest == null) {
        oldest = form.getRetainedFileId();
      }
    }

    assertThat(RetainedUploads.retainedIds(session))
        .hasSize(RetainedUploads.MAX_RETAINED)
        .doesNotContain(oldest);
  }

  @Test
  void replacingAKeptFileDropsTheOneItReplaced() {
    final RetainedMultipartFile earlier = retainedFile();
    keep(earlier);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, earlier.getId());
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, form, errorOn(form, "documentType"));

    assertThat(RetainedUploads.retainedIds(session)).containsExactly(form.getRetainedFileId());
  }

  @Test
  void theFormHoldsTheKeptCopyNotTheRequestPart() {
    final EvidenceUploadFormData form = formWith(chosenFile());

    RetainedUploads.retainIfOnlyOtherFieldsFailed(request, form, errorOn(form, "documentType"));

    assertThat(form.getFile()).isInstanceOf(RetainedMultipartFile.class);
  }

  @Test
  void oversizedUploadDropsOnlyTheFileTheFormShows() {
    final RetainedMultipartFile shown = retainedFile();
    final RetainedMultipartFile otherTab = retainedFile();
    keep(shown);
    keep(otherTab);
    final EvidenceUploadFormData form = new EvidenceUploadFormData();
    form.setRetainedFileId(shown.getId());

    RetainedUploads.discardAfterOversizedUpload(request, form);

    assertThat(RetainedUploads.retainedIds(session)).containsExactly(otherTab.getId());
    assertThat(form.getRetainedFileId()).isNull();
  }

  @Test
  void sharedFormKeepsAnotherTabsFile() {
    final RetainedMultipartFile thisTab = retainedFile();
    final RetainedMultipartFile otherTab = retainedFile();
    keep(thisTab);
    keep(otherTab);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, thisTab.getId());
    final EvidenceUploadFormData sharedForm = new EvidenceUploadFormData();
    sharedForm.setFile(otherTab);
    sharedForm.setRetainedFileId(otherTab.getId());

    RetainedUploads.discardIfFromThisPage(request, sharedForm);

    assertThat(RetainedUploads.retainedIds(session)).contains(otherTab.getId());
    assertThat(sharedForm.getRetainedFileId()).isEqualTo(otherTab.getId());
  }

  @Test
  void sharedFormDropsThisPagesFile() {
    final RetainedMultipartFile thisTab = retainedFile();
    keep(thisTab);
    request.setParameter(RetainedUploads.TOKEN_PARAMETER, thisTab.getId());
    final EvidenceUploadFormData sharedForm = new EvidenceUploadFormData();
    sharedForm.setFile(thisTab);
    sharedForm.setRetainedFileId(thisTab.getId());

    RetainedUploads.discardIfFromThisPage(request, sharedForm);

    assertThat(RetainedUploads.retainedIds(session)).isEmpty();
    assertThat(sharedForm.getFile()).isNull();
  }

  private MockHttpServletRequest requestOnSession() {
    final MockHttpServletRequest other = new MockHttpServletRequest();
    other.setSession(session);
    return other;
  }

  private void keep(final RetainedMultipartFile file) {
    @SuppressWarnings("unchecked")
    final LinkedHashMap<String, RetainedMultipartFile> store =
        session.getAttribute(RetainedUploads.SESSION_KEY) instanceof LinkedHashMap<?, ?> m
            ? (LinkedHashMap<String, RetainedMultipartFile>) m
            : new LinkedHashMap<>();
    store.put(file.getId(), file);
    session.setAttribute(RetainedUploads.SESSION_KEY, store);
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
