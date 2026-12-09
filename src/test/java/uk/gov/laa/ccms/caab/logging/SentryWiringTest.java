package uk.gov.laa.ccms.caab.logging;

import static org.assertj.core.api.Assertions.assertThat;

import io.sentry.Sentry;
import io.sentry.SentryOptions;
import io.sentry.spring.boot4.SentryAutoConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SentryWiringTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(SentryAutoConfiguration.class))
          .withBean(SentryEventScrubber.class);

  @AfterEach
  void closeSentry() {
    Sentry.close();
  }

  @Test
  void staysDisabledWithoutADsn() {
    runner
        .withPropertyValues("sentry.dsn=")
        .run(context -> assertThat(Sentry.isEnabled()).isFalse());
  }

  @Test
  void sendsEveryEventThroughTheScrubberWhenEnabled() {
    runner
        .withPropertyValues("sentry.dsn=https://key@o0.ingest.sentry.io/0")
        .run(
            context -> {
              assertThat(Sentry.isEnabled()).isTrue();
              assertThat(context.getBean(SentryOptions.class).getBeforeSend())
                  .isInstanceOf(SentryEventScrubber.class);
            });
  }
}
