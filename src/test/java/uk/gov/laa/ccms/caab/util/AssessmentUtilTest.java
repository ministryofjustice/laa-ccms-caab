package uk.gov.laa.ccms.caab.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentAttribute.APPLICATION_CASE_REF;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentEntityType.GLOBAL;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MEANS;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MEANS_PREPOP;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MERITS;
import static uk.gov.laa.ccms.caab.constants.assessment.AssessmentName.MERITS_PREPOP;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentAttributeDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentEntityDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentEntityTypeDetail;
import uk.gov.laa.ccms.caab.assessment.model.AssessmentRelationshipDetail;
import uk.gov.laa.ccms.caab.constants.assessment.AssessmentRelationship;
import uk.gov.laa.ccms.caab.logging.LogCapture;

public class AssessmentUtilTest {

  @ParameterizedTest
  @CsvSource({
    "CASE123, CASE123, CASE123, true", // valid case reference
    "CASE123, DIFFERENT_CASE, DIFFERENT_CASE, false", // invalid case reference
    "CASE123, CASE123, DIFFERENT_CASE, false", // mismatched attributes
    "CASE123, , , false" // no attributes
  })
  void testIsAssessmentReferenceConsistent(
      final String caseReferenceNumber,
      final String entityName,
      final String attributeValue,
      final boolean expected) {
    final AssessmentDetail assessment = new AssessmentDetail();
    assessment.setCaseReferenceNumber(caseReferenceNumber);

    final AssessmentEntityDetail globalEntity = new AssessmentEntityDetail();
    globalEntity.setName(entityName);

    if (attributeValue != null && !attributeValue.isEmpty()) {
      final AssessmentAttributeDetail attributeDetail = new AssessmentAttributeDetail();
      attributeDetail.setName(APPLICATION_CASE_REF.name());
      attributeDetail.setValue(attributeValue);
      globalEntity.setAttributes(Collections.singletonList(attributeDetail));
    } else {
      globalEntity.setAttributes(Collections.emptyList());
    }

    final AssessmentEntityTypeDetail globalEntityType = new AssessmentEntityTypeDetail();
    globalEntityType.setName(GLOBAL.getType());
    globalEntityType.setEntities(Collections.singletonList(globalEntity));

    assessment.setEntityTypes(Collections.singletonList(globalEntityType));

    final boolean result = AssessmentUtil.isAssessmentReferenceConsistent(assessment);
    assertEquals(expected, result);
  }

  @ParameterizedTest
  @CsvSource({
    "UNCERTAIN_VALUE_STRING, TEXT, ",
    "invalidDate, DATE, invalidDate",
    "invalidCurrency, CURRENCY, invalidCurrency",
    "invalidNumber, NUMBER, invalidNumber",
  })
  void testGetFormattedAttributeValue_CatchBlocks(
      final String value, final String type, final String expected) {
    final AssessmentAttributeDetail attribute = new AssessmentAttributeDetail();
    attribute.setValue(value);
    attribute.setType(type);

    final String result = AssessmentUtil.getFormattedAttributeValue(attribute);
    assertEquals(expected, result);
  }

  @ParameterizedTest
  @CsvSource({
    // OPA date attributes (e.g. opponent DOB) are stored as dd-MM-yyyy by AssessmentMapper.
    "09-06-2026, DATE, 09/06/2026",
    "31-12-2024, DATE, 31/12/2024",
    // ISO yyyy-MM-dd values must still be supported (fallback parse).
    "2023-07-15, DATE, 15/07/2023",
  })
  void testGetFormattedAttributeValue_dateFormats(
      final String value, final String type, final String expected) {
    final AssessmentAttributeDetail attribute = new AssessmentAttributeDetail();
    attribute.setValue(value);
    attribute.setType(type);

    assertEquals(expected, AssessmentUtil.getFormattedAttributeValue(attribute));
  }

  @Test
  void testGetNonFinancialAssessmentNamesIncludingPrepop_returnsCorrectNames() {
    final List<String> expectedAssessmentNames =
        List.of(MEANS.getName(), MEANS_PREPOP.getName(), MERITS.getName(), MERITS_PREPOP.getName());

    final List<String> result = AssessmentUtil.getNonFinancialAssessmentNamesIncludingPrepop();

    assertNotNull(result);
    assertEquals(expectedAssessmentNames, result);
  }

  @Test
  @DisplayName(
      "getEntityRelationship returns correct relationship detail when relationship matches")
  void testGetEntityRelationship_ReturnsCorrectDetailWhenRelationshipMatches() {
    final AssessmentRelationshipDetail relationshipDetail = new AssessmentRelationshipDetail();
    relationshipDetail.setName("opponentotherparties");

    final AssessmentEntityDetail entity = new AssessmentEntityDetail();
    entity.setRelations(Collections.singletonList(relationshipDetail));

    final AssessmentRelationship relationship = AssessmentRelationship.OPPONENT;
    final AssessmentRelationshipDetail result =
        AssessmentUtil.getEntityRelationship(entity, relationship);

    assertEquals(relationshipDetail, result);
  }

  @Test
  @DisplayName("getEntityRelationship returns null when relationship does not match")
  void testGetEntityRelationship_ReturnsNullWhenRelationshipDoesNotMatch() {
    final AssessmentRelationshipDetail relationshipDetail = new AssessmentRelationshipDetail();
    relationshipDetail.setName("parent");

    final AssessmentEntityDetail entity = new AssessmentEntityDetail();
    entity.setRelations(Collections.singletonList(relationshipDetail));

    final AssessmentRelationship relationship = AssessmentRelationship.PROCEEDING;
    final AssessmentRelationshipDetail result =
        AssessmentUtil.getEntityRelationship(entity, relationship);

    assertNull(result);
  }

