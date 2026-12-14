package uk.gov.laa.ccms.caab.model.summary;

import java.util.List;

/** Immutable display snapshot shared by the outcome summary and legacy-style print view. */
public record OutcomeSummaryDisplay(
    String caseReference, Integer providerId, List<Section> sections, Section discharge) {

  /** Level zero continues a section without a heading; columns identify grouped tabular values. */
  public record Section(String titleKey, int level, List<Row> rows, List<String> columns) {
    public Section(String titleKey, int level, List<Row> rows) {
      this(titleKey, level, rows, List.of());
    }
  }

  /** Localised row label and formatted values, escaped by the view. */
  public record Row(String labelKey, String value, List<String> additionalValues) {
    public Row(String labelKey, String value) {
      this(labelKey, value, List.of());
    }
  }
}
