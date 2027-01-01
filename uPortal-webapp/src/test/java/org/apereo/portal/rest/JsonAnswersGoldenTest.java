/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.google.common.collect.ImmutableSet;
import jakarta.servlet.ServletException;
import java.io.StringReader;
import java.lang.reflect.Constructor;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.UserProfile;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.events.IPortalEventFactory;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.dlm.DistributedUserLayout;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.permission.target.PermissionTargetImpl;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.marketplace.IMarketplaceRating;
import org.apereo.portal.portlet.marketplace.IMarketplaceService;
import org.apereo.portal.portlet.marketplace.MarketplacePortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.lookup.PersonLookupHelperImpl;
import org.apereo.portal.rest.group.EntityService;
import org.apereo.portal.rest.group.GroupRESTController;
import org.apereo.portal.rest.layout.MarketplaceEntry;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.apereo.portal.rest.permissions.PermissionsRESTController;
import org.apereo.portal.security.AuthorizationPrincipalHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.GoldenFiles;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.xml.sax.InputSource;

/**
 * Compares the whole answers of the REST controllers that wrap their value in a JSON object, such
 * as {@code {"people": [...]}}, with a recorded file: status, headers and body, for values, nulls,
 * empty lists and refusals. The services are mocks. Each line of the file is one request.
 */
public class JsonAnswersGoldenTest {

    private static final String GOLDEN = "rest/json-answers.txt";
    private static final String BROWSER_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";

    private final List<String> answers = new ArrayList<>();

    private final IPersonManager personManager = mock(IPersonManager.class);
    private final IPerson person = mock(IPerson.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);

    @BeforeEach
    public void signIn() {
        when(person.getUserName()).thenReturn("jdoe");
        when(person.getFullName()).thenReturn("Jane Doe");
        when(person.getEntityIdentifier()).thenReturn(new EntityIdentifier("jdoe", IPerson.class));
        when(personManager.getPerson(any())).thenReturn(person);
    }

    @Test
    public void answersAreAsRecorded() throws Exception {
        people();
        peopleV50();
        principals();
        session();
        groups();
        permissions();
        portlets();
        marketplace();
        layout();
        entities();

        GoldenFiles.verify(
                GOLDEN, answers, DatabaseVendor.HSQLDB, "no database", UnaryOperator.identity());
    }

    private void people() throws Exception {
        final PersonLookupHelperImpl lookup = lookupHelper();
        final PeopleRESTController controller = new PeopleRESTController();
        controller.setPersonManager(personManager);
        controller.setPersonLookupHelper(lookup);
        final MockMvc mvc = mvc(controller);

        final String search = "/people.json?searchTerms[]=username&username=jdoe";
        record(mvc, "one", get(search));
        record(mvc, "one, for a browser", get(search).header("Accept", BROWSER_ACCEPT));
        record(mvc, "one, asked for in XML", get(search).header("Accept", "application/xml"));
        record(mvc, "one, asked for in text", get(search).header("Accept", "text/plain"));
        when(lookup.searchForPeople(any(), anyMap())).thenReturn(Collections.emptyList());
        record(mvc, "none", get(search));
        when(lookup.searchForPeople(any(), anyMap())).thenReturn(null);
        record(mvc, "null", get(search));
        record(mvc, "found", get("/people/jdoe.json"));
        record(mvc, "found, dot in the name", get("/people/jane.doe.json"));
        record(mvc, "null", get("/people/nobody.json"));
        whileSignedOut(
                () -> {
                    record(mvc, "signed out", get(search));
                    record(mvc, "signed out", get("/people/jdoe.json"));
                });
    }

