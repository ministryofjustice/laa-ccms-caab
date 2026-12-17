package uk.gov.laa.ccms.caab.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;
import uk.gov.laa.ccms.caab.constants.SessionConstants;
import uk.gov.laa.ccms.data.model.UserDetail;

/**
 * Seeds {@link ProviderContext} from an existing HTTP session without creating sessions for
 * unauthenticated requests, serializes the security and MVC request lifecycle with provider
 * changes, and guarantees thread cleanup when the dispatch completes.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class ProviderContextFilter extends OncePerRequestFilter {

  private static final AntPathMatcher STATIC_PATH_MATCHER = new AntPathMatcher();

  @Override
  protected boolean shouldNotFilterAsyncDispatch() {
    return false;
  }

  @Override
  protected boolean shouldNotFilterErrorDispatch() {
    return false;
  }

  @Override
  protected void doFilterInternal(
      final HttpServletRequest request,
      final HttpServletResponse response,
      final FilterChain filterChain)
      throws ServletException, IOException {
    final String previous = ProviderContext.getProviderId();
    try {
      if (isStaticAssetRequest(request)) {
        ProviderContext.clear();
        filterChain.doFilter(request, response);
        return;
      }
      final HttpSession session = request.getSession(false);
      final Object sessionMutex = getSessionMutex(session);
      if (sessionMutex == null) {
        ProviderContext.setFromUser(resolveSessionUser(session));
        filterChain.doFilter(request, response);
      } else {
        synchronized (sessionMutex) {
          try {
            if (request.getDispatcherType() != jakarta.servlet.DispatcherType.ERROR
                && !ProviderSessionGeneration.bindOrValidate(request, session)) {
              response.sendError(HttpServletResponse.SC_FORBIDDEN);
              return;
            }
            ProviderContext.setFromUser(resolveSessionUser(session));
          } catch (IllegalStateException invalidated) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
          }
          filterChain.doFilter(request, response);
        }
      }
    } finally {
      if (previous == null) {
        ProviderContext.clear();
      } else {
        ProviderContext.setProviderId(previous);
      }
    }
  }

  private static Object getSessionMutex(final HttpSession session) {
    if (session == null) {
      return null;
    }
    try {
      return WebUtils.getSessionMutex(session);
    } catch (final IllegalStateException invalidated) {
      return null;
    }
  }

  private static boolean isStaticAssetRequest(final HttpServletRequest request) {
    String path = request.getRequestURI();
    final String contextPath = request.getContextPath();
    if (!contextPath.isEmpty() && path.startsWith(contextPath)) {
      path = path.substring(contextPath.length());
    }
    return STATIC_PATH_MATCHER.match("/assets/**", path)
        || STATIC_PATH_MATCHER.match("/ccms/**", path)
        || STATIC_PATH_MATCHER.match("/govuk-dialect/**", path)
        || STATIC_PATH_MATCHER.match("/favicon.ico", path);
  }

  private static UserDetail resolveSessionUser(final HttpSession session) {
    try {
      if (session != null
          && session.getAttribute(SessionConstants.USER_DETAILS) instanceof UserDetail user) {
        return user;
      }
    } catch (final IllegalStateException invalidated) {
      return null;
    }
    return null;
  }
}
