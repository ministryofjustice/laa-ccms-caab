package uk.gov.laa.ccms.caab.controller.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import uk.gov.laa.ccms.caab.model.sections.LiablePartiesDisplay;
import uk.gov.laa.ccms.caab.model.sections.LiablePartyDisplay;
import uk.gov.laa.ccms.caab.model.sections.PartyListRow;
import uk.gov.laa.ccms.data.model.UserDetail;

class LiablePartiesTemplateRenderTest {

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
  @CsvSource({
    "cost-award, COST, Liable Parties, recovery, false, cost-award/7",
    "financial-award, DAMAGE, Liable Parties, recovery, false, financial-award/7",
    "land, LAND, Interested Parties, overview, false, land-property/7",
    "asset, ASSET, Interested Parties, overview, false, asset/7",
    "land, LAND, Interested Parties, overview, true, land/7/time-related-recovery",
    "asset, ASSET, Interested Parties, overview, true, asset/7/time-related-recovery"
  })
  void rendersAwardContextAndNavigation(
      String path,
      String type,
      String heading,
      String destination,
      boolean timeRelatedRecovery,
      String backPath)
      throws Exception {
    final String backUrl = "/case/outcome-and-awards/" + backPath;
    final String html = render(path, false, timeRelatedRecovery, backUrl);
    assertThat(html)
        .contains(">" + heading + "</h1>", ">" + type + "</dd>")
        .doesNotContain(">Outcome and awards</h1>", "<h2", "no-parties-message")
        .contains("Award Amount or Value", "1,234.50")
        .contains("Name</th>", "Party Type</th>", "Relationship to Case</th>", "Address</th>")
        .contains("href=\"/case/outcome-and-awards/" + path + "/7/liable-parties/add\"")
        .doesNotContain(
            "href=\"/case/outcome-and-awards/" + path + "/7/liable-parties/individual/add\"");
    assertSingleAddPartyButtonAboveNavigation(html);
    final String next =
        "recovery".equals(destination)
            ? "/case/outcome-and-awards/" + path + "/7/recovery"
            : "/case/outcome-and-awards";
    assertThat(html).containsPattern("href=\"" + next + "\"[^>]*>Next</a>");
    assertThat(html)
        .containsPattern(
            "class=\"govuk-back-link\"[^>]*href=\"/case/outcome-and-awards\"[^>]*>"
                + "Cancel and return to outcome and awards</a>")
        .containsPattern("class=\"govuk-link\"[^>]*href=\"" + backUrl + "\"[^>]*>Back</a>")
        .doesNotContain("<input", "<form");
  }

  @Test
  void rendersPartiesWithScopedLinksAndEscapesData() throws Exception {
    final String html = render("land", false);
    assertThat(html)
        .contains("Ms Jane Smith", "Acme &amp; Co", "Owner", "1 High Street AB1 2CD")
        .contains("href=\"/case/outcome-and-awards/land/7/liable-parties/individual/11/edit\"")
        .contains("href=\"/case/outcome-and-awards/land/7/liable-parties/101/remove\"")
        .contains("href=\"/case/outcome-and-awards/land/7/liable-parties/102/remove\"")
        .contains("href=\"/case/outcome-and-awards/land/7/liable-parties/organisation/12/edit\"")
        .contains("<span>Imported party</span>")
        .contains("<span>Shared individual</span>")
        .contains("<span>Party details unavailable</span>")
        .contains("<span class=\"govuk-visually-hidden\"> Party details unavailable</span>")
        .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
        .doesNotContain(
            "<script>alert(1)</script>",
            "/individual/13/edit",
            "/individual/14/edit",
            "/individual/12/edit");
  }

  @ParameterizedTest
  @CsvSource({"cost-award", "financial-award", "land", "asset"})
  void emptyListShowsInsetMessageInsteadOfTableAndRetainsActions(String path) throws Exception {
    final String html = render(path, true);
    assertThat(html)
        .containsPattern(
            "class=\"govuk-inset-text\"[^>]*id=\"no-parties-message\"[^>]*>"
                + "No parties have been added.</div>")
        .contains(">Add Party</a>", ">Next</a>", ">Back</a>")
        .doesNotContain("<table", "<thead", "Name</th>", "Party Type</th>", "None</td>");
    assertThat(html.indexOf("id=\"no-parties-message\""))
        .isLessThan(html.indexOf("id=\"addPartyButton\""));
    assertSingleAddPartyButtonAboveNavigation(html);
  }

