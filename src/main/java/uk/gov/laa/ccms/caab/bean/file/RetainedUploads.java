package uk.gov.laa.ccms.caab.bean.file;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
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

  static final String TOKEN_PARAMETER = "retainedFileId";

  private static final String FILE_FIELD = "file";

  /**
   * Puts the retained file back on the form when the user resubmits without choosing a new one.
   * Call before validating, so the retained file is checked again like a fresh upload.
   *
   * <p>The token is read from this request only: a session-scoped form still holds the token from
   * the page that showed it, which a page that never showed the file must not be able to reuse.
   *
   * @param request the current request.
   * @param form the posted upload form.
   */
  public static void restore(final HttpServletRequest request, final FileUploadFormData form) {
    if (form.getFile() instanceof RetainedMultipartFile) {
      form.setFile(null);
    }
    form.setRetainedFileId(null);
    form.setRetainedFileName(null);

    final String token = request.getParameter(TOKEN_PARAMETER);
    if (wasChosen(form.getFile()) || !StringUtils.hasText(token)) {
      return;
    }
    final HttpSession session = request.getSession(false);
    if (session != null
        && session.getAttribute(SESSION_KEY) instanceof RetainedMultipartFile retained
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
   * @param request the current request.
   * @param form the validated upload form.
   * @param errors the validation result.
   */
  public static void retainIfOnlyOtherFieldsFailed(
      final HttpServletRequest request, final FileUploadFormData form, final Errors errors) {
    if (!errors.hasErrors()) {
      return;
    }
    final MultipartFile file = form.getFile();
    if (errors.hasFieldErrors(FILE_FIELD) || file == null || file.isEmpty()) {
      discard(request, form);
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
        discard(request, form);
        return;
      }
    }
    request.getSession().setAttribute(SESSION_KEY, retained);
    form.setRetainedFileId(retained.getId());
    form.setRetainedFileName(retained.getOriginalFilename());
  }

  /**
   * Drops any retained file and clears it from the form, after a successful upload or a rejected
   * file. The form may itself be held in the session, so its file reference is cleared too.
   *
   * @param request the current request.
   * @param form the upload form, or null when there is none.
   */
  public static void discard(final HttpServletRequest request, final FileUploadFormData form) {
    discard(request);
    if (form != null) {
      form.setFile(null);
      form.setRetainedFileId(null);
      form.setRetainedFileName(null);
    }
  }

  /**
   * Drops any retained file when there is no form to clear, such as when an oversized upload is
   * rejected before the form is bound.
   *
   * @param request the current request.
   */
  public static void discard(final HttpServletRequest request) {
    final HttpSession session = request.getSession(false);
    if (session != null) {
      session.removeAttribute(SESSION_KEY);
    }
  }

  /** An empty input posts a part with no filename; a chosen zero-byte file still has its name. */
  private static boolean wasChosen(final MultipartFile file) {
    return file != null && StringUtils.hasText(file.getOriginalFilename());
  }
}