    private void peopleV50() throws Exception {
        final PeopleRESTControllerV50 controller = new PeopleRESTControllerV50();
        controller.setPersonManager(personManager);
        controller.setPersonLookupHelper(lookupHelper());
        final MockMvc mvc = mvc(controller);

        for (final String path : List.of("/v5-0/people/jdoe", "/v5-0/people/me")) {
            record(mvc, "found", get(path));
            record(mvc, "found, for a browser", get(path).header("Accept", BROWSER_ACCEPT));
            record(mvc, "found, asked for in XML", get(path).header("Accept", "application/xml"));
            whileSignedOut(() -> record(mvc, "signed out", get(path)));
        }
        record(mvc, "found, dot in the name", get("/v5-0/people/jane.doe"));
        record(mvc, "found, name like a file", get("/v5-0/people/jane.xml"));
        record(mvc, "found, name like a file", get("/v5-0/people/jane.pdf"));
        record(mvc, "found, name like an address", get("/v5-0/people/jane@example.com"));
        record(mvc, "null", get("/v5-0/people/nobody"));
    }

    private void principals() throws Exception {
        final JsonEntityBean unnamedPerson = new JsonEntityBean();
        unnamedPerson.setEntityType("person");
        unnamedPerson.setId("jdoe");
        final IGroupListHelper helper = mock(IGroupListHelper.class);
        when(helper.search("group", "a")).thenReturn(Collections.singleton(group()));
        when(helper.search("person", "a")).thenReturn(Collections.singleton(unnamedPerson));
        final PrincipalsRESTController controller = new PrincipalsRESTController();
        controller.setGroupListHelper(helper);
        final MockMvc mvc = mvc(controller);

        record(mvc, "found", get("/permissions/principals.json?q=a"));
        record(mvc, "none", get("/permissions/principals.json?q=b"));
    }

    private void session() throws Exception {
        final IPortalEventFactory events = mock(IPortalEventFactory.class);
        when(events.getPortalEventSessionId(any(), any())).thenReturn("key");
        final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);
        final SessionRESTController controller = new SessionRESTController();
        controller.setPersonManager(personManager);
        controller.setPortalEventFactory(events);
        controller.setSwapperManager(swapper);
        controller.setVersion("6");
        final MockMvc mvc = mvc(controller);

