package uk.gov.laa.ccms.caab.config;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorityAuthorizationDecision;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.util.UrlPathHelper;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** Loads and enforces the reviewed route/method/function policy. */
final class RoutePolicyRegistry implements AuthorizationManager<RequestAuthorizationContext> {

  static final String RESOURCE = "/security/route-authorisation.txt";
  private static final Pattern CONDITION = Pattern.compile(" \\[[^]]+]$");

  private final List<Route> routes;

  private RoutePolicyRegistry(List<Route> routes) {
    this.routes = routes;
  }

  static RoutePolicyRegistry load() {
    try (InputStream stream = RoutePolicyRegistry.class.getResourceAsStream(RESOURCE)) {
      if (stream == null) {
        throw new IllegalStateException("Missing route policy inventory " + RESOURCE);
      }
      return load(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException exception) {
      throw new IllegalStateException(
          "Unable to load route policy inventory " + RESOURCE, exception);
    }
  }

  static RoutePolicyRegistry load(String policy) {
    List<Route> routes =
        policy
            .lines()
            .filter(RoutePolicyRegistry::isEntry)
            .map(RoutePolicyRegistry::parse)
            .toList();
    Set<String> keys = new HashSet<>();
    routes.stream()
        .map(Route::key)
        .filter(key -> !keys.add(key))
        .findFirst()
        .ifPresent(
            key -> {
              throw new IllegalStateException("Duplicate route policy entry: " + key);
            });
    return new RoutePolicyRegistry(routes);
  }

  boolean contains(HttpServletRequest request) {
    return routeFor(request) != null;
  }

  @Override
  public AuthorizationDecision authorize(
      Supplier<? extends Authentication> authentication, RequestAuthorizationContext context) {
    Route route = routeFor(context.getRequest());
    return route == null
        ? new AuthorizationDecision(false)
        : route.policy().decision(authentication.get());
  }

  private Route routeFor(HttpServletRequest request) {
    String method = request.getMethod().toUpperCase(Locale.ROOT);
    if (HttpMethod.HEAD.matches(method)) {
      method = HttpMethod.GET.name();
    }
    String requestMethod = method;
    String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    PathContainer requestPath = PathContainer.parsePath(path);
    return routes.stream()
        .filter(
            route ->
                route.method().equals(requestMethod) && route.matches(request, requestPath, path))
        .findFirst()
        .orElse(null);
  }

  private static boolean isEntry(String line) {
    return !line.isBlank() && !line.startsWith("#");
  }

  private static Route parse(String line) {
    String[] entry = line.split(" => ", -1);
    if (entry.length != 2 || entry[0].isBlank() || entry[1].isBlank()) {
      throw new IllegalStateException("Invalid route policy entry: " + line);
    }

    String key = entry[0];
    int separator = key.indexOf(' ');
    if (separator < 1) {
      throw new IllegalStateException("Invalid route policy method/path: " + line);
    }

    String method = key.substring(0, separator);
    try {
      HttpMethod.valueOf(method);
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException("Invalid route policy method: " + method, exception);
    }

    String rawPath = key.substring(separator + 1);
    String condition =
        CONDITION.matcher(rawPath).find()
            ? rawPath.substring(rawPath.indexOf(" [") + 2, rawPath.length() - 1)
            : null;
    String path = CONDITION.matcher(rawPath).replaceFirst("");
    if (path.isBlank()) {
      throw new IllegalStateException("Invalid route policy path: " + line);
    }

    return new Route(
        key,
        method,
        "(context-root)".equals(path),
        PathPatternParser.defaultInstance.parse(path),
        Condition.parse(condition),
        Policy.parse(entry[1]));
  }

  private record Route(
      String key,
      String method,
      boolean contextRoot,
      PathPattern pattern,
      Condition condition,
      Policy policy) {
    boolean matches(HttpServletRequest request, PathContainer requestPath, String path) {
      return (contextRoot ? path.isEmpty() : pattern.matches(requestPath))
          && condition.matches(request);
    }
  }

  private record Condition(List<String> required, List<String> absent) {
    private static final Condition EMPTY = new Condition(List.of(), List.of());

    static Condition parse(String expression) {
      if (expression == null || expression.isBlank()) {
        return EMPTY;
      }

      Set<String> required = new LinkedHashSet<>();
      Set<String> absent = new LinkedHashSet<>();
      for (String token : expression.split(",")) {
        String parameter = token.trim();
        if (parameter.startsWith("!")) {
          absent.add(requiredParameter(parameter.substring(1), expression));
        } else {
          required.add(requiredParameter(parameter, expression));
        }
      }
      return new Condition(List.copyOf(required), List.copyOf(absent));
    }

    private static String requiredParameter(String value, String expression) {
      if (value.isBlank() || value.contains("=") || value.contains(":")) {
        throw new IllegalStateException("Unsupported route condition: " + expression);
      }
      return value;
    }

    boolean matches(HttpServletRequest request) {
      return required.stream()
              .allMatch(parameter -> request.getParameterMap().containsKey(parameter))
          && absent.stream()
              .noneMatch(parameter -> request.getParameterMap().containsKey(parameter));
    }
  }

  private record Policy(
      boolean publicAccess, boolean authenticatedOnly, List<Set<String>> alternatives) {
    static Policy parse(String expression) {
      if ("PUBLIC".equals(expression)) {
        return new Policy(true, false, List.of());
      }
      if ("AUTHENTICATED".equals(expression)) {
        return new Policy(false, true, List.of());
      }

      List<Set<String>> alternatives =
          Arrays.stream(expression.split("\\|", -1))
              .map(String::trim)
              .map(Policy::parseAlternative)
              .toList();
      return new Policy(false, false, alternatives);
    }

    private static Set<String> parseAlternative(String alternative) {
      if (alternative.isBlank()) {
        throw new IllegalStateException("Empty authorisation alternative");
      }

      Set<String> roles =
          Arrays.stream(alternative.split("\\+", -1))
              .map(String::trim)
              .peek(
                  role -> {
                    if (role.isBlank()) {
                      throw new IllegalStateException(
                          "Invalid authorisation expression: " + alternative);
                    }
                    try {
                      UserRole.findByCode(role);
                    } catch (RuntimeException exception) {
                      throw new IllegalStateException(
                          "Unknown function code in authorisation expression: " + role, exception);
                    }
                  })
              .collect(Collectors.toCollection(LinkedHashSet::new));
      return Set.copyOf(roles);
    }

    AuthorizationDecision decision(Authentication authentication) {
      if (publicAccess) {
        return new AuthorizationDecision(true);
      }
      if (authentication == null
          || authentication instanceof AnonymousAuthenticationToken
          || !authentication.isAuthenticated()) {
        return new AuthorizationDecision(false);
      }
      if (authenticatedOnly) {
        return new AuthorizationDecision(true);
      }

      Set<String> authorities =
          authentication.getAuthorities().stream()
              .map(GrantedAuthority::getAuthority)
              .collect(Collectors.toSet());
      if (alternatives.stream().anyMatch(authorities::containsAll)) {
        return new AuthorityAuthorizationDecision(true, List.of());
      }
      List<GrantedAuthority> missing =
          alternatives.stream()
              .flatMap(Set::stream)
              .filter(role -> !authorities.contains(role))
              .distinct()
              .sorted()
              .map(SimpleGrantedAuthority::new)
              .map(GrantedAuthority.class::cast)
              .toList();
      return new AuthorityAuthorizationDecision(false, missing);
    }
  }
}
