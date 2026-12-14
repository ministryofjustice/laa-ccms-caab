package uk.gov.laa.ccms.caab.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authorization.AuthorityAuthorizationDecision;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;
import uk.gov.laa.ccms.caab.bean.metric.PuiMetricService;
import uk.gov.laa.ccms.caab.constants.CcmsModule;
import uk.gov.laa.ccms.caab.logging.RequestRoute;
import uk.gov.laa.ccms.caab.logging.SearchCriteriaFields;
import uk.gov.laa.ccms.caab.logging.UserIdentifier;

/** Writes authentication and authorisation outcomes as structured security events. */
@Component
@Slf4j
public class SecurityEventLogger {

  private record Series(EventType type, Outcome outcome) {}

  /** The event type and outcome pairs that are logged, each registered with the counter at zero. */
  private static final List<Series> SERIES =
      List.of(
          new Series(EventType.AUTHENTICATION_SUCCESS, Outcome.SUCCESS),
          new Series(EventType.AUTHENTICATION_FAILURE, Outcome.FAILURE),
          new Series(EventType.AUTHORIZATION_DENIED, Outcome.DENIED),
          new Series(EventType.LOGOUT, Outcome.SUCCESS),
          new Series(EventType.PERMISSIONS_LOADED, Outcome.SUCCESS),
          new Series(EventType.PRIVILEGES_CHANGED, Outcome.SUCCESS),
          new Series(EventType.FILE_SCAN, Outcome.SUCCESS),
          new Series(EventType.FILE_SCAN, Outcome.DENIED),
          new Series(EventType.FILE_SCAN, Outcome.FAILURE),
          new Series(EventType.FILE_REJECTED, Outcome.DENIED),
          new Series(EventType.INPUT_REJECTED, Outcome.DENIED),
          new Series(EventType.CSRF_REJECTED, Outcome.DENIED),
          new Series(EventType.DATA_ACCESS, Outcome.SUCCESS),
          new Series(EventType.DATA_ACCESS, Outcome.FAILURE));

  private static final AuthenticationTrustResolver TRUST_RESOLVER =
      new AuthenticationTrustResolverImpl();

  private final PuiMetricService puiMetricService;

  public SecurityEventLogger(PuiMetricService puiMetricService) {
    this.puiMetricService = puiMetricService;
    SERIES.forEach(
        series ->
            puiMetricService.initSecurityEvents(series.type().name(), series.outcome().name()));
  }

  private static final org.slf4j.Logger AUDIT_LOG =
      org.slf4j.LoggerFactory.getLogger("uk.gov.laa.ccms.caab.audit");

  static final String EVENT_TYPE = "event_type";
  static final String OUTCOME = "outcome";

  /** The values of the {@code event_type} log field that the SOC use cases match on. */
  public enum EventType {
    AUTHENTICATION_SUCCESS,
    AUTHENTICATION_FAILURE,
    AUTHORIZATION_DENIED,
    PERMISSIONS_LOADED,
    PRIVILEGES_CHANGED,
    FILE_SCAN,
    INPUT_REJECTED,
    FILE_REJECTED,
    CSRF_REJECTED,
    DATA_ACCESS,
    LOGOUT
  }

  /** The values of the {@code outcome} log field. */
  public enum Outcome {
    SUCCESS,
    FAILURE,
    DENIED
  }

