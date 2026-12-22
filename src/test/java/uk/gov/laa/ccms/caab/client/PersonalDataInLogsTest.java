package uk.gov.laa.ccms.caab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.json.JsonMapper;
import uk.gov.laa.ccms.caab.bean.ClientSearchCriteria;
import uk.gov.laa.ccms.caab.bean.metric.PuiMetricService;
import uk.gov.laa.ccms.caab.bean.validators.application.CounselSearchValidator;
import uk.gov.laa.ccms.caab.constants.SearchConstants;
import uk.gov.laa.ccms.caab.constants.UniqueIdentifierTypeConstants;
import uk.gov.laa.ccms.caab.controller.CspReportController;
import uk.gov.laa.ccms.caab.controller.application.search.CounselSearchController;
import uk.gov.laa.ccms.caab.controller.client.ClientSearchResultsController;
import uk.gov.laa.ccms.caab.mapper.ClientDetailMapper;
import uk.gov.laa.ccms.caab.mapper.CounselLookupMapper;
import uk.gov.laa.ccms.caab.mapper.ResultDisplayMapper;
import uk.gov.laa.ccms.caab.model.ClientResultRowDisplay;
import uk.gov.laa.ccms.caab.model.ClientResultsDisplay;
import uk.gov.laa.ccms.caab.security.SecurityEventLogger;
import uk.gov.laa.ccms.caab.service.ClientService;
import uk.gov.laa.ccms.caab.service.CounselService;
import uk.gov.laa.ccms.data.model.ClientDetails;
import uk.gov.laa.ccms.data.model.ClientSummary;
import uk.gov.laa.ccms.data.model.CounselLookupDetail;
import uk.gov.laa.ccms.data.model.UserDetail;

/**
 * Sends personal data through the client search, the counsel search and the CSP report endpoint,
 * against a real local HTTP server standing in for EBS, with debug logging on for the application,
 * Spring and the root logger as an operator could set it and the levels pinned in {@code
 * application.yml} applied. It checks none of the personal data reaches the log output in the
 * production format.
 */
class PersonalDataInLogsTest {

  private static final String FORENAME = "Jemima";
  private static final String SURNAME = "Smithson";
  private static final String DATE_OF_BIRTH = "03/02/1980";
  private static final String ISO_DATE_OF_BIRTH = "1980-02-03";
  private static final String NATIONAL_INSURANCE_NUMBER = "QQ123456C";

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private final Logger rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
  private final Map<Logger, Level> originalLevels = new HashMap<>();
  private final List<URI> requestsSentToEbs = new ArrayList<>();

  private HttpServer ebs;
  private HttpStatus ebsStatus = HttpStatus.OK;
  private String ebsBody = "{}";

  private StructuredLogEncoder encoder;