  @Test
  void rendersPartyListSelectionScreen() throws Exception {
    final String html = renderPartyList("empty", "false");

    assertThat(html)
        .contains("Party list")
        .contains("Add selected parties")
        .contains("Individual or Organisation not in the list")
        .contains(
            "If an individual or organisation is not in the list, you could add a new individual or organisation to the case")
        .contains("Add Organisation")
        .containsPattern(
            "href=\"/case/outcome-and-awards/land/\\d+/liable-parties/organisation/search\"")
        .doesNotContain("id=\"addOrganisationButton\" disabled")
        .contains("Add Individual")
        .contains(">Select</th>")
        .contains("aria-label=\"Select Ms Jane Smith\"")
        .contains("name=\"selectedPartyKeys\"", "value=\"id-11\"", "id=\"selected-party-id-11\"")
        .doesNotContain("aria-label=\"Select Acme &amp; Co\"", "value=\"ebs-E12\"")
        .containsPattern("class=\"govuk-tag govuk-tag--grey\">Added</strong>")
        .containsPattern(
            "href=\"/case/outcome-and-awards/land/7/liable-parties\"[^>]*>Cancel and return to liable / interested parties</a>")
        .doesNotContain("TODO", "CCMSPUI", "govuk-error-summary");
  }

  @Test
  void rendersPartyRemovalFormWithPartyId() throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/remove-party"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "action=\"/case/outcome-and-awards/land/7/liable-parties/101/remove\"",
            "href=\"/case/outcome-and-awards/land/7/liable-parties\"");
  }

  @ParameterizedTest
  @CsvSource({
    "land, Cancel and return to interested parties",
    "asset, Cancel and return to interested parties",
    "cost-award, Cancel and return to liable parties",
    "financial-award, Cancel and return to liable parties"
  })
  void partyRemovalBackLinkNamesTheReturnScreen(String awardPath, String label) throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/remove-party").param("awardPath", awardPath))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).contains(label);
  }

  @Test
  void partyRemovalFallsBackToUnavailableMessageWhenNameIsMissing() throws Exception {
    final String html =
        mockMvc
            .perform(get("/test/remove-party").param("named", "false"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).contains("Party details unavailable").doesNotContain("null");
  }

  @Test
  void errorSummaryLinkTargetsTheFirstSelectableCheckbox() throws Exception {
    assertThat(
            renderPartyList(
                "empty", "false", "error", "case.partyListScreen.selectionErrorMessage"))
        .containsPattern(
            "href=\"#selected-party-id-11\"[^>]*>Please select the Liable Parties[^<]*</a>");
  }

  @Test
  void errorSummaryLinkFallsBackToAFocusableElementWhenNoPartiesAreSelectable() throws Exception {
    assertThat(
            renderPartyList(
                "empty", "true", "error", "case.partyListScreen.unresolvedSelectionErrorMessage"))
        .containsPattern(
            "href=\"#addSelectedPartiesButton\"[^>]*>We could not add the selected party[^<]*</a>");
  }

  @Test
  void errorSummaryNamesEachInvalidParty() throws Exception {
    assertThat(renderPartyList("empty", "false", "invalid", "id-11"))
        .containsPattern(
            "href=\"#selected-party-id-11\"[^>]*>Ms Jane Smith cannot be added because some of"
                + " their details are missing or invalid[^<]*</a>")
        .doesNotContain("Acme &amp; Co cannot be added");
  }

  @Test
  void reticksSubmittedSelections() throws Exception {
    assertThat(renderPartyList("empty", "false", "selected", "id-11"))
        .containsPattern("value=\"id-11\"[^>]*checked=\"checked\"");
    assertThat(renderPartyList("empty", "false")).doesNotContain("checked=\"checked\"");
  }

  @Test
  void unavailablePartyListHasNoSelectableRowsOrForm() throws Exception {
    assertThat(
            renderPartyList(
                "empty",
                "true",
                "unavailable",
                "true",
                "error",
                "case.partyListScreen.unavailableErrorMessage"))
        .containsPattern("<span>We could not add all of the selected parties[^<]*</span>")
        .doesNotContain("<form", "selectedPartyKeys", "addSelectedPartiesButton");
  }

  private String renderPartyList(final String... params) throws Exception {
    final var request = get("/test/party-list").param("path", "land");
    for (int i = 0; i < params.length; i += 2) {
      request.param(params[i], params[i + 1]);
    }
    return mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private void assertSingleAddPartyButtonAboveNavigation(String html) {
    assertThat(html.split(">Add Party</a>", -1)).hasSize(2);
    assertThat(html)
        .containsPattern(
            "class=\"govuk-button govuk-button--secondary\"[^>]*"
                + "data-module=\"govuk-button\"[^>]*role=\"button\"[^>]*"
                + "id=\"addPartyButton\"[^>]*>Add Party</a>");
    assertThat(html.indexOf("id=\"addPartyButton\"")).isGreaterThan(html.indexOf("</table>"));
    assertThat(html.indexOf("id=\"addPartyButton\"")).isLessThan(html.indexOf(">Next</a>"));
  }

  private String render(String path, boolean empty) throws Exception {
    return render(
        path,
        empty,
        false,
        "/case/outcome-and-awards/" + ("land".equals(path) ? "land-property" : path) + "/7");
  }

  private String render(String path, boolean empty, boolean timeRelatedRecovery, String backUrl)
      throws Exception {
    return mockMvc
        .perform(
            get("/test/liable-parties")
                .param("path", path)
                .param("empty", "" + empty)
                .param("timeRelatedRecovery", "" + timeRelatedRecovery)
                .param("backUrl", backUrl))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Controller
  static class HarnessController {
    @GetMapping("/test/remove-party")
    String displayRemoveParty(
        @RequestParam(defaultValue = "true") boolean named,
        @RequestParam(defaultValue = "land") String awardPath,
        final Model model) {
      model.addAttribute("awardPath", awardPath);
      model.addAttribute("awardId", 7);
      model.addAttribute("partyId", 101);
      model.addAttribute("partyName", named ? "Jane Smith" : null);
      model.addAttribute("user", new UserDetail().functions(List.of()));
      return "application/remove-party-confirmation-screen";
    }

    @GetMapping("/test/liable-parties")
    String display(
        @RequestParam String path,
        @RequestParam boolean empty,
        @RequestParam boolean timeRelatedRecovery,
        @RequestParam String backUrl,
        final Model model) {
      final String type =
          switch (path) {
            case "cost-award" -> "COST";
            case "financial-award" -> "DAMAGE";
            case "land" -> "LAND";
            default -> "ASSET";
          };
      final List<LiablePartyDisplay> parties =
          empty
              ? List.of()
              : List.of(
                  new LiablePartyDisplay(
                      101,
                      11,
                      "Ms Jane Smith",
                      "Individual",
                      "Owner",
                      "1 High Street AB1 2CD",
                      true,
                      false),
                  new LiablePartyDisplay(
                      102, 12, "Acme & Co", "Organisation", "Owner", "", true, true),
                  new LiablePartyDisplay(
                      103,
                      13,
                      "Imported party",
                      "Individual",
                      "",
                      "<script>alert(1)</script>",
                      false,
                      false),
                  new LiablePartyDisplay(
                      104, 14, "Shared individual", "Individual", "", "", false, false),
                  new LiablePartyDisplay(105, 15, null, null, null, "", false, false));
      model.addAttribute(
          "award",
          new LiablePartiesDisplay(
              type,
              "Award",
              new BigDecimal("1234.50"),
              "COST".equals(type) || "DAMAGE".equals(type),
              timeRelatedRecovery,
              parties));
      model.addAttribute("awardPath", path);
      model.addAttribute("awardId", 7);
      model.addAttribute("backUrl", backUrl);
      return "test/liable-parties-harness";
    }

    @GetMapping("/test/party-list")
    String displayPartyList(
        @RequestParam String path,
        @RequestParam boolean empty,
        @RequestParam(required = false) String error,
        @RequestParam(required = false) Set<String> invalid,
        @RequestParam(required = false) Boolean unavailable,
        @RequestParam(required = false) Set<String> selected,
        final Model model) {
      final List<PartyListRow> parties =
          empty
              ? List.of()
              : List.of(
                  new PartyListRow(
                      "id-11",
                      "Ms Jane Smith",
                      "Individual",
                      "Owner",
                      "1 High Street AB1 2CD",
                      false),
                  new PartyListRow("ebs-E12", "Acme & Co", "Organisation", "Owner", "", true));
      model.addAttribute("parties", parties);
      model.addAttribute("awardPath", path);
      model.addAttribute("awardId", 7);
      model.addAttribute("user", new UserDetail().functions(List.of()));
      model.addAttribute("firstSelectablePartyKey", empty ? null : "id-11");
      model.addAttribute("partyListErrorMessage", error);
      model.addAttribute("invalidPartyKeys", invalid);
      model.addAttribute("partyListUnavailable", unavailable);
      model.addAttribute("selectedPartyKeys", selected);
      return "application/party-list-screen";
    }
  }
}
