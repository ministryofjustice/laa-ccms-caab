package uk.gov.laa.ccms.caab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentFormData;
import uk.gov.laa.ccms.caab.bean.opponent.IndividualOpponentOtherDetailsFormData;
import uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData;
import uk.gov.laa.ccms.caab.client.CaabApiClient;
import uk.gov.laa.ccms.caab.client.CaabApiClientException;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.LiablePartiesDisplayMapper;
import uk.gov.laa.ccms.caab.mapper.OpponentMapper;
import uk.gov.laa.ccms.caab.mapper.OpponentMapperImpl;
import uk.gov.laa.ccms.caab.mapper.context.LiablePartiesMappingContext;
import uk.gov.laa.ccms.caab.model.BaseAwardDetail;
import uk.gov.laa.ccms.caab.model.CaseOutcomeDetail;
import uk.gov.laa.ccms.caab.model.CostAwardDetail;
import uk.gov.laa.ccms.caab.model.FinancialAwardDetail;
import uk.gov.laa.ccms.caab.model.LandAwardDetail;
import uk.gov.laa.ccms.caab.model.LiablePartyDetail;
import uk.gov.laa.ccms.caab.model.OpponentDetail;
import uk.gov.laa.ccms.caab.model.OtherAssetAwardDetail;
import uk.gov.laa.ccms.caab.model.sections.LiablePartiesDisplay;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;

@ExtendWith(MockitoExtension.class)
class CaseOutcomeLiablePartiesTest {
  @Mock private CaabApiClient caabApiClient;
  @Mock private LookupService lookupService;
  @Mock private LiablePartiesDisplayMapper liablePartiesDisplayMapper;
  @Spy private OpponentMapper opponentMapper = new OpponentMapperImpl();
  @Spy @InjectMocks private CaseOutcomeService service;

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void loadsBothEditFormsFromTheSelectedAward(String path) {
    final var opponent = editableIndividual();
    stubEditableIndividual(path, opponent);

    final var flow = service.getIndividualLiableParty("300000001", 123, path, 7, 11);

    assertThat(flow.getOpponentId()).isEqualTo(11);
    assertThat(flow.isEditing()).isTrue();
    assertThat(flow.getContactDetails().getTitle()).isEqualTo("MS");
    assertThat(flow.getContactDetails().getFirstName()).isEqualTo("Existing");
    assertThat(flow.getContactDetails().getDateOfBirth()).isEqualTo("01/02/2000");
    assertThat(flow.getContactDetails().getAddressLine1()).isEqualTo("High Street");
    assertThat(flow.getOtherDetails().getEmployerName()).isEqualTo("Existing employer");
    assertThat(flow.getOtherDetails().getAssessedIncome()).isEqualTo("123.45");
    assertThat(flow.getOtherDetails().getAssessmentDate()).isEqualTo("01/02/2020");
    assertThat(flow.getContactDetails().getLegalAided()).isNull();
    assertThat(flow.getOtherDetails().getCourtOrderedMeansAssessment()).isNull();
    assertThat(flow.isContactDetailsComplete()).isFalse();
  }

  @Test
  void updatingContactsRetainsThePersistedOtherDetails() {
    final var existing = editableIndividual();
    stubEditableIndividual("land", existing);
    final var form = new IndividualOpponentFormData();
    form.setTitle("MR");
    form.setFirstName("Changed");
    form.setSurname("Name");
    form.setOtherInformation("Must not overwrite persisted other details");
    when(caabApiClient.updateAwardLiableParty(
            org.mockito.ArgumentMatchers.eq(42), org.mockito.ArgumentMatchers.eq("LAND"),
            org.mockito.ArgumentMatchers.eq(7), org.mockito.ArgumentMatchers.eq(11),
            org.mockito.ArgumentMatchers.eq("user1"), org.mockito.ArgumentMatchers.any()))
        .thenReturn(Mono.empty());

    service.updateIndividualLiablePartyContactDetails(
        "300000001", 123, "land", 7, 11, "user1", form);

    final var captor = org.mockito.ArgumentCaptor.forClass(OpponentDetail.class);
    verify(caabApiClient)
        .updateAwardLiableParty(
            org.mockito.ArgumentMatchers.eq(42), org.mockito.ArgumentMatchers.eq("LAND"),
            org.mockito.ArgumentMatchers.eq(7), org.mockito.ArgumentMatchers.eq(11),
            org.mockito.ArgumentMatchers.eq("user1"), captor.capture());
    assertThat(captor.getValue().getFirstName()).isEqualTo("Changed");
    assertThat(captor.getValue().getEmployerName()).isEqualTo("Existing employer");
    assertThat(captor.getValue().getAssessedIncome()).isEqualByComparingTo("123.45");
    assertThat(captor.getValue().getOtherInformation()).isEqualTo("Existing information");
    assertThat(existing.getFirstName()).isEqualTo("Existing");
  }

