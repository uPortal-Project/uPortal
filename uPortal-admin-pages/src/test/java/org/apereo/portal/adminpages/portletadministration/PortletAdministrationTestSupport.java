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
package org.apereo.portal.adminpages.portletadministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import org.apache.pluto.container.om.portlet.PortletApplicationDefinition;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.apereo.portal.portletpublishing.xml.PortletPublishingDefinition;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.apereo.portal.portlets.portletadmin.xmlsupport.IChannelPublishingDefinitionDao;
import org.jsoup.nodes.Document;
import org.jspecify.annotations.Nullable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * A portlet {@code News} in the category {@code Library}, the types {@code Feed} and {@code
 * Portlet}, and a second category {@code Campus}. {@link #allow} sets the lifecycle states that the
 * administrator may manage in a category. At first it is every state in both.
 */
final class PortletAdministrationTestSupport {

    static final String URL = "/uPortal/admin/portlet-administration";
    static final String NEWS = "12";
    static final String LIBRARY = "local.5";
    static final String CAMPUS = "local.6";
    static final int FEED = 3;
    static final int PORTLET = 1;

    final PortletAdministrationHelper helper = spy(new PortletAdministrationHelper());
    final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    final IPortletDefinitionRegistry definitions;
    final IPortletDefinition news = mock(IPortletDefinition.class);
    final AdminPagesMvc mvc;
    final JsonEntityBean library = entity(EntityEnum.CATEGORY, LIBRARY, "Library <b>");
    final JsonEntityBean campus = entity(EntityEnum.CATEGORY, CAMPUS, "Campus");
    final JsonEntityBean students = entity(EntityEnum.GROUP, "local.1", "Students");
    final JsonEntityBean staff = entity(EntityEnum.GROUP, "local.2", "Staff");

    /** What the helper was asked to save. */
    final List<PortletDefinitionForm> saved = new ArrayList<>();

    private final Map<String, Set<PortletLifecycleState>> allowed = new LinkedHashMap<>();
    private final Map<IPortletType, PortletPublishingDefinition> types = new LinkedHashMap<>();
    private final IPortletCategoryRegistry categoryRegistry = mock(IPortletCategoryRegistry.class);
    private List<IPortletLifecycleEntry> lifecycle = List.of();
    private @Nullable String stopDate;

    PortletAdministrationTestSupport() throws Exception {
        allow(LIBRARY, PortletLifecycleState.values());
        allow(CAMPUS, PortletLifecycleState.values());

        final IChannelPublishingDefinitionDao typeDao = mock(IChannelPublishingDefinitionDao.class);
        final IPortletTypeRegistry typeRegistry = mock(IPortletTypeRegistry.class);
        addType(FEED, "Feed", PortletSettingsTest.everyField(), typeDao, typeRegistry);
        addType(PORTLET, "Portlet", new PortletPublishingDefinition(), typeDao, typeRegistry);

        when(news.getName()).thenReturn("News <i>");
        final IPortletDefinitionId newsId = id(NEWS);
        when(news.getPortletDefinitionId()).thenReturn(newsId);
        when(news.getType()).thenReturn(types.keySet().iterator().next());
        when(news.getLifecycle()).thenAnswer(call -> lifecycle);
        setState(PortletLifecycleState.PUBLISHED);
        final PortletCategory category = new PortletCategory(LIBRARY);
        category.setName(library.getName());
        when(categoryRegistry.getParentCategories(news)).thenReturn(Set.of(category));

        for (final JsonEntityBean entity : List.of(library, campus, students, staff)) {
            when(groupListHelper.getEntity(
                            eq(entity.getEntityType().toString()),
                            eq(entity.getId()),
                            anyBoolean()))
                    .thenReturn(entity);
        }
        final JsonEntityBean everyone = entity(EntityEnum.GROUP, "local.0", "Everyone");
        everyone.addChild(students);
        everyone.addChild(staff);
        when(groupListHelper.getRootEntity("group")).thenReturn(everyone);
        when(groupListHelper.getEntity(eq("group"), eq("local.0"), anyBoolean()))
                .thenReturn(everyone);
        final JsonEntityBean all = entity(EntityEnum.CATEGORY, "local.4", "All categories");
        all.addChild(library);
        all.addChild(campus);
        when(groupListHelper.getRootEntity("category")).thenReturn(all);
        when(groupListHelper.getEntity(eq("category"), eq("local.4"), anyBoolean()))
                .thenReturn(all);

        ReflectionTestUtils.setField(helper, "portletPublishingDefinitionDao", typeDao);
        ReflectionTestUtils.setField(helper, "portletTypeRegistry", typeRegistry);
        stubHelper();

        mvc =
                new AdminPagesMvc("portlet-administration")
                        .withBean(PortletAdministrationHelper.class, helper)
                        .withBean(IPortletCategoryRegistry.class, categoryRegistry)
                        .withBean(IChannelPublishingDefinitionDao.class, typeDao)
                        .withBean(IGroupListHelper.class, groupListHelper)
                        .withBean(
                                GroupAdministrationHelper.class,
                                mock(GroupAdministrationHelper.class))
                        .withBean(PagsService.class, mock(PagsService.class));
        definitions =
                (IPortletDefinitionRegistry)
                        ReflectionTestUtils.getField(mvc, "definitionRegistry");
        when(definitions.getPortletDefinition(NEWS)).thenReturn(news);
    }

    private void stubHelper() {
        doAnswer(
                        call -> {
                            final PortletLifecycleState state =
                                    call.getArgument(1) != null
                                            ? call.getArgument(1)
                                            : PortletLifecycleState.CREATED;
                            final SortedSet<JsonEntityBean> categories = call.getArgument(2);
                            return categories.stream()
                                    .anyMatch(
                                            category ->
                                                    allowed.getOrDefault(category.getId(), Set.of())
                                                            .contains(state));
                        })
                .when(helper)
                .hasLifecyclePermission(any(), any(), any());
        doReturn(types).when(helper).getAllowableChannelPublishingDefinitions(any());
        doAnswer(call -> newForm()).when(helper).createPortletDefinitionForm(any(), eq(NEWS));
        doAnswer(
                        call -> {
                            final PortletDefinitionForm form = call.getArgument(1);
                            saved.add(form);
                            final PortletDefinitionForm result = new PortletDefinitionForm();
                            result.setId(form.isNew() ? "77" : form.getId());
                            result.setFname(form.getFname());
                            return result;
                        })
                .when(helper)
                .savePortletRegistration(any(), any());
        doReturn(false).when(helper).shouldDisplayLayoutLink(any(), any(), anyString());
        doReturn(false).when(helper).supportsConfigMode(any());
        doReturn(null).when(helper).getPortletDescriptor(any());
        doAnswer(
                        call -> {
                            final PortletDefinitionForm form = call.getArgument(0);
                            form.setTitle(form.getPortletName());
                            form.setName(form.getPortletName());
                            return null;
                        })
                .when(helper)
                .loadDefaultsFromPortletDefinitionIfNew(any());
        final PortletApplicationDefinition application = mock(PortletApplicationDefinition.class);
        when(application.getName()).thenReturn("/Calendar");
        final PortletDefinition calendar = mock(PortletDefinition.class);
        when(calendar.getApplication()).thenReturn(application);
        when(calendar.getPortletName()).thenReturn("calendar");
        doReturn(
                        List.of(
                                new PortletAdministrationHelper.PortletApplication(
                                        "/Calendar", List.of(calendar))))
                .when(helper)
                .getPortletApplications();
    }

    /** The form of News, as PortletAdministrationHelper makes it from the definition. */
    private PortletDefinitionForm newForm() {
        final PortletDefinitionForm form = new PortletDefinitionForm();
        form.setId(NEWS);
        form.setTypeId(FEED);
        form.setChannelPublishingDefinition(types.values().iterator().next());
        form.getParameters().remove("chromeStyle");
        form.setStopDate(stopDate);
        form.setFname("news");
        form.setName("News <i>");
        form.setTitle("News <i>");
        form.setDescription("Old description");
        form.setLifecycleState(news.getLifecycleState());
        form.addCategory(library);
        form.setPrincipals(Set.of(students), true);
        return form;
    }

    private void addType(
            int id,
            String name,
            PortletPublishingDefinition definition,
            IChannelPublishingDefinitionDao dao,
            IPortletTypeRegistry registry) {
        final IPortletType type = mock(IPortletType.class);
        when(type.getId()).thenReturn(id);
        when(type.getName()).thenReturn(name);
        when(type.getDescription()).thenReturn("Publishes a " + name);
        types.put(type, definition);
        when(dao.getChannelPublishingDefinition(id)).thenReturn(definition);
        when(registry.getPortletType(id)).thenReturn(type);
    }

    private static IPortletDefinitionId id(String value) {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn(value);
        return id;
    }

    static JsonEntityBean entity(EntityEnum type, String id, String name) {
        final JsonEntityBean entity = new JsonEntityBean();
        entity.setEntityType(type);
        entity.setId(id);
        entity.setName(name);
        entity.setTargetString(id);
        return entity;
    }

    /** The administrator may manage exactly these states in the category. */
    void allow(String category, PortletLifecycleState... states) {
        allowed.put(
                category, states.length == 0 ? Set.of() : EnumSet.copyOf(Arrays.asList(states)));
    }

    /** News was never fully created. */
    void removeState() {
        when(news.getLifecycleState()).thenReturn(null);
        lifecycle = List.of();
    }

    /** Plans a maintenance of News, as the form stores it. */
    void planMaintenance(String date) {
        stopDate = date;
    }

    /** The state of News, and the states that it is planned to have. */
    void setState(PortletLifecycleState current, PortletLifecycleState... planned) {
        when(news.getLifecycleState()).thenReturn(current);
        final List<IPortletLifecycleEntry> entries = new ArrayList<>();
        entries.add(entry(current));
        for (final PortletLifecycleState state : planned) {
            entries.add(entry(state));
        }
        lifecycle = entries;
    }

    private static IPortletLifecycleEntry entry(PortletLifecycleState state) {
        final IPortletLifecycleEntry entry = mock(IPortletLifecycleEntry.class);
        when(entry.getLifecycleState()).thenReturn(state);
        when(entry.getDate()).thenReturn(new Date());
        return entry;
    }

    /** Leaves the administrator with these types of portlet only. */
    void allowTypes(Integer... ids) {
        types.keySet().removeIf(type -> !List.of(ids).contains(type.getId()));
    }

    /** Another portlet that has this fname and name. */
    void publishOther(String fname, String name) {
        final IPortletDefinition other = mock(IPortletDefinition.class);
        final IPortletDefinitionId otherId = id("13");
        when(other.getPortletDefinitionId()).thenReturn(otherId);
        when(definitions.getPortletDefinitionByFname(fname)).thenReturn(other);
        when(definitions.getPortletDefinitionByName(name)).thenReturn(other);
    }

    Document show(String url) throws Exception {
        return mvc.content(mvc.perform(ADMIN, get(url)).andExpect(status().isOk()).andReturn());
    }

    String follow(MockHttpServletRequestBuilder request) throws Exception {
        return redirect(mvc.perform(ADMIN, request).andReturn());
    }

    String post(MockHttpServletRequestBuilder request) throws Exception {
        return redirect(mvc.performWithCsrf(ADMIN, request).andReturn());
    }

    /** Opens the form of News and returns its URL. */
    String edit() throws Exception {
        return follow(get(URL + "/portlet/edit").param("id", NEWS));
    }

    private static String redirect(MvcResult result) {
        assertEquals(302, result.getResponse().getStatus());
        final String url = result.getResponse().getRedirectedUrl();
        assertNotNull(url);
        return url;
    }
}
