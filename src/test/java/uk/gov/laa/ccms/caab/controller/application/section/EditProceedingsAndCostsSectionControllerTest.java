package uk.gov.laa.ccms.caab.controller.application.section;

import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static uk.gov.laa.ccms.caab.constants.CommonValueConstants.COMMON_VALUE_PROCEEDING_ORDER_TYPE;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_COSTS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_ID;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_PRIOR_AUTHORITIES;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.APPLICATION_PROCEEDINGS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CURRENT_PROCEEDING;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.CURRENT_SCOPE_LIMITATION;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.EDIT_PROCEEDINGS_ALLOWED;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.ORIGINAL_PROCEEDING_LOOKUP;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.PRIOR_AUTHORITY_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.PROCEEDING_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.PROCEEDING_FLOW_FORM_DATA_OLD;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.PROCEEDING_SCOPE_LIMITATIONS;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.SCOPE_LIMITATION_FLOW_FORM_DATA;
import static uk.gov.laa.ccms.caab.constants.SessionConstants.USER_DETAILS;
import static uk.gov.laa.ccms.caab.util.ConversionServiceUtils.getConversionService;

import jakarta.servlet.ServletException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.context.WebApplicationContext;
import reactor.core.publisher.Mono;
import uk.gov.laa.ccms.caab.bean.costs.CostsFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityDetailsFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityFlowFormData;
import uk.gov.laa.ccms.caab.bean.priorauthority.PriorAuthorityTypeFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFlowFormData;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataFurtherDetails;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataMatterTypeDetails;
import uk.gov.laa.ccms.caab.bean.proceeding.ProceedingFormDataProceedingDetails;
import uk.gov.laa.ccms.caab.bean.scopelimitation.ScopeLimitationFlowFormData;
import uk.gov.laa.ccms.caab.bean.scopelimitation.ScopeLimitationFormDataDetails;
import uk.gov.laa.ccms.caab.bean.validators.costs.CostDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.priorauthority.PriorAuthorityTypeDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingFurtherDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.proceedings.ProceedingMatterTypeDetailsValidator;
import uk.gov.laa.ccms.caab.bean.validators.scopelimitation.ScopeLimitationDetailsValidator;
import uk.gov.laa.ccms.caab.config.UserRole;
import uk.gov.laa.ccms.caab.constants.CaseContext;
import uk.gov.laa.ccms.caab.exception.CaabApplicationException;
import uk.gov.laa.ccms.caab.mapper.ProceedingAndCostsMapper;
import uk.gov.laa.ccms.caab.model.ApplicationDetail;
import uk.gov.laa.ccms.caab.model.ApplicationType;
import uk.gov.laa.ccms.caab.model.CostStructureDetail;
import uk.gov.laa.ccms.caab.model.PriorAuthorityDetail;
import uk.gov.laa.ccms.caab.model.ProceedingDetail;
import uk.gov.laa.ccms.caab.model.ScopeLimitationDetail;
import uk.gov.laa.ccms.caab.model.StringDisplayValue;
import uk.gov.laa.ccms.caab.service.ApplicationService;
import uk.gov.laa.ccms.caab.service.CaseOutcomeService;
import uk.gov.laa.ccms.caab.service.LookupService;
import uk.gov.laa.ccms.data.model.BaseProvider;
import uk.gov.laa.ccms.data.model.ClientInvolvementTypeLookupDetail;
import uk.gov.laa.ccms.data.model.ClientInvolvementTypeLookupValueDetail;
import uk.gov.laa.ccms.data.model.CommonLookupDetail;
import uk.gov.laa.ccms.data.model.CommonLookupValueDetail;
import uk.gov.laa.ccms.data.model.LevelOfServiceLookupDetail;
import uk.gov.laa.ccms.data.model.LevelOfServiceLookupValueDetail;
import uk.gov.laa.ccms.data.model.MatterTypeLookupDetail;
import uk.gov.laa.ccms.data.model.MatterTypeLookupValueDetail;
import uk.gov.laa.ccms.data.model.PriorAuthorityTypeDetail;
import uk.gov.laa.ccms.data.model.PriorAuthorityTypeDetails;
import uk.gov.laa.ccms.data.model.ProceedingDetails;
import uk.gov.laa.ccms.data.model.ScopeLimitationDetails;
import uk.gov.laa.ccms.data.model.UserDetail;

@ExtendWith(MockitoExtension.class)
@ContextConfiguration
@WebAppConfiguration
class EditProceedingsAndCostsSectionControllerTest {

  @Mock private ApplicationService applicationService;
  @Mock private CaseOutcomeService caseOutcomeService;
  @Mock private LookupService lookupService;
  @Mock private ProceedingMatterTypeDetailsValidator matterTypeValidator;
  @Mock private ProceedingDetailsValidator proceedingTypeValidator;
  @Mock private ProceedingFurtherDetailsValidator furtherDetailsValidator;

  @Mock private ScopeLimitationDetailsValidator scopeLimitationDetailsValidator;
  @Mock private CostDetailsValidator costDetailsValidator;

  @Mock private PriorAuthorityTypeDetailsValidator priorAuthorityTypeDetailsValidator;

  @Mock private PriorAuthorityDetailsValidator priorAuthorityDetailsValidator;

  @Mock private ProceedingAndCostsMapper proceedingAndCostsMapper;

  @Mock private Model model;

