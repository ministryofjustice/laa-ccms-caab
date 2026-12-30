package uk.gov.laa.ccms.caab.controller.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import uk.gov.laa.ccms.caab.util.ThymeleafTestUtils;

@DisplayName("Case overview back link")
class CaseOverviewTemplateRenderTest {

  @Test
  @DisplayName("Returns to the search results the case was opened from")
  void linksToSearchResults() {
    assertThat(renderBreadcrumbs("/application/search/results?page=1"))
        .containsOnlyOnce("<a ")
        .contains("href=\"/application/search/results?page=1\"", "Return to search results");
  }

  @Test
  @DisplayName("Returns to the search form when there was no search")
  void linksToSearchFormWithoutSearch() {
    assertThat(renderBreadcrumbs(""))
        .containsOnlyOnce("<a ")
        .contains("href=\"/application/search\"", "Return to case and application search");
  }

  private String renderBreadcrumbs(final String searchUrl) {
    final MockServletContext servletContext = new MockServletContext();
    final var exchange =
        JakartaServletWebApplication.buildApplication(servletContext)
            .buildExchange(
                new MockHttpServletRequest(servletContext), new MockHttpServletResponse());
    final var engine =
        (SpringTemplateEngine) ThymeleafTestUtils.createViewResolver().getTemplateEngine();
    return engine.process(
        "application/case-overview",
        Set.of("#breadcrumbs"),
        new WebContext(exchange, Locale.UK, Map.of("searchUrl", searchUrl)));
  }
}
