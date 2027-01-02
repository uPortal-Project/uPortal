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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.layout.IStylesheetUserPreferencesService;
import org.apereo.portal.layout.IStylesheetUserPreferencesService.PreferencesScope;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.TransientUserLayoutManagerWrapper;
import org.apereo.portal.layout.node.IUserLayoutFolderDescription;
import org.apereo.portal.layout.node.IUserLayoutNodeDescription;
import org.apereo.portal.layout.node.UserLayoutChannelDescription;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.personalize.IPersonalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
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

    @BeforeEach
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

    /** Before anything changes: addTab stores the width of a column before it saves the layout */
    @Test
    public void changeWhileAFragmentIsMissingAnswers409() throws Exception {
        when(ulm.isFragmentMissing()).thenReturn(true);
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        final MessageSource messages = mock(MessageSource.class);
        when(messages.getMessage(eq("error.layout.fragment.missing"), any(), any(), any()))
                .thenReturn("not now");
        servlet.setMessageSource(messages);

        final ModelAndView answer = servlet.addTab(request, response, new String[] {"100"});

        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("not now", answer.getModel().get("error"));
        assertEquals("not now", answer.getModel().get("response"));
        verifyNoInteractions(preferences);
        verify(ulm).keepLayout();
        verify(ulm).isFragmentMissing();
        verifyNoMoreInteractions(ulm);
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

    /** Also while it reads the layout again after a failure */
    @Test
    public void anActionKeepsTheLayoutItStartsWith() throws Exception {
        final IUserLayoutManager.KeptLayout kept = mock(IUserLayoutManager.KeptLayout.class);
        when(ulm.keepLayout()).thenReturn(kept);
        when(ulm.getNode("s40")).thenReturn(folder);
        when(ulm.deleteNode("s40")).thenReturn(true);
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();
        request.setParameter("elementID", "s40");

        servlet.removeElement(request, response);

        final InOrder order = inOrder(ulm, kept);
        order.verify(ulm).keepLayout();
        order.verify(ulm).deleteNode("s40");
        order.verify(ulm).saveUserLayout();
        order.verify(ulm).loadUserLayout(true);
        order.verify(kept).close();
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
        verifyRestored();
    }

    /**
     * changeColumns deletes the request's columns itself: a later failure with the tab, the
     * acceptor and the other columns still there is thrown as before, not answered as a missing
     * node
     */
    @Test
    public void changeColumnsFailureAfterItsOwnDelete() throws Exception {
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41", "s42"));
        when(ulm.getChildIds("s41")).thenReturn(Collections.emptyEnumeration());
        when(ulm.deleteNode("s41")).thenReturn(true);
        when(ulm.getNode("s41")).thenThrow(new PortalException("deleted by this request"));
        when(ulm.getChildIds("s42")).thenThrow(new IllegalStateException("not a missing node"));
        assertThrows(
                IllegalStateException.class,
                () ->
                        servlet.changeColumns(
                                request,
                                response,
                                TAB,
                                new String[] {"100"},
                                new String[] {"s41", "s42"},
                                COLUMN));
    }

    // ------------------------------------------- what a failed action changed doesn't stay behind

    /** The session's layout was read from the database again, and not saved since. */
    private void verifyRestored() {
        final InOrder order = inOrder(ulm);
        order.verify(ulm).loadUserLayout(true);
        order.verify(ulm, never()).saveUserLayout();
    }

    /** The move adds a column to the empty tab first. */
    @Test
    public void moveToAnEmptyTabThatFailsTakesItsNewColumnBack() throws Exception {
        final IUserLayoutNodeDescription column = mock(IUserLayoutNodeDescription.class);
        when(column.getId()).thenReturn("s50");
        when(ulm.addNode(any(), eq(TAB), any())).thenReturn(column);
        when(ulm.moveNode(PORTLET, "s50", null)).thenReturn(false);
        when(ulm.getCacheKey()).thenReturn("before", "with the column");

        servlet.moveElement(request, response, PORTLET, "appendAfter", TAB);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        verifyRestored();
    }

    @Test
    public void moveWhoseSaveFailsIsTakenBack() throws Exception {
        when(ulm.moveNode(any(), any(), any())).thenReturn(true);
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();

        servlet.moveElement(request, response, PORTLET, "appendAfter", COLUMN);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        verifyRestored();
    }

    /** It answered 200, and the page kept columns that the database didn't have. */
    @Test
    public void changeColumnsWhoseSaveFailsIsTakenBack() throws Exception {
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN));
        servlet.setStylesheetUserPreferencesService(mock(IStylesheetUserPreferencesService.class));
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();

        servlet.changeColumns(request, response, TAB, new String[] {"100"}, null, null);

        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
        verifyRestored();
    }

    /** The first width was stored before the second one failed. */
    @Test
    public void changeColumnsRefusesAWidthThatIsNoPercentage() throws Exception {
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        final String tooLong = String.join("", Collections.nCopies(5000, "5"));
        for (final String width : new String[] {tooLong, "5555555555555555555555555", "wide", ""}) {
            when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41"));
            final MockHttpServletResponse answer = new MockHttpServletResponse();

            servlet.changeColumns(request, answer, TAB, new String[] {"25", width}, null, null);

            assertEquals(HttpServletResponse.SC_BAD_REQUEST, answer.getStatus());
        }
        verifyNoInteractions(preferences);
        verify(ulm, never()).saveUserLayout();
    }

    @Test
    public void changeColumnsNeedsAWidthForEachColumn() throws Exception {
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41", "s42"));
        when(ulm.deleteNode("s42")).thenReturn(true);

        // It names one column to delete, and two would have to go
        servlet.changeColumns(
                request, response, TAB, new String[] {"100"}, new String[] {"s42"}, COLUMN);

        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        verifyNoInteractions(preferences);
        verify(ulm, never()).saveUserLayout();
    }

    /** Neither column can go: one may not be deleted, and the other one's portlet may not move. */
    @Test
    public void fewerColumnsThanTheUserMayRemoveAreRefused() throws Exception {
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41"));
        when(ulm.getChildIds("s41")).thenReturn(enumeration(PORTLET));
        when(ulm.canDeleteNode("s41")).thenReturn(true);

        servlet.changeColumns(request, response, TAB, new String[] {"100"}, null, null);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        verify(ulm, never()).moveNode(any(), any(), any());
        verify(ulm, never()).deleteNode(any());
        verify(ulm, never()).saveUserLayout();
        verifyNoInteractions(preferences);
    }

    /** Deleting the column anyway would lose the portlet. */
    @Test
    public void aRefusedMoveKeepsTheColumn() throws Exception {
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41"));
        when(ulm.getChildIds("s41")).thenReturn(enumeration("n41", "n42"));
        when(ulm.moveNode("n41", COLUMN, null)).thenReturn(true);
        when(ulm.getCacheKey()).thenReturn("before", "with the moved portlet");

        servlet.changeColumns(
                request, response, TAB, new String[] {"100"}, new String[] {"s41"}, COLUMN);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        verify(ulm, never()).deleteNode(any());
        verifyRestored();
    }

    /** The widths are stored apart from the layout, so a reload doesn't take them back. */
    @Test
    public void changeColumnsWhoseSaveFailsStoresNoWidths() throws Exception {
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41"));
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();

        servlet.changeColumns(request, response, TAB, new String[] {"25", "75"}, null, null);

        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
        verifyNoInteractions(preferences);
    }

    /** The mark that a fragment's column has the user's own width is part of the saved layout. */
    @Test
    public void changeColumnsStoresTheWidthsAfterTheLayout() throws Exception {
        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        servlet.setStylesheetUserPreferencesService(preferences);
        when(ulm.getChildIds(TAB)).thenReturn(enumeration(COLUMN, "s41"));

        servlet.changeColumns(request, response, TAB, new String[] {"33.3", "66.7"}, null, null);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final InOrder order = inOrder(ulm, preferences);
        order.verify(ulm, times(2)).getUserLayoutDOM();
        order.verify(ulm).saveUserLayout();
        order.verify(preferences)
                .setLayoutAttribute(request, PreferencesScope.STRUCTURE, COLUMN, "width", "33.3%");
        order.verify(preferences)
                .setLayoutAttribute(request, PreferencesScope.STRUCTURE, "s41", "width", "66.7%");
    }

    @Test
    public void anActionThatWorksKeepsTheSessionsLayout() throws Exception {
        when(ulm.moveNode(any(), any(), any())).thenReturn(true);

        servlet.moveElement(request, response, PORTLET, "appendAfter", COLUMN);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        verify(ulm).saveUserLayout();
        verify(ulm, never()).loadUserLayout(true);
    }

    /** A reload that fails too doesn't hide the action's own answer. */
    @Test
    public void aFailedReloadLeavesTheAnswerAsItIs() throws Exception {
        when(ulm.deleteNode("s40")).thenReturn(true);
        doThrow(new PortalException("the save failed")).when(ulm).saveUserLayout();
        doThrow(new PortalException("no database")).when(ulm).loadUserLayout(true);
        request.setParameter("elementID", "s40");

        servlet.removeElement(request, response);

        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
    }

    /** A refused move changes nothing. All guests share one layout, so a reload would be wasted. */
    @Test
    public void aRefusedActionThatChangedNothingDoesNotReload() throws Exception {
        when(ulm.moveNode(any(), any(), any())).thenReturn(false);
        when(ulm.getCacheKey()).thenReturn("the same");

        servlet.moveElement(request, response, PORTLET, "appendAfter", COLUMN);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        verify(ulm, never()).loadUserLayout(true);
    }

    /** The shared document loses the node first, and the user's own layout fails after that. */
    @Test
    public void aDeleteThatFailsPartWayIsTakenBack() throws Exception {
        final PortalException failure = new PortalException("half deleted");
        when(ulm.getNode("s40")).thenReturn(folder).thenThrow(failure);
        when(ulm.deleteNode("s40")).thenThrow(failure);
        request.setParameter("elementID", "s40");

        servlet.removeElement(request, response);

        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        verifyRestored();
    }

    @Test
    public void anUnexpectedFailureIsTakenBack() throws Exception {
        when(ulm.deleteNode("s40")).thenThrow(new NullPointerException("from the test"));
        request.setParameter("elementID", "s40");

        assertThrows(NullPointerException.class, () -> servlet.removeElement(request, response));

        verifyRestored();
    }

    @Test
    public void aFailedPermissionsUpdateIsTakenBack() throws Exception {
        when(folder.getId()).thenReturn(COLUMN);
        when(ulm.updateNode(any())).thenThrow(new PortalException("half updated"));
        request.setParameter("elementID", COLUMN);

        assertThrows(PortalException.class, () -> servlet.updatePermissions(request, response));

        verifyRestored();
    }

    /**
     * Two requests of one session. The reload after the first one's failure would drop what the
     * second has changed and not saved, so the second waits for the first.
     */
    @Test
    public void actionsOfOneSessionRunOneAfterTheOther() throws Exception {
        final CountDownLatch moving = new CountDownLatch(1);
        final CountDownLatch goOn = new CountDownLatch(1);
        when(ulm.moveNode(any(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            moving.countDown();
                            assertTrue(goOn.await(30, TimeUnit.SECONDS));
                            throw new PortalException("half moved");
                        });
        when(ulm.deleteNode("s40")).thenReturn(true);
        request.setParameter("elementID", "s40");
        final Thread first =
                new Thread(
                        () ->
                                assertThrows(
                                        PortalException.class,
                                        () ->
                                                servlet.moveElement(
                                                        request,
                                                        new MockHttpServletResponse(),
                                                        PORTLET,
                                                        "appendAfter",
                                                        COLUMN)));
        final Thread second =
                new Thread(
                        () -> {
                            try {
                                servlet.removeElement(request, new MockHttpServletResponse());
                            } catch (IOException e) {
                                throw new UncheckedIOException(e);
                            }
                        });
        first.start();
        assertTrue(moving.await(30, TimeUnit.SECONDS));
        second.start();
        try {
            final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (second.getState() != Thread.State.BLOCKED && second.isAlive()) {
                assertTrue(System.nanoTime() < end, "the second request waits");
                Thread.sleep(10);
            }
        } finally {
            goOn.countDown();
            first.join(30_000);
            second.join(30_000);
        }

        final InOrder order = inOrder(ulm);
        order.verify(ulm).loadUserLayout(true);
        order.verify(ulm).deleteNode("s40");
        order.verify(ulm).saveUserLayout();
    }

    private static Enumeration<String> enumeration(String... values) {
        return Collections.enumeration(Arrays.asList(values));
    }

    /** A failure while every node is still there is not a missing node: it is thrown as before */
    @Test
    public void otherFailuresAreThrownAsBefore() throws Exception {
        when(ulm.canUpdateNode(any())).thenReturn(true);
        when(ulm.updateNode(any())).thenThrow(new IllegalStateException("not a missing node"));
        when(folder.getId()).thenReturn(TAB);
        request.setParameter("tabId", TAB);
        request.setParameter("tabName", "Renamed");
        assertThrows(IllegalStateException.class, () -> servlet.renameTab(request, response));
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

    /**
     * The names in "attributes" are set from the top level of the body, and so mostly to nothing: a
     * flag becomes false, a number 0 and a text null. A folder refuses to have no type. A name that
     * a folder doesn't have, or can't change, is ignored.
     */
    @Test
    public void addFolderWithAttributes() {
        final Map<String, Map<String, String>> body = new HashMap<>();
        final Map<String, String> attributes = new HashMap<>();
        for (final String name :
                List.of(
                        "name",
                        "id",
                        "folderType",
                        "hidden",
                        "addChildAllowed",
                        "precedence",
                        "type",
                        "class",
                        "DeleteAllowed",
                        "no.such[name]")) {
            attributes.put(name, "true");
        }
        body.put("attributes", attributes);
        body.put("name", Map.of("a", "b"));
        body.put("hidden", Map.of("a", "true"));

        servlet.addFolder(request, response, TAB, null, body);

        final ArgumentCaptor<IUserLayoutNodeDescription> added =
                ArgumentCaptor.forClass(IUserLayoutNodeDescription.class);
        verify(ulm).addNode(added.capture(), eq(TAB), any());
        final IUserLayoutFolderDescription created =
                (IUserLayoutFolderDescription) added.getValue();
        assertEquals("{a=b}", created.getName());
        assertEquals(IUserLayoutFolderDescription.REGULAR_TYPE, created.getFolderType());
        assertNull(created.getId());
        assertFalse(created.isHidden());
        assertFalse(created.isAddChildAllowed());
        assertEquals(0, created.getPrecedence());
        assertTrue(created.isEditAllowed(), "not in the body");
        assertTrue(created.isDeleteAllowed(), "another name");
        verify(ulm).saveUserLayout();
    }

    /** The same for a portlet, whose time limit is a whole number */
    @Test
    public void updateAttributesOfAPortlet() {
        final UserLayoutChannelDescription portlet = new UserLayoutChannelDescription();
        portlet.setId(PORTLET);
        portlet.setEditAllowed(true);
        portlet.setTitle("Mail");
        portlet.setFunctionalName("mail");
        portlet.setTimeout(5000);
        portlet.setHasHelp(true);
        portlet.setIsSecure(true);
        portlet.setEditable(true);
        when(ulm.getNode(PORTLET)).thenReturn(portlet);

        servlet.updateAttributes(
                request,
                response,
                PORTLET,
                Map.of(
                        "attributes",
                        Map.of("title", "x", "timeout", "9", "hasHelp", "true", "isSecure", "true"),
                        "timeout",
                        Map.of()));

        assertNull(portlet.getTitle());
        assertEquals(0, portlet.getTimeout());
        assertFalse(portlet.hasHelp());
        assertFalse(portlet.isSecure());
        assertTrue(portlet.isEditable(), "not in the body");
        assertEquals("mail", portlet.getFunctionalName());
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
