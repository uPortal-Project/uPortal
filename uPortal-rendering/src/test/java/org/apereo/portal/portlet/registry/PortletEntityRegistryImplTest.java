/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.portlet.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.apache.commons.lang3.SerializationUtils;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl;
import org.apereo.portal.portlet.om.AbstractObjectId;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

public class PortletEntityRegistryImplTest {

    private static final String NODE = "u12l1n34";
    private static final int USER = 7;

    /** The stored session, as in Redis: the attributes by name. */
    private final Map<String, byte[]> store = new HashMap<>();

    /** The attributes that the last request saved. */
    private Set<String> saved = Set.of();

    /** The preferences in the database, or null without an entity there. */
    private List<IPortletPreference> database;

    private final PortletEntityRegistryImpl registry = new PortletEntityRegistryImpl();
    private final TestId definitionId = new TestId("80");
    private final TestId deletedId = new TestId("81");
    private final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);

    private static final class TestId extends AbstractObjectId
            implements IPortletDefinitionId, IPortletEntityId {
        private static final long serialVersionUID = 1L;

        TestId(String id) {
            super(id);
        }

        @Override
        public long getLongId() {
            return Long.parseLong(getStringId());
        }
    }

    @BeforeEach
    public void setUp() {
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortletOrPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        when(portalRequestUtils.getOriginalPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        this.registry.setPortalRequestUtils(portalRequestUtils);

        final IUserInstance userInstance = mock(IUserInstance.class, RETURNS_DEEP_STUBS);
        when(userInstance.getPerson().isGuest()).thenReturn(false);
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        when(userInstanceManager.getUserInstance(any())).thenReturn(userInstance);
        this.registry.setUserInstanceManager(userInstanceManager);

        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(this.definitionId);
        when(this.definitions.getPortletDefinition(any(IPortletDefinitionId.class)))
                .thenReturn(definition);
        this.registry.setPortletDefinitionRegistry(this.definitions);

        final IPortletEntity stored = mock(IPortletEntity.class);
        when(stored.getPortletEntityId()).thenReturn(new TestId("1"));
        when(stored.getPortletDefinitionId()).thenReturn(this.definitionId);
        when(stored.getPortletDefinition()).thenReturn(definition);
        when(stored.getLayoutNodeId()).thenReturn(NODE);
        when(stored.getUserId()).thenReturn(USER);
        when(stored.getPortletPreferences()).thenAnswer(call -> this.database);
        final IPortletEntityDao dao = mock(IPortletEntityDao.class);
        when(dao.getPortletEntity(eq(NODE), anyInt()))
                .thenAnswer(call -> this.database == null ? null : stored);
        when(dao.createPortletEntity(any(), anyString(), anyInt()))
                .thenAnswer(
                        call -> {
                            this.database = new ArrayList<>();
                            return stored;
                        });
        this.registry.setPortletEntityDao(dao);
    }

    @Test
    public void aStoredSessionShowsSavedPreferences() {
        inRequest(this::entity);
        inRequest(request -> save(request, "timezone", "Europe/London"));
        inRequest(request -> assertEquals(List.of("timezone"), names(entity(request))));
    }

    /** The copy in the session is empty, and a save must not write it over the database. */
    @Test
    public void aSecondSaveKeepsTheFirst() {
        inRequest(this::entity);
        inRequest(request -> save(request, "timezone", "Europe/London"));
        inRequest(request -> save(request, "days", "7"));
        inRequest(request -> assertEquals(List.of("timezone", "days"), names(entity(request))));
    }

    /** A page sends one request for each portlet, and they run at the same time. */
    @Test
    public void aSaveForAnotherPortletKeepsTheFirst() {
        inRequest(this::entity);
        inRequest(this::otherEntity);

        inRequest(
                other -> {
                    inRequest(request -> save(request, "timezone", "Europe/London"));
                    this.registry.deletePortletEntity(other, otherEntity(other), true);
                });

        inRequest(request -> save(request, "days", "7"));
        inRequest(request -> assertEquals(List.of("timezone", "days"), names(entity(request))));
    }

    /** With Redis, each save costs a write. */
    @Test
    public void nothingIsSavedWhenNoPreferenceIsStored() {
        inRequest(this::entity);
        inRequest(request -> this.registry.storePortletEntity(request, entity(request)));
        assertTrue(
                this.saved.stream()
                        .noneMatch(
                                name ->
                                        name.startsWith(
                                                PortletEntityRegistryImpl.class.getName()
                                                        + ".PORTLET_ENTITY_DATA")),
                this.saved.toString());
    }

    /** With Redis, the ids of portlets outside of the layout start again with each request. */
    @Test
    public void anotherPortletGetsTheNodeOfADeletedOne() {
        final IPortletDefinition deleted = mock(IPortletDefinition.class);
        when(this.definitions.getPortletDefinition(this.deletedId)).thenReturn(deleted);
        inRequest(
                request ->
                        this.registry.getOrCreatePortletEntity(
                                request, this.deletedId, NODE, USER));
        when(this.definitions.getPortletDefinition(this.deletedId)).thenReturn(null);

        inRequest(
                request ->
                        assertEquals(
                                this.definitionId,
                                entity(request).getPortletDefinition().getPortletDefinitionId()));
        inRequest(
                request ->
                        assertEquals(
                                this.definitionId,
                                entity(request).getPortletDefinition().getPortletDefinitionId()));
    }

    private IPortletEntity entity(HttpServletRequest request) {
        return this.registry.getOrCreatePortletEntity(request, this.definitionId, NODE, USER);
    }

    private IPortletEntity otherEntity(HttpServletRequest request) {
        return this.registry.getOrCreatePortletEntity(request, this.definitionId, "u12l1n35", USER);
    }

    private static List<String> names(IPortletEntity entity) {
        return entity.getPortletPreferences().stream().map(IPortletPreference::getName).toList();
    }

    private void save(HttpServletRequest request, String name, String value) {
        final IPortletEntity entity = entity(request);
        entity.getPortletPreferences().add(new PortletPreferenceImpl(name, false, value));
        this.registry.storePortletEntity(request, entity);
    }

    /** Reads a copy of the stored session, and writes back only what was set, as Spring Session. */
    private void inRequest(Consumer<HttpServletRequest> action) {
        final Set<String> set = new TreeSet<>();
        final MockHttpSession session =
                new MockHttpSession() {
                    @Override
                    public void setAttribute(String name, Object value) {
                        super.setAttribute(name, value);
                        set.add(name);
                    }

                    @Override
                    public void removeAttribute(String name) {
                        super.removeAttribute(name);
                        set.add(name);
                    }
                };
        this.store.forEach(
                (name, bytes) -> session.setAttribute(name, SerializationUtils.deserialize(bytes)));
        set.clear();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        action.accept(request);
        for (final String name : set) {
            final Object value = session.getAttribute(name);
            if (value == null) {
                this.store.remove(name);
            } else {
                this.store.put(name, SerializationUtils.serialize((Serializable) value));
            }
        }
        this.saved = set;
    }
}
