package uk.gov.laa.ccms.caab.advice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import ch.qos.logback.classic.Level;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import uk.gov.laa.ccms.caab.logging.LogCapture;

class ClientDisconnectedTest {

  private final MockMvc mockMvc =
      MockMvcBuilders.standaloneSetup(new DownloadController())
          .setControllerAdvice(new GlobalExceptionHandler())
          .build();

  @ParameterizedTest
  @ValueSource(strings = {"/aborted", "/not-usable"})
  void rendersNoErrorPageAndLogsNoError(final String path) throws Exception {
    try (LogCapture logs = new LogCapture(GlobalExceptionHandler.class)) {
      final var result = mockMvc.perform(get(path)).andReturn();

      assertThat(result.getModelAndView()).isNull();
      assertThat(logs.levels()).containsExactly(Level.DEBUG);
    }
  }

  @Test
  void aFailedOutboundConnectionIsStillAnError() throws Exception {
    try (LogCapture logs = new LogCapture(GlobalExceptionHandler.class)) {
      final var result = mockMvc.perform(get("/outbound-reset")).andReturn();

      assertThat(result.getModelAndView().getViewName()).isEqualTo("error");
      assertThat(logs.levels()).containsExactly(Level.ERROR);
    }
  }

  @Controller
  static class DownloadController {

    @GetMapping("/aborted")
    void aborted(final HttpServletResponse response) throws IOException {
      response.getOutputStream().write(1);
      throw new ClientAbortException(new IOException("Broken pipe"));
    }

    @GetMapping("/not-usable")
    void notUsable(final HttpServletResponse response) throws IOException {
      throw new AsyncRequestNotUsableException("Response not usable");
    }

    @GetMapping("/outbound-reset")
    void outboundReset(final HttpServletResponse response) throws IOException {
      throw new IOException("Connection reset by peer");
    }
  }
}
