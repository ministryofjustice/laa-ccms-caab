package uk.gov.laa.ccms.caab.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

@DisplayName("Refused action page interceptor")
class RefusedActionPageInterceptorTest {

  private final RefusedActionPageInterceptor interceptor = new RefusedActionPageInterceptor();

  private MockHttpSession session;

  @BeforeEach
  void setUp() {
    session = new MockHttpSession();
  }

  private MockHttpServletRequest request(String method, String uri, String query) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
    request.setQueryString(query);
    request.setSession(session);
    return request;
  }

  private ModelAndView render(MockHttpServletRequest request, ModelAndView modelAndView) {
    interceptor.postHandle(request, new MockHttpServletResponse(), new Object(), modelAndView);
    return modelAndView;
  }

  @Test
  @DisplayName("A page rendered by a plain page load is recorded with its query")
  void recordsRenderedGetPage() {
    render(request("GET", "/civil/case/details", "tab=costs"), new ModelAndView("details"));

    assertThat(RefusedActionSession.findRenderedPage(session, "/civil/case/details")).isPresent();
    assertThat(RefusedActionSession.lastRenderedPage(session))
        .contains("/civil/case/details?tab=costs");
  }

  @Test
  @DisplayName("A page rendered in answer to a form post is not recorded")
  void doesNotRecordPostedPage() {
    render(request("POST", "/civil/application/client/confirmed", null), new ModelAndView("x"));

    assertThat(RefusedActionSession.lastRenderedPage(session)).isEmpty();
  }

  @Test
  @DisplayName("A background request is not recorded")
  void doesNotRecordBackgroundRequest() {
    MockHttpServletRequest request = request("GET", "/civil/fragment", null);
    request.addHeader("Sec-Fetch-Mode", "cors");

    render(request, new ModelAndView("fragment"));

    assertThat(RefusedActionSession.lastRenderedPage(session)).isEmpty();
  }

  @Test
  @DisplayName("A redirect neither records the page nor uses up the waiting message")
  void redirectKeepsMessageWaiting() {
    RefusedActionSession.markNotAuthorised(session);

    ModelAndView byName =
        render(request("GET", "/civil/notifications", null), new ModelAndView("redirect:/x"));
    ModelAndView byView =
        render(
            request("GET", "/civil/notifications", null), new ModelAndView(new RedirectView("/x")));

    assertThat(byName.getModel())
        .doesNotContainKey(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE);
    assertThat(byView.getModel())
        .doesNotContainKey(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE);
    assertThat(RefusedActionSession.lastRenderedPage(session)).isEmpty();
    assertThat(RefusedActionSession.consumeNotAuthorised(session)).isTrue();
  }

  @Test
  @DisplayName("The waiting message is shown on the next rendered page, and only once")
  void showsWaitingMessageOnce() {
    RefusedActionSession.markNotAuthorised(session);

    ModelAndView first = render(request("POST", "/civil/form", null), new ModelAndView("form"));
    ModelAndView second = render(request("GET", "/civil/other", null), new ModelAndView("other"));

    assertThat(first.getModel())
        .containsEntry(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE, true);
    assertThat(second.getModel())
        .doesNotContainKey(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE);
  }

  @Test
  @DisplayName("A page that could be read as another host is not recorded")
  void doesNotRecordNonLocalPage() {
    render(request("GET", "//evil.example/page", null), new ModelAndView("page"));

    assertThat(RefusedActionSession.lastRenderedPage(session)).isEmpty();
  }

  @Test
  @DisplayName("A referring page is matched to the recorded page, preferring the same query")
  void findsRecordedPageForReferer() {
    RefusedActionSession.recordRenderedPage(session, "/civil/search?page=1");
    RefusedActionSession.recordRenderedPage(session, "/civil/search?page=2");

    assertThat(RefusedActionSession.findRenderedPage(session, "/civil/search?page=1"))
        .contains("/civil/search?page=1");
    assertThat(RefusedActionSession.findRenderedPage(session, "/civil/search?page=9"))
        .contains("/civil/search?page=2");
  }

  @Test
  @DisplayName("A background request does not use up the waiting message")
  void backgroundRequestKeepsMessageWaiting() {
    RefusedActionSession.markNotAuthorised(session);
    MockHttpServletRequest request = request("GET", "/civil/fragment", null);
    request.addHeader("Sec-Fetch-Mode", "cors");

    ModelAndView fragment = render(request, new ModelAndView("fragment"));

    assertThat(fragment.getModel())
        .doesNotContainKey(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE);
    assertThat(RefusedActionSession.consumeNotAuthorised(session)).isTrue();
  }

  @Test
  @DisplayName("Only the most recent pages are kept, without duplicates")
  void keepsRecentPagesWithoutDuplicates() {
    for (int i = 0; i < 60; i++) {
      RefusedActionSession.recordRenderedPage(session, "/civil/page/" + i);
    }
    RefusedActionSession.recordRenderedPage(session, "/civil/page/20");

    assertThat(RefusedActionSession.findRenderedPage(session, "/civil/page/5")).isEmpty();
    assertThat(RefusedActionSession.findRenderedPage(session, "/civil/page/59")).isPresent();
    assertThat(RefusedActionSession.lastRenderedPage(session)).contains("/civil/page/20");
  }

  @ParameterizedTest
  @MethodSource("viewsWithoutLayout")
  @DisplayName("A page without the layout neither records itself nor uses up the message")
  void pageWithoutLayoutKeepsMessageWaiting(String view) {
    RefusedActionSession.markNotAuthorised(session);

    ModelAndView polling =
        render(request("GET", "/civil/application/submit-case", null), new ModelAndView(view));

    assertThat(polling.getModel())
        .doesNotContainKey(NotAuthorisedAccessDeniedHandler.NOT_AUTHORISED_ATTRIBUTE);
    assertThat(RefusedActionSession.lastRenderedPage(session)).isEmpty();
    assertThat(RefusedActionSession.consumeNotAuthorised(session)).isTrue();
  }

  private static Stream<String> viewsWithoutLayout() {
    return RefusedActionPageInterceptor.VIEWS_WITHOUT_LAYOUT.stream();
  }

  @Test
  @DisplayName("Every full page rendered without the layout is listed")
  void everyPageWithoutLayoutIsListed() throws IOException {
    Path templates = Path.of("src/main/resources/templates");
    try (Stream<Path> files = Files.walk(templates)) {
      List<String> pagesWithoutLayout =
          files
              .filter(file -> file.toString().endsWith(".html"))
              .filter(file -> isPageWithoutLayout(file))
              .map(file -> templates.relativize(file).toString().replace(".html", ""))
              .filter(view -> !view.equals("layout") && !view.startsWith("pdf/"))
              .filter(view -> !view.contains("/partials/"))
              .toList();

      assertThat(RefusedActionPageInterceptor.VIEWS_WITHOUT_LAYOUT)
          .containsExactlyInAnyOrderElementsOf(pagesWithoutLayout);
    }
  }

  private static boolean isPageWithoutLayout(Path file) {
    try {
      String template = Files.readString(file);
      return template.contains("<html") && !template.contains("layout ::");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
