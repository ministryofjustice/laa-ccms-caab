package uk.gov.laa.ccms.caab.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.util.WebUtils;

/** Detects session work that resumed after the active provider changed. */
public final class ProviderSessionGeneration {

  private static final String GENERATION_ATTRIBUTE =
      ProviderSessionGeneration.class.getName() + ".generation";
  private static final String REQUEST_GENERATION_ATTRIBUTE =
      ProviderSessionGeneration.class.getName() + ".request";

  private ProviderSessionGeneration() {}

  /**
   * Binds a request to its provider generation, returning false if a resumed request is stale.
   *
   * @param request the request dispatch to bind
   * @param session the current session
   * @return whether the dispatch still belongs to the session's provider generation
   */
  public static boolean bindOrValidate(
      final HttpServletRequest request, final HttpSession session) {
    synchronized (WebUtils.getSessionMutex(session)) {
      final long current = generation(session);
      if (request.getAttribute(REQUEST_GENERATION_ATTRIBUTE) instanceof Long expected) {
        return expected == current;
      }
      request.setAttribute(REQUEST_GENERATION_ATTRIBUTE, current);
      return true;
    }
  }

  /**
   * Returns the generation captured for this request, binding it when necessary.
   *
   * @param request the active request
   * @param session the current session
   * @return the request's provider generation
   */
  public static long capture(final HttpServletRequest request, final HttpSession session) {
    if (!bindOrValidate(request, session)) {
      throw new AccessDeniedException("Provider changed while the request was in progress");
    }
    return (long) request.getAttribute(REQUEST_GENERATION_ATTRIBUTE);
  }

  /**
   * Advances the provider generation while keeping the initiating request current.
   *
   * @param request the request that changes provider
   * @param session the current session
   */
  public static void advance(final HttpServletRequest request, final HttpSession session) {
    synchronized (WebUtils.getSessionMutex(session)) {
      final long next = generation(session) + 1;
      session.setAttribute(GENERATION_ATTRIBUTE, next);
      request.setAttribute(REQUEST_GENERATION_ATTRIBUTE, next);
    }
  }

  /**
   * Advances the provider generation.
   *
   * @param session the current session
   */
  public static void advance(final HttpSession session) {
    synchronized (WebUtils.getSessionMutex(session)) {
      session.setAttribute(GENERATION_ATTRIBUTE, generation(session) + 1);
    }
  }

  /**
   * Runs an asynchronous session update only if the initiating request is still current.
   *
   * @param session the current session
   * @param expectedGeneration the generation captured by the initiating request
   * @param update the session update
   */
  public static void runIfCurrent(
      final HttpSession session, final long expectedGeneration, final Runnable update) {
    synchronized (WebUtils.getSessionMutex(session)) {
      if (generation(session) != expectedGeneration) {
        throw new AccessDeniedException("Provider changed while the request was in progress");
      }
      update.run();
    }
  }

  /** Identifies the generation as provider-switch infrastructure that must be retained. */
  public static boolean isInfrastructureAttribute(final String name) {
    return GENERATION_ATTRIBUTE.equals(name);
  }

  private static long generation(final HttpSession session) {
    return session.getAttribute(GENERATION_ATTRIBUTE) instanceof Number value
        ? value.longValue()
        : 0;
  }
}
