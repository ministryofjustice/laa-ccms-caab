package uk.gov.laa.ccms.caab.controller.client;

import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_INFORMATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.text.ParseException;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.bind.annotation.SessionAttributes;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.security.ProviderSessionGeneration;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.data.model.ClientDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/** Controller for handling client confirmation operations. */
@Controller
@RequiredArgsConstructor
@Slf4j
@SessionAttributes(value = {APPLICATION_FORM_DATA, CLIENT_INFORMATION})
public class ClientConfirmationController {

  private final ClientService clientService;

  private final ApplicationService applicationService;

  private final ResultDisplayMapper resultDisplayMapper;

  /** Guards the reference before it reaches a redirect, since it arrives from the form. */
  private static final Pattern CLIENT_REFERENCE = Pattern.compile("[A-Za-z0-9-]{1,30}");

  /**
   * Handles the GET request for client confirmation page.
   *
   * @param clientReferenceNumber The client reference number.
   * @param user The user details from session.
   * @param model The model for the view.
   * @param session The HTTP session.
   * @return The view name for the client confirmation page.
   */
  @GetMapping("/application/client/{client-reference-number}/confirm")
  public String clientConfirm(
      @PathVariable("client-reference-number") final String clientReferenceNumber,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      Model model,
      HttpSession session) {

    ClientDetail clientInformation = clientService.getClient(clientReferenceNumber).block();

    session.setAttribute(CLIENT_INFORMATION, clientInformation);
    // Also in the model: the attribute is session scoped, so the model is written back to the
    // session once this returns and would otherwise restore the client this just replaced.
    model.addAttribute(CLIENT_INFORMATION, clientInformation);
    model.addAttribute("clientReferenceNumber", clientReferenceNumber);
    model.addAttribute("client", resultDisplayMapper.toClientResultRowDisplay(clientInformation));

    return "application/application-client-confirmation";
  }

  /**
   * Handles the POST request for confirmed client submission.
   *
   * @param confirmedClientReference The confirmed client reference number.
   * @param applicationFormData The application details from session.
   * @param clientInformation The client information from session.
   * @param user The user details from session.
   * @return A Mono containing a redirect string or error.
   */
  @PostMapping("/application/client/confirmed")
  public Mono<String> clientConfirmed(
      String confirmedClientReference,
      @SessionAttribute(APPLICATION_FORM_DATA) final ApplicationFormData applicationFormData,
      @SessionAttribute(CLIENT_INFORMATION) final ClientDetail clientInformation,
      @SessionAttribute(USER_DETAILS) final UserDetail user,
      HttpSession session,
      HttpServletRequest request)
      throws ParseException {

    if (!Objects.equals(confirmedClientReference, clientInformation.getClientReferenceNumber())) {
      // The confirmation page was rendered for one client and the session now holds another, so the
      // page was submitted after the session moved on. No application is created, and rather than
      // failing the request the user is returned to confirm the client they submitted.
      log.warn("Client confirmation did not match the client held in the session");
      return Mono.just(
          confirmedClientReference != null
                  && CLIENT_REFERENCE.matcher(confirmedClientReference).matches()
              ? "redirect:/application/client/" + confirmedClientReference + "/confirm"
              : "redirect:/application/client/search");
    }

    final long providerGeneration = ProviderSessionGeneration.capture(request, session);
    return applicationService
        .createApplication(applicationFormData, clientInformation, user)
        .publishOn(Schedulers.boundedElastic())
        .doOnSuccess(
            applicationId ->
                ProviderSessionGeneration.runIfCurrent(
                    session,
                    providerGeneration,
                    () -> {
                      applicationFormData.setApplicationCreated(true);
                      log.info("Application details submitted");
                      session.setAttribute(APPLICATION_ID, applicationId);
                    }))
        .thenReturn("redirect:/application/agreement");
  }
}
