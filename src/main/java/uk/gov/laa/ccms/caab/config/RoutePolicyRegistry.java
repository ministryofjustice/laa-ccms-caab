package uk.gov.laa.ccms.caab.config;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.UrlPathHelper;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** Matches production requests against the independently reviewed route/method inventory. */
final class RoutePolicyRegistry {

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
      return new RoutePolicyRegistry(
          new String(stream.readAllBytes(), StandardCharsets.UTF_8)
              .lines()
              .filter(RoutePolicyRegistry::isEntry)
              .map(RoutePolicyRegistry::parse)
              .toList());
    } catch (IOException exception) {
      throw new IllegalStateException(
          "Unable to load route policy inventory " + RESOURCE, exception);
    }
  }

  boolean contains(HttpServletRequest request) {
    String method = request.getMethod().toUpperCase(Locale.ROOT);
    if (HttpMethod.HEAD.matches(method)) {
      method = HttpMethod.GET.name();
    }
    String requestMethod = method;
    String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    PathContainer requestPath = PathContainer.parsePath(path);
    return routes.stream()
        .anyMatch(
            route -> route.method().equals(requestMethod) && route.matches(requestPath, path));
  }

  private static boolean isEntry(String line) {
    return !line.isBlank() && !line.startsWith("#");
  }

  private static Route parse(String line) {
    String key = line.split(" => ", -1)[0];
    int separator = key.indexOf(' ');
    String method = key.substring(0, separator);
    String path = CONDITION.matcher(key.substring(separator + 1)).replaceFirst("");
    return new Route(
        method, "(context-root)".equals(path), PathPatternParser.defaultInstance.parse(path));
  }

  private record Route(String method, boolean contextRoot, PathPattern pattern) {
    boolean matches(PathContainer requestPath, String path) {
      return contextRoot ? path.isEmpty() : pattern.matches(requestPath);
    }
  }
}
