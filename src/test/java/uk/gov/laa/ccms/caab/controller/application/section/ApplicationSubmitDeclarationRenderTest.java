package uk.gov.laa.ccms.caab.controller.application.section;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.util.ThymeleafTestUtils;

/** The Sign declaration page is shared, so the new application journey must keep its defaults. */
class ApplicationSubmitDeclarationRenderTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc =
        standaloneSetup(new HarnessController())
            .setViewResolvers(ThymeleafTestUtils.createViewResolver())
            .build();
  }

  @Test
  @DisplayName("Without journey settings the page posts back to the new application journey")
  void defaultsToTheNewApplicationJourney() throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/application-declaration"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("action=\"/application/declaration\"")
        .contains("href=\"/application/submit/summary\"")
        .contains("Cancel and return application summary")
        .contains("Application summary")
        .contains("Sign declaration")
        .contains("I confirm");
  }

  @Controller
  static class HarnessController {

    @GetMapping("/test/application-declaration")
    String declaration(final Model model) {
      final SummarySubmissionFormData form = new SummarySubmissionFormData();
      final DynamicCheckbox option = new DynamicCheckbox();
      option.setFieldValueDisplayValue("I confirm");
      form.setDeclarationOptions(List.of(option));
      model.addAttribute("summarySubmissionFormData", form);
      return "application/sections/application-submit-declaration";
    }
  }
}
