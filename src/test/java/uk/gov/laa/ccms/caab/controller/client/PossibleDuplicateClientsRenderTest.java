package uk.gov.laa.ccms.caab.controller.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.util.ThymeleafTestUtils.createViewResolver;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient;
import uk.gov.laa.ccms.caab.model.PossibleDuplicateClient.MatchedOn;

class PossibleDuplicateClientsRenderTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc =
        standaloneSetup(new HarnessController()).setViewResolvers(createViewResolver()).build();
  }

  @Test
  void listsEachPossibleDuplicateWithWhatItMatchesOn() throws Exception {
    String html = render(true);

    assertThat(html)
        .contains("This client may already be registered")
        .contains(">John<", ">Smith<", ">01/02/1990<", ">SW1A<")
        .contains(">National Insurance number<", ">Postcode<")
        .contains("/application/client/12345/confirm", "/application/client/67890/confirm")
        .contains("<span class=\"govuk-visually-hidden\"> for John Smith, postcode SW1A</span>")
        .contains("<span class=\"govuk-visually-hidden\"> for John Smith, postcode EC1A</span>")
        .doesNotContain("EC1A1BB")
        .doesNotContain("AB123456C");
  }

  @Test
  void showsNothingWithoutPossibleDuplicates() throws Exception {
    assertThat(render(false)).doesNotContain("possible-duplicate-clients", "govuk-warning-text");
  }

  private String render(boolean withDuplicates) throws Exception {
    return mockMvc
        .perform(get("/test/possible-duplicates").param("withDuplicates", "" + withDuplicates))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Controller
  static class HarnessController {
    @GetMapping("/test/possible-duplicates")
    String render(@RequestParam boolean withDuplicates, Model model) {
      model.addAttribute(
          "possibleDuplicateClients",
          withDuplicates
              ? List.of(
                  new PossibleDuplicateClient(
                      "12345",
                      "John",
                      "Smith",
                      LocalDate.of(1990, 2, 1),
                      "SW1A 1AA",
                      MatchedOn.NATIONAL_INSURANCE_NUMBER),
                  new PossibleDuplicateClient(
                      "67890",
                      "John",
                      "Smith",
                      LocalDate.of(1990, 2, 1),
                      "EC1A1BB",
                      MatchedOn.POSTCODE))
              : List.of());
      return "test/possible-duplicate-clients-harness";
    }
  }
}
