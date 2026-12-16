package uk.gov.laa.ccms.caab.controller.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.client.EbsApiClientException;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.model.ClientResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ClientResultsDisplay;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
public class ClientSearchResultsControllerTest {

  @Mock private ClientService clientService;

  @Mock private ResultDisplayMapper resultDisplayMapper;

  @Mock private SearchConstants searchConstants;

  @Mock private uk.gov.laa.ccms.caab.security.SecurityEventLogger securityEventLogger;

  @InjectMocks private ClientSearchResultsController clientSearchResultsController;

  private MockMvc mockMvc;

  private UserDetail user;

  @BeforeEach
  public void setup() {
    mockMvc = standaloneSetup(clientSearchResultsController).build();
    this.user = buildUser();
  }

  @Test
  public void testClientSearchResults_NoResults() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setTotalElements(0);

    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-no-results"));
  }

  @Test
  public void testClientSearchResults_WithManyResults() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(300);

    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-too-many-results"));
  }

  @Test
  public void testClientSearchResults_WithResults() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(100);

    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));

    when(searchConstants.getMaxSearchResultsClients()).thenReturn(200);
    when(resultDisplayMapper.toClientResultsDisplay(any())).thenReturn(new ClientResultsDisplay());

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-results"));
  }

  @Test
  public void clientSearchResultsFlagWhichClientsMatchTheSearchedNiNumber() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(2);
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));
    when(searchConstants.getMaxSearchResultsClients()).thenReturn(200);

    ClientResultRowDisplay matching = new ClientResultRowDisplay();
    matching.setNationalInsuranceNumber("AB123456C");
    ClientResultRowDisplay other = new ClientResultRowDisplay();
    ClientResultsDisplay resultsDisplay = new ClientResultsDisplay();
    resultsDisplay.setContent(List.of(matching, other));
    when(resultDisplayMapper.toClientResultsDisplay(clientDetails)).thenReturn(resultsDisplay);

    ClientSearchCriteria criteria = new ClientSearchCriteria();
    criteria.setUniqueIdentifierType(1);
    criteria.setUniqueIdentifierValue("ab123456c");

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", criteria))
        .andExpect(status().isOk());

    assertEquals(Boolean.TRUE, matching.getUniqueIdentifierMatched());
    assertEquals(Boolean.FALSE, other.getUniqueIdentifierMatched());
  }

  @Test
  public void clientSearchResultsFlagTheClientOfTheSearchedCaseReference() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(2);
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));
    when(searchConstants.getMaxSearchResultsClients()).thenReturn(200);
    when(clientService.getClientReferenceForCase(eq("300000000001"), any()))
        .thenReturn(Optional.of("67337240"));

    ClientResultRowDisplay matching = new ClientResultRowDisplay();
    matching.setClientReferenceNumber("67337240");
    ClientResultRowDisplay other = new ClientResultRowDisplay();
    other.setClientReferenceNumber("63400605");
    ClientResultsDisplay resultsDisplay = new ClientResultsDisplay();
    resultsDisplay.setContent(List.of(matching, other));
    when(resultDisplayMapper.toClientResultsDisplay(clientDetails)).thenReturn(resultsDisplay);

    ClientSearchCriteria criteria = new ClientSearchCriteria();
    criteria.setUniqueIdentifierType(3);
    criteria.setUniqueIdentifierValue("300000000001");

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", criteria))
        .andExpect(status().isOk());

    assertEquals(Boolean.TRUE, matching.getUniqueIdentifierMatched());
    assertEquals(Boolean.FALSE, other.getUniqueIdentifierMatched());
  }

  @Test
  public void aClientSearchIsAuditedWithTheCriteriaNamesAndTheTotal() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(100);
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));
    when(searchConstants.getMaxSearchResultsClients()).thenReturn(200);
    when(resultDisplayMapper.toClientResultsDisplay(any())).thenReturn(new ClientResultsDisplay());
    var criteria = new ClientSearchCriteria();
    criteria.setSurname("Smith");
    criteria.setDateOfBirth("1980-02-03");

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", criteria))
        .andExpect(status().isOk());

    verify(securityEventLogger)
        .searched("CLIENT", java.util.List.of("dateOfBirth", "surname"), 100, 0, true, null);
  }

  @Test
  public void aClientSearchWithAnEmptyResponseIsAuditedAsAFailureButStillShowsNoResults()
      throws Exception {
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.empty());

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-no-results"));

    verify(securityEventLogger)
        .searched("CLIENT", java.util.List.of(), null, 0, false, "EmptyResponse");
  }

  @Test
  public void aFailedClientSearchIsAuditedAsAFailureAndStillFails() {
    when(clientService.getClients(any(), any(), any()))
        .thenReturn(Mono.error(new IllegalStateException("boom")));

    org.junit.jupiter.api.Assertions.assertThrows(
        Exception.class,
        () ->
            this.mockMvc.perform(
                get("/application/client/results")
                    .sessionAttr("user", user)
                    .sessionAttr("clientSearchCriteria", new ClientSearchCriteria())));

    verify(securityEventLogger)
        .searched("CLIENT", java.util.List.of(), null, 0, false, "IllegalStateException");
  }

  @Test
  public void aFailedCaseReferenceLookupIsAuditedOnlyAsAFailure() {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(2);
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));
    when(searchConstants.getMaxSearchResultsClients()).thenReturn(200);
    ClientResultsDisplay resultsDisplay = new ClientResultsDisplay();
    resultsDisplay.setContent(List.of(new ClientResultRowDisplay()));
    when(resultDisplayMapper.toClientResultsDisplay(clientDetails)).thenReturn(resultsDisplay);
    when(clientService.getClientReferenceForCase(eq("300000000001"), any()))
        .thenThrow(new EbsApiClientException("Unavailable", HttpStatus.SERVICE_UNAVAILABLE));
    ClientSearchCriteria criteria = new ClientSearchCriteria();
    criteria.setUniqueIdentifierType(3);
    criteria.setUniqueIdentifierValue("300000000001");

    org.junit.jupiter.api.Assertions.assertThrows(
        Exception.class,
        () ->
            this.mockMvc.perform(
                get("/application/client/results")
                    .sessionAttr("user", user)
                    .sessionAttr("clientSearchCriteria", criteria)));

    verify(securityEventLogger)
        .searched(eq("CLIENT"), any(), eq(null), eq(0), eq(false), eq("EbsApiClientException"));
    verify(securityEventLogger, never()).searched(any(), any(), any(), anyInt(), eq(true), any());
  }

  @Test
  public void testClientSearch_Post() throws Exception {
    this.mockMvc
        .perform(
            post("/application/client/results")
                .sessionAttr(APPLICATION_FORM_DATA, new ApplicationFormData())
                .sessionAttr("clientSearchResults", new ClientResultsDisplay()))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/application/agreement"));
  }

  @Test
  public void testClientSearchResults_NullResults() throws Exception {
    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.empty());

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-no-results"));
  }

  @Test
  public void testClientSearchResults_ZeroTotalElements() throws Exception {
    ClientDetails clientDetails = new ClientDetails();
    clientDetails.setContent(new ArrayList<>());
    clientDetails.setTotalElements(0);

    when(clientService.getClients(any(), any(), any())).thenReturn(Mono.just(clientDetails));

    this.mockMvc
        .perform(
            get("/application/client/results")
                .sessionAttr("user", user)
                .sessionAttr("clientSearchCriteria", new ClientSearchCriteria()))
        .andExpect(status().isOk())
        .andExpect(view().name("application/application-client-search-no-results"));
  }

  private UserDetail buildUser() {
    return new UserDetail().userId(1).userType("testUserType").loginId("testLoginId");
  }
}
