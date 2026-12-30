package uk.gov.laa.ccms.caab.controller.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.model.ClientResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ClientResultsDisplay;
import uk.gov.laa.ccms.data.model.UserDetail;

class ClientSearchResultsTemplateRenderTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    final var context = new GenericWebApplicationContext(new MockServletContext());
    context.refresh();
    final var resolver = new SpringResourceTemplateResolver();
    resolver.setApplicationContext(context);
    resolver.setPrefix("classpath:/templates/");
    resolver.setSuffix(".html");
    resolver.setTemplateMode(TemplateMode.HTML);
    resolver.setCharacterEncoding("UTF-8");
    final var messages = new ResourceBundleMessageSource();
    messages.setBasename("messages");
    messages.setDefaultEncoding("UTF-8");
    final var engine = new SpringTemplateEngine();
    engine.setTemplateResolver(resolver);
    engine.setTemplateEngineMessageSource(messages);
    final var viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(engine);
    viewResolver.setCharacterEncoding("UTF-8");
    mockMvc = standaloneSetup(new HarnessController()).setViewResolvers(viewResolver).build();
  }

  @ParameterizedTest
  @CsvSource(
      value = {
        "1, AB123456C, NI Result",
        "2, B1234567, HON Result",
        "3, 300000000001, LAA Ref Result",
        "2, '', null",
        "3, '', null",
        "null, null, null"
      },
      nullValues = "null")
  void showsTheResultColumnOnlyWhenAnIdentifierWasSearched(
      String type, String value, String expectedHeader) throws Exception {
    final var request = get("/test/client-search-results");
    if (type != null) {
      request.param("type", type);
    }
    if (value != null) {
      request.param("value", value);
    }
    final String html =
        mockMvc
            .perform(request)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    final int headers = html.split("govuk-table__header", -1).length - 1;
    final int cells = html.split("govuk-table__cell", -1).length - 1;
    assertThat(cells).isEqualTo(headers);
    assertThat(html)
        .contains(
            ">Use this record<span class=\"govuk-visually-hidden\"> for Ski Monday, postcode SW1H</span></a>");
    if (expectedHeader == null) {
      assertThat(html).doesNotContain("Result</th>", "Number Not Matched");
    } else {
      assertThat(html).contains(expectedHeader + "</th>", "Number Not Matched");
    }
  }

  @Controller
  static class HarnessController {
    @GetMapping("/test/client-search-results")
    String displayResults(
        @RequestParam(required = false) Integer type,
        @RequestParam(required = false) String value,
        final Model model) {
      final var criteria = new ClientSearchCriteria();
      criteria.setUniqueIdentifierType(type);
      criteria.setUniqueIdentifierValue(value);
      final var row = new ClientResultRowDisplay();
      row.setFirstName("Ski");
      row.setSurname("Monday");
      row.setClientReferenceNumber("1");
      row.setPostalCode("SW1H0AA");
      if (criteria.searchedUniqueIdentifierType() != null) {
        row.setUniqueIdentifierMatched(false);
      }
      final var results = new ClientResultsDisplay();
      results.setContent(List.of(row));
      results.setTotalPages(1);
      model.addAttribute("clientSearchCriteria", criteria);
      model.addAttribute("clientSearchResults", results);
      model.addAttribute("user", new UserDetail().functions(List.of()));
      return "application/application-client-search-results";
    }
  }
}