  @Test
  void updatingOtherDetailsRetainsLatestPersistedContactsAndAllowsClearing() {
    final var existing = editableIndividual();
    stubEditableIndividual("land", existing);
    final var form = new IndividualOpponentOtherDetailsFormData();
    form.setOtherInformation("Changed information");
    when(caabApiClient.updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing))
        .thenReturn(Mono.empty());

    service.updateIndividualLiablePartyOtherDetails("300000001", 123, "land", 7, 11, "user1", form);

    verify(caabApiClient).updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing);
    assertThat(existing.getFirstName()).isEqualTo("Existing");
    assertThat(existing.getEmployerName()).isNull();
    assertThat(existing.getAssessedIncome()).isNull();
    assertThat(existing.getAssessmentDate()).isNull();
    assertThat(existing.getOtherInformation()).isEqualTo("Changed information");
  }

  @ParameterizedTest
  @ValueSource(strings = {"imported", "shared", "organisation", "unrelated"})
  void editLoadRejectsReadOnlyWrongTypeOrUnrelatedOpponents(String kind) {
    final var existing = editableIndividual();
    switch (kind) {
      case "imported" -> existing.setEbsId("12345");
      case "shared" -> existing.setSharedInd(true);
      case "organisation" -> existing.setType("Organisation");
      case "unrelated" -> existing.setId(99);
      default -> throw new IllegalArgumentException(kind);
    }
    stubEditableIndividual("land", existing);
    assertThatThrownBy(() -> service.getIndividualLiableParty("300000001", 123, "land", 7, 11))
        .isInstanceOf(CaabApplicationException.class);
  }

  private OpponentDetail editableIndividual() {
    return new OpponentDetail()
        .id(11)
        .type("Individual")
        .ebsId("AWARDLP1")
        .title("MS")
        .firstName("Existing")
        .surname("Name")
        .dateOfBirth(uk.gov.laa.ccms.caab.util.DateUtils.convertToDate("01/02/2000"))
        .address(new uk.gov.laa.ccms.caab.model.AddressDetail().addressLine1("High Street"))
        .employerName("Existing employer")
        .assessedIncome(new BigDecimal("123.45"))
        .assessmentDate(uk.gov.laa.ccms.caab.util.DateUtils.convertToDate("01/02/2020"))
        .otherInformation("Existing information");
  }

  private void stubEditableIndividual(String path, OpponentDetail opponent) {
    final var outcome = outcome();
    stubOutcome(outcome);
    when(caabApiClient.getAwardLiableParties(42, award(outcome, path).getAwardType(), 7))
        .thenReturn(Mono.just(List.of(opponent)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void mapsBothPagesAndUsesAtomicAwardEndpoint(String path) {
    final var outcome = outcome();
    stubOutcome(outcome);
    final var contact = new IndividualOpponentFormData();
    contact.setTitle("MS");
    contact.setFirstName("Jane");
    contact.setSurname("Smith");
    contact.setDateOfBirth("01/02/2000");
    contact.setRelationshipToCase("OPPONENT");
    contact.setRelationshipToClient("OTHER");
    contact.setAddressLine1("High Street");
    contact.setCountry("GBR");
    contact.setPostcode("SW1A 1AA");
    contact.setLegalAided(true);
    contact.setCertificateNumber("CERT/123");
    final var other = new IndividualOpponentOtherDetailsFormData();
    other.setEmploymentStatus("EMPLOYED");
    other.setEmployerName("Acme");
    other.setEmployerAddress("Employer address");
    other.setCourtOrderedMeansAssessment(false);
    other.setAssessedIncome("123.45");
    other.setAssessedIncomeFrequency("MONTHLY");
    other.setAssessedAssets("2000");
    other.setAssessmentDate("01/02/2030");
    other.setOtherInformation("Other information");
    final var captor = org.mockito.ArgumentCaptor.forClass(OpponentDetail.class);
    when(caabApiClient.createAwardLiableParty(
            org.mockito.ArgumentMatchers.eq(42),
            org.mockito.ArgumentMatchers.eq(award(outcome, path).getAwardType()),
            org.mockito.ArgumentMatchers.eq(7),
            org.mockito.ArgumentMatchers.eq("user1"),
            org.mockito.ArgumentMatchers.any()))
        .thenReturn(Mono.empty());

    service.createIndividualLiableParty("300000001", 123, path, 7, "user1", contact, other);

    verify(caabApiClient)
        .createAwardLiableParty(
            org.mockito.ArgumentMatchers.eq(42),
            org.mockito.ArgumentMatchers.eq(award(outcome, path).getAwardType()),
            org.mockito.ArgumentMatchers.eq(7),
            org.mockito.ArgumentMatchers.eq("user1"),
            captor.capture());
    final var payload = captor.getValue();
    assertThat(payload.getFirstName()).isEqualTo("Jane");
    assertThat(payload.getSurname()).isEqualTo("Smith");
    assertThat(payload.getType()).isEqualTo("Individual");
    assertThat(payload.getAddress().getAddressLine1()).isEqualTo("High Street");
    assertThat(payload.getLegalAided().get()).isTrue();
    assertThat(payload.getCertificateNumber()).isEqualTo("CERT/123");
    assertThat(payload.getEmploymentStatus()).isEqualTo("EMPLOYED");
    assertThat(payload.getEmployerName()).isEqualTo("Acme");
    assertThat(payload.getEmployerAddress()).isEqualTo("Employer address");
    assertThat(payload.getCourtOrderedMeansAssessment().get()).isFalse();
    assertThat(payload.getAssessedIncome()).isEqualByComparingTo("123.45");
    assertThat(payload.getAssessedIncomeFrequency()).isEqualTo("MONTHLY");
    assertThat(payload.getAssessedAssets()).isEqualByComparingTo("2000");
    assertThat(new java.text.SimpleDateFormat("dd/MM/yyyy").format(payload.getAssessmentDate()))
        .isEqualTo("01/02/2030");
    assertThat(payload.getOtherInformation()).isEqualTo("Other information");
    verifyNoInteractions(lookupService, liablePartiesDisplayMapper);
  }

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void savingToAnUnknownAwardDoesNotCallAnyWriteApi(String path) {
    stubOutcome(outcome());
    assertThatThrownBy(
            () ->
                service.createIndividualLiableParty(
                    "300000001",
                    123,
                    path,
                    999,
                    "user1",
                    new IndividualOpponentFormData(),
                    new IndividualOpponentOtherDetailsFormData()))
        .isInstanceOf(CaabApplicationException.class);
    verifyNoInteractions(caabApiClient, opponentMapper);
  }

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void createsOrganisationThroughTheAtomicAwardEndpoint(String path) {
    final var outcome = outcome();
    stubOutcome(outcome);
    final var organisation = new uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData();
    organisation.setOrganisationName("Test Valley Borough Council");
    organisation.setOrganisationType("LA");
    organisation.setShared(true);
    organisation.setPartyId("ORG-1");
    organisation.setRelationshipToCase("OPP");
    organisation.setRelationshipToClient("OTHER");
    organisation.setCity("Andover");
    final var captor = org.mockito.ArgumentCaptor.forClass(OpponentDetail.class);
    when(caabApiClient.createAwardLiableParty(
            org.mockito.ArgumentMatchers.eq(42),
            org.mockito.ArgumentMatchers.eq(award(outcome, path).getAwardType()),
            org.mockito.ArgumentMatchers.eq(7),
            org.mockito.ArgumentMatchers.eq("user1"),
            captor.capture()))
        .thenReturn(Mono.empty());

    service.createOrganisationLiableParty("300000001", 123, path, 7, "user1", organisation);

    final var payload = captor.getValue();
    assertThat(payload.getType()).isEqualTo("Organisation");
    assertThat(payload.getOrganisationName()).isEqualTo("Test Valley Borough Council");
    assertThat(payload.getOrganisationType()).isEqualTo("LA");
    assertThat(payload.getSharedInd()).isTrue();
    assertThat(payload.getEbsId()).isEqualTo("ORG-1");
    assertThat(payload.getRelationshipToCase()).isEqualTo("OPP");
    assertThat(payload.getRelationshipToClient()).isEqualTo("OTHER");
    assertThat(payload.getAddress().getCity()).isEqualTo("Andover");
    verifyNoInteractions(lookupService, liablePartiesDisplayMapper);
  }

  @Test
  void creatingAnOrganisationOnAnUnknownAwardDoesNotCallAnyWriteApi() {
    stubOutcome(outcome());
    assertThatThrownBy(
            () ->
                service.createOrganisationLiableParty(
                    "300000001",
                    123,
                    "land",
                    999,
                    "user1",
                    new uk.gov.laa.ccms.caab.bean.opponent.OrganisationOpponentFormData()))
        .isInstanceOf(CaabApplicationException.class);
    verifyNoInteractions(caabApiClient, opponentMapper);
  }

  @ParameterizedTest
  @CsvSource({
    // Organisations from the search are matched by party or shared EBS id.
    "ORG-1,ORGANISATION,true,ORG-1,,Other,,true",
    "ORG-1,Organisation,true,,ORG-1,Other,,true",
    "ORG-1,Organisation,false,ORG-1,,Other,,false",
    "ORG-1,Organisation,false,12345,ORG-1,Other,,true",
    "ORG-1,Organisation,,12345,ORG-1,Other,,true",
    "ORG-1,Individual,true,ORG-1,,Acme Ltd,,false",
    "ORG-1,Organisation,true,ORG-2,,Other,,false",
    "ORG-1,Organisation,true,ORG-2,ORG-2,Acme Ltd,,false",
    "ORG-1,Organisation,true,ORG-2,,Acme Ltd,,false",
    // Names are compared when either organisation was entered by the user.
    "ORG-1,Organisation,false,AWARDLP1,,'  ACME   ltd ',,true",
    ",Organisation,false,AWARDLP1,,'  ACME   ltd ',,true",
    ",Organisation,true,ORG-2,ORG-2,Acme Ltd,,true",
    ",Organisation,false,AWARDLP1,,Acme Ltd,11,false",
    ",Organisation,false,AWARDLP1,,Acme,,false",
    ",Individual,false,AWARDLP1,,Acme Ltd,,false"
  })
  void detectsOrganisationsAlreadyLinkedToTheAwardByPartyIdOrName(
      String submittedPartyId,
      String type,
      Boolean shared,
      String ebsId,
      String partyId,
      String name,
      Integer excludeOpponentId,
      boolean expected) {
    stubOutcome(linkedOutcome());
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7))
        .thenReturn(
            Mono.just(
                List.of(
                    new OpponentDetail()
                        .id(11)
                        .type(type)
                        .sharedInd(shared)
                        .ebsId(ebsId)
                        .partyId(partyId)
                        .organisationName(name))));
    final var organisation = new OrganisationOpponentFormData();
    organisation.setPartyId(submittedPartyId);
    organisation.setOrganisationName("Acme Ltd");

    assertThat(
            service.hasDuplicateOrganisationLiableParty(
                "300000001", 123, "land", 7, organisation, excludeOpponentId))
        .isEqualTo(expected);
  }

  @Test
  void blankPartyIdAndNameAreNeverTreatedAsAlreadyLinked() {
    stubOutcome(linkedOutcome());
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7))
        .thenReturn(
            Mono.just(
                List.of(
                    new OpponentDetail()
                        .id(11)
                        .type("Organisation")
                        .sharedInd(true)
                        .ebsId(" ")
                        .organisationName(" "))));
    final var organisation = new OrganisationOpponentFormData();
    organisation.setPartyId(" ");
    organisation.setOrganisationName(" ");

    assertThat(
            service.hasDuplicateOrganisationLiableParty(
                "300000001", 123, "land", 7, organisation, null))
        .isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "Organisation,AWARDLP1,false,true",
    "Organisation,awardlp1,false,true",
    "Organisation,AWARDLP1,true,false",
    "Organisation,12345,false,false",
    "ORGANISATION,12345,false,false"
  })
  void loadsAnAwardOrganisationMarkingOnlyAwardCreatedOnesEditable(
      String type, String ebsId, boolean shared, boolean editable) {
    final var opponent = awardOrganisation().type(type).ebsId(ebsId).sharedInd(shared);
    stubEditableIndividual("land", opponent);
    when(lookupService.getCommonValue(
            uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_ORGANISATION_TYPES,
            "LA"))
        .thenReturn(
            Mono.just(Optional.of(new CommonLookupValueDetail().code("LA").description("Local"))));
    when(lookupService.getCountry("GBR"))
        .thenReturn(
            Mono.just(Optional.of(new CommonLookupValueDetail().code("GBR").description("UK"))));

    final var form = service.getOrganisationLiableParty("300000001", 123, "land", 7, 11);

    assertThat(form.getId()).isEqualTo(11);
    assertThat(form.getOrganisationName()).isEqualTo("Acme Ltd");
    assertThat(form.getOrganisationTypeDisplayValue()).isEqualTo("Local");
    assertThat(form.getCountryDisplayValue()).isEqualTo("UK");
    assertThat(form.getAddressLine1()).isEqualTo("High Street");
    assertThat(form.getEditable()).isEqualTo(editable);
    assertThat(form.getShared()).isEqualTo(shared);
  }

  @Test
  void organisationWithoutTypeOrAddressHasNoDisplayValuesOrLookups() {
    final var opponent = awardOrganisation().organisationType(null).address(null);
    stubEditableIndividual("land", opponent);

    final var form = service.getOrganisationLiableParty("300000001", 123, "land", 7, 11);

    assertThat(form.getOrganisationTypeDisplayValue()).isNull();
    assertThat(form.getCountryDisplayValue()).isNull();
    verifyNoInteractions(lookupService);
  }

  @ParameterizedTest
  @ValueSource(strings = {"individual", "unrelated"})
  void organisationEditLoadRejectsIndividualsAndUnrelatedOpponents(String kind) {
    final var opponent = awardOrganisation();
    switch (kind) {
      case "individual" -> opponent.setType("Individual");
      case "unrelated" -> opponent.setId(99);
      default -> throw new IllegalArgumentException(kind);
    }
    stubEditableIndividual("land", opponent);

    assertThatThrownBy(() -> service.getOrganisationLiableParty("300000001", 123, "land", 7, 11))
        .isInstanceOf(CaabApplicationException.class);
    verifyNoInteractions(lookupService);
  }

  @Test
  void updatingAnAwardCreatedOrganisationReplacesItsEditableDetails() {
    final var existing = awardOrganisation();
    stubEditableIndividual("land", existing);
    when(caabApiClient.updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing))
        .thenReturn(Mono.empty());
    final var form = new OrganisationOpponentFormData();
    form.setOrganisationName("Renamed Ltd");
    form.setOrganisationType("CHARITY");
    form.setRelationshipToCase("OPP");
    form.setRelationshipToClient("OTHER");
    form.setAddressLine1("New Street");
    form.setPartyId("ORG-999");
    form.setShared(true);

    service.updateOrganisationLiableParty("300000001", 123, "land", 7, 11, "user1", form);

    verify(caabApiClient).updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing);
    assertThat(existing.getOrganisationName()).isEqualTo("Renamed Ltd");
    assertThat(existing.getOrganisationType()).isEqualTo("CHARITY");
    assertThat(existing.getAddress().getAddressLine1()).isEqualTo("New Street");
    assertThat(existing.getAddress().getCountry()).isNull();
    assertThat(existing.getOtherInformation()).isNull();
    assertThat(existing.getEbsId()).isEqualTo("AWARDLP1");
    assertThat(existing.getSharedInd()).isFalse();
    assertThat(existing.getId()).isEqualTo(11);
  }

  @ParameterizedTest
  @CsvSource({"12345,false", "ORG-1,true"})
  void updatingAnotherOrganisationOnlyChangesItsRelationships(String ebsId, boolean shared) {
    final var existing = awardOrganisation().ebsId(ebsId).sharedInd(shared);
    stubEditableIndividual("land", existing);
    when(caabApiClient.updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing))
        .thenReturn(Mono.empty());
    final var form = new OrganisationOpponentFormData();
    form.setOrganisationName("Tampered");
    form.setRelationshipToCase("OPP");
    form.setRelationshipToClient("OTHER");
    form.setOtherInformation("Updated");

    service.updateOrganisationLiableParty("300000001", 123, "land", 7, 11, "user1", form);

    verify(caabApiClient).updateAwardLiableParty(42, "LAND", 7, 11, "user1", existing);
    assertThat(existing.getOrganisationName()).isEqualTo("Acme Ltd");
    assertThat(existing.getAddress().getAddressLine1()).isEqualTo("High Street");
    assertThat(existing.getRelationshipToCase()).isEqualTo("OPP");
    assertThat(existing.getRelationshipToClient()).isEqualTo("OTHER");
    assertThat(existing.getOtherInformation()).isEqualTo("Updated");
  }

  private OpponentDetail awardOrganisation() {
    return new OpponentDetail()
        .id(11)
        .type("Organisation")
        .ebsId("AWARDLP1")
        .sharedInd(false)
        .organisationName("Acme Ltd")
        .organisationType("LA")
        .relationshipToCase("OLD")
        .relationshipToClient("OLD")
        .otherInformation("Existing information")
        .address(
            new uk.gov.laa.ccms.caab.model.AddressDetail()
                .addressLine1("High Street")
                .country("GBR"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void validatesPartyAwardWithoutLoadingPartiesOrLookups(String path) {
    stubOutcome(outcome());

    service.validatePartyAward("300000001", 123, path, 7);

    verifyNoInteractions(caabApiClient, lookupService, liablePartiesDisplayMapper, opponentMapper);
  }

  @Test
  void missingPartyAwardFailsBeforeAnyFurtherApiCalls() {
    stubOutcome(outcome());

    assertThatThrownBy(() -> service.validatePartyAward("300000001", 123, "land", 999))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("award with id: 999");
    verifyNoInteractions(caabApiClient, lookupService, liablePartiesDisplayMapper, opponentMapper);
  }

  @ParameterizedTest
  @ValueSource(strings = {"COST", "financial", "other-asset", "invalid"})
  void rejectsUnsupportedPartyAwardPaths(String path) {
    stubOutcome(outcome());

    assertThatThrownBy(() -> service.validatePartyAward("300000001", 123, path, 7))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessage("Unsupported award path: " + path);
    verifyNoInteractions(caabApiClient, lookupService, liablePartiesDisplayMapper, opponentMapper);
  }

  @ParameterizedTest
  @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
  void selectsAwardAndLoadsOnlyItsParties(String path) {
    final CaseOutcomeDetail outcome = outcome();
    final BaseAwardDetail award = award(outcome, path);
    award.addLiablePartiesItem(new LiablePartyDetail().id(101).opponentId(11));
    final List<OpponentDetail> opponents = List.of(new OpponentDetail().id(11));
    stubOutcome(outcome);
    final var context = LiablePartiesMappingContext.builder().build();
    final var display = new LiablePartiesDisplay("LAND", "Property", null, false, false, List.of());
    when(lookupService.getLiablePartiesMappingContext()).thenReturn(Mono.just(context));
    when(caabApiClient.getAwardLiableParties(42, award.getAwardType(), 7))
        .thenReturn(Mono.just(opponents));
    when(liablePartiesDisplayMapper.toLiablePartiesDisplay(award, opponents, context))
        .thenReturn(display);

    assertThat(service.getLiablePartiesDisplay("300000001", 123, path, 7)).isSameAs(display);

    verify(liablePartiesDisplayMapper).toLiablePartiesDisplay(award, opponents, context);
    verify(caabApiClient).getAwardLiableParties(42, award.getAwardType(), 7);
  }

  @Test
  void emptyPartyListDoesNotFetchLookups() {
    final CaseOutcomeDetail outcome = outcome();
    stubOutcome(outcome);

    service.getLiablePartiesDisplay("300000001", 123, "land", 7);

    verify(liablePartiesDisplayMapper)
        .toLiablePartiesDisplay(outcome.getLandAwards().getFirst(), List.of(), null);
    verifyNoInteractions(lookupService, caabApiClient);
  }

  @Test
  void rejectsUnknownAwardBeforeLoadingLookups() {
    stubOutcome(outcome());
    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 99))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("award with id: 99");
    verifyNoInteractions(lookupService, liablePartiesDisplayMapper, caabApiClient);
  }

  @Test
  void missingOutcomeSurfacesAnError() {
    doReturn(Optional.empty()).when(service).getCaseOutcome("300000001", 123);
    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("case outcome");
    verifyNoInteractions(lookupService, liablePartiesDisplayMapper, caabApiClient);
  }

  @Nested
  class GetAwardLiablePartiesTests {

    @Test
    void returnsTheRawOpponentsLinkedToTheAward() {
      final CaseOutcomeDetail outcome = linkedOutcome();
      stubOutcome(outcome);
      final List<OpponentDetail> opponents = List.of(new OpponentDetail().id(11).ebsId("EBS-1"));
      when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.just(opponents));

      assertThat(service.getAwardLiableParties("300000001", 123, "land", 7)).isEqualTo(opponents);
    }

    @Test
    void returnsAnEmptyListWhenNoPartiesAreLinkedWithoutCallingTheClient() {
      stubOutcome(outcome());

      assertThat(service.getAwardLiableParties("300000001", 123, "land", 7)).isEmpty();

      verifyNoInteractions(caabApiClient);
    }

    @Test
    void returnsAnEmptyListWhenTheClientRespondsWithNoBody() {
      stubOutcome(linkedOutcome());
      when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.empty());

      assertThat(service.getAwardLiableParties("300000001", 123, "land", 7)).isEmpty();
    }
  }

  @Test
  void nullAwardCollectionSurfacesMissingAward() {
    stubOutcome(new CaseOutcomeDetail().id(42).landAwards(null));
    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("award with id: 7");
  }

  @Test
  void missingLookupContextSurfacesAnError() {
    final CaseOutcomeDetail outcome = outcome();
    outcome
        .getLandAwards()
        .getFirst()
        .addLiablePartiesItem(new LiablePartyDetail().id(101).opponentId(11));
    stubOutcome(outcome);
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.just(List.of()));
    when(lookupService.getLiablePartiesMappingContext()).thenReturn(Mono.empty());
    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("award parties or lookup data");
    verifyNoInteractions(liablePartiesDisplayMapper);
  }

  @Test
  void missingPartyResponseSurfacesAnError() {
    final CaseOutcomeDetail outcome = linkedOutcome();
    stubOutcome(outcome);
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.empty());
    when(lookupService.getLiablePartiesMappingContext())
        .thenReturn(Mono.just(LiablePartiesMappingContext.builder().build()));

    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isInstanceOf(CaabApplicationException.class)
        .hasMessageContaining("award parties or lookup data");
    verifyNoInteractions(liablePartiesDisplayMapper);
  }

  @Test
  void partyRetrievalFailureFromTheClientIsPropagatedNotSwallowed() {
    // The CaabApiClient already converts a 404 response into an empty list, so any
    // CaabApiClientException that reaches the service represents a genuine failure (for
    // example a 502 or a connection error) and must not be masked as an empty party list.
    final CaseOutcomeDetail outcome = linkedOutcome();
    stubOutcome(outcome);
    final CaabApiClientException failure = new CaabApiClientException("502 Bad Gateway");
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.error(failure));
    when(lookupService.getLiablePartiesMappingContext())
        .thenReturn(Mono.just(LiablePartiesMappingContext.builder().build()));

    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isSameAs(failure);
    verifyNoInteractions(liablePartiesDisplayMapper);
  }

  @Test
  void partyRetrievalFailureIsPropagated() {
    stubOutcome(linkedOutcome());
    final IllegalStateException failure = new IllegalStateException("Party API unavailable");
    when(caabApiClient.getAwardLiableParties(42, "LAND", 7)).thenReturn(Mono.error(failure));
    when(lookupService.getLiablePartiesMappingContext())
        .thenReturn(Mono.just(LiablePartiesMappingContext.builder().build()));

    assertThatThrownBy(() -> service.getLiablePartiesDisplay("300000001", 123, "land", 7))
        .isSameAs(failure);
    verifyNoInteractions(liablePartiesDisplayMapper);
  }

  private CaseOutcomeDetail linkedOutcome() {
    final CaseOutcomeDetail outcome = outcome();
    outcome
        .getLandAwards()
        .getFirst()
        .addLiablePartiesItem(new LiablePartyDetail().id(101).opponentId(11));
    return outcome;
  }

  private void stubOutcome(CaseOutcomeDetail outcome) {
    doReturn(Optional.of(outcome)).when(service).getCaseOutcome("300000001", 123);
  }

  private BaseAwardDetail award(CaseOutcomeDetail outcome, String path) {
    return switch (path) {
      case "cost-award" -> outcome.getCostAwards().getFirst();
      case "financial-award" -> outcome.getFinancialAwards().getFirst();
      case "land" -> outcome.getLandAwards().getFirst();
      default -> outcome.getOtherAssetAwards().getFirst();
    };
  }

  private CaseOutcomeDetail outcome() {
    return new CaseOutcomeDetail()
        .id(42)
        .costAwards(List.of(new CostAwardDetail().id(7).awardType("COST")))
        .financialAwards(List.of(new FinancialAwardDetail().id(7).awardType("DAMAGE")))
        .landAwards(List.of(new LandAwardDetail().id(7).awardType("LAND")))
        .otherAssetAwards(List.of(new OtherAssetAwardDetail().id(7).awardType("ASSET")));
  }

  @Nested
  class AddLiablePartiesTests {

    @Test
    void doesNothingWhenNoOpponentsSupplied() {
      service.addLiableParties("300000001", 123, "land", 7, List.of(), "login");
      verifyNoInteractions(caabApiClient);

      service.addLiableParties("300000001", 123, "land", 7, null, "login");
      verifyNoInteractions(caabApiClient);
    }

    @Test
    void createsAndLinksEachSuppliedNewOpponentViaTheCreateEndpoint() {
      stubOutcome(outcome());
      final OpponentDetail newOpponent = new OpponentDetail().ebsId("61700985").type("INDIVIDUAL");
      when(caabApiClient.createAwardLiableParty(42, "LAND", 7, "login", newOpponent))
          .thenReturn(Mono.empty());

      service.addLiableParties("300000001", 123, "land", 7, List.of(newOpponent), "login");

      verify(caabApiClient).createAwardLiableParty(42, "LAND", 7, "login", newOpponent);
      verifyNoMoreInteractions(caabApiClient);
    }

    @Test
    void clearsTheCaabIdBeforeSubmittingAnExistingCandidateSoItIsNeverTreatedAsALinkRequest() {
      // The candidate's id is application-scoped, not case-outcome-scoped, so it must never be
      // sent to the create-or-reuse endpoint, which rejects any non-null id.
      stubOutcome(outcome());
      final OpponentDetail candidate =
          new OpponentDetail().id(11).ebsId("EBS-1").type("INDIVIDUAL");
      final OpponentDetail expectedSubmission =
          new OpponentDetail().ebsId("EBS-1").type("INDIVIDUAL");
      when(caabApiClient.createAwardLiableParty(42, "LAND", 7, "login", expectedSubmission))
          .thenReturn(Mono.empty());

      service.addLiableParties("300000001", 123, "land", 7, List.of(candidate), "login");

      verify(caabApiClient).createAwardLiableParty(42, "LAND", 7, "login", expectedSubmission);
      verifyNoMoreInteractions(caabApiClient);
      // The original candidate, as held elsewhere in the session, is left untouched.
      assertThat(candidate.getId()).isEqualTo(11);
    }

    @Test
    void submitsEveryCandidateOneAtATime() {
      stubOutcome(outcome());
      final OpponentDetail existing = new OpponentDetail().id(11).ebsId("EBS-1").type("INDIVIDUAL");
      final OpponentDetail brandNew = new OpponentDetail().ebsId("61700985").type("INDIVIDUAL");
      when(caabApiClient.createAwardLiableParty(
              eq(42), eq("LAND"), eq(7), eq("login"), any(OpponentDetail.class)))
          .thenReturn(Mono.empty());

      service.addLiableParties("300000001", 123, "land", 7, List.of(existing, brandNew), "login");

      verify(caabApiClient, org.mockito.Mockito.times(2))
          .createAwardLiableParty(
              eq(42), eq("LAND"), eq(7), eq("login"), any(OpponentDetail.class));
      verifyNoMoreInteractions(caabApiClient);
    }

    @Test
    void opponentSubmissionFailurePropagates() {
      stubOutcome(outcome());
      final OpponentDetail newOpponent = new OpponentDetail().ebsId("61700985").type("INDIVIDUAL");
      final CaabApiClientException failure = new CaabApiClientException("502 Bad Gateway");
      when(caabApiClient.createAwardLiableParty(42, "LAND", 7, "login", newOpponent))
          .thenReturn(Mono.error(failure));

      assertThatThrownBy(
              () ->
                  service.addLiableParties(
                      "300000001", 123, "land", 7, List.of(newOpponent), "login"))
          .isSameAs(failure);
    }

    @Test
    void missingCaseOutcomeSurfacesAnError() {
      doReturn(Optional.empty()).when(service).getCaseOutcome("300000001", 123);
      final OpponentDetail opponent = new OpponentDetail().id(11).ebsId("EBS-1");
      assertThatThrownBy(
              () ->
                  service.addLiableParties("300000001", 123, "land", 7, List.of(opponent), "login"))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("No case outcome exists");
      verifyNoInteractions(caabApiClient);
    }

    @Test
    void rejectsUnsupportedAwardPath() {
      stubOutcome(outcome());
      final OpponentDetail opponent = new OpponentDetail().id(11).ebsId("EBS-1");
      assertThatThrownBy(
              () ->
                  service.addLiableParties(
                      "300000001", 123, "unsupported", 7, List.of(opponent), "login"))
          .isInstanceOf(CaabApplicationException.class)
          .hasMessageContaining("Unsupported award path");
      verifyNoInteractions(caabApiClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
    void eachAwardTypeSubmitsItsSelectedOpponentsViaTheCreateEndpoint(String path) {
      stubOutcome(outcome());
      final String awardType =
          switch (path) {
            case "cost-award" -> "COST";
            case "financial-award" -> "DAMAGE";
            case "land" -> "LAND";
            default -> "ASSET";
          };
      final OpponentDetail first = new OpponentDetail().id(11).ebsId("EBS-1");
      final OpponentDetail second = new OpponentDetail().id(22).ebsId("EBS-2");
      when(caabApiClient.createAwardLiableParty(
              eq(42), eq(awardType), eq(7), eq("login"), any(OpponentDetail.class)))
          .thenReturn(Mono.empty());

      service.addLiableParties("300000001", 123, path, 7, List.of(first, second), "login");

      verify(caabApiClient)
          .createAwardLiableParty(42, awardType, 7, "login", new OpponentDetail().ebsId("EBS-1"));
      verify(caabApiClient)
          .createAwardLiableParty(42, awardType, 7, "login", new OpponentDetail().ebsId("EBS-2"));
      verifyNoMoreInteractions(caabApiClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cost-award", "financial-award", "land", "asset"})
    void eachAwardTypeSubmissionFailurePropagates(String path) {
      stubOutcome(outcome());
      final String awardType =
          switch (path) {
            case "cost-award" -> "COST";
            case "financial-award" -> "DAMAGE";
            case "land" -> "LAND";
            default -> "ASSET";
          };
      final OpponentDetail opponent = new OpponentDetail().id(11).ebsId("EBS-1");
      final CaabApiClientException failure = new CaabApiClientException("502 Bad Gateway");
      when(caabApiClient.createAwardLiableParty(
              eq(42), eq(awardType), eq(7), eq("login"), any(OpponentDetail.class)))
          .thenReturn(Mono.error(failure));

      assertThatThrownBy(
              () -> service.addLiableParties("300000001", 123, path, 7, List.of(opponent), "login"))
          .isSameAs(failure);
    }
  }
}
