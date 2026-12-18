package uk.gov.laa.ccms.caab.controller.client;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.ADDRESS_SEARCH_RESULTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EDIT_CLIENT_ADDRESS_FLOW;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.bind.annotation.SessionAttributes;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.AddressSearchFormData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.validators.client.AddressSearchValidator;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.model.AddressResultRowDisplay;
import uk.gov.laa.ccms.caab.service.AddressService;

/**
 * Controller for handling edit address client details selection during the new application process.
 */
@Controller
@RequiredArgsConstructor
@Slf4j
@SessionAttributes({CLIENT_FLOW_FORM_DATA})
public class EditClientAddressDetailsSearchController {

  private final AddressService addressService;

  private final AddressSearchValidator addressSearchValidator;

  @ModelAttribute("addressSearch")
  public AddressSearchFormData getAddressSearch() {
    return new AddressSearchFormData();
  }

  /**
   * Handles the GET request for edit client address search page.
   *
   * @param caseContext The context for the application (e.g. application or amendments).
   * @param addressFlow the address lookup flow data, if present.
   * @param addressSearch The address search model containing the uprn.
   * @param model The model for the view.
   * @return The results view, or a redirect to address details when results are unavailable.
   */
  @GetMapping("/{caseContext}/sections/client/details/address/search")
  public String clientDetailsAddressSearch(
      @PathVariable("caseContext") final CaseContext caseContext,
      @SessionAttribute(name = EDIT_CLIENT_ADDRESS_FLOW, required = false) @Nullable
          final AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow,
      @ModelAttribute("addressSearch") final AddressSearchFormData addressSearch,
      final Model model) {

    if (addressFlow == null
        || addressFlow.getSearchResults() == null
        || addressFlow.getSearchResults().getContent() == null
        || addressFlow.getSearchResults().getContent().isEmpty()) {
      return "redirect:/%s/sections/client/details/address".formatted(caseContext.getPathValue());
    }

    model.addAttribute(ADDRESS_SEARCH_RESULTS, addressFlow.getSearchResults());

    return "application/sections/client-address-search-results";
  }

  /**
   * Handles the client address results submission.
   *
   * @param caseContext The context for the application (e.g. application or amendments).
   * @param addressFlow the address lookup flow data, if present.
   * @param clientFlowFormData The data for create client flow.
   * @param addressSearch The address search model containing the uprn.
   * @param model The model for the view.
   * @param bindingResult Validation result.
   * @param session The session data for the endpoint.
   * @return The results view on validation failure, or a redirect to address details.
   */
  @PostMapping("/{caseContext}/sections/client/details/address/search")
  public String clientDetailsAddressSearch(
      @PathVariable("caseContext") final CaseContext caseContext,
      @SessionAttribute(name = EDIT_CLIENT_ADDRESS_FLOW, required = false) @Nullable
          final AddressLookupFlowData<ClientFormDataAddressDetails> addressFlow,
      @SessionAttribute(CLIENT_FLOW_FORM_DATA) final ClientFlowFormData clientFlowFormData,
      @ModelAttribute("addressSearch") final AddressSearchFormData addressSearch,
      final Model model,
      final BindingResult bindingResult,
      final HttpSession session) {

    if (addressFlow == null
        || addressFlow.getSearchResults() == null
        || addressFlow.getSearchResults().getContent() == null
        || addressFlow.getSearchResults().getContent().isEmpty()) {
      return "redirect:/%s/sections/client/details/address".formatted(caseContext.getPathValue());
    }

    // validate if an address is selected
    addressSearchValidator.validateSelection(
        addressSearch, addressFlow.getSearchResults(), bindingResult);
    if (bindingResult.hasErrors()) {
      model.addAttribute(ADDRESS_SEARCH_RESULTS, addressFlow.getSearchResults());
      return "application/sections/client-address-search-results";
    }

    // Add the address to the client session flow data
    final AddressResultRowDisplay selectedAddress =
        addressService.getSelectedAddress(addressSearch.getUprn(), addressFlow.getSearchResults());
    addressFlow.setSelectedAddress(selectedAddress);

    // Cleanup
    addressFlow.setSearchResults(null);
    session.setAttribute(EDIT_CLIENT_ADDRESS_FLOW, addressFlow);

    return "redirect:/%s/sections/client/details/address".formatted(caseContext.getPathValue());
  }
}
