package uk.gov.laa.ccms.caab.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ACTIVE_CASE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CASE;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import uk.gov.laa.ccms.caab.bean.ActiveCase;
import uk.gov.laa.ccms.caab.logging.HandledException;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;

@DisplayName("Submitted case client interceptor")
class SubmittedCaseClientInterceptorTest {

  private SecurityEventLogger securityEventLogger;
  private SubmittedCaseClientInterceptor interceptor;

  private MockHttpSession session;
  private MockHttpServletRequest request;
  private MockHttpServletResponse response;

  @BeforeEach
  void setUp() {
    securityEventLogger = mock(SecurityEventLogger.class);
    interceptor = new SubmittedCaseClientInterceptor(securityEventLogger);
    session = new MockHttpSession();
    request = new MockHttpServletRequest("GET", "/application/sections/client/details/summary");
    request.setSession(session);
    response = new MockHttpServletResponse();
  }

  private static ActiveCase draft() {
    return ActiveCase.builder().caseReferenceNumber("DRAFT").draftApplication(true).build();
  }

  private static ActiveCase submitted() {
    return ActiveCase.builder().caseReferenceNumber("SUBMITTED").build();
  }

  @Test
  @DisplayName("A draft application's client is allowed")
  void allowsDraftApplication() throws Exception {
    session.setAttribute(ACTIVE_CASE, draft());

    assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    verify(securityEventLogger, never()).authorisationDenied(request);
  }

  @Test
  @DisplayName("A draft opened after a submitted case is still allowed")
  void allowsDraftAfterSubmittedCase() throws Exception {
    session.setAttribute(CASE, new ApplicationDetail().caseReferenceNumber("SUBMITTED"));
    session.setAttribute(ACTIVE_CASE, draft());

    assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    verify(securityEventLogger, never()).authorisationDenied(request);
  }

  @Test
  @DisplayName("The open submitted case's client is refused and logged")
  void refusesSubmittedCase() throws Exception {
    session.setAttribute(CASE, new ApplicationDetail().caseReferenceNumber("SUBMITTED"));
    session.setAttribute(ACTIVE_CASE, submitted());

    assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
    assertThat(response.getRedirectedUrl()).isEqualTo("/home");
    assertThat(RefusedActionSession.consumeNotAuthorised(session)).isTrue();
    assertThat(HandledException.isMarked(request)).isTrue();
    verify(securityEventLogger).authorisationDenied(request);
  }

  @Test
  @DisplayName("A submitted active case is refused after the submitted case leaves the session")
  void refusesSubmittedActiveCaseWithoutCase() throws Exception {
    session.setAttribute(ACTIVE_CASE, submitted());

    assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
    verify(securityEventLogger).authorisationDenied(request);
  }

  @Test
  @DisplayName("An active amendment continues to the amendment-specific guard")
  void allowsActiveAmendment() throws Exception {
    session.setAttribute(
        ACTIVE_CASE, ActiveCase.builder().caseReferenceNumber("AMENDED").amendment(true).build());

    assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    verify(securityEventLogger, never()).authorisationDenied(request);
  }

  @Test
  @DisplayName("A submitted case with no active case yet is refused")
  void refusesSubmittedCaseWithoutActiveCase() throws Exception {
    session.setAttribute(CASE, new ApplicationDetail().caseReferenceNumber("SUBMITTED"));

    assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
    verify(securityEventLogger).authorisationDenied(request);
  }
}