  @Test
  @DisplayName("getEntityRelationship returns null when entity is null")
  void testGetEntityRelationship_ReturnsNullWhenEntityIsNull() {
    final AssessmentRelationship relationship = AssessmentRelationship.OPPONENT;

    final AssessmentRelationshipDetail result =
        AssessmentUtil.getEntityRelationship(null, relationship);
    assertNull(result);
  }

  @Test
  @DisplayName("getEntityRelationship returns null when relationship is null")
  void testGetEntityRelationship_ReturnsNullWhenRelationshipIsNull() {
    final AssessmentEntityDetail entity = new AssessmentEntityDetail();
    entity.setRelations(Collections.emptyList());
    final AssessmentRelationshipDetail result = AssessmentUtil.getEntityRelationship(entity, null);
    assertNull(result);
  }

  @Test
  @DisplayName("getRelatedEntities returns correct entities when relationship matches")
  void testGetRelatedEntities_ReturnsCorrectEntitiesWhenRelationshipMatches() {
    final AssessmentEntityDetail entityDetail = new AssessmentEntityDetail();
    entityDetail.setName("Entity1");

    final AssessmentEntityTypeDetail entityTypeDetail = new AssessmentEntityTypeDetail();
    entityTypeDetail.setName("proceeding");
    entityTypeDetail.setEntities(Collections.singletonList(entityDetail));

    final AssessmentDetail assessment = new AssessmentDetail();
    assessment.setEntityTypes(Collections.singletonList(entityTypeDetail));

    final AssessmentRelationshipDetail relationshipDetail = new AssessmentRelationshipDetail();
    relationshipDetail.setName("PROCEEDING");

    final List<AssessmentEntityDetail> result =
        AssessmentUtil.getRelatedEntities(relationshipDetail, assessment);

    assertEquals(1, result.size());
    assertEquals(entityDetail, result.getFirst());
  }

  @Test
  @DisplayName("getRelatedEntities returns empty list when relationship does not match")
  void testGetRelatedEntities_ReturnsEmptyListWhenRelationshipDoesNotMatch() {
    final AssessmentEntityDetail entityDetail = new AssessmentEntityDetail();
    entityDetail.setName("Entity1");

    final AssessmentEntityTypeDetail entityTypeDetail = new AssessmentEntityTypeDetail();
    entityTypeDetail.setName("opponent");
    entityTypeDetail.setEntities(Collections.singletonList(entityDetail));

    final AssessmentDetail assessment = new AssessmentDetail();
    assessment.setEntityTypes(Collections.singletonList(entityTypeDetail));

    final AssessmentRelationshipDetail relationshipDetail = new AssessmentRelationshipDetail();
    relationshipDetail.setName("PROCEEDING");

    final List<AssessmentEntityDetail> result =
        AssessmentUtil.getRelatedEntities(relationshipDetail, assessment);

    assertTrue(result.isEmpty());
  }

  @Test
  @DisplayName("getRelatedEntities returns empty list when assessment has no entity types")
  void testGetRelatedEntities_ReturnsEmptyListWhenNoEntityTypes() {
    final AssessmentDetail assessment = new AssessmentDetail();
    assessment.setEntityTypes(Collections.emptyList());

    final AssessmentRelationshipDetail relationshipDetail = new AssessmentRelationshipDetail();
    relationshipDetail.setName("PROCEEDING");

    final List<AssessmentEntityDetail> result =
        AssessmentUtil.getRelatedEntities(relationshipDetail, assessment);

    assertTrue(result.isEmpty());
  }

  @Test
  void aMismatchedAttributeValueIsNotLogged() {
    final AssessmentDetail assessment = new AssessmentDetail();
    assessment.setCaseReferenceNumber("CASE123");
    final AssessmentEntityDetail globalEntity = new AssessmentEntityDetail();
    globalEntity.setName("CASE123");
    final AssessmentAttributeDetail attributeDetail = new AssessmentAttributeDetail();
    attributeDetail.setName(APPLICATION_CASE_REF.name());
    attributeDetail.setValue("typed-by-the-user");
    globalEntity.setAttributes(Collections.singletonList(attributeDetail));
    final AssessmentEntityTypeDetail globalEntityType = new AssessmentEntityTypeDetail();
    globalEntityType.setName(GLOBAL.getType());
    globalEntityType.setEntities(Collections.singletonList(globalEntity));
    assessment.setEntityTypes(Collections.singletonList(globalEntityType));

    try (var logs = new LogCapture(AssessmentUtil.class)) {
      AssessmentUtil.isAssessmentReferenceConsistent(assessment);

      assertThat(logs.text()).contains("CORRUPTED", "CASE123");
      assertThat(logs.text()).doesNotContain("typed-by-the-user");
    }
  }

  @Test
  void anUnparsableStoredDateIsNotLogged() {
    final AssessmentAttributeDetail attribute = new AssessmentAttributeDetail();
    attribute.setValue("31-31-1980");
    attribute.setType("DATE");

    try (var logs = new LogCapture(AssessmentUtil.class)) {
      AssessmentUtil.getFormattedAttributeValue(attribute);

      assertThat(logs.text()).contains("Unable to parse stored date");
      assertThat(logs.text()).doesNotContain("31-31-1980");
    }
  }
}
