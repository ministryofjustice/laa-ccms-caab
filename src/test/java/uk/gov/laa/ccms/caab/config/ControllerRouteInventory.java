package uk.gov.laa.ccms.caab.config;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Discovers the production MVC route inventory for authorisation tests. */
final class ControllerRouteInventory {

  private static final String CONTROLLER_PACKAGE = "uk.gov.laa.ccms.caab";
  private static final Pattern PATH_VARIABLE = Pattern.compile("\\{([^}:]+)(?::([^}]+))?}");

  private static final Map<String, List<String>> VARIABLE_VALUES =
      Map.of(
          "caseContext", List.of("application", "amendments"),
          "billingContext", List.of("bill", "poa"),
          "action", List.of("add", "edit"),
          "submissionContext", List.of("undertaking"),
          "submissionType",
              List.of(
                  "client",
                  "client-create",
                  "client-update",
                  "notification-attachments",
                  "submit-case",
                  "submit-case-provider-request",
                  "submit-general-provider-request"));

  private ControllerRouteInventory() {}

  record Route(
      HttpMethod method,
      String path,
      List<String> parameters,
      List<String> headers,
      List<String> consumes,
      List<String> produces) {
    String key(String expandedPath) {
      return method
          + " "
          + displayPath(path, expandedPath)
          + (parameters.isEmpty() ? "" : " [" + String.join(",", parameters) + "]")
          + (headers.isEmpty() ? "" : " [headers:" + String.join(",", headers) + "]")
          + (consumes.isEmpty() ? "" : " [consumes:" + String.join(",", consumes) + "]")
          + (produces.isEmpty() ? "" : " [produces:" + String.join(",", produces) + "]");
    }
  }

  static List<Route> controllerRoutes() throws ClassNotFoundException {
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

    List<Route> routes = new ArrayList<>();
    for (BeanDefinition candidate : scanner.findCandidateComponents(CONTROLLER_PACKAGE)) {
      Class<?> controller =
          ((AbstractBeanDefinition) candidate)
              .resolveBeanClass(ControllerRouteInventory.class.getClassLoader());
      if (!isProductionClass(controller)) {
        continue;
      }
      MethodIntrospector.MetadataLookup<RequestMappingInfo> lookup =
          method -> new MappingInspector().mapping(method, controller);
      for (RequestMappingInfo mapping :
          MethodIntrospector.selectMethods(controller, lookup).values()) {
        var methods = mapping.getMethodsCondition().getMethods();
        if (methods.isEmpty()) {
          methods = java.util.Set.of(RequestMethod.values());
        }
        List<String> parameters =
            mapping.getParamsCondition().getExpressions().stream()
                .map(Object::toString)
                .sorted()
                .toList();
        List<String> headers =
            mapping.getHeadersCondition().getExpressions().stream()
                .map(Object::toString)
                .sorted()
                .toList();
        List<String> consumes =
            mapping.getConsumesCondition().getExpressions().stream()
                .map(Object::toString)
                .sorted()
                .toList();
        List<String> produces =
            mapping.getProducesCondition().getExpressions().stream()
                .map(Object::toString)
                .sorted()
                .toList();
        for (String path : mapping.getPatternValues()) {
          for (RequestMethod requestMethod : methods) {
            routes.add(
                new Route(
                    requestMethod.asHttpMethod(), path, parameters, headers, consumes, produces));
            if (requestMethod == RequestMethod.GET && !methods.contains(RequestMethod.HEAD)) {
              routes.add(new Route(HttpMethod.HEAD, path, parameters, headers, consumes, produces));
            }
          }
        }
      }
    }
    return routes;
  }

  private static class MappingInspector extends RequestMappingHandlerMapping {
    RequestMappingInfo mapping(Method method, Class<?> controller) {
      return getMappingForMethod(method, controller);
    }
  }

  private static boolean isProductionClass(Class<?> type) {
    return type.getProtectionDomain()
        .getCodeSource()
        .getLocation()
        .equals(
            uk.gov.laa.ccms.caab.CaabApplication.class
                .getProtectionDomain()
                .getCodeSource()
                .getLocation());
  }

  static List<String> expand(String template) {
    Matcher matcher = PATH_VARIABLE.matcher(template);
    if (!matcher.find()) {
      return List.of(template);
    }
    if (matcher.group(2) != null
        && !matcher.group(2).matches("[A-Za-z0-9_-]+(?:\\|[A-Za-z0-9_-]+)*")) {
      throw new AssertionError("Add explicit request samples for constrained route " + template);
    }
    List<String> values =
        VARIABLE_VALUES.getOrDefault(
            matcher.group(1),
            matcher.group(2) == null ? List.of("1") : List.of(matcher.group(2).split("\\|")));
    List<String> expanded = new ArrayList<>();
    for (String value : values) {
      String next =
          template.substring(0, matcher.start()) + value + template.substring(matcher.end());
      expanded.addAll(expand(next));
    }
    return expanded;
  }

  static String displayPath(String template, String path) {
    if (template.isEmpty()) {
      return "(context-root)";
    }
    String[] templateSegments = template.split("/", -1);
    String[] pathSegments = path.split("/", -1);
    for (int i = 0; i < templateSegments.length; i++) {
      Matcher matcher = PATH_VARIABLE.matcher(templateSegments[i]);
      if (matcher.matches() && VARIABLE_VALUES.containsKey(matcher.group(1))) {
        templateSegments[i] = pathSegments[i];
      }
    }
    return String.join("/", templateSegments);
  }
}
