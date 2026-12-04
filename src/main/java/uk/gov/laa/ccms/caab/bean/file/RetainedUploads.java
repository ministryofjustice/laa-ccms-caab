package uk.gov.laa.ccms.caab.bean.file;

import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.Errors;
import org.springframework.web.multipart.MultipartFile;

/**
 * Keeps a chosen file across a failed upload so the user only has to correct the other fields.
 * Browsers never re-populate a file input, so the file is held in the session and the page carries
 * a token naming it. One file is held per session, whichever upload screen it came from.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RetainedUploads {

  static final String SESSION_KEY = "retainedUploadFile";

  private static final String FILE_FIELD = "file";

  /**
   * Puts the retained file back on the form when the user resubmits without choosing a new one.
   * Call before validating, so the retained file is checked again like a fresh upload.
   *
   * @param session the HTTP session.
   * @param form the posted upload form.
   */
  public static void restore(final HttpSession session, final FileUploadFormData form) {
    final MultipartFile chosen = form.getFile();
    final String token = form.getRetainedFileId();
    form.setRetainedFileId(null);
    form.setRetainedFileName(null);

    if ((chosen != null && !chosen.isEmpty()) || token == null) {
      return;
    }
    if (session.getAttribute(SESSION_KEY) instanceof RetainedMultipartFile retained
        && retained.getId().equals(token)) {
      form.setFile(retained);
      form.setRetainedFileId(retained.getId());
      form.setRetainedFileName(retained.getOriginalFilename());
    }
  }

  /**
   * After validation, keeps the file if only other fields failed, and drops it if the file itself
   * was rejected.
   *
   * @param session the HTTP session.
   * @param form the validated upload form.
   * @param errors the validation result.
   */
  public static void retainIfOnlyOtherFieldsFailed(
      final HttpSession session, final FileUploadFormData form, final Errors errors) {
    if (!errors.hasErrors()) {
      return;
    }
    final MultipartFile file = form.getFile();
    if (errors.hasFieldErrors(FILE_FIELD) || file == null || file.isEmpty()) {
      discard(session, form);
      return;
    }

    final RetainedMultipartFile retained;
    if (file instanceof RetainedMultipartFile alreadyRetained) {
      retained = alreadyRetained;
    } else {
      try {
        retained = RetainedMultipartFile.copyOf(file);
      } catch (IOException e) {
        log.warn("Could not retain the uploaded file for resubmission", e);
        discard(session, form);
        return;
      }
    }
    session.setAttribute(SESSION_KEY, retained);
    form.setRetainedFileId(retained.getId());
    form.setRetainedFileName(retained.getOriginalFilename());
  }

  /**
   * Drops any retained file, after a successful upload or a rejected scan.
   *
   * @param session the HTTP session.
   * @param form the upload form.
   */
  public static void discard(final HttpSession session, final FileUploadFormData form) {
    discard(session);
    if (form != null) {
      form.setRetainedFileId(null);
      form.setRetainedFileName(null);
    }
  }

  /**
   * Drops any retained file when there is no form to clear, such as when an oversized upload is
   * rejected before the form is bound.
   *
   * @param session the HTTP session.
   */
  public static void discard(final HttpSession session) {
    session.removeAttribute(SESSION_KEY);
  }
}
