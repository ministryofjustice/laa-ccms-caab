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
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import uk.gov.laa.ccms.caab.bean.SummarySubmissionFormData;
import uk.gov.laa.ccms.caab.bean.declaration.DynamicCheckbox;
import uk.gov.laa.ccms.caab.bean.validators.declaration.PoaDeclarationSubmissionValidator;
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

  @Test
  @DisplayName("An unsigned declaration's error links to the first statement and describes it")
  void declarationErrorLinksToTheFirstStatement() throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/application-declaration").param("unsigned", "true"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("href=\"#declaration_0\"")
        .contains("id=\"declaration_0\"")
        .contains("aria-describedby=\"declaration-error\"")
        .contains("id=\"declaration-error\"")
        .contains("govuk-error-summary__list");
  }

  @Test
  @DisplayName("A signed declaration has no error description")
  void declarationWithoutErrorsHasNoErrorDescription() throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/application-declaration"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).doesNotContain("aria-describedby").doesNotContain("declaration-error");
  }

  @Controller
  static class HarnessController {

    @GetMapping("/test/application-declaration")
    String declaration(
        @RequestParam(defaultValue = "false") final boolean unsigned, final Model model) {
      final SummarySubmissionFormData form = new SummarySubmissionFormData();
      final DynamicCheckbox option = new DynamicCheckbox();
      option.setFieldValueDisplayValue("I confirm");
      form.setDeclarationOptions(List.of(option));
      final BindingResult errors = new BeanPropertyBindingResult(form, "summarySubmissionFormData");
      if (unsigned) {
        new PoaDeclarationSubmissionValidator().validate(form, errors);
      }
      model.addAttribute("summarySubmissionFormData", form);
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "summarySubmissionFormData", errors);
      return "application/sections/application-submit-declaration";
    }
  }
}
