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
package org.apereo.portal.layout.dlm.remoting;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import javax.servlet.http.HttpServletResponse;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.TransientUserLayoutManagerWrapper;
import org.apereo.portal.layout.node.IUserLayoutFolderDescription;
import org.apereo.portal.layout.node.IUserLayoutNodeDescription;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.personalize.IPersonalizer;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

/**
 * A layout action names a node that the user's layout no longer has. One user signed in twice: each
 * session added a tab and saved, and the later save replaced the stored layout without the earlier
 * session's tab. That session's page still shows the tab, and renaming it answered 500 with a stack
 * trace. The servlet now answers 400 with the body {@code updateAttributes} already used for an
 * unknown node, and changes nothing.
 *
 * <p>The servlet talks to the {@link TransientUserLayoutManagerWrapper} the portal puts around the
 * user's layout manager. The layout manager here answers for the missing node as {@code
 * DistributedLayoutManager} does: {@code getNode} throws a {@link PortalException}, which the
 * wrapper turns into null, and {@code getParentId} returns null. Before the fix, renameTab failed
 * with a NullPointerException in the wrapper's canUpdateNode, as in the portal's log.
 */
public class UpdatePreferencesServletMissingNodeTest {
    private static final String GONE = "s20";
    private static final String VANISHING = "s30";
    private static final String TAB = "s10";
    private static final String COLUMN = "s11";
    private static final String PORTLET = "n12";

    private final UpdatePreferencesServlet servlet = new UpdatePreferencesServlet();
    private final IUserLayoutManager ulm = mock(IUserLayoutManager.class);
    private final IPortletDefinitionRegistry portletDefinitionRegistry =
            mock(IPortletDefinitionRegistry.class);
    private final IUserLayoutFolderDescription folder = mock(IUserLayoutFolderDescription.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Before
    public void setUp() {
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        final IUserInstance userInstance = mock(IUserInstance.class);
        final UserPreferencesManager preferencesManager = mock(UserPreferencesManager.class);
        when(userInstanceManager.getUserInstance(request)).thenReturn(userInstance);
        when(userInstance.getPerson()).thenReturn(mock(IPerson.class));
        when(userInstance.getPreferencesManager()).thenReturn(preferencesManager);
        when(preferencesManager.getUserLayoutManager())
                .thenReturn(new TransientUserLayoutManagerWrapper(ulm));
        servlet.setUserInstanceManager(userInstanceManager);
        servlet.setMessageSource(mock(MessageSource.class));
        servlet.setPortletDefinitionRegistry(portletDefinitionRegistry);
        servlet.setPersonalizer(mock(IPersonalizer.class));

        when(ulm.getRootFolderId()).thenReturn("s1");
        when(folder.getType()).thenReturn(IUserLayoutNodeDescription.LayoutNodeType.FOLDER);
        when(folder.isAddChildAllowed()).thenReturn(true);
        when(ulm.getNode(anyString())).thenReturn(folder);
        when(ulm.getChildIds(anyString())).thenReturn(Collections.emptyEnumeration());
        when(ulm.getParentId(TAB)).thenReturn("s1");
        when(ulm.getParentId(COLUMN)).thenReturn(TAB);
        when(ulm.getParentId(PORTLET)).thenReturn(COLUMN);
        // Each of these looks the node up with getNode in DistributedLayoutManager
        final PortalException gone =
                new PortalException("Element with ID=\"" + GONE + "\" doesn't exist for zoe.");
        when(ulm.getNode(GONE)).thenThrow(gone);
        when(ulm.getChildIds(GONE)).thenThrow(gone);
        when(ulm.deleteNode(GONE)).thenThrow(gone);
        when(ulm.moveNode(eq(GONE), any(), any())).thenThrow(gone);
        when(ulm.moveNode(any(), eq(GONE), any())).thenThrow(gone);
    }

    @Test
    public void renameTab() throws Exception {
        request.setParameter("tabId", GONE);
        request.setParameter("tabName", "Renamed");

        assertNodeNotFound(servlet.renameTab(request, response));
    }

    @Test
    public void removeElement() throws Exception {
        request.setParameter("elementID", GONE);

        assertNodeNotFound(servlet.removeElement(request, response));
    }

    @Test
    public void moveElementOfANodeThatIsGone() throws Exception {
        assertNodeNotFound(servlet.moveElement(request, response, GONE, "insertBefore", PORTLET));
    }

    @Test
    public void moveElementToANodeThatIsGone() throws Exception {
        assertNodeNotFound(servlet.moveElement(request, response, PORTLET, "insertBefore", GONE));
    }

    @Test
    public void movePortletAjax() {
        assertNodeNotFound(servlet.movePortletAjax(request, response, PORTLET, "", GONE));
    }

    @Test
    public void moveTab() throws Exception {
        assertNodeNotFound(servlet.moveTab(request, response, GONE, "insertBefore", TAB));
    }

    @Test
    public void addPortletToATabThatIsGone() throws Exception {
        request.setParameter("elementID", GONE);
        request.setParameter("fname", "snappy");

        assertNodeNotFound(servlet.addPortlet(request, response));
    }

    @Test
    public void addFolder() {
        assertNodeNotFound(servlet.addFolder(request, response, GONE, null, null));
    }

    @Test
    public void changeColumns() throws Exception {
        assertNodeNotFound(
                servlet.changeColumns(request, response, GONE, new String[] {"100"}, null, null));
    }

    @Test
    public void updateAttributes() {
        final Map<String, Map<String, String>> attributes =
                Collections.singletonMap("attributes", Collections.singletonMap("hidden", "true"));

        assertNodeNotFound(servlet.updateAttributes(request, response, GONE, attributes));
    }

    // ---------------------------------------------------------- the node goes after the check

    /**
     * Another session's save and a sign-in remove the node between the action's check and its
     * change: the first lookup finds it, every later one doesn't.
     */
    private void vanishesAfterTheCheck() {
        final PortalException gone =
                new PortalException("Element with ID=\"" + VANISHING + "\" doesn't exist for zoe.");
        when(ulm.getNode(VANISHING)).thenReturn(folder).thenThrow(gone);
        when(ulm.canUpdateNode(any())).thenReturn(true);
        when(ulm.updateNode(any())).thenThrow(gone);
        when(ulm.deleteNode(VANISHING)).thenThrow(gone);
        when(ulm.moveNode(eq(VANISHING), any(), any())).thenThrow(gone);
        when(ulm.addNode(any(), eq(VANISHING), any())).thenThrow(gone);
        when(ulm.getChildIds(VANISHING)).thenThrow(gone);
        when(ulm.getParentId(VANISHING)).thenReturn(TAB);
    }

    @Test
    public void renameTabOfANodeThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();
        when(folder.getId()).thenReturn(VANISHING);
        request.setParameter("tabId", VANISHING);
        request.setParameter("tabName", "Renamed");

        assertGoneAfterTheCheck(servlet.renameTab(request, response));
    }

