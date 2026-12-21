package uk.gov.laa.ccms.caab.controller;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import uk.gov.laa.ccms.caab.bean.AddressFormData;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.AddressSearchFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.validators.client.AddressSearchValidator;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.model.AddressResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ResultsDisplay;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.springboot.dialect.GovUkDialect;
import uk.gov.laa.springboot.dialect.MojCustomDialect;

class AddressFragmentsRenderTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    final GenericWebApplicationContext applicationContext =
        new GenericWebApplicationContext(new MockServletContext());
    applicationContext.refresh();

    final SpringResourceTemplateResolver templateResolver = new SpringResourceTemplateResolver();
    templateResolver.setApplicationContext(applicationContext);
    templateResolver.setPrefix("classpath:/templates/");
    templateResolver.setSuffix(".html");
    templateResolver.setTemplateMode(TemplateMode.HTML);
    templateResolver.setCharacterEncoding("UTF-8");

    final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    messageSource.setBasename("messages");
    messageSource.setDefaultEncoding("UTF-8");

    final SpringTemplateEngine templateEngine = new SpringTemplateEngine();
    templateEngine.setTemplateResolver(templateResolver);
    templateEngine.setTemplateEngineMessageSource(messageSource);
    templateEngine.addDialect(new GovUkDialect());
    templateEngine.addDialect(new MojCustomDialect());

    final ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
    viewResolver.setTemplateEngine(templateEngine);
    viewResolver.setCharacterEncoding("UTF-8");

    mockMvc = standaloneSetup(new HarnessController()).setViewResolvers(viewResolver).build();
  }

  @Test
  void resultsReplayEscapedTermsAndListEveryResultInOneUnselectedDropdown() throws Exception {
    mockMvc
        .perform(get("/test/address-fragments/results"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
        .andExpect(content().string(containsString("&lt;img src=x&gt;")))
        .andExpect(content().string(not(containsString("<script>"))))
        .andExpect(
            content()
                .string(
                    containsString("<label class=\"govuk-label govuk-label--m\" for=\"uprn\">")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<select\\s+class=\"govuk-select\"\\s+id=\"uprn\"\\s+name=\"uprn\">.*")))
        .andExpect(
            content().string(containsString("<option value=\"\">2 addresses found</option>")))
        .andExpect(content().string(containsString("<option value=\"1001\">")))
        .andExpect(
            content()
                .string(
                    containsString("<option value=\"1002\">10 Example Street, London</option>")))
        .andExpect(content().string(not(containsString("type=\"radio\""))))
        .andExpect(content().string(not(containsString(" selected"))))
        .andExpect(content().string(containsString("href=\"/test/search\"")))
        .andExpect(content().string(containsString("href=\"/test/manual\"")))
        .andExpect(content().string(not(containsString("Next page"))));
  }

  @Test
  void missingSelectionRendersSummaryAndLinkedDropdownError() throws Exception {
    mockMvc
        .perform(get("/test/address-client-page/results-required-error"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<ul[^>]*id=\"error-summary-list\"[^>]*>.*?<li[^>]*>\\s*"
                            + "<a[^>]*>Please select an address</a>\\s*</li>\\s*</ul>.*")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<span[^>]*id=\"uprn-error\"[^>]*>"
                            + "Please select an address</span>.*")))
        .andExpect(content().string(containsString("govuk-form-group--error")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<select(?=[^>]*\\bid=\"uprn\")"
                            + "(?=[^>]*\\bclass=\"govuk-select govuk-select--error\")"
                            + "(?=[^>]*\\baria-describedby=\"uprn-error\")[^>]*>.*")))
        .andExpect(content().string(containsString("href=\"#uprn\"")))
        .andExpect(content().string(containsString("1 address found")));
  }

  @Test
  void correspondenceAddressErrorSummaryTargetsFocusableRadioGroup() throws Exception {
    mockMvc
        .perform(get("/test/correspondence-results/application/results-required-error"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("href=\"#uprn\"")))
        .andExpect(content().string(containsString("id=\"uprn\"")))
        .andExpect(content().string(containsString("tabindex=\"-1\"")))
        .andExpect(
            content()
                .string(containsString("aria-describedby=\"address-results-hint uprn-error\"")));
  }

  @ParameterizedTest
  @CsvSource({
    "application, results, address-results-hint",
    "amendments, results, address-results-hint",
    "application, results-required-error, address-results-hint uprn-error",
    "amendments, results-required-error, address-results-hint uprn-error"
  })
  void correspondenceAddressRadioGroupHasHiddenQuestionLegend(
      final String caseContext, final String state, final String describedBy) throws Exception {
    final String question = "What is the correct address for your client?";
    final MvcResult result =
        mockMvc
            .perform(get("/test/correspondence-results/" + caseContext + "/" + state))
            .andExpect(status().isOk())
            .andExpect(
                content()
                    .string(
                        matchesPattern(
                            "(?s).*<fieldset(?=[^>]*id=\"uprn\")(?=[^>]*tabindex=\"-1\")"
                                + "(?=[^>]*aria-describedby=\""
                                + describedBy
                                + "\")[^>]*>\\s*"
                                + "<legend class=\"govuk-fieldset__legend govuk-visually-hidden\">"
                                + "What is the correct address for your client\\?</legend>\\s*"
                                + "<div class=\"govuk-radios\"[^>]*>.*")))
            .andExpect(
                content()
                    .string(containsString("<h2 class=\"govuk-heading-m\">" + question + "</h2>")))
            .andExpect(content().string(containsString("id=\"address-results-hint\"")))
            .andExpect(content().string(containsString("id=\"correspondence-address-result-0\"")))
            .andExpect(content().string(containsString("for=\"correspondence-address-result-0\"")))
            .andReturn();

    final String html = result.getResponse().getContentAsString();
    assertEquals(
        1,
        html.split("<legend class=\"govuk-fieldset__legend govuk-visually-hidden\">", -1).length
            - 1);
  }

  @ParameterizedTest
  @CsvSource({
    "application, required-error, Please select an address",
    "amendments, required-error, Please select an address",
    "application, invalid-error, Please select an address from the results",
    "amendments, invalid-error, Please select an address from the results"
  })
  void editClientAddressErrorsTargetFocusableRadioGroup(
      final String caseContext, final String state, final String message) throws Exception {
    final MvcResult result =
        mockMvc
            .perform(get("/test/edit-client-results/" + caseContext + "/" + state))
            .andExpect(status().isOk())
            .andExpect(
                content()
                    .string(
                        matchesPattern("(?s).*<a[^>]*href=\"#uprn\"[^>]*>" + message + "</a>.*")))
            .andExpect(
                content()
                    .string(
                        matchesPattern(
                            "(?s).*<span(?=[^>]*id=\"uprn-error\")"
                                + "(?=[^>]*class=\"govuk-error-message\")[^>]*>"
                                + message
                                + "</span>.*")))
            .andExpect(content().string(containsString("govuk-form-group--error")))
            .andExpect(
                content()
                    .string(
                        matchesPattern(
                            "(?s).*<fieldset(?=[^>]*id=\"uprn\")(?=[^>]*tabindex=\"-1\")"
                                + "(?=[^>]*aria-describedby=\"address-hint uprn-error\")[^>]*>.*")))
            .andReturn();

    final String html = result.getResponse().getContentAsString();
    assertEquals(1, html.split("id=\"uprn\"", -1).length - 1);
    assertEquals(1, html.split("id=\"uprn-error\"", -1).length - 1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  void editClientAddressResultsRenderWithoutErrors(final String caseContext) throws Exception {
    mockMvc
        .perform(get("/test/edit-client-results/" + caseContext + "/results"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<fieldset(?=[^>]*id=\"uprn\")(?=[^>]*tabindex=\"-1\")"
                            + "(?=[^>]*aria-describedby=\"address-hint\")[^>]*>.*")))
        .andExpect(content().string(not(containsString("id=\"uprn-error\""))))
        .andExpect(content().string(not(containsString("govuk-form-group--error"))))
        .andExpect(content().string(not(containsString("id=\"error-summary-list\""))))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<input(?=[^>]*id=\"1001\")(?=[^>]*name=\"uprn\")"
                            + "(?=[^>]*type=\"radio\")(?=[^>]*value=\"1001\")[^>]*>.*")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<label[^>]*for=\"1001\"[^>]*>10 Example Street</label>.*")))
        .andExpect(content().string(not(containsString(" checked"))))
        .andExpect(
            content()
                .string(
                    containsString(
                        "action=\"/" + caseContext + "/sections/client/details/address/search\"")));
  }

  @Test
  void searchFieldsUsePostcodeAndAddressAutocompleteTokens() throws Exception {
    mockMvc
        .perform(get("/test/address-fragments/search"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("autocomplete=\"postal-code\"")))
        .andExpect(content().string(containsString("autocomplete=\"address-line1\"")))
        .andExpect(content().string(containsString("For example, SW1A 1AA")))
        .andExpect(content().string(containsString("Enter address manually")));
  }

  @Test
  void manualFieldsRenderBlankWithAutocompleteAndLinkedErrors() throws Exception {
    mockMvc
        .perform(get("/test/address-fragments/manual"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("id=\"addressLine1\"")))
        .andExpect(content().string(containsString("name=\"addressLine1\"")))
        .andExpect(content().string(containsString("value=\"\"")))
        .andExpect(content().string(containsString("id=\"addressLine1-error\"")))
        .andExpect(content().string(containsString("aria-describedby=\"addressLine1-error\"")))
        .andExpect(content().string(containsString("Enter address line 1")))
        .andExpect(content().string(containsString("id=\"addressLine2\"")))
        .andExpect(content().string(containsString("id=\"country-error\"")))
        .andExpect(content().string(containsString("aria-describedby=\"country-error\"")))
        .andExpect(content().string(containsString("autocomplete=\"address-line1\"")))
        .andExpect(content().string(containsString("autocomplete=\"address-line2\"")))
        .andExpect(content().string(containsString("autocomplete=\"address-level2\"")))
        .andExpect(content().string(containsString("autocomplete=\"address-level1\"")))
        .andExpect(content().string(containsString("autocomplete=\"postal-code\"")))
        .andExpect(content().string(containsString("autocomplete=\"country\"")))
        .andExpect(content().string(containsString("Search for an address")))
        .andExpect(content().string(containsString("href=\"/test/search\"")));
  }

  @Test
  void noResultsAndConfirmationUseProvidedNavigationAndEscapeAddressText() throws Exception {
    mockMvc
        .perform(get("/test/address-fragments/no-results"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("No addresses matched your search.")))
        .andExpect(content().string(containsString("href=\"/test/search\"")))
        .andExpect(content().string(containsString("href=\"/test/manual\"")));

    mockMvc
        .perform(get("/test/address-fragments/confirmation"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("&lt;img src=x onerror=alert(1)&gt;")))
        .andExpect(content().string(not(containsString("<img src=x"))))
        .andExpect(content().string(containsString("action=\"/test/confirm\"")))
        .andExpect(content().string(containsString("href=\"/test/change\"")));
  }

  @Test
  void existingAddressIsDisplayedReadOnly() throws Exception {
    mockMvc
        .perform(get("/test/address-fragments/existing"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("12A")))
        .andExpect(content().string(containsString("Office")))
        .andExpect(content().string(containsString("United Kingdom")))
        .andExpect(content().string(containsString("href=\"/test/change\"")))
        .andExpect(content().string(containsString("Change address")))
        .andExpect(content().string(not(containsString("Enter address manually"))))
        .andExpect(content().string(not(containsString("name=\"addressLine1\""))));
  }

  @Test
  void clientAddressComponentRendersOnlyTheControlsForItsCurrentState() throws Exception {
    final MvcResult confirmedResult =
        mockMvc
            .perform(get("/test/address-client-component/confirmed"))
            .andExpect(status().isOk())
            .andReturn();
    assertConfirmedClientAddressFields(confirmedResult);
    assertAddressActions(confirmedResult, "/test/search", "/test/manual");

    mockMvc
        .perform(get("/test/address-client-component/manual"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("id=\"addressLine1\"")))
        .andExpect(content().string(containsString("name=\"addressLine1\"")))
        .andExpect(content().string(not(containsString("id=\"find-address-button\""))));

    mockMvc
        .perform(get("/test/address-client-component/search"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("name=\"postcode\"")))
        .andExpect(content().string(not(containsString("name=\"addressLine1\""))));

    mockMvc
        .perform(get("/test/address-client-component/legacy"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("name=\"postcode\"")))
        .andExpect(content().string(containsString("name=\"addressLine1\"")))
        .andExpect(content().string(containsString("id=\"find-address-button\"")))
        .andExpect(content().string(not(containsString("id=\"postcode-hint\""))));
  }

  @Test
  void clientAddressHostTemplateRendersSearchManualAndConfirmedWithoutNestedForms()
      throws Exception {
    final MvcResult searchResult =
        mockMvc
            .perform(get("/test/address-client-page/search"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("name=\"postcode\"")))
            .andExpect(content().string(containsString("Enter address manually")))
            .andReturn();
    assertEquals(1, formCount(searchResult));

    final MvcResult manualResult =
        mockMvc
            .perform(get("/test/address-client-page/manual"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("id=\"addressLine1\"")))
            .andExpect(content().string(not(containsString("id=\"find-address-button\""))))
            .andExpect(
                content()
                    .string(not(containsString("<fieldset class=\"govuk-fieldset\" disabled"))))
            .andReturn();
    assertEquals(1, formCount(manualResult));

    final MvcResult confirmedResult =
        mockMvc
            .perform(get("/test/address-client-page/confirmed"))
            .andExpect(status().isOk())
            .andReturn();
    assertEquals(1, formCount(confirmedResult));
    assertConfirmedClientAddressFields(confirmedResult);
    assertThat(
        confirmedResult.getResponse().getContentAsString(),
        not(containsString("id=\"confirmed-address-errors\"")));

    final MvcResult resultsPage =
        mockMvc
            .perform(get("/test/address-client-page/results"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("10 Example Street")))
            .andExpect(content().string(containsString("Use this address")))
            .andExpect(
                content()
                    .string(
                        matchesPattern("(?s).*<select\\s+class=\"govuk-select\"\\s+id=\"uprn\".*")))
            .andExpect(content().string(not(containsString("aria-describedby=\"uprn-error\""))))
            .andExpect(content().string(not(containsString("id=\"uprn-error\""))))
            .andExpect(content().string(not(containsString("govuk-form-group--error"))))
            .andReturn();
    assertEquals(1, formCount(resultsPage));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "houseNameNumber",
        "addressLine1",
        "addressLine2",
        "cityTown",
        "county",
        "postcode",
        "country"
      })
  void confirmedAddressErrorsTargetEnabledRecoverySection(final String field) throws Exception {
    final MvcResult result =
        mockMvc
            .perform(get("/test/address-client-page/confirmed").param("errorField", field))
            .andExpect(status().isOk())
            .andExpect(
                content()
                    .string(
                        matchesPattern(
                            "(?s).*<a[^>]*href=\"#confirmed-address-errors\"[^>]*>"
                                + "Selected "
                                + field
                                + " is invalid</a>.*")))
            .andReturn();

    assertConfirmedAddressErrorTarget(result, List.of(field));
    assertConfirmedClientAddressFields(result);
    assertEquals(1, formCount(result));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/civil", "/custom-context"})
  void multipleConfirmedAddressErrorsShareRecoveryTargetWithoutChangingOtherLinks(
      final String contextPath) throws Exception {
    final MvcResult result =
        mockMvc
            .perform(
                get(contextPath + "/test/address-client-page/confirmed")
                    .contextPath(contextPath)
                    .param(
                        "errorField",
                        "houseNameNumber",
                        "addressLine1",
                        "postcode",
                        "noFixedAbode"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"#noFixedAbode\"")))
            .andReturn();

    assertConfirmedAddressErrorTarget(
        result, List.of("houseNameNumber", "addressLine1", "postcode"));
    assertConfirmedClientAddressFields(result);
    final String html = result.getResponse().getContentAsString();
    assertEquals(3, html.split("href=\"#confirmed-address-errors\"", -1).length - 1);
    assertAddressActions(
        result,
        contextPath + "/application/client/details/address/search-again",
        contextPath + "/application/client/details/address/manual");
  }

  @ParameterizedTest
  @ValueSource(strings = {"search", "manual", "confirmed-legacy", "confirmed-vulnerable"})
  void addressErrorsOutsideTheConfirmedComponentKeepDefaultSummaryTargets(final String state)
      throws Exception {
    mockMvc
        .perform(get("/test/address-client-page/" + state).param("errorField", "postcode"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("href=\"#postcode\"")))
        .andExpect(content().string(not(containsString("id=\"confirmed-address-errors\""))))
        .andExpect(content().string(not(containsString("href=\"#confirmed-address-errors\""))));
  }

  @Test
  void unrelatedConfirmedAddressErrorDoesNotRenderRecoverySection() throws Exception {
    mockMvc
        .perform(get("/test/address-client-page/confirmed").param("errorField", "noFixedAbode"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("href=\"#noFixedAbode\"")))
        .andExpect(content().string(not(containsString("id=\"confirmed-address-errors\""))));
  }

  @Test
  void confirmedAddressWithUnspecifiedVulnerabilityStillTargetsRecovery() throws Exception {
    final MvcResult result =
        mockMvc
            .perform(
                get("/test/address-client-page/confirmed-null-vulnerable")
                    .param("errorField", "postcode"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"#confirmed-address-errors\"")))
            .andReturn();

    assertConfirmedAddressErrorTarget(result, List.of("postcode"));
  }

  @Test
  void correspondenceAddressTemplateUsesLegacyFieldsWithoutTheNewComponent() throws Exception {
    for (final String context : List.of("application", "amendments")) {
      final MvcResult caseAddressPage =
          mockMvc
              .perform(get("/test/correspondence-page/%s/case".formatted(context)))
              .andExpect(status().isOk())
              .andExpect(content().string(containsString("name=\"preferredAddress\"")))
              .andExpect(content().string(containsString("name=\"country\"")))
              .andExpect(content().string(containsString("name=\"houseNameNumber\"")))
              .andExpect(content().string(containsString("name=\"postcode\"")))
              .andExpect(content().string(containsString("name=\"careOf\"")))
              .andExpect(content().string(containsString("name=\"addressLine1\"")))
              .andExpect(content().string(containsString("id=\"find-address-button\"")))
              .andExpect(content().string(not(containsString("Enter address manually"))))
              .andExpect(content().string(not(containsString("Confirm this address"))))
              .andExpect(content().string(not(containsString("search-again"))))
              .andReturn();
      assertEquals(1, formCount(caseAddressPage));

      final MvcResult otherAddressPage =
          mockMvc
              .perform(get("/test/correspondence-page/%s/non-case".formatted(context)))
              .andExpect(status().isOk())
              .andExpect(content().string(containsString("name=\"country\"")))
              .andExpect(content().string(containsString("name=\"postcode\"")))
              .andExpect(content().string(containsString("name=\"addressLine1\"")))
              .andExpect(content().string(containsString("name=\"careOf\"")))
              .andExpect(content().string(containsString("id=\"find-address-button\"")))
              .andExpect(content().string(not(containsString("Enter address manually"))))
              .andReturn();
      assertEquals(1, formCount(otherAddressPage));
    }

    mockMvc
        .perform(get("/test/correspondence-page/application/unavailable"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Please enter the address manually.")))
        .andExpect(content().string(containsString("name=\"addressLine1\"")));

    final MvcResult resultsPage =
        mockMvc
            .perform(get("/test/correspondence-results/application/results"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("10 Example Street")))
            .andExpect(
                content()
                    .string(containsString("Your address check has found 1 possible results.")))
            .andExpect(content().string(containsString("name=\"uprn\"")))
            .andExpect(content().string(not(containsString("Use this address"))))
            .andReturn();
    assertEquals(1, formCount(resultsPage));

    mockMvc
        .perform(get("/test/correspondence-results/application/no-results"))
        .andExpect(status().isOk())
        .andExpect(
            content().string(containsString("Your address check has found 0 possible results.")))
        .andExpect(content().string(not(containsString("No address found"))));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"case", "non-case", "blank", "unselected", "validation-error", "unavailable"})
  void correspondenceFindAddressIsAlwaysRenderedAsASubmitButton(final String state)
      throws Exception {
    for (final String context : List.of("application", "amendments")) {
      final String html =
          mockMvc
              .perform(get("/test/correspondence-page/%s/%s".formatted(context, state)))
              .andExpect(status().isOk())
              .andExpect(
                  content()
                      .string(
                          matchesPattern(
                              "(?s).*<input\\b[^>]*\\bid=\"postcode\"[^>]*>.*<button\\b"
                                  + "(?=[^>]*\\bid=\"find-address-button\")"
                                  + "(?=[^>]*\\btype=\"submit\")"
                                  + "(?=[^>]*\\bname=\"action\")"
                                  + "(?=[^>]*\\bvalue=\"find_address\")[^>]*>.*"
                                  + "<input\\b[^>]*\\bid=\"careOf\"[^>]*>.*")))
              .andReturn()
              .getResponse()
              .getContentAsString();
      if ("validation-error".equals(state)) {
        assertThat(html, containsString("Enter a full UK postcode"));
        assertThat(html, containsString("href=\"#postcode\""));
      }
      if ("unavailable".equals(state)) {
        assertThat(html, containsString("Please enter the address manually."));
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/civil", "/custom-context"})
  void sharedAddressNavigationIncludesTheContextPath(final String contextPath) throws Exception {
    for (final String view :
        List.of("search", "results", "no-results", "confirmation", "existing", "manual")) {
      final String html =
          mockMvc
              .perform(
                  get(contextPath + "/test/address-fragments/" + view).contextPath(contextPath))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      if (!List.of("existing", "manual").contains(view)) {
        assertThat(html, containsString("href=\"" + contextPath + "/test/manual\""));
      }
      if ("confirmation".equals(view)) {
        assertThat(html, containsString("action=\"" + contextPath + "/test/confirm\""));
      }
      if (List.of("results", "no-results", "confirmation", "manual").contains(view)) {
        assertThat(html, containsString("href=\"" + contextPath + "/test/search\""));
      }
      if (List.of("confirmation", "existing").contains(view)) {
        assertThat(html, containsString("href=\"" + contextPath + "/test/change\""));
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/civil", "/custom-context"})
  void clientAddressPageNavigationIncludesTheContextPath(final String contextPath)
      throws Exception {
    final String addressUrl = contextPath + "/application/client/details/address";
    for (final String state : List.of("search", "results", "confirmed")) {
      mockMvc
          .perform(get(contextPath + "/test/address-client-page/" + state).contextPath(contextPath))
          .andExpect(status().isOk())
          .andExpect(content().string(containsString("href=\"" + addressUrl + "/manual\"")));
    }
    mockMvc
        .perform(get(contextPath + "/test/address-client-page/confirmed").contextPath(contextPath))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("href=\"" + addressUrl + "/search-again\"")));
    mockMvc
        .perform(get(contextPath + "/test/address-client-page/manual").contextPath(contextPath))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Search for an address")))
        .andExpect(content().string(containsString("href=\"" + addressUrl + "/search-again\"")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/civil", "/custom-context"})
  void correspondenceAddressViewsDoNotExposeComponentNavigation(final String contextPath)
      throws Exception {
    for (final String context : List.of("application", "amendments")) {
      final String addressUrl = contextPath + "/" + context + "/sections/correspondence-address";
      mockMvc
          .perform(
              get(contextPath + "/test/correspondence-page/" + context + "/case")
                  .contextPath(contextPath))
          .andExpect(status().isOk())
          .andExpect(content().string(not(containsString(addressUrl + "/manual"))))
          .andExpect(content().string(not(containsString(addressUrl + "/search-again"))));

      mockMvc
          .perform(
              get(contextPath + "/test/correspondence-results/" + context + "/results")
                  .contextPath(contextPath))
          .andExpect(status().isOk())
          .andExpect(content().string(containsString("action=\"" + addressUrl + "/search\"")))
          .andExpect(content().string(not(containsString(addressUrl + "/manual"))))
          .andExpect(content().string(not(containsString(addressUrl + "/search-again"))));
    }
  }

  private void assertAddressActions(
      final MvcResult result, final String changeUrl, final String manualEntryUrl)
      throws Exception {
    final String html = result.getResponse().getContentAsString();
    assertThat(html, containsString("href=\"" + changeUrl + "\""));
    assertThat(html, containsString("href=\"" + manualEntryUrl + "\""));
    assertThat(html, containsString("Change address"));
    assertThat(html, containsString("Enter address manually"));
    assertThat(html, not(containsString("> | </span>")));
  }

  private void assertConfirmedClientAddressFields(final MvcResult result) throws Exception {
    final String html = result.getResponse().getContentAsString();
    for (final var field :
        Map.of(
                "houseNameNumber", "10",
                "addressLine1", "10 Example Street",
                "addressLine2", "Example district",
                "cityTown", "Swansea",
                "county", "West Glamorgan",
                "postcode", "SA5 8AB")
            .entrySet()) {
      assertThat(
          html,
          matchesPattern(
              "(?s).*<fieldset[^>]*\\bdisabled\\b[^>]*>.*<input"
                  + "(?=[^>]*\\bname=\""
                  + field.getKey()
                  + "\")"
                  + "(?=[^>]*\\bvalue=\""
                  + field.getValue()
                  + "\")[^>]*>.*</fieldset>.*"));
    }
    assertThat(html, containsString("name=\"country\""));
    assertThat(html, containsString("value=\"GBR\" selected=\"selected\">United Kingdom"));
  }

  private void assertConfirmedAddressErrorTarget(final MvcResult result, final List<String> fields)
      throws Exception {
    final String html = result.getResponse().getContentAsString();
    final String describedBy =
        "confirmed-address-instruction "
            + String.join(" ", fields.stream().map(field -> field + "-error").toList());
    assertThat(
        html,
        matchesPattern(
            "(?s).*<fieldset(?=[^>]*\\bdisabled\\b)[^>]*>"
                + "(?:(?!<fieldset\\b).)*</fieldset>\\s*"
                + "<fieldset(?=[^>]*\\bid=\"confirmed-address-errors\")"
                + "(?=[^>]*\\btabindex=\"-1\")"
                + "(?=[^>]*\\baria-describedby=\""
                + describedBy
                + "\")(?![^>]*\\bdisabled\\b)[^>]*>\\s*"
                + "<legend[^>]*>There is a problem with the selected address</legend>.*"));
    assertEquals(1, html.split("id=\"confirmed-address-errors\"", -1).length - 1);
    assertEquals(1, html.split("id=\"confirmed-address-instruction\"", -1).length - 1);
    assertThat(
        html,
        containsString(
            "Change the selected address or enter the address manually to correct these errors."));
    for (final String field : fields) {
      assertEquals(1, html.split("id=\"" + field + "-error\"", -1).length - 1);
      assertThat(html, not(containsString("href=\"#" + field + "\"")));
    }
  }

  private int formCount(final MvcResult result) throws Exception {
    return result.getResponse().getContentAsString().split("<form").length - 1;
  }

  @Controller
  static class HarnessController {

    @GetMapping("/test/address-fragments/{view}")
    public String render(@PathVariable final String view, final Model model) {
      final AddressFormData addressDetails = new AddressFormData();
      if ("existing".equals(view)) {
        addressDetails.setHouseNameNumber("12A");
        addressDetails.setCareOf("Office");
        addressDetails.setAddressLine1("12 Example Street");
      }
      final AddressResultRowDisplay firstResult = new AddressResultRowDisplay();
      firstResult.setUprn("1001");
      firstResult.setFullAddress("<img src=x onerror=alert(1)>");
      final AddressResultRowDisplay secondResult = new AddressResultRowDisplay();
      secondResult.setUprn("1002");
      secondResult.setFullAddress("10 Example Street, London");

      model.addAttribute("view", view);
      model.addAttribute("addressDetails", addressDetails);
      model.addAttribute("addressSearch", new AddressSearchFormData());
      model.addAttribute(
          "addressSearchResults", new ResultsDisplay<>(List.of(firstResult, secondResult)));
      model.addAttribute("originalPostcode", "<script>alert(1)</script>");
      model.addAttribute("originalBuildingSearch", "<img src=x>");
      model.addAttribute("selectedAddress", firstResult);
      model.addAttribute("countryName", "United Kingdom");
      model.addAttribute(
          "countries",
          new CommonLookupDetail()
              .addContentItem(
                  new CommonLookupValueDetail().code("GBR").description("United Kingdom"))
              .getContent());

      if ("manual".equals(view)) {
        final BindingResult bindingResult =
            new BeanPropertyBindingResult(addressDetails, "addressDetails");
        bindingResult.rejectValue("addressLine1", "required", "Enter address line 1");
        bindingResult.rejectValue("country", "required", "Select a country");
        model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressDetails", bindingResult);
      }

      return "test/address-fragments-harness";
    }

    @GetMapping("/test/address-client-component/{state}")
    public String renderClientAddressComponent(
        @PathVariable final String state, final Model model) {
      final ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
      addressDetails.setVulnerableClient(false);
      addressDetails.setNoFixedAbode("legacy".equals(state));
      final AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
          new AddressLookupFlowData<>("create-client");
      final AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
      selectedAddress.setUprn("1001");
      selectedAddress.setFullAddress("10 Example Street");

      if ("confirmed".equals(state)) {
        populateConfirmedClientAddress(addressDetails);
        addressFlow.setSelectedAddress(selectedAddress);
        addressFlow.confirmSelectedAddress();
      } else if ("manual".equals(state)) {
        addressFlow.enterManualEntry(addressDetails);
      } else if ("unavailable".equals(state)) {
        addressFlow.markLookupUnavailable();
      }

      model.addAttribute("addressDetails", addressDetails);
      model.addAttribute("addressFlow", addressFlow);
      model.addAttribute("selectedAddress", selectedAddress);
      model.addAttribute("componentEnabled", !"legacy".equals(state));
      model.addAttribute("manualEntryUrl", "/test/manual");
      model.addAttribute("changeAddressUrl", "/test/search");
      model.addAttribute(
          "countries",
          List.of(new CommonLookupValueDetail().code("GBR").description("United Kingdom")));
      model.addAttribute(
          BindingResult.MODEL_KEY_PREFIX + "addressDetails",
          new BeanPropertyBindingResult(addressDetails, "addressDetails"));
      return "test/address-client-component-harness";
    }

    @GetMapping("/test/address-client-page/{state}")
    public String renderClientAddressPage(
        @PathVariable final String state,
        @RequestParam(required = false) final List<String> errorField,
        final Model model) {
      if (List.of("results", "results-required-error").contains(state)) {
        final AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
            new AddressLookupFlowData<>("create-client");
        final AddressResultRowDisplay result = new AddressResultRowDisplay();
        result.setUprn("1001");
        result.setFullAddress("10 Example Street");
        addressFlow.setSearchResults(new ResultsDisplay<>(List.of(result)));
        final AddressSearchFormData addressSearch = new AddressSearchFormData();
        final BindingResult bindingResult =
            new BeanPropertyBindingResult(addressSearch, "addressSearch");
        if ("results-required-error".equals(state)) {
          new AddressSearchValidator()
              .validateSelection(addressSearch, addressFlow.getSearchResults(), bindingResult);
        }
        model.addAttribute("addressSearch", addressSearch);
        model.addAttribute("addressSearchResults", addressFlow.getSearchResults());
        model.addAttribute("addressFlow", addressFlow);
        model.addAttribute("originalPostcode", "SA5 8AB");
        model.addAttribute("originalBuildingSearch", "10");
        model.addAttribute("searchAgainUrl", "/application/client/details/address/search-again");
        model.addAttribute("manualEntryUrl", "/application/client/details/address/manual");
        addLayoutAttributes(model);
        model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressSearch", bindingResult);
        return "application/client/address-client-search-results";
      }

      final ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
      addressDetails.setClientFlowFormAction("create");
      addressDetails.setVulnerableClient(
          "confirmed-null-vulnerable".equals(state) ? null : "confirmed-vulnerable".equals(state));
      addressDetails.setNoFixedAbode(false);
      final AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow =
          new AddressLookupFlowData<>("create-client");
      final AddressResultRowDisplay selectedAddress = new AddressResultRowDisplay();
      selectedAddress.setUprn("1001");
      selectedAddress.setFullAddress("10 Example Street");

      if (state.startsWith("confirmed")) {
        populateConfirmedClientAddress(addressDetails);
        addressFlow.setSelectedAddress(selectedAddress);
        addressFlow.confirmSelectedAddress();
      } else if ("manual".equals(state)) {
        addressFlow.enterManualEntry(addressDetails);
      }

      model.addAttribute("addressDetails", addressDetails);
      model.addAttribute("addressFlow", addressFlow);
      model.addAttribute("selectedAddress", selectedAddress);
      model.addAttribute("componentEnabled", !"confirmed-legacy".equals(state));
      model.addAttribute("manualEntryUrl", "/application/client/details/address/manual");
      model.addAttribute("changeAddressUrl", "/application/client/details/address/search-again");
      addLayoutAttributes(model);
      model.addAttribute(
          "countries",
          List.of(new CommonLookupValueDetail().code("GBR").description("United Kingdom")));
      final BindingResult errors = new BeanPropertyBindingResult(addressDetails, "addressDetails");
      if (errorField != null) {
        for (final String field : errorField) {
          errors.rejectValue(field, "invalid", "Selected " + field + " is invalid");
        }
      }
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressDetails", errors);
      return "application/client/address-client-details";
    }

    @GetMapping("/test/correspondence-page/{caseContext}/{state}")
    public String renderCorrespondenceAddressPage(
        @PathVariable final String caseContext,
        @PathVariable final String state,
        final Model model) {
      final CaseContext context = CaseContext.fromPathValue(caseContext);
      final AddressFormData addressDetails = new AddressFormData();
      addressDetails.setPreferredAddress(
          switch (state) {
            case "non-case", "validation-error" -> "POST";
            case "blank" -> "";
            case "unselected" -> null;
            default -> "CASE";
          });
      addressDetails.setCareOf("Office");
      addressDetails.setCountry("GBR");
      addressDetails.setAddressLine1("10 Example Street");
      addressDetails.setCityTown("Swansea");

      model.addAttribute("caseContext", context);
      model.addAttribute("addressDetails", addressDetails);
      model.addAttribute("addressLookupUnavailable", "unavailable".equals(state));
      model.addAttribute(
          "countries",
          List.of(new CommonLookupValueDetail().code("GBR").description("United Kingdom")));
      model.addAttribute(
          "caseAddressOptions",
          List.of(
              new CommonLookupValueDetail().code("CASE").description("Case address"),
              new CommonLookupValueDetail().code("POST").description("Post address")));
      final BindingResult errors = new BeanPropertyBindingResult(addressDetails, "addressDetails");
      if ("validation-error".equals(state)) {
        errors.rejectValue("postcode", "invalid.postcode", "Enter a full UK postcode");
      }
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressDetails", errors);
      addLayoutAttributes(model);
      return "application/sections/correspondence-address-details";
    }

    @GetMapping("/test/correspondence-results/{caseContext}/{state}")
    public String renderCorrespondenceAddressResults(
        @PathVariable final String caseContext,
        @PathVariable final String state,
        final Model model) {
      final AddressResultRowDisplay result = new AddressResultRowDisplay();
      result.setUprn("1001");
      result.setFullAddress("10 Example Street");
      final ResultsDisplay<AddressResultRowDisplay> results =
          new ResultsDisplay<>("no-results".equals(state) ? List.of() : List.of(result));
      final AddressSearchFormData addressSearch = new AddressSearchFormData();
      final BindingResult bindingResult =
          new BeanPropertyBindingResult(addressSearch, "addressSearch");
      if ("results-required-error".equals(state)) {
        bindingResult.rejectValue("uprn", "required.uprn", "Please select an address");
      }

      model.addAttribute("caseContext", CaseContext.fromPathValue(caseContext));
      model.addAttribute("addressSearch", addressSearch);
      model.addAttribute("addressSearchResults", results);
      model.addAttribute(
          "formAction", "%s/sections/correspondence-address/search".formatted(caseContext));
      addLayoutAttributes(model);
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressSearch", bindingResult);
      return "application/sections/address-search-results";
    }

    @GetMapping("/test/edit-client-results/{caseContext}/{state}")
    public String renderEditClientAddressResults(
        @PathVariable final String caseContext,
        @PathVariable final String state,
        final Model model) {
      final AddressResultRowDisplay result = new AddressResultRowDisplay();
      result.setUprn("1001");
      result.setFullAddress("10 Example Street");
      final ResultsDisplay<AddressResultRowDisplay> results = new ResultsDisplay<>(List.of(result));
      final AddressSearchFormData addressSearch = new AddressSearchFormData();
      if ("invalid-error".equals(state)) {
        addressSearch.setUprn("stale-uprn");
      }
      final BindingResult bindingResult =
          new BeanPropertyBindingResult(addressSearch, "addressSearch");
      if (!"results".equals(state)) {
        new AddressSearchValidator().validateSelection(addressSearch, results, bindingResult);
      }

      model.addAttribute("caseContext", CaseContext.fromPathValue(caseContext));
      model.addAttribute("addressSearch", addressSearch);
      model.addAttribute("addressSearchResults", results);
      addLayoutAttributes(model);
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "addressSearch", bindingResult);
      return "application/sections/client-address-search-results";
    }

    private void populateConfirmedClientAddress(final ClientFormDataAddressDetails addressDetails) {
      addressDetails.setHouseNameNumber("10");
      addressDetails.setAddressLine1("10 Example Street");
      addressDetails.setAddressLine2("Example district");
      addressDetails.setCityTown("Swansea");
      addressDetails.setCounty("West Glamorgan");
      addressDetails.setPostcode("SA5 8AB");
      addressDetails.setCountry("GBR");
    }

    private void addLayoutAttributes(final Model model) {
      model.addAttribute("researchPanelLink", "/research");
      model.addAttribute("cspNonce", "test-nonce");
      final UserDetail user = new UserDetail();
      user.setFunctions(Collections.emptyList());
      model.addAttribute("user", user);
    }
  }
}
