package uk.gov.laa.ccms.caab.client;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.test.StepVerifier;
import uk.gov.laa.ccms.caab.logging.LogCapture;

class NotFoundLoggingTest {

  @Test
  void aMissingCaseIsReturnedAsNotFoundWithoutLoggingAnError() {
    try (LogCapture logs = new LogCapture(AbstractApiClientErrorHandler.class)) {
      StepVerifier.create(
              new EbsApiClientErrorHandler()
                  .handleNotFoundError(
                      ClientResponse.create(HttpStatus.NOT_FOUND).build(),
                      "Case detail",
                      "case reference",
                      "300001"))
          .expectErrorSatisfies(
              error ->
                  assertThat(((EbsApiClientException) error).hasHttpStatus(HttpStatus.NOT_FOUND))
                      .isTrue())
          .verify();

      assertThat(logs.text()).isEqualTo("Not found: Case detail with case reference: 300001");
      assertThat(logs.levels()).containsExactly(Level.INFO);
    }
  }
}
