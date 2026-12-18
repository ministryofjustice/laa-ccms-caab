package uk.gov.laa.ccms.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.laa.ccms.caab.constants.ClientActionConstants.ACTION_CREATE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CLIENT_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CREATE_CLIENT_ADDRESS_FLOW;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttributes;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.advice.GlobalBinderAdvice;
import uk.gov.laa.ccms.caab.bean.AddressLookupFlowData;
import uk.gov.laa.ccms.caab.bean.ApplicationFormData;
import uk.gov.laa.ccms.caab.bean.ClientFlowFormData;
import uk.gov.laa.ccms.caab.bean.ClientFormDataBasicDetails;
import uk.gov.laa.ccms.caab.bean.validators.BaselineTextValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.ClientAddressDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.client.FindAddressValidator;
import uk.gov.laa.ccms.caab.config.CreateClientRegistrationMvcConfig;
import uk.gov.laa.ccms.caab.config.SessionStateLockFilter;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.controller.client.ClientAddressDetailsController;
import uk.gov.laa.ccms.caab.controller.client.ClientSearchResultsController;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.AddressService;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;

/**
 * Real HTTP sessions, address rendering and MVC write-back, with downstream services substituted.
 */
@SpringBootTest(
    classes = ClientRegistrationContainerIntegrationTest.TestApplication.class,
    properties = {
      "spring.config.import=file:src/main/resources/application.yml",
      "server.servlet.session.cookie.secure=false"
    },
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientRegistrationContainerIntegrationTest {

  private static final String ADDRESS = "/application/client/details/address";

  @Value("${local.server.port}")
  private int port;

  @Value("${server.servlet.context-path}")
  private String contextPath;

  @Autowired private ServletContext servletContext;
  @Autowired private TestController controller;
  @MockitoBean private AddressService addressService;
  @MockitoBean private LookupService lookupService;
  @MockitoBean private ClientService clientService;
  @MockitoBean private SecurityEventLogger securityEventLogger;
  @MockitoBean private ResultDisplayMapper resultDisplayMapper;
  @MockitoBean private SearchConstants searchConstants;

  @BeforeEach
  void resetRequests() {
    controller.entered = new CountDownLatch(1);
    controller.release = new CountDownLatch(1);
    controller.asyncResult = new DeferredResult<>(10_000L);
  }

  @AfterEach
  void completeRequests() {
    controller.release.countDown();
    controller.asyncResult.setResult("completed");
  }

  @Test
  void productionSessionSettingsAndCanonicalAddressUrlSurviveRefresh() throws Exception {
    assertEquals("/civil", contextPath);
    assertEquals(60, servletContext.getSessionTimeout());
    when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));
    try (HttpClient client = client()) {
      HttpResponse<String> start = get(client, "/test/start");
      assertEquals(200, start.statusCode());
      String cookie = start.headers().firstValue("Set-Cookie").orElseThrow();
      assertTrue(cookie.contains("Path=/civil"));
      assertTrue(cookie.contains("HttpOnly"));
      assertTrue(cookie.contains("SameSite=Lax"));

      HttpResponse<String> entry = get(client, ADDRESS + "?registrationId=" + start.body());
      assertEquals(302, entry.statusCode());
      URI redirect = entry.uri().resolve(entry.headers().firstValue("Location").orElseThrow());
      var query = UriComponentsBuilder.fromUri(redirect).build().getQueryParams();
      assertEquals(start.body(), query.getFirst("registrationId"));
      assertEquals("0", query.getFirst("revision"));
      String flowId = query.getFirst("flowId");
      assertTrue(flowId != null && !flowId.isBlank());
      assertEquals(contextPath + ADDRESS, redirect.getPath());
      for (int visit = 0; visit < 2; visit++) {
        HttpResponse<String> page =
            client.send(
                HttpRequest.newBuilder(redirect).timeout(Duration.ofSeconds(10)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("name=\"flowId\" value=\"" + flowId + "\""));
      }

      assertEquals(
          409,
          post(
                  client,
                  ADDRESS,
                  "registrationId=" + start.body() + "&flowId=" + flowId + "&revision=99")
              .statusCode());
      assertEquals(flowId, get(client, "/test/flow").body());
      verifyNoInteractions(addressService);
    }
  }

  @Test
  void staleIdentityIsRejectedBeforeBindingSessionOwnedForm() throws Exception {
    try (HttpClient client = client()) {
      HttpResponse<String> start = get(client, "/test/start");
      assertEquals(200, start.statusCode());
      assertEquals(
          409,
          post(
                  client,
                  "/application/client/details/basic",
                  "registrationId=expired&action=edit&basicDetails.firstName=Must+not+bind")
              .statusCode());
      assertEquals(ACTION_CREATE, get(client, "/test/action").body());
      assertEquals("Current client", get(client, "/test/name").body());
      assertEquals(1L, controller.entered.getCount());

      controller.release.countDown();
      assertEquals(
          200,
          post(
                  client,
                  "/application/client/details/basic",
                  "registrationId=" + start.body() + "&action=edit")
              .statusCode());
      assertEquals("edit", get(client, "/test/action").body());
      assertEquals(0L, controller.entered.getCount());
      verifyNoInteractions(addressService, lookupService);
    }
  }

  @Test
  void manualCountryMarkupIsRejectedWithTheProductionGlobalBinder() throws Exception {
    try (HttpClient client = client()) {
      String registrationId = get(client, "/test/start").body();
      HttpResponse<String> entry = get(client, ADDRESS + "?registrationId=" + registrationId);
      assertEquals(302, entry.statusCode());
      URI redirect = entry.uri().resolve(entry.headers().firstValue("Location").orElseThrow());
      String flowId =
          UriComponentsBuilder.fromUri(redirect).build().getQueryParams().getFirst("flowId");
      assertEquals(
          302,
          get(
                  client,
                  ADDRESS
                      + "/manual?registrationId="
                      + registrationId
                      + "&flowId="
                      + flowId
                      + "&revision=0")
              .statusCode());
      when(lookupService.getCountries()).thenReturn(Mono.just(new CommonLookupDetail()));
      HttpResponse<String> invalid =
          post(
              client,
              ADDRESS,
              "registrationId="
                  + registrationId
                  + "&flowId="
                  + flowId
                  + "&revision=1&country=%3Cx%3E&postcode=75001&addressLine1=Example+Street&cityTown=Paris");
      assertEquals(200, invalid.statusCode());
      assertTrue(invalid.body().contains("id=\"country-error\""));
      assertTrue(invalid.body().contains("invalid character"));
    }
  }

  @Test
  void registrationResetWaitsForMvcWriteBackWhileOtherSessionsRemainIndependent() throws Exception {
    assertResetWaitsForWriteBack(false);
  }

  @Test
  void asynchronousCompletionRetainsOwnershipThroughContainerRedispatch() throws Exception {
    assertResetWaitsForWriteBack(true);
  }

  private void assertResetWaitsForWriteBack(boolean asynchronous) throws Exception {
    try (HttpClient first = client();
        HttpClient independent = client()) {
      String originalId = get(first, "/test/start").body();
      var holding =
          first.sendAsync(
              request(
                  asynchronous
                      ? "/application/client/details/contact"
                      : "/application/client/details/basic",
                  "registrationId=" + originalId + "&action=edit"),
              HttpResponse.BodyHandlers.ofString());
      try {
        assertTrue(controller.entered.await(5, TimeUnit.SECONDS));
        var reset =
            first.sendAsync(
                request("/application/client/results", "registrationId=" + originalId),
                HttpResponse.BodyHandlers.ofString());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!get(first, "/test/waiting").body().equals("true") && System.nanoTime() < deadline) {
          Thread.sleep(10);
        }
        assertEquals("true", get(first, "/test/waiting").body());
        assertThrows(TimeoutException.class, () -> reset.get(200, TimeUnit.MILLISECONDS));
        HttpResponse<String> otherSession = get(independent, "/test/start");
        assertEquals(200, otherSession.statusCode());
        assertNotEquals(originalId, otherSession.body());
        assertEquals(
            302,
            post(
                    independent,
                    "/application/client/results",
                    "registrationId=" + otherSession.body())
                .statusCode());
        // These endpoints bypass the filter to expose binding and mutation during the held request.
        assertEquals("edit", get(first, "/test/action").body());
        assertEquals("Bound client", get(first, "/test/name").body());

        if (asynchronous) {
          controller.asyncResult.setResult("completed");
        } else {
          controller.release.countDown();
        }
        assertEquals(200, holding.get(5, TimeUnit.SECONDS).statusCode());
        HttpResponse<String> replacement = reset.get(5, TimeUnit.SECONDS);
        assertEquals(302, replacement.statusCode());
        URI redirect =
            replacement.uri().resolve(replacement.headers().firstValue("Location").orElseThrow());
        assertEquals(contextPath + "/application/agreement", redirect.getPath());
        String replacementId =
            UriComponentsBuilder.fromUri(redirect)
                .build()
                .getQueryParams()
                .getFirst("registrationId");
        assertTrue(replacementId != null && !replacementId.isBlank());
        assertNotEquals(originalId, replacementId);
        assertEquals(replacementId, get(first, "/test/registration").body());
        assertEquals(ACTION_CREATE, get(first, "/test/action").body());
        assertEquals("missing", get(first, "/test/name").body());
      } finally {
        completeRequests();
      }
    }
  }

  @Test
  void containerErrorHandlingReleasesTheSessionPermit() throws Exception {
    try (HttpClient client = client()) {
      String registrationId = get(client, "/test/start").body();
      assertEquals(
          500,
          get(client, "/application/client/details/summary?registrationId=" + registrationId)
              .statusCode());
      assertEquals(
          302,
          post(client, "/application/client/results", "registrationId=" + registrationId)
              .statusCode());
    }
  }

  private HttpClient client() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
  }

  private HttpRequest request(String path, String body) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + contextPath + path))
        .timeout(Duration.ofSeconds(10))
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build();
  }

  private HttpResponse<String> post(HttpClient client, String path, String body) throws Exception {
    return client.send(request(path, body), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(HttpClient client, String path) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + contextPath + path))
            .timeout(Duration.ofSeconds(10))
            .GET()
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @SpringBootConfiguration
  @EnableAutoConfiguration(
      exclude = {
        SecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        ManagementWebSecurityAutoConfiguration.class,
        OAuth2ClientAutoConfiguration.class
      })
  @Import({
    SessionStateLockFilter.class,
    GlobalBinderAdvice.class,
    BaselineTextValidator.class,
    CreateClientRegistrationMvcConfig.class,
    ClientAddressDetailsController.class,
    ClientSearchResultsController.class,
    ClientAddressDetailsValidator.class,
    FindAddressValidator.class,
    TestController.class
  })
  static class TestApplication {}

  @Controller
  @ResponseBody
  @SessionAttributes(CLIENT_FLOW_FORM_DATA)
  static class TestController {
    private volatile CountDownLatch entered;
    private volatile CountDownLatch release;
    private volatile DeferredResult<String> asyncResult;

    @GetMapping("/test/start")
    String start(HttpSession session) {
      var client = new ClientFlowFormData(ACTION_CREATE);
      var basic = new ClientFormDataBasicDetails();
      basic.setFirstName("Current client");
      basic.setVulnerableClient(false);
      client.setBasicDetails(basic);
      session.setAttribute(CLIENT_FLOW_FORM_DATA, client);
      session.setAttribute(APPLICATION_FORM_DATA, new ApplicationFormData());
      session.removeAttribute(CREATE_CLIENT_ADDRESS_FLOW);
      return client.getRegistrationId();
    }

    @GetMapping("/test/name")
    String name(@ModelAttribute(CLIENT_FLOW_FORM_DATA) ClientFlowFormData client) {
      return client.getBasicDetails() == null ? "missing" : client.getBasicDetails().getFirstName();
    }

    @GetMapping("/test/registration")
    String registration(@ModelAttribute(CLIENT_FLOW_FORM_DATA) ClientFlowFormData client) {
      return client.getRegistrationId();
    }

    @GetMapping("/test/action")
    String action(@ModelAttribute(CLIENT_FLOW_FORM_DATA) ClientFlowFormData client) {
      return client.getAction();
    }

    @GetMapping("/test/flow")
    String flow(HttpSession session) {
      return ((AddressLookupFlowData<?>) session.getAttribute(CREATE_CLIENT_ADDRESS_FLOW))
          .getFlowId();
    }

    @GetMapping("/test/waiting")
    boolean waiting(HttpSession session) {
      Object permit = session.getAttribute(SessionStateLockFilter.class.getName() + ".permit");
      return permit instanceof Semaphore semaphore && semaphore.hasQueuedThreads();
    }

    @PostMapping("/application/client/details/basic")
    String hold(@ModelAttribute(CLIENT_FLOW_FORM_DATA) ClientFlowFormData client)
        throws InterruptedException {
      client.getBasicDetails().setFirstName("Bound client");
      entered.countDown();
      if (!release.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test request was not released");
      }
      return client.getBasicDetails().getFirstName();
    }

    @PostMapping("/application/client/details/contact")
    DeferredResult<String> holdAsync(
        @ModelAttribute(CLIENT_FLOW_FORM_DATA) ClientFlowFormData client) {
      client.getBasicDetails().setFirstName("Bound client");
      entered.countDown();
      return asyncResult;
    }

    @GetMapping("/application/client/details/summary")
    String fail() {
      throw new IllegalStateException("Test error dispatch");
    }
  }
}
