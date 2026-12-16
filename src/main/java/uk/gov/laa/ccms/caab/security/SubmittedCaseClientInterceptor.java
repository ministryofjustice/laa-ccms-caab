package uk.gov.laa.ccms.caab.security;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerInterceptor;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.logging.HandledException;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;

/**
 * Refuses the application's client pages for a submitted case, whose client is amended through the
 * amendment pages, which need CD. A draft application has no submitted case behind it.
 */
public class SubmittedCaseClientInterceptor implements HandlerInterceptor {

  private final AccessDeniedHandler refusal = new NotAuthorisedAccessDeniedHandler();
  private final SecurityEventLogger securityEventLogger;

  public SubmittedCaseClientInterceptor(SecurityEventLogger securityEventLogger) {
    this.securityEventLogger = securityEventLogger;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
      throws Exception {
    HttpSession session = request.getSession(false);
    if (session == null) {
      return true;
    }
    if (session.getAttribute(ACTIVE_CASE) instanceof ActiveCase activeCase) {
      if (activeCase.isDraftApplication() || activeCase.isAmendment()) {
        return true;
      }
    } else if (!submittedCaseInSession(session)) {
      return true;
    }
    if (securityEventLogger != null) {
      securityEventLogger.authorisationDenied(request);
    }
    final AccessDeniedException refusalReason =
        new AccessDeniedException(
            "A submitted case's client is amended through the amendment pages");
    HandledException.mark(request, refusalReason);
    refusal.handle(request, response, refusalReason);
    return false;
  }

  /** With no active case, ActiveCaseModelAdvice builds one from a submitted case in the session. */
  private static boolean submittedCaseInSession(HttpSession session) {
    return session.getAttribute(CASE) instanceof ApplicationDetail;
  }
}