  @BeforeEach
  void captureLogsInTheProductionFormat() throws Exception {
    StandardEnvironment environment = new StandardEnvironment();
    PropertySource<?> defaults =
        new YamlPropertySourceLoader()
                .load("application", new FileSystemResource("src/main/resources/application.yml"))
                .stream()
                .filter(source -> source.containsProperty("logging.structured.format.console"))
                .findFirst()
                .orElseThrow();
    environment.getPropertySources().addFirst(defaults);

    LoggerContext encoderContext = new LoggerContext();
    encoderContext.setMDCAdapter(new LogbackMDCAdapter());
    encoderContext.putObject(Environment.class.getName(), environment);
    encoder = new StructuredLogEncoder();
    encoder.setContext(encoderContext);
    encoder.setFormat(environment.getRequiredProperty("logging.structured.format.console"));
    encoder.start();

    Map<String, String> configuredLevels =
        Binder.get(environment)
            .bind("logging.level", Bindable.mapOf(String.class, String.class))
            .get();
    List<String> debugOn = List.of("root", "org.springframework", "uk.gov.laa.ccms.caab");
    configuredLevels.forEach(
        (name, level) -> {
          Logger logger = loggerNamed(name);
          originalLevels.putIfAbsent(logger, logger.getLevel());
          logger.setLevel(debugOn.contains(name) ? Level.DEBUG : Level.valueOf(level));
        });
    Logger standInServer = loggerNamed("com.sun.net.httpserver");
    originalLevels.putIfAbsent(standInServer, standInServer.getLevel());
    standInServer.setLevel(Level.OFF);
    appender.start();
    rootLogger.addAppender(appender);

    ebs = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    ebs.createContext(
        "/",
        exchange -> {
          requestsSentToEbs.add(exchange.getRequestURI());
          byte[] body = ebsBody.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", MediaType.APPLICATION_JSON_VALUE);
          exchange.sendResponseHeaders(ebsStatus.value(), body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    ebs.start();
  }

  @AfterEach
  void restoreLogging() {
    ebs.stop(0);
    rootLogger.detachAppender(appender);
    originalLevels.forEach(Logger::setLevel);
  }

  private static Logger loggerNamed(String name) {
    return (Logger) LoggerFactory.getLogger("root".equals(name) ? Logger.ROOT_LOGGER_NAME : name);
  }

  @Test
  void aClientSearchHoldingPersonalDataLeavesNoneOfItInTheLogs() throws Exception {
    ebsAnswers(HttpStatus.OK, emptyPage(new ClientDetails().totalElements(0).content(List.of())));

    clientSearchMvc().perform(clientSearch());

    assertThatTheSearchReachedEbsWithThePersonalData();
    assertThat(loggedOutput()).contains("Searching EBS clients");
    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void aFailedClientSearchHoldingPersonalDataLeavesNoneOfItInTheLogs() {
    ebsAnswers(HttpStatus.INTERNAL_SERVER_ERROR, "{}");

    assertThatThrownBy(() -> clientSearchMvc().perform(clientSearch()));

    assertThatTheSearchReachedEbsWithThePersonalData();
    assertThat(loggedOutput()).contains("Failed to retrieve Clients");
    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void aCounselSearchHoldingPersonalDataLeavesNoneOfItInTheLogs() throws Exception {
    ebsAnswers(
        HttpStatus.OK, emptyPage(new CounselLookupDetail().totalElements(0).content(List.of())));

    counselSearchMvc().perform(counselSearch());

    assertThatTheSearchReachedEbsWithThePersonalData();
    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void aFailedCounselSearchHoldingPersonalDataLeavesNoneOfItInTheLogs() {
    ebsAnswers(HttpStatus.INTERNAL_SERVER_ERROR, "{}");

    assertThatThrownBy(() -> counselSearchMvc().perform(counselSearch()));

    assertThatTheSearchReachedEbsWithThePersonalData();
    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void clientRecordsReturnedByEbsAreNotLogged() throws Exception {
    ebsAnswers(
        HttpStatus.OK,
        emptyPage(
            new ClientDetails()
                .totalElements(1)
                .content(
                    List.of(
                        new ClientSummary()
                            .firstName(FORENAME)
                            .surname(SURNAME)
                            .dateOfBirth(java.time.LocalDate.of(1980, 2, 3))))));

    clientSearchMvc()
        .perform(clientSearch())
        .andExpect(view().name("application/application-client-search-results"));

    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void aCounselSearchRejectedWithPersonalDataInTheResponseLeavesNoneOfItInTheLogs() {
    ebsAnswers(
        HttpStatus.BAD_REQUEST,
        "{\"message\":\"No counsel named "
            + FORENAME
            + " "
            + SURNAME
            + " born "
            + DATE_OF_BIRTH
            + "\"}");

    assertThatThrownBy(() -> counselSearchMvc().perform(counselSearch()));

    assertThatNoPersonalDataWasLogged();
  }

  @Test
  void aCspReportCarryingPersonalDataInItsUrlsLeavesNoneOfItInTheLogs() throws Exception {
    String report =
        "{\"csp-report\":{\"document-uri\":\"https://pui.test/civil/client/results?first-name="
            + FORENAME
            + "&surname="
            + SURNAME
            + "&date-of-birth=1980-02-03\",\"violated-directive\":\"script-src-elem\","
            + "\"effective-directive\":\"script-src-elem\",\"blocked-uri\":\"https://evil.test/x"
            + "?ni="
            + NATIONAL_INSURANCE_NUMBER
            + "\",\"original-policy\":\"default-src 'self'\"}}";

    standaloneSetup(new CspReportController(mock(PuiMetricService.class)))
        .build()
        .perform(
            post("/csp/report")
                .contentType(MediaType.parseMediaType("application/csp-report"))
                .content(report));

    assertThat(loggedOutput()).contains("CSP violation");
    assertThatNoPersonalDataWasLogged();
  }

  private void ebsAnswers(HttpStatus status, String body) {
    ebsStatus = status;
    ebsBody = body;
  }

  private static String emptyPage(Object page) {
    return JsonMapper.builder().build().writeValueAsString(page);
  }

  private EbsApiClient ebsApiClient() {
    WebClient webClient =
        WebClient.builder().baseUrl("http://127.0.0.1:" + ebs.getAddress().getPort()).build();
    return new EbsApiClient(webClient, new EbsApiClientErrorHandler());
  }

  private MockMvc clientSearchMvc() {
    ClientService clientService =
        new ClientService(
            mock(SoaApiClient.class),
            mock(CaabApiClient.class),
            mock(ClientDetailMapper.class),
            ebsApiClient());
    return standaloneSetup(
            new ClientSearchResultsController(
                clientService,
                new SecurityEventLogger(mock(PuiMetricService.class)),
                resultDisplayMapper(),
                searchConstants()))
        .build();
  }

  private static ResultDisplayMapper resultDisplayMapper() {
    var row = new ClientResultRowDisplay();
    row.setFirstName(FORENAME);
    row.setSurname(SURNAME);
    var display = new ClientResultsDisplay();
    display.setContent(List.of(row));
    var mapper = mock(ResultDisplayMapper.class);
    when(mapper.toClientResultsDisplay(any())).thenReturn(display);
    return mapper;
  }

  private static SearchConstants searchConstants() {
    var constants = mock(SearchConstants.class);
    when(constants.getMaxSearchResultsClients()).thenReturn(100);
    return constants;
  }

  private MockMvc counselSearchMvc() {
    return standaloneSetup(
            new CounselSearchController(
                new CounselSearchValidator(),
                new CounselService(ebsApiClient()),
                mock(CounselLookupMapper.class)))
        .build();
  }

  private MockHttpServletRequestBuilder clientSearch() {
    var criteria = new ClientSearchCriteria();
    criteria.setForename(FORENAME);
    criteria.setSurname(SURNAME);
    criteria.setDateOfBirth(DATE_OF_BIRTH);
    criteria.setUniqueIdentifierType(
        UniqueIdentifierTypeConstants.UNIQUE_IDENTIFIER_NATIONAL_INSURANCE_NUMBER);
    criteria.setUniqueIdentifierValue(NATIONAL_INSURANCE_NUMBER);
    return get("/application/client/results")
        .sessionAttr("user", new UserDetail().userId(1).loginId("jane.doe"))
        .sessionAttr("clientSearchCriteria", criteria);
  }

  private MockHttpServletRequestBuilder counselSearch() {
    return post("/counsel/search").param("name", FORENAME + " " + SURNAME);
  }

  private void assertThatTheSearchReachedEbsWithThePersonalData() {
    assertThat(requestsSentToEbs).hasSize(1);
    assertThat(requestsSentToEbs.getFirst().getRawQuery()).contains(FORENAME, SURNAME);
  }

  private void assertThatNoPersonalDataWasLogged() {
    assertThat(appender.list).isNotEmpty();
    assertThat(loggedOutput())
        .doesNotContain(
            FORENAME, SURNAME, DATE_OF_BIRTH, ISO_DATE_OF_BIRTH, NATIONAL_INSURANCE_NUMBER);
  }

  private String loggedOutput() {
    return appender.list.stream()
        .map(event -> new String(encoder.encode(event), StandardCharsets.UTF_8))
        .collect(Collectors.joining("\n"));
  }
}
