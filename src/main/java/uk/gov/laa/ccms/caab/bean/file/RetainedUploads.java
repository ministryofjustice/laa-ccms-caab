package uk.gov.laa.ccms.caab.bean.file;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.validation.Errors;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.WebUtils;

/**
 * Keeps a chosen file across a failed upload so the user only has to correct the other fields.
 * Browsers never re-populate a file input, so the file is held in the session under a token that
 * the page carries. Each page keeps its own file, so uploads in other tabs do not disturb it; the
 * oldest is dropped once {@link #MAX_RETAINED} are held.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RetainedUploads {

  public static final String SESSION_KEY = "retainedUploadFiles";

  static final String TOKEN_PARAMETER = "retainedFileId";

  static final int MAX_RETAINED = 3;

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
    final HttpSession session = request.getSession(false);
    if (wasChosen(form.getFile()) || !StringUtils.hasText(token) || session == null) {
      return;
    }
    synchronized (WebUtils.getSessionMutex(session)) {
      final RetainedMultipartFile retained = store(session).get(token);
      if (retained != null) {
        form.setFile(retained);
        form.setRetainedFileId(retained.getId());
        form.setRetainedFileName(retained.getOriginalFilename());
      }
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

    final HttpSession session = request.getSession();
    synchronized (WebUtils.getSessionMutex(session)) {
      final LinkedHashMap<String, RetainedMultipartFile> store = store(session);
      final String replaced = request.getParameter(TOKEN_PARAMETER);
      if (replaced != null && !replaced.equals(retained.getId())) {
        store.remove(replaced);
      }
      store.remove(retained.getId());
      store.put(retained.getId(), retained);
      evictOldest(store);
      session.setAttribute(SESSION_KEY, store);
    }
    // The multipart part is deleted once this request ends; a session-scoped form must hold the
    // copy.
    form.setFile(retained);
    form.setRetainedFileId(retained.getId());
    form.setRetainedFileName(retained.getOriginalFilename());
  }

  /**
   * Drops the file this page retained and clears it from the form, after a successful upload or a
   * rejected file. The form may itself be held in the session, so its file reference is cleared
   * too.
   *
   * @param request the current request.
   * @param form the upload form, or null when there is none.
   */
  public static void discard(final HttpServletRequest request, final FileUploadFormData form) {
    remove(request.getSession(false), request.getParameter(TOKEN_PARAMETER), form);
  }

  /**
   * Drops a form's retained file only if it is the one this request submitted. A form shared by
   * several tabs, such as one held in a session flow, may instead hold another tab's file.
   *
   * @param request the current request.
   * @param form the shared form, or null when there is none.
   */
  public static void discardIfFromThisPage(
      final HttpServletRequest request, final FileUploadFormData form) {
    if (form != null
        && form.getRetainedFileId() != null
        && form.getRetainedFileId().equals(request.getParameter(TOKEN_PARAMETER))) {
      discard(request, form);
    }
  }

  /**
   * Drops the file a form is showing after an oversized upload. The request parameters are not
   * read, since parsing an over-limit multipart request fails again.
   *
   * @param request the current request.
   * @param form the upload form about to be shown, or null when there is none.
   */
  public static void discardAfterOversizedUpload(
      final HttpServletRequest request, final FileUploadFormData form) {
    remove(request.getSession(false), null, form);
  }

  private static void remove(
      final HttpSession session, final String requestToken, final FileUploadFormData form) {
    if (session != null) {
      synchronized (WebUtils.getSessionMutex(session)) {
        final LinkedHashMap<String, RetainedMultipartFile> store = store(session);
        boolean changed = requestToken != null && store.remove(requestToken) != null;
        if (form != null && form.getRetainedFileId() != null) {
          changed |= store.remove(form.getRetainedFileId()) != null;
        }
        if (changed) {
          session.setAttribute(SESSION_KEY, store);
        }
      }
    }
    if (form != null) {
      form.setFile(null);
      form.setRetainedFileId(null);
      form.setRetainedFileName(null);
    }
  }

  static Set<String> retainedIds(final HttpSession session) {
    return store(session).keySet();
  }

  @SuppressWarnings("unchecked")
  private static LinkedHashMap<String, RetainedMultipartFile> store(final HttpSession session) {
    return session.getAttribute(SESSION_KEY) instanceof LinkedHashMap<?, ?> store
        ? (LinkedHashMap<String, RetainedMultipartFile>) store
        : new LinkedHashMap<>();
  }

  private static void evictOldest(final LinkedHashMap<String, RetainedMultipartFile> store) {
    final Iterator<String> oldestFirst = store.keySet().iterator();
    while (store.size() > MAX_RETAINED) {
      oldestFirst.next();
      oldestFirst.remove();
    }
  }

  /** An empty input posts a part with no filename; a chosen zero-byte file still has its name. */
  private static boolean wasChosen(final MultipartFile file) {
    return file != null && StringUtils.hasLength(file.getOriginalFilename());
  }
}