  @EventListener
  void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
    log(
        EventType.AUTHENTICATION_SUCCESS,
        event.getAuthentication(),
        Outcome.SUCCESS,
        "Authentication succeeded",
        null);
  }

  @EventListener
  void onAuthenticationFailure(AbstractAuthenticationFailureEvent event) {
    log(
        EventType.AUTHENTICATION_FAILURE,
        event.getAuthentication(),
        Outcome.FAILURE,
        "Authentication failed",
        event.getException().getClass().getSimpleName());
  }

  /**
   * Records a signed-in user refused a route, with the functions they lack when the rule names
   * them. A request that is not signed in is skipped: it is sent to sign in, not refused.
   */
  @EventListener
  void onAuthorizationDenied(AuthorizationDeniedEvent<?> event) {
    Authentication authentication = event.getAuthentication().get();
    if (TRUST_RESOLVER.isAnonymous(authentication)) {
      return;
    }
    HttpServletRequest request =
        switch (event.getObject()) {
          case HttpServletRequest servletRequest -> servletRequest;
          case RequestAuthorizationContext context -> context.getRequest();
          case null, default -> null;
        };
    String target = request == null ? null : request.getMethod() + " " + RequestRoute.of(request);
    count(EventType.AUTHORIZATION_DENIED, Outcome.DENIED);
    withUser(
        UserIdentifier.pseudonymise(authentication == null ? null : authentication.getName()),
        () ->
            log.atWarn()
                .addKeyValue(EVENT_TYPE, EventType.AUTHORIZATION_DENIED.name())
                .addKeyValue(OUTCOME, Outcome.DENIED.name())
                .addKeyValue("event_detail", target)
                .addKeyValue("missing_functions", missingFunctions(event.getAuthorizationResult()))
                .log("Access denied"));
  }

  /**
   * A refused any-of rule lists every function it accepts, none of which the user has; a refused
   * all-of rule lists only those the user lacks. Other rules name none, so this is null for them.
   */
  private static List<String> missingFunctions(AuthorizationResult result) {
    if (!(result instanceof AuthorityAuthorizationDecision decision)) {
      return null;
    }
    return decision.getAuthorities().stream()
        .map(GrantedAuthority::getAuthority)
        .filter(Objects::nonNull)
        .sorted()
        .toList();
  }

  /** Records a controller's identity-bound denial without including request parameters. */
  public void authorisationDenied(HttpServletRequest request) {
    log(
        EventType.AUTHORIZATION_DENIED,
        SecurityContextHolder.getContext().getAuthentication(),
        Outcome.DENIED,
        "Access denied",
        request.getMethod() + " " + RequestRoute.of(request));
  }

  /**
   * Records a user logging out.
   *
   * @param authentication the user's authentication, which may be null if the session had expired
   */
  public void logout(Authentication authentication) {
    log(EventType.LOGOUT, authentication, Outcome.SUCCESS, "User logged out", null);
  }

  /**
   * Records a request the application refused as malformed or not allowed, such as an oversized
   * upload, a wrong HTTP method or a parameter of the wrong type. Only the exception class, method
   * and path are logged, as the values supplied are user input.
   *
   * @param method the HTTP method
   * @param path the request path, without its query string
   * @param exception the exception that described the rejection
   */
  public void inputRejected(String method, String path, Exception exception) {
    count(EventType.INPUT_REJECTED, Outcome.DENIED);
    log.atWarn()
        .addKeyValue(EVENT_TYPE, EventType.INPUT_REJECTED.name())
        .addKeyValue(OUTCOME, Outcome.DENIED.name())
        .addKeyValue("event_detail", exception.getClass().getSimpleName())
        .addKeyValue("http_method", method)
        .addKeyValue("path", path)
        .log("Request input rejected");
  }

  /**
   * Records a change to the user's functions between two loads within one session, which happens
   * when they are edited in EBS or the legacy PUI. Nothing is logged if they are unchanged. Gaining
   * a function is logged at WARN, as it may be an escalation; only losing one is logged at INFO.
   *
   * @param before the functions the session held, which may be null
   * @param after the functions just loaded, which may be null
   */
  public void privilegesReloaded(Collection<String> before, Collection<String> after) {
    Set<String> previous = before == null ? Set.of() : new TreeSet<>(before);
    Set<String> current = after == null ? Set.of() : new TreeSet<>(after);
    List<String> added = current.stream().filter(f -> !previous.contains(f)).sorted().toList();
    List<String> removed = previous.stream().filter(f -> !current.contains(f)).sorted().toList();
    if (added.isEmpty() && removed.isEmpty()) {
      return;
    }
    count(EventType.PRIVILEGES_CHANGED, Outcome.SUCCESS);
    log.atLevel(added.isEmpty() ? Level.INFO : Level.WARN)
        .addKeyValue(EVENT_TYPE, EventType.PRIVILEGES_CHANGED.name())
        .addKeyValue(OUTCOME, Outcome.SUCCESS.name())
        .addKeyValue("privileges_added", added)
        .addKeyValue("privileges_removed", removed)
        .log("User privileges changed within a session");
  }

  /**
   * Records an uploaded file refused by the file checks, such as a disallowed extension, a MIME
   * type or content that does not match, or a file that is too large. Only the reason code is
   * logged, as the file name and content are user supplied.
   *
   * @param reasonCode the validation error code that rejected the file
   */
  public void fileRejected(String reasonCode) {
    count(EventType.FILE_REJECTED, Outcome.DENIED);
    log.atWarn()
        .addKeyValue(EVENT_TYPE, EventType.FILE_REJECTED.name())
        .addKeyValue(OUTCOME, Outcome.DENIED.name())
        .addKeyValue("event_detail", reasonCode)
        .log("Uploaded file rejected");
  }

  /**
   * Records a state-changing request refused because its CSRF token was wrong, which is what a
   * forged cross-site request looks like. Only the exception class, method and path are logged.
   *
   * @param method the HTTP method
   * @param path the request path, without its query string
   * @param exception the CSRF exception
   */
  public void csrfRejected(String method, String path, Exception exception) {
    count(EventType.CSRF_REJECTED, Outcome.DENIED);
    log.atWarn()
        .addKeyValue(EVENT_TYPE, EventType.CSRF_REJECTED.name())
        .addKeyValue(OUTCOME, Outcome.DENIED.name())
        .addKeyValue("event_detail", exception.getClass().getSimpleName())
        .addKeyValue("http_method", method)
        .addKeyValue("path", path)
        .log("Request refused: CSRF token rejected");
  }

  /**
   * Records which case and client a request touched, as identifiers only. Few requests carry a case
   * or client reference, so these come from the user's session and can name the case they viewed
   * before this request.
   *
   * @param action whether the request viewed or changed the data
   * @param succeeded whether the request completed without an error
   * @param caseReference the case reference, which may be null
   * @param clientReference the client reference, which may be null
   * @param path the request path, without its query string
   */
  public void dataAccessed(
      String action, boolean succeeded, String caseReference, String clientReference, String path) {
    dataAccessed(action, succeeded, caseReference, clientReference, Map.of(), path);
  }

  /**
   * Records which case, client and other records a request touched, as identifiers only.
   *
   * @param action whether the request viewed or changed the data
   * @param succeeded whether the request completed without an error
   * @param caseReference the case reference from the session, which may be null
   * @param clientReference the client reference from the session, which may be null
   * @param resources identifiers taken from the request path, such as a notification or document
   *     id, keyed by the log field name
   * @param path the matched route or redacted path
   */
  public void dataAccessed(
      String action,
      boolean succeeded,
      String caseReference,
      String clientReference,
      Map<String, String> resources,
      String path) {
    Outcome outcome = succeeded ? Outcome.SUCCESS : Outcome.FAILURE;
    count(EventType.DATA_ACCESS, outcome);
    LoggingEventBuilder event =
        AUDIT_LOG
            .atInfo()
            .addKeyValue(EVENT_TYPE, EventType.DATA_ACCESS.name())
            .addKeyValue("action", action)
            .addKeyValue(OUTCOME, outcome.name());
    if (caseReference != null) {
      event = event.addKeyValue("session_case_reference", caseReference);
    }
    if (clientReference != null) {
      event = event.addKeyValue("session_client_reference", clientReference);
    }
    for (var resource : resources.entrySet()) {
      event = event.addKeyValue(resource.getKey(), resource.getValue());
    }
    event.addKeyValue("path", path).log("Case or client data accessed");
  }

  /**
   * Records a search for people's records. Only the names of the criteria the user filled in are
   * logged, never their values, because the values are the personal data being searched for.
   *
   * @param searchType the kind of record searched for, such as CLIENT, CASE or NOTIFICATION
   * @param criteriaFields the names of the criteria the user filled in, from {@link
   *     SearchCriteriaFields#populated}
   * @param resultCount the number of results, or null when it is not known
   * @param page the page fetched, or null when the search is not paged
   * @param succeeded whether the search completed without an error
   * @param detail why the search ended unusually, such as TOO_MANY_RESULTS, or null
   */
  public void searched(
      String searchType,
      Collection<String> criteriaFields,
      Integer resultCount,
      Integer page,
      boolean succeeded,
      String detail) {
    Outcome outcome = succeeded ? Outcome.SUCCESS : Outcome.FAILURE;
    count(EventType.DATA_ACCESS, outcome);
    LoggingEventBuilder event =
        AUDIT_LOG
            .atInfo()
            .addKeyValue(EVENT_TYPE, EventType.DATA_ACCESS.name())
            .addKeyValue("action", "SEARCH")
            .addKeyValue(OUTCOME, outcome.name())
            .addKeyValue("search_type", searchType)
            .addKeyValue("criteria_fields", String.join(",", criteriaFields));
    if (resultCount != null) {
      event = event.addKeyValue("result_count", resultCount);
    }
    if (page != null) {
      event = event.addKeyValue("page", page);
    }
    if (detail != null) {
      event = event.addKeyValue("event_detail", detail);
    }
    event.log("Records searched");
  }

  /**
   * Records a failed sign-in that Spring Security does not publish an event for, such as a callback
   * that cannot be matched to an authorisation request. Only an error code or the exception class
   * is logged, as the exception message can carry the user's details.
   *
   * @param exception the authentication failure
   */
  public void authenticationFailed(AuthenticationException exception) {
    String detail =
        exception instanceof OAuth2AuthenticationException oauth2Exception
            ? oauth2Exception.getError().getErrorCode()
            : exception.getClass().getSimpleName();
    log(EventType.AUTHENTICATION_FAILURE, null, Outcome.FAILURE, "Authentication failed", detail);
  }

  /**
   * Records the permissions granted to a user at sign-in, so changes between sign-ins can be seen.
   *
   * @param loginId the signed-in user's login id
   * @param permissions the EBS user functions loaded for the user
   */
  public void permissionsLoaded(String loginId, Collection<String> permissions) {
    count(EventType.PERMISSIONS_LOADED, Outcome.SUCCESS);
    withUser(
        UserIdentifier.pseudonymise(loginId),
        () ->
            log.atInfo()
                .addKeyValue(EVENT_TYPE, EventType.PERMISSIONS_LOADED.name())
                .addKeyValue(OUTCOME, Outcome.SUCCESS.name())
                .addKeyValue("event_detail", permissions.stream().sorted().toList())
                .log("Permissions loaded at sign-in"));
  }

  /**
   * Records the outcome of scanning an uploaded file for malware. The file name is not logged, as
   * it is user supplied.
   *
   * @param outcome SUCCESS if clean, DENIED if malware was found, FAILURE if the scan errored
   * @param caseReference the related case reference, which may be null
   * @param module the source of the upload, which may be null
   */
  public void fileScanned(Outcome outcome, String caseReference, CcmsModule module) {
    count(EventType.FILE_SCAN, outcome);
    Level level =
        switch (outcome) {
          case SUCCESS -> Level.INFO;
          case DENIED -> Level.WARN;
          case FAILURE -> Level.ERROR;
        };
    log.atLevel(level)
        .addKeyValue(EVENT_TYPE, EventType.FILE_SCAN.name())
        .addKeyValue(OUTCOME, outcome.name())
        .addKeyValue("case_reference", caseReference)
        .addKeyValue("ccms_module", module == null ? null : module.name())
        .log("Uploaded file scanned");
  }

  private void log(
      EventType type,
      Authentication authentication,
      Outcome outcome,
      String message,
      String detail) {
    count(type, outcome);
    String userId =
        UserIdentifier.pseudonymise(authentication == null ? null : authentication.getName());
    Level level = outcome == Outcome.SUCCESS ? Level.INFO : Level.WARN;
    withUser(
        userId,
        () ->
            log.atLevel(level)
                .addKeyValue(EVENT_TYPE, type.name())
                .addKeyValue(OUTCOME, outcome.name())
                .addKeyValue("event_detail", detail)
                .log(message));
  }

  private static void withUser(String userId, Runnable logging) {
    String previous = MDC.get(UserIdentifier.MDC_KEY);
    MDC.put(UserIdentifier.MDC_KEY, userId);
    try {
      logging.run();
    } finally {
      if (previous == null) {
        MDC.remove(UserIdentifier.MDC_KEY);
      } else {
        MDC.put(UserIdentifier.MDC_KEY, previous);
      }
    }
  }

  private void count(EventType type, Outcome outcome) {
    puiMetricService.incrementSecurityEvents(type.name(), outcome.name());
  }
}
