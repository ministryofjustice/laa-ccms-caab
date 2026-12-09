package uk.gov.laa.ccms.caab.config;

import io.sentry.spring7.tracing.SentryTracingFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Sentry settings that application properties cannot express. */
@Configuration
public class SentryConfiguration {

  /**
   * Takes the place of Sentry's tracing filter, which continues any trace a request's sentry-trace
   * and baggage headers name even with tracing off, and puts that baggage in the envelope header
   * after SentryEventScrubber has run.
   */
  @Bean
  public FilterRegistrationBean<SentryTracingFilter> sentryTracingFilter() {
    FilterRegistrationBean<SentryTracingFilter> filter =
        new FilterRegistrationBean<>(new SentryTracingFilter());
    filter.setEnabled(false);
    return filter;
  }
}
