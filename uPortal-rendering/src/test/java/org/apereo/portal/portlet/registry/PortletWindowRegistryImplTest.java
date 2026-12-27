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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.portlet.PortletMode;
import javax.portlet.WindowState;
import org.apache.commons.lang3.SerializationUtils;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.portlet.om.AbstractObjectId;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

public class PortletWindowRegistryImplTest {

    /** The stored session, as in Redis: the attributes by name. */
    private final Map<String, byte[]> store = new HashMap<>();

    /** The attributes that the last request saved. */
    private final TreeSet<String> saved = new TreeSet<>();

    private final PortletWindowRegistryImpl registry = new PortletWindowRegistryImpl();
    private final TestPortletEntityId entityId = new TestPortletEntityId("80_u12l1n34_7");

    private static final class TestPortletEntityId extends AbstractObjectId
            implements IPortletEntityId {
        private static final long serialVersionUID = 1L;

        TestPortletEntityId(String id) {
            super(id);
        }
    }

    /** The error for a missing entity names the entity ID, not "null" (MOD-I105). */
    @Test
    public void statelessWindowForAMissingEntityNamesTheEntityId() {
        final HttpServletRequest request = new MockHttpServletRequest();
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortletOrPortalRequest(request)).thenReturn(request);
        when(portalRequestUtils.getOriginalPortalRequest(request)).thenReturn(request);

        final PortletWindowRegistryImpl registry = new PortletWindowRegistryImpl();
        registry.setPortalRequestUtils(portalRequestUtils);
        // Knows no entities
        registry.setPortletEntityRegistry(mock(IPortletEntityRegistry.class));

        final PortletWindowIdImpl baseWindowId =
                new PortletWindowIdImpl(new TestPortletEntityId("u12l1n34"), null);
        try {
            registry.getOrCreateStatelessPortletWindow(request, baseWindowId);
            fail("Expected an IllegalArgumentException for the missing entity");
        } catch (IllegalArgumentException e) {
            assertEquals(
                    "No IPortletEntity could be found for u12l1n34"
                            + " while creating stateless portlet window for u12l1n34",
                    e.getMessage());
        }
    }

    @Test
    public void aStoredSessionKeepsWhatAUrlChanges() {
        for (final boolean guest : new boolean[] {false, true}) {
            this.store.clear();
            setUpRegistry(guest);
            inRequest(this::window);
            inRequest(
                    request -> {
                        final IPortletWindow window = window(request);
                        window.setPortletMode(PortletMode.EDIT);
                        window.setWindowState(WindowState.MAXIMIZED);
                        window.setRenderParameters(Map.of("action", new String[] {"editUrl"}));
                        this.registry.storePortletWindow(request, window);
                    });
            inRequest(
                    request -> {
                        final IPortletWindow window = window(request);
                        assertEquals(PortletMode.EDIT, window.getPortletMode());
                        assertEquals(WindowState.MAXIMIZED, window.getWindowState());
                        assertEquals("editUrl", window.getRenderParameters().get("action")[0]);
                    });
        }
    }

    /** With Redis, each save costs a write. */
    @Test
    public void nothingIsSavedWhenAUrlChangesNothing() {
        setUpRegistry(false);
        final Request sameUrl =
                request -> {
                    final IPortletWindow window = window(request);
                    window.setPortletMode(PortletMode.EDIT);
                    window.setRenderParameters(Map.of("action", new String[] {"editUrl"}));
                    this.registry.storePortletWindow(request, window);
                };
        inRequest(sameUrl);
        inRequest(sameUrl);
        assertTrue(this.saved.toString(), this.saved.isEmpty());
    }

    /** The portlet is deleted after its entity was found, before the window is made. */
    @Test
    public void aPortletDeletedAMomentAgoHasNoWindow() {
        setUpRegistry(false);
        this.registry.setPortletEntityRegistry(mock(IPortletEntityRegistry.class));
        inRequest(
                request -> {
                    assertNoWindows(request);
                    assertNull(window(request));
                });
    }

    /** The same for a window that the session still has. */
    @Test
    public void aKeptWindowOfADeletedPortletIsNotFound() {
        setUpRegistry(false);
        inRequest(this::window);
        this.registry.setPortletEntityRegistry(mock(IPortletEntityRegistry.class));
        inRequest(
                request -> {
                    assertNoWindows(request);
                    assertNull(
                            this.registry.getPortletWindow(
                                    request, new PortletWindowIdImpl(this.entityId, null)));
                });
    }

    /** As when an event looks for the windows that receive it. */
    private void assertNoWindows(HttpServletRequest request) {
        assertEquals(Set.of(), this.registry.getAllPortletWindowsForEntity(request, this.entityId));
    }

    private interface Request {
        void run(HttpServletRequest request);
    }

    /** Reads a copy of the stored session, and writes back only what was set, as Spring Session. */
    private void inRequest(Request action) {
        this.saved.clear();
        final MockHttpSession session =
                new MockHttpSession() {
                    @Override
                    public void setAttribute(String name, Object value) {
                        super.setAttribute(name, value);
                        PortletWindowRegistryImplTest.this.saved.add(name);
                    }
                };
        this.store.forEach(
                (name, bytes) -> session.setAttribute(name, SerializationUtils.deserialize(bytes)));
        this.saved.clear();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        action.run(request);
        for (final String name : this.saved) {
            final Object value = session.getAttribute(name);
            this.store.put(name, SerializationUtils.serialize((java.io.Serializable) value));
        }
    }

    private IPortletWindow window(HttpServletRequest request) {
        return this.registry.getOrCreateDefaultPortletWindow(request, this.entityId);
    }

    private void setUpRegistry(boolean guest) {
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortletOrPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        when(portalRequestUtils.getOriginalPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        this.registry.setPortalRequestUtils(portalRequestUtils);

        final IUserInstance userInstance = mock(IUserInstance.class, RETURNS_DEEP_STUBS);
        when(userInstance.getPerson().isGuest()).thenReturn(guest);
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        when(userInstanceManager.getUserInstance(any())).thenReturn(userInstance);
        this.registry.setUserInstanceManager(userInstanceManager);

        final IStylesheetDescriptorDao descriptorDao = mock(IStylesheetDescriptorDao.class);
        when(descriptorDao.getStylesheetDescriptor(0))
                .thenReturn(mock(IStylesheetDescriptor.class));
        this.registry.setStylesheetDescriptorDao(descriptorDao);

        final IPortletEntity entity = mock(IPortletEntity.class, RETURNS_DEEP_STUBS);
        when(entity.getPortletEntityId()).thenReturn(this.entityId);
        when(entity.getWindowState(any())).thenReturn(null);
        final IPortletEntityRegistry entities = mock(IPortletEntityRegistry.class);
        when(entities.getPortletEntity(any(), any(IPortletEntityId.class))).thenReturn(entity);
        this.registry.setPortletEntityRegistry(entities);

        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getParentPortletDescriptor(any()))
                .thenReturn(mock(PortletDefinition.class));
        this.registry.setPortletDefinitionRegistry(definitions);
    }
}