  @InjectMocks private EditProceedingsAndCostsSectionController controller;
  @InjectMocks private ScopeLimitationController scopeLimitationController;

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext webApplicationContext;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller, scopeLimitationController)
            .setConversionService(getConversionService())
            .build();
    loggedInWith(UserRole.ADD_PROCEEDING, UserRole.VIEW_PROCEEDING);
  }

  @AfterEach
  void clearLogin() {
    SecurityContextHolder.clearContext();
  }

  private static void loggedInWith(UserRole... roles) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new TestingAuthenticationToken(
                "user",
                null,
                java.util.Arrays.stream(roles).map(UserRole::getCode).toArray(String[]::new)));
  }

  @ParameterizedTest
  @CsvSource({"add, VIEW_PROCEEDING", "edit, ADD_PROCEEDING"})
  @DisplayName("A scope limitation page needs the function of the proceeding flow in progress")
  void scopeLimitationNeedsTheFlowsFunction(String action, UserRole held) {
    loggedInWith(held);
    final MockHttpSession session = new MockHttpSession();
    session.setAttribute(PROCEEDING_FLOW_FORM_DATA, new ProceedingFlowFormData(action));

    final Exception exception =
        assertThrows(
            ServletException.class,
            () ->
                mockMvc.perform(
                    get("/application/proceedings/scope-limitations/1/remove").session(session)));

    assertInstanceOf(AccessDeniedException.class, exception.getCause());
  }

  private static final UserDetail user =
      new UserDetail()
          .userId(1)
          .userType("testUserType")
          .loginId("testLoginId")
          .provider(new BaseProvider().id(1));

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings-and-costs")
  class GetProceedingsAndCostsTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String applicationId = "testApplicationId";
      final String caseReferenceNumber = "caseReferenceNumber";
      final ProceedingDetail proceeding = new ProceedingDetail().id(1);
      final ApplicationDetail application = new ApplicationDetail();
      application.setCaseReferenceNumber(caseReferenceNumber);
      application.setProceedings(List.of(proceeding));
      // Mock the applicationService to return a Mono of ApplicationDetail
      when(applicationService.getApplication(applicationId)).thenReturn(Mono.just(application));

      when(applicationService.isCategoryOfLawValid(application, user)).thenReturn(true);

      when(applicationService.getOriginalProceedingLookup(List.of(proceeding), null))
          .thenReturn(new HashMap<>());

      when(applicationService.getDeleteProceedingAllowedLookup(
              CaseContext.fromPathValue(caseContext), true, List.of(proceeding), new HashMap<>()))
          .thenReturn(new HashMap<>());

      when(caseOutcomeService.getCaseOutcome(caseReferenceNumber, user.getProvider().getId()))
          .thenReturn(Optional.empty());

      mockMvc
          .perform(
              get("/%s/proceedings-and-costs".formatted(caseContext))
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(USER_DETAILS, user))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-and-costs-section"))
          .andExpect(model().attribute(APPLICATION, application))
          .andExpect(model().attribute("editProceedingsAllowed", true))
          .andExpect(model().attribute("deleteProceedingAllowedLookup", new HashMap<>()))
          .andExpect(model().attribute("originalProceedingLookup", new HashMap<>()));

      boolean isAmendment = "amendments".equals(caseContext);

      verify(applicationService, times(1)).getApplication(applicationId);
      verify(applicationService, times(1))
          .prepareProceedingSummary(applicationId, application, isAmendment, user);
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{proceeding-id}/make-lead")
  class GetMakeLeadTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String applicationId = "testApplicationId";
      final Integer proceedingId = 1;
      final List<ProceedingDetail> proceedings =
          Collections.singletonList(new ProceedingDetail().id(proceedingId));

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{proceeding-id}/make-lead", caseContext, proceedingId)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(APPLICATION_PROCEEDINGS, proceedings)
                  .sessionAttr(USER_DETAILS, user))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings-and-costs".formatted(caseContext)));

      verify(applicationService, times(1)).makeLeadProceeding(applicationId, proceedingId, user);
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{proceeding-id}/remove")
  class GetProceedingsRemoveTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final Integer proceedingId = 1;

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{proceeding-id}/remove", caseContext, proceedingId))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-remove"))
          .andExpect(model().attribute("proceedingId", proceedingId));
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}}/proceedings/{proceeding-id}/remove")
  class PostProceedingsRemoveTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String applicationId = "testApplicationId";
      final Integer proceedingId = 1;
      final List<ProceedingDetail> proceedings =
          Collections.singletonList(new ProceedingDetail().id(proceedingId));
      final UserDetail userDetail =
          new UserDetail().userId(1).userType("testUserType").loginId("testLoginId");

      doNothing()
          .when(applicationService)
          .deleteProceeding(eq(applicationId), anyInt(), any(UserDetail.class));
      when(applicationService.getApplication(applicationId))
          .thenReturn(Mono.just(new ApplicationDetail().proceedings(proceedings)));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{proceeding-id}/remove", caseContext, proceedingId)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(APPLICATION_PROCEEDINGS, proceedings)
                  .sessionAttr(USER_DETAILS, userDetail))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings-and-costs".formatted(caseContext)));

      verify(applicationService, times(1))
          .deleteProceeding(eq(applicationId), eq(proceedingId), eq(userDetail));
    }

    @ParameterizedTest
    @DisplayName("Refuses a proceeding that is not part of the open application")
    @ValueSource(strings = {"application", "amendments"})
    void refusesProceedingOfAnotherApplication(String caseContext) {
      // The session list still holds another application's proceeding.
      final List<ProceedingDetail> retained = List.of(new ProceedingDetail().id(1));
      when(applicationService.getApplication("open"))
          .thenReturn(Mono.just(new ApplicationDetail().proceedings(List.of())));

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      post("/{caseContext}/proceedings/{proceeding-id}/remove", caseContext, 1)
                          .sessionAttr(APPLICATION_ID, "open")
                          .sessionAttr(APPLICATION_PROCEEDINGS, retained)
                          .sessionAttr(USER_DETAILS, new UserDetail())));

      assertInstanceOf(AccessDeniedException.class, exception.getCause());
      verify(applicationService, never()).deleteProceeding(any(), any(), any());
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{proceeding-id}/summary")
  class GetProceedingsSummaryTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    public void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String applicationId = "testApplicationId";
      final Integer proceedingId = 1;
      final boolean editProceedingsAllowed = true;
      final ApplicationDetail application = new ApplicationDetail();
      ApplicationType applicationType = new ApplicationType();
      applicationType.setId("SUBDP");
      application.setApplicationType(applicationType);
      ProceedingDetail proceeding =
          new ProceedingDetail()
              .id(proceedingId)
              .typeOfOrder(new StringDisplayValue().id("orderType"));
      final List<ProceedingDetail> proceedings = Collections.singletonList(proceeding);

      when(lookupService.getOrderTypeDescription(any()))
          .thenReturn(Mono.just("orderTypeDisplayValue"));

      Map<Integer, ProceedingDetail> originalProceedingLookup = new HashMap<>();
      originalProceedingLookup.put(proceedingId, null);

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{proceeding-id}/summary", caseContext, proceedingId)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(APPLICATION_PROCEEDINGS, proceedings)
                  .sessionAttr(ORIGINAL_PROCEEDING_LOOKUP, originalProceedingLookup)
                  .sessionAttr(EDIT_PROCEEDINGS_ALLOWED, editProceedingsAllowed)
                  .sessionAttr(USER_DETAILS, user))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-summary"))
          .andExpect(model().attributeExists("orderTypeDisplayValue"))
          .andExpect(model().attributeExists("updateProceedingAllowed"))
          .andExpect(model().attributeExists(CURRENT_PROCEEDING));

      boolean isAmendment = "amendments".equals(caseContext);

      verify(applicationService, times(1))
          .isUpdateProceedingAllowed(
              CaseContext.fromPathValue(caseContext),
              editProceedingsAllowed,
              proceeding,
              originalProceedingLookup);
      verify(applicationService, times(1))
          .prepareProceedingSummary(applicationId, application, isAmendment, user);
      verify(lookupService, times(1)).getOrderTypeDescription(any());
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{action}/matter-type")
  class GetMatterTypeActionTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult_Add(String caseContext) throws Exception {
      final ApplicationDetail application = new ApplicationDetail();
      application.setCategoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      application.setLarScopeFlag(false);
      application.setApplicationType(new ApplicationType().id("applicationTypeId"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", false, "applicationTypeId"))
          .thenReturn(true);
      final List<MatterTypeLookupValueDetail> matterTypes =
          List.of(
              new MatterTypeLookupValueDetail().matterType("availableMatterType"),
              new MatterTypeLookupValueDetail().matterType("unavailableMatterType"));

      // Mock the lookupService to return matter types
      when(lookupService.getMatterTypes(anyString()))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(matterTypes)));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "availableMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(true));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(false));

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/add/matter-type", caseContext)
                  .sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-matter-type"))
          .andExpect(model().attribute("matterTypes", is(List.of(matterTypes.getFirst()))))
          .andExpect(model().attribute("matterTypeOptionsAvailable", true))
          .andExpect(model().attribute("matterTypeContextMissing", false))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA));

      verify(lookupService, times(1)).getMatterTypes(application.getCategoryOfLaw().getId());
      verify(lookupService)
          .hasAvailableProceedings(
              "categoryOfLawId", "availableMatterType", null, false, "applicationTypeId");
      verify(lookupService)
          .hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, false, "applicationTypeId");
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult_Edit(String caseContext) throws Exception {
      final ApplicationDetail application = new ApplicationDetail();
      application.setCategoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      application.setLarScopeFlag(true);
      application.setApplicationType(new ApplicationType().id("applicationTypeId"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", true, "applicationTypeId"))
          .thenReturn(true);
      final ProceedingDetail proceeding =
          new ProceedingDetail().typeOfOrder(new StringDisplayValue().id("typeOfOrderId"));
      proceeding.setScopeLimitations(List.of(new ScopeLimitationDetail()));
      final List<MatterTypeLookupValueDetail> matterTypes =
          List.of(
              new MatterTypeLookupValueDetail().matterType("availableMatterType"),
              new MatterTypeLookupValueDetail().matterType("unavailableMatterType"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData("edit");
      proceedingFlow.setLeadProceeding(true);
      proceedingFlow.getMatterTypeDetails().setMatterType("unavailableMatterType");

      // Mock the lookupService to return matter types
      when(lookupService.getMatterTypes(anyString()))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(matterTypes)));
      when(proceedingAndCostsMapper.toProceedingFlow(any(), any())).thenReturn(proceedingFlow);
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "availableMatterType", null, true, "applicationTypeId"))
          .thenReturn(Mono.just(true));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, true, "applicationTypeId"))
          .thenReturn(Mono.just(false));

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/edit/matter-type", caseContext)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(CURRENT_PROCEEDING, proceeding))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-matter-type"))
          .andExpect(model().attribute("matterTypes", is(List.of(matterTypes.getFirst()))))
          .andExpect(model().attribute("matterTypeOptionsAvailable", true))
          .andExpect(model().attribute("matterTypeContextMissing", false))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA))
          .andExpect(model().attributeExists(PROCEEDING_SCOPE_LIMITATIONS));

      verify(lookupService, times(1)).getMatterTypes(application.getCategoryOfLaw().getId());
      verify(lookupService)
          .hasAvailableProceedings(
              "categoryOfLawId", "availableMatterType", null, true, "applicationTypeId");
      verify(lookupService)
          .hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, true, "applicationTypeId");
    }

    @Test
    @DisplayName("Should show an empty state when no matter types have proceedings")
    void shouldShowEmptyStateWhenNoMatterTypesHaveProceedings() throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .larScopeFlag(false)
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final List<MatterTypeLookupValueDetail> matterTypes =
          List.of(new MatterTypeLookupValueDetail().matterType("unavailableMatterType"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", false, "applicationTypeId"))
          .thenReturn(true);
      when(lookupService.getMatterTypes("categoryOfLawId"))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(matterTypes)));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(false));

      mockMvc
          .perform(
              get("/application/proceedings/add/matter-type").sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(model().attribute("matterTypes", Collections.emptyList()))
          .andExpect(model().attribute("matterTypeOptionsAvailable", false))
          .andExpect(model().attribute("matterTypeContextMissing", false));
    }

    @Test
    @DisplayName("Should preserve matter-type lookup order after filtering")
    void shouldPreserveMatterTypeLookupOrder() throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .larScopeFlag(false)
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final List<MatterTypeLookupValueDetail> matterTypes =
          List.of(
              new MatterTypeLookupValueDetail().matterType("secondMatterType"),
              new MatterTypeLookupValueDetail().matterType("firstMatterType"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", false, "applicationTypeId"))
          .thenReturn(true);
      when(lookupService.getMatterTypes("categoryOfLawId"))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(matterTypes)));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "secondMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(true));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "firstMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(true));

      mockMvc
          .perform(
              get("/application/proceedings/add/matter-type").sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(model().attribute("matterTypes", is(matterTypes)));
    }

    @Test
    @DisplayName("Should show an empty state when the matter-type lookup has no candidates")
    void shouldShowEmptyStateWhenMatterTypeLookupIsEmpty() throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .larScopeFlag(false)
              .applicationType(new ApplicationType().id("applicationTypeId"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", false, "applicationTypeId"))
          .thenReturn(true);
      when(lookupService.getMatterTypes("categoryOfLawId"))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(Collections.emptyList())));

      mockMvc
          .perform(
              get("/application/proceedings/add/matter-type").sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(model().attribute("matterTypes", Collections.emptyList()))
          .andExpect(model().attribute("matterTypeOptionsAvailable", false))
          .andExpect(model().attribute("matterTypeContextMissing", false));

      verify(lookupService, never())
          .hasAvailableProceedings(anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    @DisplayName("Should show a missing-context state without querying matter types")
    void shouldShowMissingContextState() throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail().categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      when(lookupService.hasRequiredAvailableProceedingsContext("categoryOfLawId", null, null))
          .thenReturn(false);

      mockMvc
          .perform(
              get("/application/proceedings/add/matter-type").sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(model().attribute("matterTypes", Collections.emptyList()))
          .andExpect(model().attribute("matterTypeOptionsAvailable", false))
          .andExpect(model().attribute("matterTypeContextMissing", true));

      verify(lookupService, never()).getMatterTypes(anyString());
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/{action}/matter-type")
  class PostMatterTypeActionTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult_Add(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail().categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      final ProceedingFormDataMatterTypeDetails matterTypeDetails =
          new ProceedingFormDataMatterTypeDetails();
      matterTypeDetails.setMatterType("newMatterType");

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/matter-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, new ProceedingFlowFormData(action))
                  .flashAttr("matterTypeDetails", matterTypeDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/%s/proceeding-type".formatted(caseContext, action)));

      verify(matterTypeValidator, times(1))
          .validate(eq(matterTypeDetails), any(BindingResult.class));
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void testProceedingsActionMatterTypePost_Edit_AmendmentCheck(String caseContext)
        throws Exception {
      final String action = "edit";
      final ApplicationDetail application =
          new ApplicationDetail().categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      final ProceedingFormDataMatterTypeDetails matterTypeDetails =
          new ProceedingFormDataMatterTypeDetails();
      matterTypeDetails.setMatterType("editedMatterType");
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setAmended(false);
      final ProceedingFlowFormData oldProceedingFlow = new ProceedingFlowFormData(action);
      oldProceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      oldProceedingFlow.getMatterTypeDetails().setMatterType("originalMatterType");

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/matter-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA_OLD, oldProceedingFlow)
                  .flashAttr("matterTypeDetails", matterTypeDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/%s/proceeding-type".formatted(caseContext, action)));

      assertTrue(proceedingFlow.isAmended());
    }

    @ParameterizedTest
    @DisplayName("Should have validation errors")
    @ValueSource(strings = {"application", "amendments"})
    void shouldHaveValidationErrors(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .larScopeFlag(false)
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFormDataMatterTypeDetails matterTypeDetails =
          new ProceedingFormDataMatterTypeDetails();
      final List<MatterTypeLookupValueDetail> matterTypes =
          List.of(new MatterTypeLookupValueDetail().matterType("unavailableMatterType"));
      when(lookupService.hasRequiredAvailableProceedingsContext(
              "categoryOfLawId", false, "applicationTypeId"))
          .thenReturn(true);

      // Simulate validation error
      doAnswer(
              invocation -> {
                BindingResult errors = invocation.getArgument(1);
                errors.rejectValue("matterType", "error.matterType", "Matter Type is required");
                return null;
              })
          .when(matterTypeValidator)
          .validate(any(), any(BindingResult.class));

      when(lookupService.getMatterTypes(anyString()))
          .thenReturn(Mono.just(new MatterTypeLookupDetail().content(matterTypes)));
      when(lookupService.hasAvailableProceedings(
              "categoryOfLawId", "unavailableMatterType", null, false, "applicationTypeId"))
          .thenReturn(Mono.just(false));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/matter-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, new ProceedingFlowFormData(action))
                  .flashAttr("matterTypeDetails", matterTypeDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-matter-type"))
          .andExpect(model().attribute("matterTypes", Collections.emptyList()))
          .andExpect(model().attribute("matterTypeOptionsAvailable", false))
          .andExpect(model().attribute("matterTypeContextMissing", false))
          .andExpect(model().attributeHasFieldErrors("matterTypeDetails", "matterType"));

      verify(matterTypeValidator, times(1))
          .validate(eq(matterTypeDetails), any(BindingResult.class));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{action}/proceeding-type")
  class GetProceedingTypeTests {

    @ParameterizedTest
    @DisplayName("Should return expected result regardless of persisted lead state")
    @CsvSource({
      "false, application, add",
      "true, application, add",
      "false, amendments, add",
      "true, amendments, add",
      "false, application, edit",
      "true, application, edit",
      "false, amendments, edit",
      "true, amendments, edit"
    })
    void shouldReturnExpectedResult(boolean persistedLead, String caseContext, String action)
        throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"))
              .larScopeFlag(Boolean.TRUE);
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setLeadProceeding(persistedLead);
      final ProceedingFormDataProceedingDetails proceedingTypeDetails =
          new ProceedingFormDataProceedingDetails();
      proceedingFlow.setProceedingDetails(proceedingTypeDetails);

      final List<uk.gov.laa.ccms.data.model.ProceedingDetail> proceedingDetails =
          Arrays.asList(
              new uk.gov.laa.ccms.data.model.ProceedingDetail().code("1").description("Type 1"),
              new uk.gov.laa.ccms.data.model.ProceedingDetail().code("2").description("Type 2"));
      when(lookupService.getAvailableProceedings(
              "categoryOfLawId", "matterType", null, Boolean.TRUE, "applicationTypeId"))
          .thenReturn(Mono.just(new ProceedingDetails().content(proceedingDetails)));

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{action}/proceeding-type", caseContext, action)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .sessionAttr(APPLICATION, application))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-proceeding-type"))
          .andExpect(model().attribute("proceedingTypes", proceedingDetails))
          .andExpect(model().attribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow))
          .andExpect(model().attribute("proceedingTypeDetails", proceedingTypeDetails));

      verify(lookupService)
          .getAvailableProceedings(
              "categoryOfLawId", "matterType", null, Boolean.TRUE, "applicationTypeId");
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/{action}/proceeding-type")
  class PostProceedingTypeTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application = new ApplicationDetail();
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      final ProceedingFormDataProceedingDetails proceedingTypeDetails =
          new ProceedingFormDataProceedingDetails();
      proceedingTypeDetails.setProceedingType("newProceedingType");

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/proceeding-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .flashAttr("proceedingTypeDetails", proceedingTypeDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/%s/further-details".formatted(caseContext, action)));

      assertEquals(Boolean.TRUE, proceedingFlow.isAmended());
      assertEquals(proceedingTypeDetails, proceedingFlow.getProceedingDetails());
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application = new ApplicationDetail();
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      final ProceedingFormDataProceedingDetails proceedingTypeDetails =
          new ProceedingFormDataProceedingDetails();
      proceedingTypeDetails.setProceedingType("editedProceedingType");

      final ProceedingFlowFormData oldProceedingFlow = new ProceedingFlowFormData(action);
      final ProceedingFormDataProceedingDetails oldProceedingTypeDetails =
          new ProceedingFormDataProceedingDetails();
      oldProceedingTypeDetails.setProceedingType("originalProceedingType");
      oldProceedingFlow.setProceedingDetails(oldProceedingTypeDetails);

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/proceeding-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA_OLD, oldProceedingFlow)
                  .flashAttr("proceedingTypeDetails", proceedingTypeDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/%s/further-details".formatted(caseContext, action)));

      assertTrue(
          proceedingFlow.isAmended(),
          "ProceedingDetail flow should be marked as amended when proceeding type is changed.");
    }

    @ParameterizedTest
    @DisplayName("Should have validation errors")
    @CsvSource({"application, add", "application, edit", "amendments, add", "amendments, edit"})
    void shouldHaveValidationErrors(String caseContext, String action) throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"))
              .larScopeFlag(Boolean.TRUE);
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setLeadProceeding("edit".equals(action));
      final ProceedingFormDataProceedingDetails proceedingTypeDetails =
          new ProceedingFormDataProceedingDetails();
      final List<uk.gov.laa.ccms.data.model.ProceedingDetail> proceedingDetails =
          Arrays.asList(
              new uk.gov.laa.ccms.data.model.ProceedingDetail().code("1").description("Type 1"),
              new uk.gov.laa.ccms.data.model.ProceedingDetail().code("2").description("Type 2"));

      when(lookupService.getAvailableProceedings(
              "categoryOfLawId", "matterType", null, Boolean.TRUE, "applicationTypeId"))
          .thenReturn(Mono.just(new ProceedingDetails().content(proceedingDetails)));

      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.rejectValue(
                    "proceedingType", "error.proceedingType", "ProceedingDetail Type is required");
                return null;
              })
          .when(proceedingTypeValidator)
          .validate(any(), any(BindingResult.class));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/proceeding-type", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .flashAttr("proceedingTypeDetails", proceedingTypeDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-proceeding-type"))
          .andExpect(model().attributeHasFieldErrors("proceedingTypeDetails", "proceedingType"));

      verify(proceedingTypeValidator, times(1))
          .validate(eq(proceedingTypeDetails), any(BindingResult.class));
      verify(lookupService)
          .getAvailableProceedings(
              "categoryOfLawId", "matterType", null, Boolean.TRUE, "applicationTypeId");
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{action}/further-details")
  class GetFurtherDetailsTests {

    @ParameterizedTest
    @CsvSource({"true, application", "false, application", "true, amendments", "false, amendments"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(final boolean orderTypeRequired, String caseContext)
        throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail().categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setProceedingDetails(new ProceedingFormDataProceedingDetails());
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getProceedingDetails().setOrderTypeRequired(orderTypeRequired);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setFurtherDetails(new ProceedingFormDataFurtherDetails());

      final List<ClientInvolvementTypeLookupValueDetail> clientInvolvementTypes =
          Arrays.asList(
              new ClientInvolvementTypeLookupValueDetail()
                  .clientInvolvementType("1")
                  .clientInvolvementTypeName("Type 1"),
              new ClientInvolvementTypeLookupValueDetail()
                  .clientInvolvementType("2")
                  .clientInvolvementTypeName("Type 2"));
      final List<LevelOfServiceLookupValueDetail> levelOfServiceTypes =
          Arrays.asList(
              new LevelOfServiceLookupValueDetail().levelOfServiceCode("A").description("Level A"),
              new LevelOfServiceLookupValueDetail().levelOfServiceCode("B").description("Level B"));
      final List<CommonLookupValueDetail> orderTypes =
          Arrays.asList(
              new CommonLookupValueDetail().code("OT1").description("Order Type 1"),
              new CommonLookupValueDetail().code("OT2").description("Order Type 2"));

      when(lookupService.getProceedingClientInvolvementTypes(anyString()))
          .thenReturn(
              Mono.just(new ClientInvolvementTypeLookupDetail().content(clientInvolvementTypes)));
      when(lookupService.getProceedingLevelOfServiceTypes(anyString(), anyString(), anyString()))
          .thenReturn(Mono.just(new LevelOfServiceLookupDetail().content(levelOfServiceTypes)));

      if (orderTypeRequired) {
        when(lookupService.getCommonValues(COMMON_VALUE_PROCEEDING_ORDER_TYPE))
            .thenReturn(Mono.just(new CommonLookupDetail().content(orderTypes)));
      }

      final ResultActions resultActions =
          mockMvc
              .perform(
                  get("/{caseContext}/proceedings/{action}/further-details", caseContext, action)
                      .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                      .sessionAttr(APPLICATION, application))
              .andExpect(status().isOk())
              .andExpect(view().name("application/proceedings-further-details"))
              .andExpect(model().attributeExists("clientInvolvementTypes", "levelOfServiceTypes"))
              .andExpect(model().attribute("clientInvolvementTypes", clientInvolvementTypes))
              .andExpect(model().attribute("levelOfServiceTypes", levelOfServiceTypes))
              .andExpect(model().attribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow))
              .andExpect(model().attribute("furtherDetails", proceedingFlow.getFurtherDetails()));

      if (orderTypeRequired) {
        resultActions
            .andExpect(model().attributeExists("orderTypes"))
            .andExpect(model().attribute("orderTypes", orderTypes));
        verify(lookupService, times(1)).getCommonValues(COMMON_VALUE_PROCEEDING_ORDER_TYPE);
      } else {
        resultActions.andExpect(model().attributeDoesNotExist("orderTypes"));
      }

      verify(lookupService, times(1)).getProceedingClientInvolvementTypes("proceedingType");
      verify(lookupService, times(1))
          .getProceedingLevelOfServiceTypes("categoryOfLawId", "proceedingType", "matterType");
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/{action}/further-details")
  class PostFurtherDetailsTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application = new ApplicationDetail();
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final ProceedingFormDataFurtherDetails furtherDetails =
          new ProceedingFormDataFurtherDetails();

      furtherDetails.setClientInvolvementType("originalClientInvolvementType");
      furtherDetails.setLevelOfService("originalLevelOfService");
      furtherDetails.setTypeOfOrder("originalTypeOfOrder");

      doNothing()
          .when(furtherDetailsValidator)
          .validate(any(ProceedingFlowFormData.class), any(BindingResult.class));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/further-details", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .flashAttr("furtherDetails", furtherDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));

      assertTrue(proceedingFlow.isAmended());
      assertEquals(furtherDetails, proceedingFlow.getFurtherDetails());
    }

    private static Stream<Arguments> provideFurtherDetailsForEdit() {
      return Stream.of(
          Arguments.of(
              "newClientInvolvementType",
              "newLevelOfService",
              "newTypeOfOrder",
              "application",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "newLevelOfService",
              "newTypeOfOrder",
              "application",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "originalLevelOfService",
              "newTypeOfOrder",
              "application",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "originalLevelOfService",
              "originalTypeOfOrder",
              "application",
              false),
          Arguments.of(
              "newClientInvolvementType",
              "newLevelOfService",
              "newTypeOfOrder",
              "amendments",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "newLevelOfService",
              "newTypeOfOrder",
              "amendments",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "originalLevelOfService",
              "newTypeOfOrder",
              "amendments",
              true),
          Arguments.of(
              "originalClientInvolvementType",
              "originalLevelOfService",
              "originalTypeOfOrder",
              "amendments",
              false));
    }

    @ParameterizedTest
    @MethodSource("provideFurtherDetailsForEdit")
    @DisplayName("Should return expected result - edit")
    void shouldReturnExpectedResultEdit(
        final String clientInvolvementType,
        final String levelOfService,
        final String typeOfOrder,
        final String caseContext,
        final boolean expectedAmendment)
        throws Exception {

      final String action = "edit";
      final ApplicationDetail application = new ApplicationDetail();
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final ProceedingFormDataFurtherDetails furtherDetails =
          new ProceedingFormDataFurtherDetails();
      furtherDetails.setClientInvolvementType(clientInvolvementType);
      furtherDetails.setLevelOfService(levelOfService);
      furtherDetails.setTypeOfOrder(typeOfOrder);

      final ProceedingFlowFormData oldProceedingFlow = new ProceedingFlowFormData(action);
      oldProceedingFlow.setFurtherDetails(new ProceedingFormDataFurtherDetails());
      oldProceedingFlow
          .getFurtherDetails()
          .setClientInvolvementType("originalClientInvolvementType");
      oldProceedingFlow.getFurtherDetails().setLevelOfService("originalLevelOfService");
      oldProceedingFlow.getFurtherDetails().setTypeOfOrder("originalTypeOfOrder");

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA_OLD, oldProceedingFlow);

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/further-details", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .session(session)
                  .flashAttr("furtherDetails", furtherDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));

      assertEquals(
          expectedAmendment,
          proceedingFlow.isAmended(),
          "ProceedingDetail flow amendment status does not match expected.");
    }

    @ParameterizedTest
    @DisplayName("Should have validation errors")
    @ValueSource(strings = {"application", "amendments"})
    void shouldHaveValidationErrors(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail().categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setProceedingDetails(new ProceedingFormDataProceedingDetails());
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getProceedingDetails().setOrderTypeRequired(false);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setFurtherDetails(new ProceedingFormDataFurtherDetails());
      final ProceedingFormDataFurtherDetails furtherDetails =
          new ProceedingFormDataFurtherDetails();
      final List<ClientInvolvementTypeLookupValueDetail> clientInvolvementTypes =
          Arrays.asList(
              new ClientInvolvementTypeLookupValueDetail()
                  .clientInvolvementType("1")
                  .clientInvolvementTypeName("Type 1"),
              new ClientInvolvementTypeLookupValueDetail()
                  .clientInvolvementType("2")
                  .clientInvolvementTypeName("Type 2"));
      final List<LevelOfServiceLookupValueDetail> levelOfServiceTypes =
          Arrays.asList(
              new LevelOfServiceLookupValueDetail().levelOfServiceCode("A").description("Level A"),
              new LevelOfServiceLookupValueDetail().levelOfServiceCode("B").description("Level B"));

      when(lookupService.getProceedingClientInvolvementTypes(anyString()))
          .thenReturn(
              Mono.just(new ClientInvolvementTypeLookupDetail().content(clientInvolvementTypes)));
      when(lookupService.getProceedingLevelOfServiceTypes(anyString(), anyString(), anyString()))
          .thenReturn(Mono.just(new LevelOfServiceLookupDetail().content(levelOfServiceTypes)));

      // Simulate validation error
      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.reject("errorKey", "Default message");
                return null;
              })
          .when(furtherDetailsValidator)
          .validate(eq(proceedingFlow), any(BindingResult.class));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/further-details", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .flashAttr("furtherDetails", furtherDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-further-details"))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA))
          .andExpect(model().attributeHasErrors("furtherDetails"));

      assertFalse(proceedingFlow.isAmended());
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/{action}/confirm")
  class GetConfirmTests {

    @ParameterizedTest
    @DisplayName("Should return expected results - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setProceedingDetails(new ProceedingFormDataProceedingDetails());
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getProceedingDetails().setOrderTypeRequired(false);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setFurtherDetails(new ProceedingFormDataFurtherDetails());
      proceedingFlow.getFurtherDetails().setClientInvolvementType("clientInvolvementType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");
      proceedingFlow.getFurtherDetails().setTypeOfOrder("typeOfOrder");
      proceedingFlow.setAmended(true);

      final ProceedingDetail proceeding =
          new ProceedingDetail()
              .id(1)
              .typeOfOrder(
                  new StringDisplayValue().id("orderType").displayValue("Order Type Description"))
              .scopeLimitations(
                  new ArrayList<>(Collections.singletonList(new ScopeLimitationDetail().id(1))));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(CURRENT_PROCEEDING, proceeding);

      when(applicationService.getDefaultScopeLimitation(
              application.getCategoryOfLaw().getId(),
              proceedingFlow.getMatterTypeDetails().getMatterType(),
              proceedingFlow.getProceedingDetails().getProceedingType(),
              proceedingFlow.getFurtherDetails().getLevelOfService(),
              application.getApplicationType().getId()))
          .thenReturn(Mono.just(new ScopeLimitationDetails()));

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{action}/confirm", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-confirm"))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA))
          .andExpect(
              model().attribute(PROCEEDING_FLOW_FORM_DATA, hasProperty("amended", is(false))));
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application = new ApplicationDetail();
      ApplicationType applicationType = new ApplicationType();
      applicationType.setId("SUBDP");
      application.setApplicationType(applicationType);
      final ProceedingDetail proceeding =
          new ProceedingDetail()
              .id(1)
              .typeOfOrder(
                  new StringDisplayValue().id("orderType").displayValue("Order Type Description"));
      final String orderTypeDisplayValue = "Order Type Description";

      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setEditingScopeLimitations(true);
      proceedingFlow.setAmended(false);

      when(lookupService.getOrderTypeDescription(anyString()))
          .thenReturn(Mono.just(orderTypeDisplayValue));
      when(proceedingAndCostsMapper.toProceedingFlow(any(ProceedingDetail.class), anyString()))
          .thenReturn(proceedingFlow);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_PROCEEDING, proceeding);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/{action}/confirm", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-confirm"))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA))
          .andExpect(model().attributeExists(CURRENT_PROCEEDING));

      verify(lookupService, times(1)).getOrderTypeDescription(anyString());
      verify(proceedingAndCostsMapper, times(1))
          .toProceedingFlow(any(ProceedingDetail.class), anyString());
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/{action}/confirm")
  class PostConfirmTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    public void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"))
              .amendment(false);

      final String applicationId = "testApplicationId";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.setProceedingDetails(new ProceedingFormDataProceedingDetails());
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getProceedingDetails().setOrderTypeRequired(false);
      proceedingFlow.setMatterTypeDetails(new ProceedingFormDataMatterTypeDetails());
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.setFurtherDetails(new ProceedingFormDataFurtherDetails());
      proceedingFlow.getFurtherDetails().setClientInvolvementType("clientInvolvementType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");
      proceedingFlow.getFurtherDetails().setTypeOfOrder("typeOfOrder");
      proceedingFlow.setAmended(false);

      final List<ScopeLimitationDetail> scopeLimitations = Collections.emptyList();
      final List<ProceedingDetail> proceedings = Collections.emptyList();

      when(applicationService.getProceedingCostLimitation(
              anyString(), anyString(), anyString(), anyString(), anyString(), anyList()))
          .thenReturn(new BigDecimal("1000"));
      when(applicationService.getProceedingStage(
              anyString(), anyString(), anyString(), anyString(), anyList(), anyBoolean()))
          .thenReturn(1);

      when(proceedingAndCostsMapper.toProceeding(any(), any(), any()))
          .thenReturn(new ProceedingDetail());

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/{action}/confirm", caseContext, action)
                  .sessionAttr(APPLICATION, application)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(PROCEEDING_FLOW_FORM_DATA, proceedingFlow)
                  .sessionAttr(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations)
                  .sessionAttr(APPLICATION_PROCEEDINGS, proceedings)
                  .sessionAttr(USER_DETAILS, user))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings-and-costs".formatted(caseContext)));

      verify(applicationService, times(1))
          .addProceeding(eq(applicationId), any(ProceedingDetail.class), eq(user));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/edit")
  class GetEditScopeLimitationTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final Integer scopeLimitationId = 0;
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData("add");
      proceedingFlow.setAction("add");
      final List<ScopeLimitationDetail> scopeLimitations =
          Collections.singletonList(new ScopeLimitationDetail().id(scopeLimitationId));
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData("add");

      when(proceedingAndCostsMapper.toScopeLimitationFlow(any(ScopeLimitationDetail.class)))
          .thenReturn(scopeLimitationFlow);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/edit",
                      caseContext,
                      scopeLimitationId)
                  .session(session))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/scope-limitations/confirm".formatted(caseContext)));

      verify(proceedingAndCostsMapper, times(1))
          .toScopeLimitationFlow(any(ScopeLimitationDetail.class));
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final Integer scopeLimitationId = 1;
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData("edit");
      proceedingFlow.setAction("edit");
      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail().id(scopeLimitationId);
      final ProceedingDetail proceeding = new ProceedingDetail();
      proceeding.setScopeLimitations(Collections.singletonList(scopeLimitation));
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData("edit");

      when(proceedingAndCostsMapper.toScopeLimitationFlow(any(ScopeLimitationDetail.class)))
          .thenReturn(scopeLimitationFlow);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(CURRENT_PROCEEDING, proceeding);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/edit",
                      caseContext,
                      scopeLimitationId)
                  .session(session))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/scope-limitations/confirm".formatted(caseContext)));

      verify(proceedingAndCostsMapper, times(1))
          .toScopeLimitationFlow(any(ScopeLimitationDetail.class));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/scope-limitations/{action}/details")
  class GetScopeLimitationsDetailsTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final ScopeLimitationDetails mockedScopeLimitationDetails =
          new ScopeLimitationDetails()
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 1"))
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 2"));

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(Mono.just(mockedScopeLimitationDetails));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/proceedings/scope-limitations/{action}/details",
                      caseContext,
                      action)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-details"))
          .andExpect(model().attributeExists(SCOPE_LIMITATION_FLOW_FORM_DATA))
          .andExpect(
              model()
                  .attribute(SCOPE_LIMITATION_FLOW_FORM_DATA, hasProperty("action", is(action))));
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);

      final ScopeLimitationDetails mockedScopeLimitationDetails =
          new ScopeLimitationDetails()
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 1"))
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 2"));

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(Mono.just(mockedScopeLimitationDetails));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/proceedings/scope-limitations/{action}/details",
                      caseContext,
                      action)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-details"))
          .andExpect(model().attributeExists(SCOPE_LIMITATION_FLOW_FORM_DATA))
          .andExpect(model().attribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow));
    }

    @ParameterizedTest
    @DisplayName("Should list each scope limitation code once")
    @ValueSource(strings = {"application", "amendments"})
    void shouldListEachScopeLimitationCodeOnce(String caseContext) throws Exception {
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData("add");
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final uk.gov.laa.ccms.data.model.ScopeLimitationDetail finalHearing =
          new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
              .scopeLimitations("FM019")
              .description("Final Hearing")
              .emergency(false);
      final uk.gov.laa.ccms.data.model.ScopeLimitationDetail finalHearingEmergencyRow =
          new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
              .scopeLimitations("FM019")
              .description("Final Hearing")
              .emergency(true);
      final uk.gov.laa.ccms.data.model.ScopeLimitationDetail generalReport =
          new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
              .scopeLimitations("CV027")
              .description("General Report");

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(
              Mono.just(
                  new ScopeLimitationDetails()
                      .addContentItem(finalHearing)
                      .addContentItem(generalReport)
                      .addContentItem(finalHearingEmergencyRow)));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/scope-limitations/add/details", caseContext)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(
              model().attribute("scopeLimitationTypes", List.of(finalHearing, generalReport)));
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/scope-limitations/{action}/details")
  class PostScopeLimitationsDetailsTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      scopeLimitationFlow.setScopeLimitationId(1);
      final ScopeLimitationFormDataDetails scopeLimitationDetails =
          new ScopeLimitationFormDataDetails();
      scopeLimitationDetails.setScopeLimitation("newScopeLimitation");

      final ScopeLimitationDetails mockedScopeLimitationDetails =
          new ScopeLimitationDetails()
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 1"))
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 2"));

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(Mono.just(mockedScopeLimitationDetails));

      when(proceedingAndCostsMapper.toScopeLimitation(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(new ScopeLimitationDetail());

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);

      mockMvc
          .perform(
              post(
                      "/{caseContext}/proceedings/scope-limitations/{action}/details",
                      caseContext,
                      action)
                  .session(session)
                  .flashAttr("scopeLimitationDetails", scopeLimitationDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings/scope-limitations/confirm".formatted(caseContext)));
    }

    @ParameterizedTest
    @DisplayName("Should have validation errors")
    @ValueSource(strings = {"application", "amendments"})
    void shouldHaveValidationErrors(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final ScopeLimitationFormDataDetails scopeLimitationDetails =
          new ScopeLimitationFormDataDetails();

      final ScopeLimitationDetails mockedScopeLimitationDetails =
          new ScopeLimitationDetails()
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 1"))
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .description("Mock Detail 2"));

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(Mono.just(mockedScopeLimitationDetails));

      // Simulate validation error
      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.reject("errorKey", "Default message");
                return null;
              })
          .when(scopeLimitationDetailsValidator)
          .validate(eq(scopeLimitationDetails), any(BindingResult.class));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);

      mockMvc
          .perform(
              post(
                      "/{caseContext}/proceedings/scope-limitations/{action}/details",
                      caseContext,
                      action)
                  .session(session)
                  .flashAttr("scopeLimitationDetails", scopeLimitationDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-details"))
          .andExpect(model().attributeHasErrors("scopeLimitationDetails"));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/scope-limitations/confirm")
  class GetScopelimitationsConfirmTests {

    @ParameterizedTest
    @DisplayName("Should return expected result")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final String action = "edit";
      final ScopeLimitationDetail scopeLimitation = new ScopeLimitationDetail();
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);

      mockMvc
          .perform(
              get("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-confirm"))
          .andExpect(model().attributeExists(CURRENT_SCOPE_LIMITATION))
          .andExpect(model().attributeExists(SCOPE_LIMITATION_FLOW_FORM_DATA))
          .andExpect(model().attribute(CURRENT_SCOPE_LIMITATION, scopeLimitation))
          .andExpect(model().attribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow));
    }

    @Test
    @DisplayName("Should patch non-default wording requirement from EBS lookup")
    void shouldPatchNonDefaultWordingRequirementFromEbsLookup() throws Exception {
      final String action = "edit";
      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail().scopeLimitation(new StringDisplayValue().id("SL1"));
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");
      final ScopeLimitationDetails scopeLimitationDetails =
          new ScopeLimitationDetails()
              .addContentItem(
                  new uk.gov.laa.ccms.data.model.ScopeLimitationDetail()
                      .nonStandardWordingRequired(Boolean.TRUE));

      when(lookupService.getScopeLimitationDetails(
              any(uk.gov.laa.ccms.data.model.ScopeLimitationDetail.class)))
          .thenReturn(Mono.just(scopeLimitationDetails));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);

      mockMvc
          .perform(get("/application/proceedings/scope-limitations/confirm").session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-confirm"))
          .andExpect(
              model()
                  .attribute(
                      CURRENT_SCOPE_LIMITATION,
                      hasProperty("nonDefaultWordingReqd", is(Boolean.TRUE))));
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/scope-limitations/confirm")
  class PostScopeLimitationsConfirmTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      // Editable wording requires the non-default wording indicator to be set.
      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail().nonDefaultWordingReqd(Boolean.TRUE);
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final List<ScopeLimitationDetail> scopeLimitations = new ArrayList<>();

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);
      session.setAttribute(USER_DETAILS, new UserDetail()); // Mocked user detail

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session)
                  .param("scopeLimitationWording", "Updated wording"))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));

      assertEquals("Updated wording", scopeLimitations.get(0).getScopeLimitationWording());
    }

    @Test
    @DisplayName("Should update scope limitation wording when non-default wording is required")
    void shouldUpdateScopeLimitationWordingWhenNonDefaultWordingIsRequired() throws Exception {
      final String action = "add";
      final String caseContext = "application";
      final String updatedWording = "Updated non-default scope limitation wording";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);

      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail()
              .scopeLimitationWording("Default wording")
              .nonDefaultWordingReqd(Boolean.TRUE);
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final List<ScopeLimitationDetail> scopeLimitations = new ArrayList<>();

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);
      session.setAttribute(USER_DETAILS, new UserDetail());

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session)
                  .param("scopeLimitationWording", updatedWording))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/application/proceedings/add/confirm"));

      assertEquals(updatedWording, scopeLimitations.get(0).getScopeLimitationWording());
    }

    @Test
    @DisplayName(
        "Should ignore posted scope limitation wording when non-default wording is not required")
    void shouldIgnoreScopeLimitationWordingWhenNonDefaultWordingIsNotRequired() throws Exception {
      final String action = "add";
      final String caseContext = "application";
      final String originalWording = "Original default wording";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);

      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail()
              .scopeLimitationWording(originalWording)
              .nonDefaultWordingReqd(Boolean.FALSE);
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final List<ScopeLimitationDetail> scopeLimitations = new ArrayList<>();

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);
      session.setAttribute(USER_DETAILS, new UserDetail());

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session)
                  .param("scopeLimitationWording", "Attempted update"))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/application/proceedings/add/confirm"));

      assertEquals(originalWording, scopeLimitations.get(0).getScopeLimitationWording());
    }

    @Test
    @DisplayName(
        "Should clear editable wording when the parameter is absent so required validation cannot be"
            + " bypassed")
    void shouldClearEditableWordingWhenParameterAbsent() throws Exception {
      final String action = "add";
      final String caseContext = "application";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);

      // Editable scope limitation pre-populated with the default wording.
      final ScopeLimitationDetail scopeLimitation =
          new ScopeLimitationDetail()
              .scopeLimitationWording("Prepopulated default wording")
              .nonDefaultWordingReqd(Boolean.TRUE);
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      final List<ScopeLimitationDetail> scopeLimitations = new ArrayList<>();

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);
      session.setAttribute(USER_DETAILS, new UserDetail());

      // Post WITHOUT the scopeLimitationWording parameter (e.g. client-side tampering).
      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session))
          .andExpect(status().is3xxRedirection());

      // The stale default must not survive; wording is nulled so the validator enforces required.
      assertNull(scopeLimitation.getScopeLimitationWording());
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String action = "edit";
      final ApplicationDetail application =
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId"));
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      proceedingFlow.getMatterTypeDetails().setMatterType("matterType");
      proceedingFlow.getProceedingDetails().setProceedingType("proceedingType");
      proceedingFlow.getFurtherDetails().setLevelOfService("levelOfService");

      final ScopeLimitationDetail scopeLimitation = new ScopeLimitationDetail();

      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);
      scopeLimitationFlow.setScopeLimitationIndex(0);

      final ProceedingDetail proceeding = new ProceedingDetail();
      proceeding.setId(123);
      final List<ScopeLimitationDetail> existingScopeLimitations = new ArrayList<>();
      existingScopeLimitations.add(new ScopeLimitationDetail().id(1));
      proceeding.setScopeLimitations(existingScopeLimitations);

      final UserDetail user = new UserDetail();

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(APPLICATION, application);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(CURRENT_PROCEEDING, proceeding);
      session.setAttribute(USER_DETAILS, user);
      session.setAttribute(APPLICATION_ID, "123");
      when(applicationService.getApplication("123"))
          .thenReturn(
              Mono.just(
                  new ApplicationDetail().proceedings(List.of(new ProceedingDetail().id(123)))));

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));
    }

    @ParameterizedTest
    @DisplayName("Refuses confirming onto a proceeding left by another application")
    @ValueSource(strings = {"application", "amendments"})
    void refusesConfirmOntoProceedingOfAnotherApplication(String caseContext) {
      final ProceedingDetail retained = new ProceedingDetail().id(123);
      retained.setScopeLimitations(new ArrayList<>());
      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, new ScopeLimitationDetail());
      session.setAttribute(
          APPLICATION,
          new ApplicationDetail()
              .categoryOfLaw(new StringDisplayValue().id("categoryOfLawId"))
              .applicationType(new ApplicationType().id("applicationTypeId")));
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, new ProceedingFlowFormData("edit"));
      session.setAttribute(
          SCOPE_LIMITATION_FLOW_FORM_DATA, new ScopeLimitationFlowFormData("edit"));
      session.setAttribute(CURRENT_PROCEEDING, retained);
      session.setAttribute(USER_DETAILS, new UserDetail());
      session.setAttribute(APPLICATION_ID, "123");
      when(applicationService.getApplication("123"))
          .thenReturn(Mono.just(new ApplicationDetail().proceedings(List.of())));

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                          .session(session)));

      assertInstanceOf(AccessDeniedException.class, exception.getCause());
      verify(applicationService, never()).updateProceeding(any(), any());
    }

    @ParameterizedTest
    @DisplayName("Should have validation errors when scope limitation wording exceeds max length")
    @ValueSource(strings = {"application", "amendments"})
    void shouldHaveValidationErrorsWhenScopeLimitationWordingExceedsMaxLength(String caseContext)
        throws Exception {
      final String action = "add";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final ScopeLimitationDetail scopeLimitation = new ScopeLimitationDetail();
      final ScopeLimitationFlowFormData scopeLimitationFlow =
          new ScopeLimitationFlowFormData(action);

      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.rejectValue(
                    "scopeLimitationWording",
                    "length.exceeds.max",
                    "Please enter a maximum of 950 characters for 'Scope limitation wording'.");
                return null;
              })
          .when(scopeLimitationDetailsValidator)
          .validateScopeLimitationWording(eq(scopeLimitation), any(BindingResult.class));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(CURRENT_SCOPE_LIMITATION, scopeLimitation);
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(SCOPE_LIMITATION_FLOW_FORM_DATA, scopeLimitationFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, new ArrayList<ScopeLimitationDetail>());
      session.setAttribute(USER_DETAILS, new UserDetail());

      mockMvc
          .perform(
              post("/{caseContext}/proceedings/scope-limitations/confirm", caseContext)
                  .session(session)
                  .param("scopeLimitationWording", "A".repeat(951)))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-confirm"))
          .andExpect(model().attributeHasFieldErrors("scopeLimitation", "scopeLimitationWording"));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove")
  class GetScopeLimitationRemoveTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - add")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String action = "add";
      final int scopeLimitationIndex = 0;
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final List<ScopeLimitationDetail> scopeLimitations = new ArrayList<>();
      scopeLimitations.add(new ScopeLimitationDetail());

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(PROCEEDING_SCOPE_LIMITATIONS, scopeLimitations);
      session.setAttribute(USER_DETAILS, user);

      mockMvc
          .perform(
              post(
                      "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove",
                      caseContext,
                      scopeLimitationIndex)
                  .session(session))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));

      assertTrue(
          scopeLimitations.isEmpty(), "Scope limitations list should be empty after removal");
    }

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String action = "edit";
      final int scopeLimitationId = 1;
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove",
                      caseContext,
                      scopeLimitationId)
                  .session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/proceedings-scope-limitations-remove"))
          .andExpect(model().attributeExists("scopeLimitationId"))
          .andExpect(model().attribute("scopeLimitationId", scopeLimitationId))
          .andExpect(model().attributeExists(PROCEEDING_FLOW_FORM_DATA))
          .andExpect(model().attribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow));
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove")
  class PostScopeLimitationsRemoveTests {

    @ParameterizedTest
    @DisplayName("Should return expected result - edit")
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final int scopeLimitationId = 1;
      final String action = "edit";
      final ProceedingFlowFormData proceedingFlow = new ProceedingFlowFormData(action);
      final UserDetail user = new UserDetail();
      final ProceedingDetail proceeding = new ProceedingDetail().id(7);
      proceeding.setScopeLimitations(
          new ArrayList<>(List.of(new ScopeLimitationDetail().id(scopeLimitationId))));
      when(applicationService.getApplication("123"))
          .thenReturn(
              Mono.just(
                  new ApplicationDetail().proceedings(List.of(new ProceedingDetail().id(7)))));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION_ID, "123");
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, proceedingFlow);
      session.setAttribute(USER_DETAILS, user);
      session.setAttribute(CURRENT_PROCEEDING, proceeding);

      mockMvc
          .perform(
              post(
                      "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove",
                      caseContext,
                      scopeLimitationId)
                  .session(session))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/proceedings/%s/confirm".formatted(caseContext, action)));

      assertTrue(
          proceeding.getScopeLimitations().isEmpty(),
          "ProceedingDetail's scope limitations should be empty after removal");
    }

    @ParameterizedTest
    @DisplayName("Refuses a proceeding left in the session by another application")
    @ValueSource(strings = {"application", "amendments"})
    void refusesProceedingFromAnotherApplication(String caseContext) {
      final ProceedingDetail amendmentProceeding = new ProceedingDetail().id(7);
      amendmentProceeding.setScopeLimitations(
          new ArrayList<>(List.of(new ScopeLimitationDetail().id(1))));
      when(applicationService.getApplication("123"))
          .thenReturn(
              Mono.just(
                  new ApplicationDetail().proceedings(List.of(new ProceedingDetail().id(8)))));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION_ID, "123");
      session.setAttribute(PROCEEDING_FLOW_FORM_DATA, new ProceedingFlowFormData("edit"));
      session.setAttribute(USER_DETAILS, new UserDetail());
      session.setAttribute(CURRENT_PROCEEDING, amendmentProceeding);

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      post(
                              "/{caseContext}/proceedings/scope-limitations/{scope-limitation-id}/remove",
                              caseContext,
                              1)
                          .session(session)));

      assertInstanceOf(AccessDeniedException.class, exception.getCause());
      assertFalse(amendmentProceeding.getScopeLimitations().isEmpty());
      verify(applicationService, never()).updateProceeding(any(), any());
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/case-costs")
  class GetCaseCostsTests {

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final ApplicationDetail application = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      costs.setRequestedCostLimitation(new BigDecimal("1000"));

      final CostsFormData costsFormData = new CostsFormData(new BigDecimal("20000.00"));
      costsFormData.setRequestedCostLimitation(String.valueOf(costs.getRequestedCostLimitation()));

      when(proceedingAndCostsMapper.toCostsFormData(any(CostStructureDetail.class)))
          .thenReturn(costsFormData);

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION, application);
      session.setAttribute(APPLICATION_COSTS, costs);

      mockMvc
          .perform(get("/%s/case-costs".formatted(caseContext)).session(session))
          .andExpect(status().isOk())
          .andExpect(view().name("application/case-costs"))
          .andExpect(model().attributeExists("costDetails"))
          .andExpect(model().attribute("costDetails", costsFormData))
          .andExpect(model().attributeExists(APPLICATION_COSTS))
          .andExpect(model().attribute(APPLICATION_COSTS, costs))
          .andExpect(model().attributeExists(APPLICATION))
          .andExpect(model().attribute(APPLICATION, application));

      verify(proceedingAndCostsMapper, times(1)).toCostsFormData(costs);
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/case-costs")
  class PostCaseCostsTests {

    @Test
    @DisplayName("Should return expected result - application")
    void shouldReturnExpectedResultApplication() throws Exception {
      final String applicationId = "123";
      final ApplicationDetail application = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      final UserDetail user = new UserDetail();
      final CostsFormData costsFormData = new CostsFormData(new BigDecimal("20000.00"));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION_ID, applicationId);
      session.setAttribute(APPLICATION, application);
      session.setAttribute(APPLICATION_COSTS, costs);
      session.setAttribute(USER_DETAILS, user);

      mockMvc
          .perform(
              post("/application/case-costs")
                  .session(session)
                  .flashAttr("costDetails", costsFormData))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/application/proceedings-and-costs#case-costs"));
    }

    @Test
    @DisplayName("Should return expected result - amendments")
    void shouldReturnExpectedResultAmendments() throws Exception {
      final String applicationId = "123";
      final ApplicationDetail application = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      final UserDetail user = new UserDetail();
      final CostsFormData costsFormData = new CostsFormData(new BigDecimal("20000.00"));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION_ID, applicationId);
      session.setAttribute(APPLICATION, application);
      session.setAttribute(APPLICATION_COSTS, costs);
      session.setAttribute(USER_DETAILS, user);

      mockMvc
          .perform(
              post("/amendments/case-costs")
                  .session(session)
                  .flashAttr("costDetails", costsFormData))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/amendments/proceedings-and-costs#case-costs"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should have validation errors")
    void shouldHaveValidationErrors(String caseContext) throws Exception {
      final String applicationId = "123";
      final ApplicationDetail application = new ApplicationDetail();
      final CostStructureDetail costs = new CostStructureDetail();
      final UserDetail user = new UserDetail();
      final CostsFormData costsFormData = new CostsFormData(new BigDecimal("20000.00"));

      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.reject("errorKey", "Default message");
                return null;
              })
          .when(costDetailsValidator)
          .validate(eq(costsFormData), any(BindingResult.class));

      final MockHttpSession session = new MockHttpSession();
      session.setAttribute(APPLICATION_ID, applicationId);
      session.setAttribute(APPLICATION, application);
      session.setAttribute(APPLICATION_COSTS, costs);
      session.setAttribute(USER_DETAILS, user);

      mockMvc
          .perform(
              post("/%s/case-costs".formatted(caseContext))
                  .session(session)
                  .flashAttr("costDetails", costsFormData))
          .andExpect(status().isOk())
          .andExpect(view().name("application/case-costs"))
          .andExpect(model().attributeHasErrors("costDetails"))
          .andExpect(model().attribute("costDetails", costsFormData))
          .andExpect(model().attribute(APPLICATION_COSTS, costs))
          .andExpect(model().attribute(APPLICATION, application));

      verify(costDetailsValidator, times(1)).validate(eq(costsFormData), any(BindingResult.class));
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/prior-authorities/add/type")
  class GetPriorAuthorityTypeTests {

    @DisplayName("Should return expected result")
    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {

      final List<PriorAuthorityTypeDetail> priorAuthorityTypes =
          List.of(
              new PriorAuthorityTypeDetail().code("1").description("Type 1"),
              new PriorAuthorityTypeDetail().code("2").description("Type 2"));

      final PriorAuthorityTypeDetails priorAuthorityTypeDetails =
          new PriorAuthorityTypeDetails().content(priorAuthorityTypes);

      when(lookupService.getPriorAuthorityTypes()).thenReturn(Mono.just(priorAuthorityTypeDetails));

      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData("add");

      mockMvc
          .perform(get("/{caseContext}/prior-authorities/add/type", caseContext))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-type"))
          .andExpect(model().attribute("priorAuthorityTypes", priorAuthorityTypes))
          .andExpect(model().attribute(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow))
          .andExpect(
              model()
                  .attribute(
                      "priorAuthorityTypeDetails",
                      priorAuthorityFlow.getPriorAuthorityTypeFormData()));

      verify(lookupService, times(1)).getPriorAuthorityTypes();
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/prior-authorities/add/type")
  class PostPriorAuthorityTypeTests {

    @DisplayName("Should return expected result")
    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final PriorAuthorityTypeFormData priorAuthorityTypeDetails = new PriorAuthorityTypeFormData();
      priorAuthorityTypeDetails.setPriorAuthorityType("1");

      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData("add");

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/add/type", caseContext)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .flashAttr("priorAuthorityTypeDetails", priorAuthorityTypeDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/prior-authorities/add/details?type=1".formatted(caseContext)));

      verify(priorAuthorityTypeDetailsValidator, times(1))
          .validate(any(PriorAuthorityTypeFormData.class), any(BindingResult.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should have validation errors")
    void shouldHaveValidationErrors(String caseContext) throws Exception {
      final PriorAuthorityTypeFormData priorAuthorityTypeFormData =
          new PriorAuthorityTypeFormData();
      priorAuthorityTypeFormData.setPriorAuthorityType("1");

      final List<PriorAuthorityTypeDetail> priorAuthorityTypes =
          List.of(
              new PriorAuthorityTypeDetail().code("1").description("Type 1"),
              new PriorAuthorityTypeDetail().code("2").description("Type 2"));

      final PriorAuthorityTypeDetails priorAuthorityTypeDetails =
          new PriorAuthorityTypeDetails().content(priorAuthorityTypes);
      when(lookupService.getPriorAuthorityTypes()).thenReturn(Mono.just(priorAuthorityTypeDetails));

      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData("add");

      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.rejectValue(
                    "priorAuthorityType",
                    "required.priorAuthorityType",
                    "Please complete 'Prior authority type'.");
                return null;
              })
          .when(priorAuthorityTypeDetailsValidator)
          .validate(any(PriorAuthorityTypeFormData.class), any(BindingResult.class));

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/add/type", caseContext)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .flashAttr("priorAuthorityTypeDetails", priorAuthorityTypeFormData))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-type"))
          .andExpect(
              model().attributeHasFieldErrors("priorAuthorityTypeDetails", "priorAuthorityType"))
          .andExpect(model().attribute("priorAuthorityTypeDetails", priorAuthorityTypeFormData))
          .andExpect(model().attribute(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow));

      verify(priorAuthorityTypeDetailsValidator, times(1))
          .validate(any(PriorAuthorityTypeFormData.class), any(BindingResult.class));
    }
  }

  private PriorAuthorityTypeDetail createPriorAuthorityTypeDetail() {
    return new PriorAuthorityTypeDetail()
        .code("1")
        .valueRequired(true)
        .priorAuthorities(
            List.of(
                new uk.gov.laa.ccms.data.model.PriorAuthorityDetail()
                    .code("testCode")
                    .dataType("LOV")
                    .lovCode("testLovCode")));
  }

  @Nested
  @DisplayName("GET: /{caseContext}/prior-authorities/{action}/details")
  class GetPriorAuthoritiesDetailsTests {

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result - add")
    void shouldReturnExpectedResultAdd(String caseContext) throws Exception {
      final String priorAuthorityAction = "add";
      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityFlowFormData priorAuthorityFlow =
          new PriorAuthorityFlowFormData(priorAuthorityAction);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);

      final PriorAuthorityTypeDetail priorAuthorityDynamicForm = createPriorAuthorityTypeDetail();

      when(applicationService.getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType()))
          .thenReturn(priorAuthorityDynamicForm);

      final CommonLookupDetail commonLookupDetail = new CommonLookupDetail();
      final List<CommonLookupValueDetail> commonLookupValues =
          List.of(new CommonLookupValueDetail().code("1").description("Value 1"));
      commonLookupDetail.setContent(commonLookupValues);
      when(lookupService.getCommonValues("testLovCode")).thenReturn(Mono.just(commonLookupDetail));

      mockMvc
          .perform(
              get(
                      "/{caseContext}/prior-authorities/{action}/details",
                      caseContext,
                      priorAuthorityAction)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-details"))
          .andExpect(model().attributeExists("testCode"))
          .andExpect(model().attribute("testCode", commonLookupValues))
          .andExpect(model().attribute("priorAuthorityDynamicForm", priorAuthorityDynamicForm))
          .andExpect(model().attributeExists("priorAuthorityDetails"))
          .andExpect(model().attribute(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow));

      verify(applicationService, times(1))
          .getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType());
      verify(lookupService, times(1)).getCommonValues("testLovCode");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result - edit")
    void shouldReturnExpectedResultEdit(String caseContext) throws Exception {
      final String priorAuthorityAction = "edit";
      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityFlowFormData priorAuthorityFlow =
          new PriorAuthorityFlowFormData(priorAuthorityAction);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);

      final PriorAuthorityTypeDetail priorAuthorityDynamicForm = createPriorAuthorityTypeDetail();

      when(applicationService.getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType()))
          .thenReturn(priorAuthorityDynamicForm);

      final CommonLookupDetail commonLookupDetail = new CommonLookupDetail();
      final List<CommonLookupValueDetail> commonLookupValues =
          List.of(new CommonLookupValueDetail().code("1").description("Value 1"));
      commonLookupDetail.setContent(commonLookupValues);
      when(lookupService.getCommonValues("testLovCode")).thenReturn(Mono.just(commonLookupDetail));

      mockMvc
          .perform(
              get(
                      "/{caseContext}/prior-authorities/{action}/details",
                      caseContext,
                      priorAuthorityAction)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-details"))
          .andExpect(model().attributeExists("testCode"))
          .andExpect(model().attribute("testCode", commonLookupValues))
          .andExpect(model().attribute("priorAuthorityDynamicForm", priorAuthorityDynamicForm))
          .andExpect(model().attributeExists("priorAuthorityDetails"))
          .andExpect(model().attribute(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow));

      verify(applicationService, times(1))
          .getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType());
      verify(lookupService, times(1)).getCommonValues("testLovCode");
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/prior-authorities/{action}/details")
  class PostPriorAuthoritiesDetails {

    private void stubPriorAuthorityOfApplication(final String applicationId) {
      final PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
      priorAuthority.setId(5);
      when(proceedingAndCostsMapper.toPriorAuthority(any(), any())).thenReturn(priorAuthority);
      when(applicationService.getApplication(applicationId))
          .thenReturn(Mono.just(new ApplicationDetail().priorAuthorities(List.of(priorAuthority))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Refuses editing a prior authority that is not part of the open application")
    void refusesEditingPriorAuthorityFromAnotherApplication(final String caseContext) {
      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");
      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData("edit");
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);
      // The flow still holds an amendment's prior authority after a draft was opened.
      final PriorAuthorityDetail amendmentPriorAuthority = new PriorAuthorityDetail();
      amendmentPriorAuthority.setId(5);
      when(proceedingAndCostsMapper.toPriorAuthority(any(), any()))
          .thenReturn(amendmentPriorAuthority);
      when(applicationService.getApplication("draft"))
          .thenReturn(Mono.just(new ApplicationDetail().priorAuthorities(List.of())));

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      post("/{caseContext}/prior-authorities/edit/details", caseContext)
                          .sessionAttr(APPLICATION_ID, "draft")
                          .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                          .sessionAttr(USER_DETAILS, new UserDetail())
                          .flashAttr(
                              "priorAuthorityDetails", new PriorAuthorityDetailsFormData())));

      assertInstanceOf(AccessDeniedException.class, exception.getCause());
      verify(applicationService, never()).updatePriorAuthority(any(), any());
    }

    @ParameterizedTest(name = "{0} case with action type {1}")
    @CsvSource({"application, add", "application, edit", "amendments, add", "amendments, edit"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(final String caseText, final String action) throws Exception {
      final String applicationId = "app123";
      final UserDetail user = new UserDetail();

      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityDetailsFormData priorAuthorityDetails =
          new PriorAuthorityDetailsFormData();
      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData(action);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);
      priorAuthorityFlow.setPriorAuthorityDetailsFormData(priorAuthorityDetails);

      if ("edit".equals(action)) {
        stubPriorAuthorityOfApplication(applicationId);
      }

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/{action}/details", caseText, action)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .sessionAttr(USER_DETAILS, user)
                  .flashAttr("priorAuthorityDetails", priorAuthorityDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl(String.format("/%s/proceedings-and-costs#prior-authority", caseText)));

      if ("add".equals(action)) {
        verify(applicationService, times(1)).addPriorAuthority(eq(applicationId), any(), eq(user));
      } else if ("edit".equals(action)) {
        verify(applicationService, times(1)).updatePriorAuthority(any(), eq(user));
      }
    }

    @ParameterizedTest(name = "{0} case with action type {1}")
    @CsvSource({"application, add", "application, edit", "amendments, add", "amendments, edit"})
    @DisplayName("Should have validation errors")
    void shouldHaveValidationErrors(final String caseContext, final String action)
        throws Exception {
      final String applicationId = "app123";
      final UserDetail user = new UserDetail();

      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityTypeDetail priorAuthorityDynamicForm = createPriorAuthorityTypeDetail();

      when(applicationService.getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType()))
          .thenReturn(priorAuthorityDynamicForm);

      final CommonLookupDetail commonLookupDetail = new CommonLookupDetail();
      final List<CommonLookupValueDetail> commonLookupValues =
          List.of(new CommonLookupValueDetail().code("1").description("Value 1"));
      commonLookupDetail.setContent(commonLookupValues);
      when(lookupService.getCommonValues("testLovCode")).thenReturn(Mono.just(commonLookupDetail));

      final PriorAuthorityDetailsFormData priorAuthorityDetails =
          new PriorAuthorityDetailsFormData();
      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData(action);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);
      priorAuthorityFlow.setPriorAuthorityDetailsFormData(priorAuthorityDetails);

      doAnswer(
              invocation -> {
                final BindingResult errors = invocation.getArgument(1);
                errors.rejectValue("summary", "required.summary", "Error Message");
                return null;
              })
          .when(priorAuthorityDetailsValidator)
          .validate(eq(priorAuthorityDetails), any(BindingResult.class));

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/{action}/details", caseContext, action)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .sessionAttr(USER_DETAILS, user)
                  .flashAttr("priorAuthorityDetails", priorAuthorityDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-details"))
          .andExpect(model().attributeHasFieldErrors("priorAuthorityDetails", "summary"));

      verify(priorAuthorityDetailsValidator, times(1))
          .validate(eq(priorAuthorityDetails), any(BindingResult.class));
      verify(applicationService, times(1))
          .getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType());
      verify(lookupService, times(1)).getCommonValues("testLovCode");
    }

    @ParameterizedTest(name = "{0} case with action type {1}")
    @CsvSource({"application, add", "application, edit", "amendments, add", "amendments, edit"})
    @DisplayName("Should return expected result max lengths not exceeded")
    void shouldReturnExpectedResultMaxLengthsNotExceeded(
        final String caseContext, final String action) throws Exception {
      final String applicationId = "app123";
      final UserDetail user = new UserDetail();

      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityDetailsFormData priorAuthorityDetails =
          new PriorAuthorityDetailsFormData();
      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData(action);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);
      priorAuthorityFlow.setPriorAuthorityDetailsFormData(priorAuthorityDetails);

      priorAuthorityDetails.setJustification(RandomStringUtils.insecure().nextAlphabetic(200));
      priorAuthorityDetails.setSummary(RandomStringUtils.insecure().nextAlphabetic(35));

      if ("edit".equals(action)) {
        stubPriorAuthorityOfApplication(applicationId);
      }

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/{action}/details", caseContext, action)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .sessionAttr(USER_DETAILS, user)
                  .flashAttr("priorAuthorityDetails", priorAuthorityDetails))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings-and-costs#prior-authority".formatted(caseContext)));

      if ("add".equals(action)) {
        verify(applicationService, times(1)).addPriorAuthority(eq(applicationId), any(), eq(user));
      } else if ("edit".equals(action)) {
        verify(applicationService, times(1)).updatePriorAuthority(any(), eq(user));
      }
    }

    @ParameterizedTest(name = "{0} case with action type {1}")
    @CsvSource({"application, add", "application, edit", "amendments, add", "amendments, edit"})
    @DisplayName("Should have validation errors max lengths exceeded")
    void shouldHaveValidationErrorsMaxLengthsExceeded(final String caseContext, final String action)
        throws Exception {
      final String applicationId = "app123";
      final UserDetail user = new UserDetail();

      final PriorAuthorityTypeFormData typeDetails = new PriorAuthorityTypeFormData();
      typeDetails.setPriorAuthorityType("1");

      final PriorAuthorityTypeDetail priorAuthorityDynamicForm = createPriorAuthorityTypeDetail();

      when(applicationService.getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType()))
          .thenReturn(priorAuthorityDynamicForm);

      final CommonLookupDetail commonLookupDetail = new CommonLookupDetail();
      final List<CommonLookupValueDetail> commonLookupValues =
          List.of(new CommonLookupValueDetail().code("1").description("Value 1"));
      commonLookupDetail.setContent(commonLookupValues);
      when(lookupService.getCommonValues("testLovCode")).thenReturn(Mono.just(commonLookupDetail));

      final PriorAuthorityDetailsFormData priorAuthorityDetails =
          new PriorAuthorityDetailsFormData();
      final PriorAuthorityFlowFormData priorAuthorityFlow = new PriorAuthorityFlowFormData(action);
      priorAuthorityFlow.setPriorAuthorityTypeFormData(typeDetails);
      priorAuthorityFlow.setPriorAuthorityDetailsFormData(priorAuthorityDetails);

      priorAuthorityDetails.setJustification(RandomStringUtils.insecure().nextAlphabetic(8001));
      priorAuthorityDetails.setSummary(RandomStringUtils.insecure().nextAlphabetic(36));

      mockMvc
          .perform(
              post("/{caseContext}/prior-authorities/{action}/details", caseContext, action)
                  .sessionAttr(APPLICATION_ID, applicationId)
                  .sessionAttr(PRIOR_AUTHORITY_FLOW_FORM_DATA, priorAuthorityFlow)
                  .sessionAttr(USER_DETAILS, user)
                  .flashAttr("priorAuthorityDetails", priorAuthorityDetails))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-details"))
          .andExpect(model().attributeHasFieldErrors("priorAuthorityDetails", "summary"))
          .andExpect(model().attributeHasFieldErrors("priorAuthorityDetails", "justification"));

      verify(priorAuthorityDetailsValidator, times(1))
          .validate(eq(priorAuthorityDetails), any(BindingResult.class));
      verify(applicationService, times(1))
          .getPriorAuthorityTypeDetail(typeDetails.getPriorAuthorityType());
      verify(lookupService, times(1)).getCommonValues("testLovCode");
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/prior-authorities/{prior-authority-id}/confirm")
  class GetPriorAuthorityConfirmTests {

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final int priorAuthorityId = 1;
      final String priorAuthorityStatus = "Status";
      final PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
      priorAuthority.setId(priorAuthorityId);
      priorAuthority.setStatus(priorAuthorityStatus);

      final List<PriorAuthorityDetail> priorAuthorities = Collections.singletonList(priorAuthority);

      when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any(PriorAuthorityDetail.class)))
          .thenReturn(new PriorAuthorityFlowFormData("edit"));

      mockMvc
          .perform(
              get(
                      "/{caseContext}/prior-authorities/{prior-authority-id}/confirm",
                      caseContext,
                      priorAuthorityId)
                  .sessionAttr(APPLICATION_PRIOR_AUTHORITIES, priorAuthorities))
          .andExpect(status().is3xxRedirection())
          .andExpect(redirectedUrl("/%s/prior-authorities/edit/details".formatted(caseContext)));

      verify(proceedingAndCostsMapper, times(1)).toPriorAuthorityFlowFormData(priorAuthority);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should redirect to review when prior authority is granted")
    void shouldRedirectToReviewWhenGranted(String caseContext) throws Exception {
      final int priorAuthorityId = 1;
      final String priorAuthorityStatus = "Grant";
      final PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
      priorAuthority.setType(new StringDisplayValue().id("EXPERT").displayValue("Expert"));
      priorAuthority.setId(priorAuthorityId);
      priorAuthority.setStatus(priorAuthorityStatus);

      final List<PriorAuthorityDetail> priorAuthorities = Collections.singletonList(priorAuthority);

      when(proceedingAndCostsMapper.toPriorAuthorityFlowFormData(any(PriorAuthorityDetail.class)))
          .thenReturn(new PriorAuthorityFlowFormData("edit"));

      mockMvc
          .perform(
              get(
                      "/{caseContext}/prior-authorities/{prior-authority-id}/confirm",
                      caseContext,
                      priorAuthorityId)
                  .sessionAttr(APPLICATION_PRIOR_AUTHORITIES, priorAuthorities))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-review"));

      verify(proceedingAndCostsMapper, times(1)).toPriorAuthorityFlowFormData(priorAuthority);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should throw exception when prior authority not found")
    void shouldThrowExceptionWhenPriorAuthorityNotFound(String caseContext) {
      final int priorAuthorityId = 1;
      final List<PriorAuthorityDetail> priorAuthorities = Collections.emptyList();

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      get(
                              "/{caseContext}/prior-authorities/{prior-authority-id}/confirm",
                              caseContext,
                              priorAuthorityId)
                          .sessionAttr(APPLICATION_PRIOR_AUTHORITIES, priorAuthorities)));

      assertInstanceOf(CaabApplicationException.class, exception.getCause());
      assertEquals(
          "No prior authority found with id: " + priorAuthorityId,
          exception.getCause().getMessage());
    }
  }

  @Nested
  @DisplayName("GET: /{caseContext}/prior-authorities/{prior-authority-id}/remove")
  class GetPriorAuthorityRemoveTests {

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final int priorAuthorityId = 1;
      final PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
      priorAuthority.setId(priorAuthorityId);

      final List<PriorAuthorityDetail> priorAuthorities = Collections.singletonList(priorAuthority);

      mockMvc
          .perform(
              get(
                      "/{caseContext}/prior-authorities/{prior-authority-id}/remove",
                      caseContext,
                      priorAuthorityId)
                  .sessionAttr(APPLICATION_PRIOR_AUTHORITIES, priorAuthorities))
          .andExpect(status().isOk())
          .andExpect(view().name("application/prior-authority-remove"))
          .andExpect(model().attribute("priorAuthority", priorAuthority));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should throw exception when prior authority not found")
    void shouldThrowExceptionWhenPriorAuthorityNotFound(String caseContext) {
      final int priorAuthorityId = 1;
      final List<PriorAuthorityDetail> priorAuthorities = Collections.emptyList();

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      get(
                              "/{caseContext}/prior-authorities/{prior-authority-id}/remove",
                              caseContext,
                              priorAuthorityId)
                          .sessionAttr(APPLICATION_PRIOR_AUTHORITIES, priorAuthorities)));

      assertInstanceOf(CaabApplicationException.class, exception.getCause());
      assertEquals(
          "No prior authority found with id: " + priorAuthorityId,
          exception.getCause().getMessage());
    }
  }

  @Nested
  @DisplayName("POST: /{caseContext}/prior-authorities/{prior-authority-id}/remove")
  class PostPriorAuthorityRemoveTests {

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Should return expected result")
    void shouldReturnExpectedResult(String caseContext) throws Exception {
      final int priorAuthorityId = 1;
      final UserDetail user = new UserDetail();
      final PriorAuthorityDetail priorAuthority = new PriorAuthorityDetail();
      priorAuthority.setId(priorAuthorityId);

      when(applicationService.getApplication("123"))
          .thenReturn(Mono.just(new ApplicationDetail().priorAuthorities(List.of(priorAuthority))));

      mockMvc
          .perform(
              post(
                      "/{caseContext}/prior-authorities/{prior-authority-id}/remove",
                      caseContext,
                      priorAuthorityId)
                  .sessionAttr(APPLICATION_ID, "123")
                  .sessionAttr(USER_DETAILS, user))
          .andExpect(status().is3xxRedirection())
          .andExpect(
              redirectedUrl("/%s/proceedings-and-costs#prior-authority".formatted(caseContext)));

      verify(applicationService, times(1)).deletePriorAuthority(priorAuthorityId, user);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application", "amendments"})
    @DisplayName("Refuses a prior authority that is not part of the open application")
    void refusesPriorAuthorityFromAnotherApplication(String caseContext) {
      final int priorAuthorityId = 1;
      final UserDetail user = new UserDetail();
      // The amendment's prior authority, still in the session after switching to a draft.
      final PriorAuthorityDetail amendmentPriorAuthority = new PriorAuthorityDetail();
      amendmentPriorAuthority.setId(priorAuthorityId);
      when(applicationService.getApplication("123"))
          .thenReturn(Mono.just(new ApplicationDetail().priorAuthorities(List.of())));

      final Exception exception =
          assertThrows(
              ServletException.class,
              () ->
                  mockMvc.perform(
                      post(
                              "/{caseContext}/prior-authorities/{prior-authority-id}/remove",
                              caseContext,
                              priorAuthorityId)
                          .sessionAttr(APPLICATION_ID, "123")
                          .sessionAttr(
                              APPLICATION_PRIOR_AUTHORITIES, List.of(amendmentPriorAuthority))
                          .sessionAttr(USER_DETAILS, user)));

      assertInstanceOf(AccessDeniedException.class, exception.getCause());
      verify(applicationService, never()).deletePriorAuthority(anyInt(), any());
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"application", "amendments"})
  @DisplayName("A proceeding action other than add or edit is not mapped")
  void unsupportedProceedingActionIsNotMapped(final String caseContext) throws Exception {
    mockMvc
        .perform(post("/{caseContext}/proceedings/other/confirm", caseContext))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/{caseContext}/proceedings/other/matter-type", caseContext))
        .andExpect(status().isNotFound());
  }
}
