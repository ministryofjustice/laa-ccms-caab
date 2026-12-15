package uk.gov.laa.ccms.caab.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

class RoutePolicyRegistryTest {

  @Test
  void appliesPublicAuthenticatedAndFunctionPolicies() {
    RoutePolicyRegistry registry =
        RoutePolicyRegistry.load(
            """
            GET /public => PUBLIC
            GET /signed-in => AUTHENTICATED
            POST /case/update => VC+AC
            GET /case/review => VC+AC|VC+VIEWPROC
            """);

    assertThat(granted(registry, "GET", "/public", List.of())).isTrue();
    assertThat(granted(registry, "GET", "/signed-in", List.of())).isFalse();
    assertThat(granted(registry, "GET", "/signed-in", List.of("UNRELATED"))).isTrue();
    assertThat(granted(registry, "POST", "/case/update", List.of("VC", "AC"))).isTrue();
    assertThat(granted(registry, "POST", "/case/update", List.of("VC"))).isFalse();
    assertThat(granted(registry, "GET", "/case/review", List.of("VC", "VIEWPROC"))).isTrue();
  }

  @Test
  void failsFastForInvalidPolicy() {
    assertThatThrownBy(() -> RoutePolicyRegistry.load("GET /case => UNKNOWN"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unknown function code");
    assertThatThrownBy(
            () ->
                RoutePolicyRegistry.load(
                    """
                    GET /case => VC
                    GET /case => VC
                    """))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Duplicate route policy entry");
  }

  @Test
  void deniesUnknownRoutesAndMethods() {
    RoutePolicyRegistry registry = RoutePolicyRegistry.load("GET /case => VC");

    assertThat(granted(registry, "POST", "/case", List.of("VC"))).isFalse();
    assertThat(granted(registry, "GET", "/other", List.of("VC"))).isFalse();
  }

  private static boolean granted(
      RoutePolicyRegistry registry, String method, String path, List<String> authorities) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    Supplier<? extends Authentication> authentication =
        () ->
            authorities.isEmpty()
                ? new UsernamePasswordAuthenticationToken("user", "password")
                : new UsernamePasswordAuthenticationToken(
                    "user",
                    "password",
                    authorities.stream().map(SimpleGrantedAuthority::new).toList());
    return registry.authorize(authentication, new RequestAuthorizationContext(request)).isGranted();
  }
}
