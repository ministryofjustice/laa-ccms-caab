package uk.gov.laa.ccms.caab.model.csp;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/** Browser Content Security Policy violation report payload. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class CspReport {

  @JsonProperty("csp-report")
  private Violation cspReport;

  private Violation body;

  public Violation getViolation() {
    return cspReport != null ? cspReport : body;
  }

  /** CSP violation fields from either the legacy report-uri or Reporting API shape. */
  @Data
  @JsonIgnoreProperties(ignoreUnknown = true)
  public static class Violation {

    @JsonProperty("document-uri")
    @JsonAlias("documentURL")
    private String documentUri;

    @JsonProperty("referrer")
    private String referrer;

    @JsonProperty("violated-directive")
    private String violatedDirective;

    @JsonProperty("effective-directive")
    @JsonAlias("effectiveDirective")
    private String effectiveDirective;

    @JsonProperty("original-policy")
    @JsonAlias("originalPolicy")
    private String originalPolicy;

    @JsonProperty("blocked-uri")
    @JsonAlias("blockedURL")
    private String blockedUri;

    @JsonProperty("source-file")
    @JsonAlias("sourceFile")
    private String sourceFile;

    @JsonProperty("line-number")
    @JsonAlias("lineNumber")
    private Integer lineNumber;

    @JsonProperty("column-number")
    @JsonAlias("columnNumber")
    private Integer columnNumber;

    @JsonProperty("status-code")
    @JsonAlias("statusCode")
    private Integer statusCode;

    @JsonProperty("disposition")
    private String disposition;

    @JsonProperty("script-sample")
    @JsonAlias("sample")
    private String scriptSample;
  }
}
