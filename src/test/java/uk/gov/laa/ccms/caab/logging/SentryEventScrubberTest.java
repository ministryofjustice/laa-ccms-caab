package uk.gov.laa.ccms.caab.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.JsonSerializer;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.User;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.WebClientResponseException;

class SentryEventScrubberTest {

  private final SentryEventScrubber scrubber = new SentryEventScrubber();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void dropsExceptionMessagesButKeepsTheUpstreamStatus() {
    WebClientResponseException upstream =
        WebClientResponseException.create(
            HttpStatus.BAD_GATEWAY.value(),
            "Bad Gateway for case 300001234567",
            HttpHeaders.EMPTY,
            new byte[0],
            StandardCharsets.UTF_8);
    IllegalStateException wrapper =
        new IllegalStateException("Could not load client 123456", upstream);
    SentryEvent event = new SentryEvent(wrapper);
    event.setExceptions(List.of(exceptionFor(wrapper), exceptionFor(upstream)));

    scrubber.execute(event, new Hint());

    assertThat(event.getExceptions())
        .extracting(SentryException::getValue)
        .containsExactly(null, "HTTP 502");
  }

  @Test
  void keepsTheLogTemplateButNotTheValuesFilledIntoIt() {
    Message message = new Message();
    message.setMessage("Failed to submit application {}");
    message.setFormatted("Failed to submit application 300001234567");
    message.setParams(List.of("300001234567"));
    SentryEvent event = new SentryEvent();
    event.setMessage(message);

    scrubber.execute(event, new Hint());

    assertThat(event.getMessage().getMessage()).isEqualTo("Failed to submit application {}");
    assertThat(event.getMessage().getFormatted()).isNull();
    assertThat(event.getMessage().getParams()).isNull();
  }

  @Test
  void dropsMessageTextLoggedWithoutArguments() {
    Message message = new Message();
    message.setMessage("Not found: case with case reference: 300001234567");
    message.setFormatted("Not found: case with case reference: 300001234567");
    message.setParams(List.of());
    SentryEvent event = new SentryEvent();
    event.setMessage(message);

    scrubber.execute(event, new Hint());

    assertThat(event.getMessage().getMessage()).isNull();
    assertThat(event.getMessage().getFormatted()).isNull();
  }

  @Test
  void keepsOnlyTheRequestMethod() {
    Request request = new Request();
    request.setMethod("GET");
    request.setUrl("https://caab.example/civil/application/300001234567/view");
    request.setQueryString("clientReference=123456");
    request.setCookies("SESSION=abc");
    request.setHeaders(Map.of("Authorization", "Bearer token"));
    request.setData("surname=Smith");
    request.setApiTarget("graphql");
    request.setBodySize(42L);
    request.setUnknown(Map.of("clientReference", "123456"));
    SentryEvent event = new SentryEvent();
    event.setRequest(request);

    scrubber.execute(event, new Hint());

    assertThat(serialised(event.getRequest())).isEqualTo("{\"method\":\"GET\"}");
  }

  @Test
  void dropsTheTransactionNameBecauseItCanBeTheRawPath() {
    SentryEvent event = new SentryEvent();
    event.setTransaction("GET /civil/application/300001234567/view");

    scrubber.execute(event, new Hint());

    assertThat(event.getTransaction()).isNull();
  }

  @Test
  void dropsUserBreadcrumbsExtrasAndTheLoggingContext() {
    SentryEvent event = new SentryEvent();
    User user = new User();
    user.setIpAddress("10.0.0.1");
    event.setUser(user);
    event.setBreadcrumbs(List.of(new Breadcrumb("Viewed client 123456")));
    event.setExtra("thread_name", "http-nio-8080-exec-1");
    event.getContexts().put("MDC", Map.of("user_id", "pseudonym", "sessionID", "abc"));
    event.getContexts().put("runtime", Map.of("name", "Java"));

    scrubber.execute(event, new Hint());

    assertThat(event.getUser()).isNull();
    assertThat(event.getBreadcrumbs()).isNullOrEmpty();
    assertThat(event.getExtras()).isNullOrEmpty();
    assertThat(event.getContexts().get("MDC")).isNull();
    assertThat(event.getContexts().get("runtime")).isNotNull();
  }

  @Test
  void tagsTheEventWithTheRequestIdOnly() {
    MDC.put(SentryEventScrubber.REQUEST_ID, "req-123");
    MDC.put("sessionID", "abc");
    SentryEvent event = new SentryEvent();
    event.setTag("user_id", "pseudonym");
    event.setTag("sessionID", "abc");

    scrubber.execute(event, new Hint());

    assertThat(event.getTags()).containsExactly(Map.entry("request_id", "req-123"));
  }

  private static String serialised(Request request) {
    StringWriter json = new StringWriter();
    try {
      new JsonSerializer(new SentryOptions()).serialize(request, json);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return json.toString();
  }

  private static SentryException exceptionFor(Throwable throwable) {
    SentryException exception = new SentryException();
    String name = throwable.getClass().getName();
    String module = throwable.getClass().getPackageName();
    exception.setModule(module);
    exception.setType(name.substring(module.length() + 1));
    exception.setValue(throwable.getMessage());
    return exception;
  }
}