        record(mvc, "signed in", get("/session.json").session(new MockHttpSession()));
        when(swapper.getOriginalUsername(any())).thenReturn("admin");
        record(mvc, "swapped", get("/session.json").session(new MockHttpSession()));
        when(swapper.getOriginalUsername(any())).thenReturn(null);
        when(person.isGuest()).thenReturn(true);
        record(mvc, "guest", get("/session.json").session(new MockHttpSession()));
        when(person.isGuest()).thenReturn(false);
        record(mvc, "no session", get("/session.json"));
    }

    private void groups() throws Exception {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getKey()).thenReturn("local.1");
        when(group.getName()).thenReturn("Étudiants <1>");
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getParentGroups()).thenReturn(Collections.singleton(group));
        final IAuthorizationPrincipal groupPrincipal = mock(IAuthorizationPrincipal.class);
        when(groupPrincipal.getKey()).thenReturn("local.1");
        when(groupPrincipal.getPrincipalString()).thenReturn("3.local.1");
        final GroupRESTController controller = new GroupRESTController();
        controller.setPersonManager(personManager);
        final MockMvc mvc = mvc(controller);

        try (MockedStatic<GroupService> service = mockStatic(GroupService.class);
                MockedStatic<EntityService> entities = mockStatic(EntityService.class)) {
            service.when(() -> GroupService.getGroupMember("jdoe", IPerson.class))
                    .thenReturn(member);
            // Its one method that the controller calls isn't public
            final EntityService entityService =
                    mock(EntityService.class, invocation -> groupPrincipal);
            entities.when(EntityService::instance).thenReturn(entityService);
            record(mvc, "one", get("/groups"));
            record(mvc, "one, for a browser", get("/groups").header("Accept", BROWSER_ACCEPT));
        }
        whileSignedOut(() -> record(mvc, "signed out", get("/groups")));
    }

    private void permissions() throws Exception {
        final IPermissionActivity activity =
                newInstance("PermissionActivityImpl", "Browse", "BROWSE", "targets");
        final IPermissionOwner owner = newInstance("PermissionOwnerImpl", "Portlets", "UP_PORTLET");
        owner.getActivities().add(activity);
        final IPermissionOwnerDao dao = mock(IPermissionOwnerDao.class);
        when(dao.getAllPermissionOwners()).thenReturn(List.of(owner));
        when(dao.getPermissionOwner("UP_PORTLET")).thenReturn(owner);
        when(dao.getPermissionOwner(7L)).thenReturn(owner);
        when(dao.getPermissionActivity(1L)).thenReturn(activity);
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.searchTargets("a"))
                .thenReturn(
                        List.<IPermissionTarget>of(
                                new PermissionTargetImpl(
                                        "all", "All", IPermissionTarget.TargetType.OTHER)));
        final IPermissionTargetProviderRegistry registry =
                mock(IPermissionTargetProviderRegistry.class);
        when(registry.getTargetProvider("targets")).thenReturn(provider);
        final IGroupListHelper helper = mock(IGroupListHelper.class);
        when(helper.getEntityForPrincipal("3.local.1")).thenReturn(group());
        when(helper.getEntity(eq("person"), eq("jdoe"), anyBoolean())).thenReturn(group());
        when(helper.getEntity(eq("person"), eq("jane.doe"), anyBoolean())).thenReturn(group());
        final JsonPermission permission = new JsonPermission();
        permission.setOwnerKey("UP_PORTLET");
        permission.setInherited(true);
        final PermissionAssignments assignments = mock(PermissionAssignments.class);
        when(assignments.getAssignmentsForEntity(any(), eq(false))).thenReturn(List.of(permission));
        when(assignments.getAssignmentsOnTarget(anyString(), eq(false)))
                .thenReturn(List.of(permission));
        final PermissionsRESTController controller = new PermissionsRESTController();
        controller.setPermissionOwnerDao(dao);
        controller.setPermissionTargetProviderRegistry(registry);
        controller.setGroupListHelper(helper);
        controller.setPermissionAssignments(assignments);
        final MockMvc mvc = mvc(controller);

        record(mvc, "one", get("/permissions/owners.json"));
        record(mvc, "found", get("/permissions/owners/UP_PORTLET.json"));
        record(mvc, "found by id", get("/permissions/owners/7.json"));
        record(mvc, "null", get("/permissions/owners/NONE.json"));
        record(mvc, "one", get("/permissions/activities.json"));
        record(mvc, "none", get("/permissions/activities.json?q=zzz"));
        record(mvc, "one", get("/permissions/1/targets.json?q=a"));
        record(mvc, "none", get("/permissions/2/targets.json?q=a"));
        for (final String path :
                List.of(
                        "/assignments/principal/3.local.1.json",
                        "/v5-5/permissions/assignments/users/jdoe",
                        "/v5-5/permissions/assignments/users/jane.doe",
                        "/assignments/person/jdoe.json",
                        "/assignments/target/3.local.1.json")) {
            record(mvc, "one", get(path));
            record(mvc, "none", get(path + "?includeInherited=true"));
        }
        for (final String path :
                List.of(
                        "/assignments/principal/3.local.1.json",
                        "/v5-5/permissions/assignments/users/jdoe",
                        "/assignments/person/jdoe.json",
                        "/assignments/target/3.local.1.json")) {
            record(mvc, "only reads", post(path));
            record(mvc, "only reads", options(path));
        }
        record(mvc, "unknown", get("/assignments/principal/none.json"));
        record(mvc, "unknown", get("/v5-5/permissions/assignments/users/nobody"));
        record(mvc, "unknown", get("/assignments/person/nobody.json"));
        record(mvc, "unknown", get("/assignments/target/none.json"));
    }

    private void portlets() throws Exception {
        final MarketplacePortletDefinition portlet = portlet();
        final IAuthorizationService authorization = mock(IAuthorizationService.class);
        when(authorization.newPrincipal(anyString(), any())).thenReturn(principal);
        when(authorization.canPrincipalManage(principal, "42")).thenReturn(true);
        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getAllPortletDefinitions())
                .thenReturn(List.<IPortletDefinition>of(portlet));
        when(definitions.getPortletDefinitionByFname("news")).thenReturn(portlet);
        final PortletCategory category = category();
        final IPortletCategoryRegistry categories = mock(IPortletCategoryRegistry.class);
        when(categories.getParentCategories(any(IPortletDefinition.class)))
                .thenReturn(Collections.singleton(category));
        final PortletsRESTController controller = new PortletsRESTController();
        ReflectionTestUtils.setField(controller, "personManager", personManager);
        ReflectionTestUtils.setField(controller, "authorizationService", authorization);
        ReflectionTestUtils.setField(controller, "portletDefinitionRegistry", definitions);
        ReflectionTestUtils.setField(controller, "portletCategoryRegistry", categories);
        final MockMvc mvc = mvc(controller);

        record(mvc, "one", get("/portlets.json"));
        record(mvc, "none", get("/portlets.json?requiredPermissionType=BROWSE"));
        when(principal.canRender("42")).thenReturn(true);
        record(mvc, "allowed", get("/portlet/news.json"));
        when(principal.canRender("42")).thenReturn(false);
        record(mvc, "not allowed", get("/portlet/news.json"));
        record(mvc, "unknown", get("/portlet/none.json"));
    }

    private void marketplace() throws Exception {
        final MarketplacePortletDefinition portlet = portlet();
        final IMarketplaceService service = mock(IMarketplaceService.class);
        when(service.getOrCreateMarketplacePortletDefinitionIfTheFnameExists("news"))
                .thenReturn(portlet);
        final MarketplaceEntry entry = new MarketplaceEntry(portlet, person);
        final IMarketplaceRatingDao ratings = mock(IMarketplaceRatingDao.class);
        final MarketplaceRESTController controller = new MarketplaceRESTController();
        controller.setPersonManager(personManager);
        controller.setMarketplaceService(service);
        controller.setMarketplaceRatingDAO(ratings);
        final MockMvc mvc = mvc(controller);

        try (MockedStatic<AuthorizationPrincipalHelper> principals =
                mockStatic(AuthorizationPrincipalHelper.class)) {
            principals
                    .when(() -> AuthorizationPrincipalHelper.principalFromUser(any()))
                    .thenReturn(principal);
            record(mvc, "none", get("/marketplace/entries.json"));
            when(service.browseableMarketplaceEntriesFor(any(), any()))
                    .thenReturn(ImmutableSet.of(entry));
            record(mvc, "one", get("/marketplace/entries.json"));
            for (final String path :
                    List.of(
                            "/marketplace/entry/news.json",
                            "/marketplace/news/getRating",
                            "/v5-0/marketplace/news/ratings")) {
                record(mvc, "not allowed", get(path));
            }
            record(mvc, "not allowed", post("/marketplace/news/rating/3"));

            when(service.mayBrowsePortlet(principal, portlet)).thenReturn(true);
            record(mvc, "allowed", get("/marketplace/entry/news.json"));
            record(mvc, "only reads", post("/marketplace/entry/news.json"));
            record(mvc, "only reads", options("/marketplace/entry/news.json"));
            record(mvc, "null", get("/marketplace/news/getRating"));
            record(mvc, "without a review", post("/marketplace/news/rating/3"));
            record(mvc, "with a review", post("/marketplace/news/rating/3").param("review", "Gut"));
            record(mvc, "not a manager", get("/v5-0/marketplace/news/ratings"));
            when(principal.canManage("42")).thenReturn(true);
            when(ratings.getRatingsByFname("news")).thenReturn(Collections.emptySet());
            record(mvc, "manager, none", get("/v5-0/marketplace/news/ratings"));

            final IMarketplaceRating rating = mock(IMarketplaceRating.class);
            when(rating.getRating()).thenReturn(4);
            when(ratings.getRating(any(), eq(portlet))).thenReturn(rating);
            when(ratings.getRatingsByFname("news")).thenReturn(Collections.singleton(rating));
            record(mvc, "found", get("/marketplace/news/getRating"));
            record(mvc, "manager, one", get("/v5-0/marketplace/news/ratings"));
            when(ratings.getRatingsByFname("news")).thenReturn(null);
            record(mvc, "manager, null", get("/v5-0/marketplace/news/ratings"));
        }
    }

    private void layout() throws Exception {
        final MarketplacePortletDefinition portlet = portlet();
        when(portlet.getAlternativeMaximizedLink()).thenReturn("https://news.example.edu/");
        final IPortletDefinitionDao definitions = mock(IPortletDefinitionDao.class);
        when(definitions.getPortletDefinitionByFname("news")).thenReturn(portlet);
        final UserPreferencesManager preferences = mock(UserPreferencesManager.class);
        when(preferences.getUserProfile()).thenReturn(new UserProfile());
        final IUserInstance instance = mock(IUserInstance.class);
        when(instance.getPreferencesManager()).thenReturn(preferences);
        final IUserInstanceManager instances = mock(IUserInstanceManager.class);
        when(instances.getUserInstance(any())).thenReturn(instance);
        final DistributedUserLayout userLayout = mock(DistributedUserLayout.class);
        when(userLayout.getLayout())
                .thenReturn(
                        DocumentBuilderFactory.newInstance()
                                .newDocumentBuilder()
                                .parse(
                                        new InputSource(
                                                new StringReader(
                                                        "<layout><folder name='Empty'/><folder"
                                                                + " name='Home'><channel ID='n1'"
                                                                + " fname='news'/>"
                                                                + "</folder></layout>"))));
        final IUserLayoutStore store = mock(IUserLayoutStore.class);
        when(store.getUserLayout(any(), any())).thenReturn(userLayout);
        final LayoutRESTController controller = new LayoutRESTController();
        controller.setPersonManager(personManager);
        controller.setUserInstanceManager(instances);
        controller.setUserLayoutStore(store);
        controller.setPortletDao(definitions);
        final MockMvc mvc = mvc(controller);

        record(mvc, "one", get("/layoutDoc"));
        record(mvc, "none", get("/layoutDoc?tab=Empty"));
        when(store.getUserLayout(any(), any())).thenThrow(new IllegalStateException());
        record(mvc, "failed", get("/layoutDoc"));
    }

    private void entities() throws Exception {
        final JsonEntityBean group = group();
        final JsonEntityBean hidden = group();
        hidden.setId("local.2");
        final IGroupListHelper helper = mock(IGroupListHelper.class);
        when(helper.getEntity("group", "local.1", true)).thenReturn(group);
        when(helper.getEntity("group", "local.2", true)).thenReturn(hidden);
        when(helper.search("group", "a")).thenReturn(Set.of(group, hidden));
        when(helper.search("group", "b")).thenReturn(Set.of(hidden));
        // Refuses null too, as PortalPermissionEvaluator does
        final PermissionEvaluator evaluator = mock(PermissionEvaluator.class);
        when(evaluator.hasPermission(any(), eq(group), eq("VIEW"))).thenReturn(true);
        final EntitiesRESTController controller = new EntitiesRESTController();
        controller.setGroupListHelper(helper);
        controller.setPermissionEvaluator(evaluator);
        final MockMvc mvc = mvc(controller);

        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("jdoe", null));
        try {
            final String found = "/entities/group/local.1.json";
            record(mvc, "allowed", get(found));
            record(mvc, "allowed, for a browser", get(found).header("Accept", BROWSER_ACCEPT));
            record(
                    mvc,
                    "allowed, asked for in XML",
                    get(found).header("Accept", "application/xml"));
            record(mvc, "not allowed", get("/entities/group/local.2.json"));
            record(mvc, "null", get("/entities/group/none.json"));
            final String search = "/entities.json?entityType[]=group&q=";
            record(mvc, "one of two allowed", get(search + "a"));
            record(mvc, "none allowed", get(search + "b"));
            record(mvc, "none", get(search + "c"));
            record(mvc, "without a type", get("/entities.json?q=a"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static PersonLookupHelperImpl lookupHelper() {
        final Map<String, List<Object>> attributes = new LinkedHashMap<>();
        attributes.put("username", new ArrayList<>(List.of("jdoe")));
        attributes.put("displayName", new ArrayList<>(List.of("Jäne \"J\" <Doe> 日本")));
        attributes.put("groups", new ArrayList<>());
        attributes.put("mail", null);
        final PersonAttributeSource source = mock(PersonAttributeSource.class);
        when(source.getPerson("jdoe")).thenReturn(new SimplePersonAttributes("jdoe", attributes));
        // Without groups and mail, which have no value
        final PersonAttributes found = new PortalRootPersonAttributeDao(source).getPerson("jdoe");
        final PersonLookupHelperImpl lookup = mock(PersonLookupHelperImpl.class);
        when(lookup.searchForPeople(any(), anyMap())).thenReturn(List.of(found));
        when(lookup.findPerson(any(), eq("jdoe"))).thenReturn(found);
        when(lookup.findPerson(any(), startsWith("jane"))).thenReturn(found);
        return lookup;
    }

    private static JsonEntityBean group() {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType("group");
        group.setId("local.1");
        group.setName("Students");
        group.setPrincipalString("3.local.1");
        return group;
    }

    private static PortletCategory category() {
        final PortletCategory category = mock(PortletCategory.class);
        when(category.getName()).thenReturn("NEWS");
        return category;
    }

    /** A portlet with only the values that every portlet has; the others are null or empty. */
    private static MarketplacePortletDefinition portlet() {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn("42");
        final IPortletType type = mock(IPortletType.class);
        when(type.getName()).thenReturn("Portlet");
        final PortletCategory category = category();
        final MarketplacePortletDefinition portlet = mock(MarketplacePortletDefinition.class);
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        when(portlet.getType()).thenReturn(type);
        when(portlet.getFName()).thenReturn("news");
        when(portlet.getName()).thenReturn("News");
        when(portlet.getTitle()).thenReturn("News & <more>");
        when(portlet.getLifecycleState()).thenReturn(PortletLifecycleState.PUBLISHED);
        when(portlet.getCategories()).thenReturn(Collections.singleton(category));
        return portlet;
    }

    /** The permission entities aren't public, and uPortal only gets them from the database. */
    @SuppressWarnings("unchecked")
    private static <T> T newInstance(String className, Object... arguments) throws Exception {
        final Class<?>[] types = new Class<?>[arguments.length];
        Arrays.fill(types, String.class);
        final Constructor<?> constructor =
                Class.forName("org.apereo.portal.permission.dao.jpa." + className)
                        .getConstructor(types);
        constructor.setAccessible(true);
        return (T) constructor.newInstance(arguments);
    }

    private static MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller).build();
    }

    private void record(MockMvc mvc, String situation, MockHttpServletRequestBuilder builder)
            throws Exception {
        final MockHttpServletRequest request = builder.buildRequest(new MockServletContext());
        final String query = request.getQueryString();
        final String asked =
                request.getMethod()
                        + " "
                        + request.getRequestURI()
                        + (query == null ? "" : "?" + query)
                        + " ("
                        + situation
                        + ") -> ";
        final MockHttpServletResponse response;
        try {
            response = mvc.perform(builder).andReturn().getResponse();
        } catch (ServletException e) {
            if (e.getCause() instanceof AccessDeniedException) {
                // Spring Security's filters answer 403
                answers.add(asked + "access denied");
                return;
            }
            answers.add(asked + "fails: " + e.getMessage());
            return;
        }
        final StringBuilder headers = new StringBuilder();
        for (final String name : new TreeSet<>(response.getHeaderNames())) {
            headers.append(name).append('=').append(response.getHeaders(name)).append(' ');
        }
        answers.add(asked + response.getStatus() + " " + headers + body(response));
    }

    /** The body, with the keys of its objects in order: the order carries no meaning. */
    private static String body(MockHttpServletResponse response) throws Exception {
        final String body =
                new String(response.getContentAsByteArray(), StandardCharsets.UTF_8)
                        .replace(InetAddress.getLocalHost().getHostName(), "<host>");
        if (!body.startsWith("{")) {
            return body.replace("\n", "\\n");
        }
        return new ObjectMapper()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
                .writeValueAsString(new ObjectMapper().readValue(body, Map.class));
    }

    private void whileSignedOut(Requests requests) throws Exception {
        when(personManager.getPerson(any())).thenReturn(null);
        requests.send();
        when(personManager.getPerson(any())).thenReturn(person);
    }

    private interface Requests {
        void send() throws Exception;
    }
}