    @Test
    public void removeElementOfANodeThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();
        request.setParameter("elementID", VANISHING);

        assertGoneAfterTheCheck(servlet.removeElement(request, response));
    }

    @Test
    public void moveElementOfANodeThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();

        assertGoneAfterTheCheck(
                servlet.moveElement(request, response, VANISHING, "insertBefore", PORTLET));
    }

    @Test
    public void movePortletAjaxOfANodeThatGoesAfterTheCheck() {
        vanishesAfterTheCheck();

        assertGoneAfterTheCheck(servlet.movePortletAjax(request, response, VANISHING, "", PORTLET));
    }

    @Test
    public void moveTabOfANodeThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();

        assertGoneAfterTheCheck(servlet.moveTab(request, response, VANISHING, "insertBefore", TAB));
    }

    @Test
    public void addFolderToANodeThatGoesAfterTheCheck() {
        vanishesAfterTheCheck();

        assertGoneAfterTheCheck(servlet.addFolder(request, response, VANISHING, null, null));
    }

    @Test
    public void addPortletToATabThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(mock(IPortletDefinitionId.class));
        when(definition.getType()).thenReturn(mock(IPortletType.class));
        when(definition.getParameters()).thenReturn(Collections.emptySet());
        when(portletDefinitionRegistry.getPortletDefinitionByFname("snappy"))
                .thenReturn(definition);
        request.setParameter("elementID", VANISHING);
        request.setParameter("fname", "snappy");

        assertGoneAfterTheCheck(servlet.addPortlet(request, response));
    }

    @Test
    public void changeColumnsOfATabThatGoesAfterTheCheck() throws Exception {
        vanishesAfterTheCheck();

        assertGoneAfterTheCheck(
                servlet.changeColumns(
                        request, response, VANISHING, new String[] {"100"}, null, null));
    }

    /** A node this request removed itself is not "gone": a failed save stays a 500 */
    @Test
    public void removeElementWhoseSaveFails() throws Exception {
        final PortalException deleted =
                new PortalException("Element with ID=\"s40\" doesn't exist");
        when(ulm.getNode("s40")).thenReturn(folder).thenThrow(deleted);
        when(ulm.deleteNode("s40")).thenReturn(true);
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();
        request.setParameter("elementID", "s40");

        servlet.removeElement(request, response);

        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
    }

    /**
     * changeColumns deletes the request's columns itself: a later failure with the tab, the
     * acceptor and the other columns still there is thrown as before, not answered as a missing
     * node
     */
    @Test(expected = IllegalStateException.class)
    public void changeColumnsFailureAfterItsOwnDelete() throws Exception {
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41", "s42"));
        when(ulm.getChildIds("s41")).thenReturn(Collections.emptyEnumeration());
        when(ulm.deleteNode("s41")).thenReturn(true);
        when(ulm.getNode("s41")).thenThrow(new PortalException("deleted by this request"));
        when(ulm.getChildIds("s42")).thenThrow(new IllegalStateException("not a missing node"));

        servlet.changeColumns(
                request, response, TAB, new String[] {"100"}, new String[] {"s41", "s42"}, COLUMN);
    }

    private static Enumeration<String> enumeration(String... values) {
        return Collections.enumeration(Arrays.asList(values));
    }

    /** A failure while every node is still there is not a missing node: it is thrown as before */
    @Test(expected = IllegalStateException.class)
    public void otherFailuresAreThrownAsBefore() throws Exception {
        when(ulm.canUpdateNode(any())).thenReturn(true);
        when(ulm.updateNode(any())).thenThrow(new IllegalStateException("not a missing node"));
        when(folder.getId()).thenReturn(TAB);
        request.setParameter("tabId", TAB);
        request.setParameter("tabName", "Renamed");

        servlet.renameTab(request, response);
    }

    private void assertGoneAfterTheCheck(ModelAndView view) {
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Collections.singletonMap("error", "Unable to locate node with id: " + VANISHING),
                view.getModel());
        verify(ulm, never()).saveUserLayout();
    }

    /** A layout manager that answers null for the node, without throwing */
    @Test
    public void renameTabWhenTheLayoutManagerAnswersNull() throws Exception {
        when(ulm.getNode("s21")).thenReturn(null);
        request.setParameter("tabId", "s21");
        request.setParameter("tabName", "Renamed");

        final ModelAndView view = servlet.renameTab(request, response);

        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Collections.singletonMap("error", "Unable to locate node with id: s21"),
                view.getModel());
        verify(ulm, never()).updateNode(any());
        verify(ulm, never()).saveUserLayout();
    }

    /** A blank optional sibling id is not a missing node: the folder is still added */
    @Test
    public void addFolderWithABlankSibling() {
        // DistributedLayoutManager has no node with the id "" either
        when(ulm.getNode("")).thenThrow(new PortalException("Element with ID=\"\" doesn't exist"));
        servlet.addFolder(request, response, TAB, "", null);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        verify(ulm).addNode(any(), eq(TAB), eq(""));
        verify(ulm).saveUserLayout();
    }

    /** updatePermissions keeps the body it already gave for an unknown node */
    @Test
    public void updatePermissions() throws Exception {
        request.setParameter("elementID", GONE);
        request.setParameter("movable", "false");

        final ModelAndView view = servlet.updatePermissions(request, response);

        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(Collections.singletonMap("error", "Invalid node id " + GONE), view.getModel());
        verify(ulm, never()).saveUserLayout();
    }

    /** 400 with the body of an unknown node, and the layout neither changed nor saved */
    private void assertNodeNotFound(ModelAndView view) {
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Collections.singletonMap("error", "Unable to locate node with id: " + GONE),
                view.getModel());
        verify(ulm, never()).saveUserLayout();
        verify(ulm, never()).updateNode(any());
        verify(ulm, never()).deleteNode(any());
        verify(ulm, never()).moveNode(any(), any(), any());
        verify(ulm, never()).addNode(any(), any(), any());
    }
}
