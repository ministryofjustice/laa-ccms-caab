package uk.gov.laa.ccms.caab.controller.client;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CREATE_CLIENT_ADDRESS_FLOW;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_RESULT;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SUBMISSION_TRANSACTION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.constants.SubmissionConstants.SUBMISSION_CREATE_CLIENT;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataAddressDetails;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientAddressDetailsValidator;
import uk.gov.laa.ccms.caab.config.CreateClientRegistrationInterceptor;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.caab.util.AddressFlowIdentity;
import uk.gov.laa.ccms.data.model.UserDetail;
import uk.gov.laa.ccms.soa.gateway.model.ClientTransactionResponse;

/** Controller for handling client summary details during the new application process. */
@Controller
@Slf4j
@SessionAttributes({CLIENT_FLOW_FORM_DATA})
public class ClientSummaryController extends AbstractClientSummaryController {

  private final ClientAddressDetailsValidator addressValidator;

  private final Validator beanValidator;

  /** Default constructor method implementing the abstract controller's constructor. */
  public ClientSummaryController(
      final LookupService lookupService,
      final ClientService clientService,
      final ClientDetailMapper clientDetailsMapper,
      final ClientAddressDetailsValidator addressValidator,
      final Validator beanValidator) {
    super(lookupService, clientService, clientDetailsMapper);
    this.addressValidator = addressValidator;
    this.beanValidator = beanValidator;
  }

  /**
   * Handles the GET request for the client summary page.
   *
   * @return The view name for the client summary details
   */
  @GetMapping("/application/client/details/summary")
  public String clientDetailsSummary(
      @ModelAttribute(value = CLIENT_FLOW_FORM_DATA, binding = false)
          final ClientFlowFormData clientFlowFormData,
      final Model model) {

    populateSummaryListLookups(clientFlowFormData, model).block();
    model.addAttribute(
        "possibleDuplicateClients", clientService.findPossibleDuplicates(clientFlowFormData));

    return "application/client/client-summary-details";
  }

  /**
   * Handles the POST request for the client summary page.
   *
   * @return The view name for the client summary details
   */
  @PostMapping("/application/client/details/summary")
  public String clientDetailsSummary(
      @ModelAttribute(value = CLIENT_FLOW_FORM_DATA, binding = false)
          final ClientFlowFormData clientFlowFormData,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      final HttpSession session,
      final RedirectAttributes redirectAttributes) {

    if (clientFlowFormData.getBasicDetails() == null) {
      return "redirect:/application/client/details/basic";
    }

    if (!savedAddressIsValid(clientFlowFormData)) {
      redirectAttributes.addFlashAttribute("addressSubmissionError", true);
      return "redirect:/application/client/details/address";
    }

    final ClientTransactionResponse response =
        clientService.createClient(clientFlowFormData, user).block();
    log.info(
        "Client create submitted with address source {} (transaction {})",
        addressSource(clientFlowFormData, session),
        response.getTransactionId());

    session.removeAttribute(SUBMISSION_RESULT);
    session.setAttribute(SUBMISSION_TRANSACTION_ID, response.getTransactionId());

    return "redirect:/application/%s".formatted(SUBMISSION_CREATE_CLIENT);
  }

  /** For investigations: how the submitted address was captured. Never logs the address. */
  private static String addressSource(
      final ClientFlowFormData clientFlowFormData, final HttpSession session) {
    final ClientFormDataAddressDetails address = clientFlowFormData.getAddressDetails();
    if (Boolean.TRUE.equals(clientFlowFormData.getBasicDetails().getVulnerableClient())
        || Boolean.TRUE.equals(address.getNoFixedAbode())) {
      return "NONE";
    }
    return session.getAttribute(CREATE_CLIENT_ADDRESS_FLOW) instanceof AddressLookupFlowData<?> flow
            && AddressFlowIdentity.belongsTo(
                flow, CreateClientRegistrationInterceptor.owner(clientFlowFormData))
        ? flow.getSource().name()
        : AddressLookupFlowData.Source.UNKNOWN.name();
  }

  private boolean savedAddressIsValid(final ClientFlowFormData clientFlowFormData) {
    if (clientFlowFormData.getAddressDetails() == null) {
      return false;
    }
    // Recheck the committed address without changing it or promoting an in-progress candidate.
    final ClientFormDataAddressDetails addressDetails = new ClientFormDataAddressDetails();
    BeanUtils.copyProperties(clientFlowFormData.getAddressDetails(), addressDetails);
    addressDetails.setVulnerableClient(
        Boolean.TRUE.equals(clientFlowFormData.getBasicDetails().getVulnerableClient()));
    addressDetails.setNoFixedAbode(Boolean.TRUE.equals(addressDetails.getNoFixedAbode()));
    final BeanPropertyBindingResult errors =
        new BeanPropertyBindingResult(addressDetails, "addressDetails");
    addressValidator.validateForAddressComponent(addressDetails, errors);
    new BaselineTextValidator().validate(addressDetails, errors);
    new SpringValidatorAdapter(beanValidator).validate(addressDetails, errors);
    return !errors.hasErrors();
  }
}
