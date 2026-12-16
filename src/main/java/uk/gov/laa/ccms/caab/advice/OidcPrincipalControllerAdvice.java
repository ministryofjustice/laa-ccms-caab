package uk.gov.laa.ccms.caab.advice;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.WebUtils;
import uk.gov.laa.ccms.caab.controller.HomeController;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.security.ProviderContext;
import uk.gov.laa.ccms.caab.security.ProviderSessionGeneration;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.security.UserFunctionAuthorities;
import uk.gov.laa.ccms.caab.service.UserService;
import uk.gov.laa.ccms.caab.util.ApplicationEditorState;
import uk.gov.laa.ccms.data.model.UserDetail;

/**
 * Controller advice class responsible for adding the OIDC authenticated principal and user details
 * to the model.
 */
@ControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class OidcPrincipalControllerAdvice {

  private final UserService userService;

  private final SecurityEventLogger securityEventLogger;

  /** Prevent request parameters from mutating the session-backed user model attribute. */
  @InitBinder(USER_DETAILS)
  void disallowUserDetailsBinding(WebDataBinder binder) {
    binder.setAllowedFields("__request_binding_disabled__");
  }

  /**
   * Adds the OIDC authenticated principal and user details to the model.
   *
   * @param authentication The authenticated principal representing the authenticated user.
   * @param model The Model object to which attributes will be added.
   * @param session The HttpSession to store and retrieve user details.
   */
  @ModelAttribute
  public void addOidcPrincipalToModel(
      Authentication authentication, Model model, HttpSession session, HttpServletRequest request) {
    if (authentication != null
        && authentication.getPrincipal() instanceof OidcUser oidcUser
        && !requestIsForController(
            request, uk.gov.laa.ccms.caab.controller.CspReportController.class)) {
      synchronized (WebUtils.getSessionMutex(session)) {
        addOidcPrincipalToModelLocked(authentication, oidcUser, model, session, request);
      }
    }
  }

  private void addOidcPrincipalToModelLocked(
      Authentication authentication,
      OidcUser oidcUser,
      Model model,
      HttpSession session,
      HttpServletRequest request) {
    String loginId = authentication.getName();

    UserDetail previous = (UserDetail) session.getAttribute("user");
    final boolean userChanged =
        previous != null && (loginId == null || !loginId.equalsIgnoreCase(previous.getLoginId()));
    UserDetail user;

    // When the home page is requested, user details must be retrieved from the database to
    // ensure the correct provider is displayed, as it can be updated outside the control of
    // this service (via legacy PUI or EBS). See https://dsdmoj.atlassian.net/browse/CCMSPUI-949.
    if (previous != null
        && !userChanged
        && !requestIsForController(request, HomeController.class)) {
      user = previous;
    } else {
      if (userChanged) {
        ProviderContext.clear();
        ProviderSessionGeneration.advance(request, session);
        ApplicationEditorState.clearForUserChange(session);
        // MVC has already copied session and incoming flash attributes into this model.
        model.asMap().clear();
        request.removeAttribute(DispatcherServlet.INPUT_FLASH_MAP_ATTRIBUTE);
      }
      user = loadUser(() -> userService.getUserByLoginId(loginId).block(), loginId);
      if (user != null && (loginId == null || !loginId.equalsIgnoreCase(user.getLoginId()))) {
        endLogin(session);
        throw new CaabApplicationException("Retrieved user does not match the authenticated login");
      }
      if (previous != null && user != null) {
        UserFunctionAuthorities.replace(authentication, previous, user, session);
        securityEventLogger.privilegesReloaded(previous.getFunctions(), user.getFunctions());
        // Switched elsewhere (legacy PUI or EBS): nothing open under the old provider carries
        // over.
        if (!userChanged && !Objects.equals(providerId(previous), providerId(user))) {
          ProviderSessionGeneration.advance(request, session);
          ApplicationEditorState.clearOnProviderChange(session);
        }
      }
    }

    if (user == null) {
      endLogin(session);
      throw new CaabApplicationException("Unable to retrieve user details for " + loginId);
    }

    model.addAttribute("user", user);
    model.addAttribute("userAttributes", oidcUser.getClaims());

    session.setAttribute("user", user);
    ProviderContext.setFromUser(user);
  }

  private static Integer providerId(UserDetail user) {
    return user.getProvider() == null ? null : user.getProvider().getId();
  }

  /** Loads the user, treating a failed load like a missing user so that it fails closed. */
  private static UserDetail loadUser(Supplier<UserDetail> load, String loginId) {
    try {
      return load.get();
    } catch (RuntimeException e) {
      log.error("Unable to load user {}", loginId, e);
      return null;
    }
  }

  /**
   * Drops the logged-in authentication, so its functions cannot be used without a user to check
   * them against, and the next request logs the user in again.
   */
  private static void endLogin(HttpSession session) {
    ProviderContext.clear();
    SecurityContextHolder.clearContext();
    // The whole session goes, so the next login cannot inherit the open case or application.
    session.invalidate();
  }

  /**
   * Determines whether the target of the given {@code request} matches the provided controller
   * class.
   *
   * @param request the request to be inspected.
   * @param targetClass the controller class to test against.
   * @return true if the target controller class matches, false otherwise.
   */
  private boolean requestIsForController(HttpServletRequest request, Class<?> targetClass) {
    Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
    return handler instanceof HandlerMethod handlerMethod
        && handlerMethod.getBeanType().equals(targetClass);
  }
}
