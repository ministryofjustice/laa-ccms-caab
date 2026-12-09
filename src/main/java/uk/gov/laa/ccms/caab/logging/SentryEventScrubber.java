package uk.gov.laa.ccms.caab.logging;

import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Contexts;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Applies the production log rules to Sentry events, whose audience is everyone in MOJ's Sentry
 * organisation: no exception messages or log message arguments, nothing from the request but its
 * method, no transaction name (it can be the raw request path), and none of the logging context or
 * tags except the request id. A log message without arguments may have had values built into it, so
 * only templates with arguments keep their text.
 */
@Component
public class SentryEventScrubber implements SentryOptions.BeforeSendCallback {

  static final String REQUEST_ID = "request_id";

  private static final Set<String> KEPT_CONTEXTS = Set.of("app", "os", "runtime", "trace");

  @Override
  public SentryEvent execute(SentryEvent event, Hint hint) {
    scrubExceptions(event);
    scrubMessage(event.getMessage());
    scrubRequest(event.getRequest());
    event.setTransaction(null);
    scrubContexts(event.getContexts());
    event.setUser(null);
    event.setBreadcrumbs(null);
    event.setExtras(null);
    event.setTags(null);

    String requestId = MDC.get(REQUEST_ID);
    if (requestId != null) {
      event.setTag(REQUEST_ID, requestId);
    }
    return event;
  }

  private static void scrubExceptions(SentryEvent event) {
    if (event.getExceptions() == null) {
      return;
    }
    Map<String, Integer> upstreamStatuses = upstreamStatuses(event.getThrowable());
    for (SentryException exception : event.getExceptions()) {
      Integer status = upstreamStatuses.get(exception.getModule() + "." + exception.getType());
      exception.setValue(status == null ? null : "HTTP " + status);
    }
  }

  private static Map<String, Integer> upstreamStatuses(Throwable throwable) {
    Map<String, Integer> statuses = new HashMap<>();
    Map<Throwable, Boolean> seen = new IdentityHashMap<>();
    for (Throwable current = throwable;
        current != null && seen.put(current, true) == null;
        current = current.getCause()) {
      if (current instanceof WebClientResponseException response) {
        statuses.put(current.getClass().getName(), response.getStatusCode().value());
      }
    }
    return statuses;
  }

  private static void scrubMessage(Message message) {
    if (message == null) {
      return;
    }
    if (message.getParams() == null || message.getParams().isEmpty()) {
      message.setMessage(null);
    }
    message.setFormatted(null);
    message.setParams(null);
  }

  private static void scrubRequest(Request request) {
    if (request == null) {
      return;
    }
    request.setUrl(null);
    request.setQueryString(null);
    request.setFragment(null);
    request.setCookies(null);
    request.setHeaders(null);
    request.setData(null);
    request.setEnvs(null);
    request.setOthers(null);
  }

  private static void scrubContexts(Contexts contexts) {
    Collections.list(contexts.keys()).stream()
        .filter(key -> !KEPT_CONTEXTS.contains(key))
        .forEach(contexts::remove);
  }
}
