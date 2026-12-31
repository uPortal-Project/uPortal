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
package org.apereo.portal.rendering;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apereo.portal.character.stream.CharacterEventBufferReader;
import org.apereo.portal.character.stream.CharacterEventReader;
import org.apereo.portal.character.stream.events.CharacterDataEvent;
import org.apereo.portal.character.stream.events.CharacterDataEventImpl;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.character.stream.events.PortletContentPlaceholderEventImpl;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.rendering.IPortletExecutionManager;
import org.apereo.portal.utils.cache.CacheKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link PortletRenderingIncorporationComponent} must leave a portlet out, keeping the rest of the
 * page, when the request's session signs out while the page is already streaming (MOD-I553), and
 * must rethrow every other failure so the page isn't wrongly made to look whole.
 */
public class PortletRenderingIncorporationComponentTest {

    private IPortletExecutionManager executionManager;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private HttpSession session;
    private IPortletWindowId windowId;
    private PortletRenderingIncorporationComponent component;

    @BeforeEach
    public void setUp() {
        executionManager = mock(IPortletExecutionManager.class);
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        session = mock(HttpSession.class);
        windowId = mock(IPortletWindowId.class);

        component = new PortletRenderingIncorporationComponent();
        component.setPortletExecutionManager(executionManager);
        // The page the pipeline produced: a portlet that already rendered, then one still to come.
        component.setWrappedComponent(
                new CharacterPipelineComponent() {
                    @Override
                    public CacheKey getCacheKey(HttpServletRequest req, HttpServletResponse res) {
                        return null;
                    }

                    @Override
                    public PipelineEventReader<CharacterEventReader, CharacterEvent> getEventReader(
                            HttpServletRequest req, HttpServletResponse res) {
                        final List<CharacterEvent> events =
                                new ArrayList<>(
                                        Arrays.asList(
                                                CharacterDataEventImpl.create("FINISHED"),
                                                new PortletContentPlaceholderEventImpl(windowId)));
                        return new PipelineEventReaderImpl<>(
                                new CharacterEventBufferReader(events.listIterator()));
                    }
                });
    }

    private List<String> read() {
        final CharacterEventReader reader =
                component.getEventReader(request, response).getEventReader();
        final List<String> data = new ArrayList<>();
        while (reader.hasNext()) {
            final CharacterEvent event = reader.next();
            if (event instanceof CharacterDataEvent) {
                data.add(((CharacterDataEvent) event).getData());
            }
        }
        return data;
    }

    @Test
    public void aPortletSignedOutWhileStreamingIsLeftOutAndTheRestStays() {
        // A session before the render; gone by the time the portlet fails; response committed.
        when(request.getSession(false)).thenReturn(session, (HttpSession) null);
        when(response.isCommitted()).thenReturn(true);
        when(executionManager.getPortletOutput(windowId, request, response))
                .thenThrow(
                        new RuntimeException(
                                "Cannot create a session after the response has been committed"));

        assertEquals(Arrays.asList("FINISHED", ""), read());
    }

    @Test
    public void aFailureInALiveSessionIsRethrown() {
        when(request.getSession(false)).thenReturn(session);
        when(response.isCommitted()).thenReturn(true);
        final RuntimeException boom = new RuntimeException("a real failure");
        when(executionManager.getPortletOutput(windowId, request, response)).thenThrow(boom);

        try {
            read();
            fail("the failure should have propagated");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
    }

    @Test
    public void aFailureBeforeTheResponseIsCommittedIsRethrown() {
        when(request.getSession(false)).thenReturn(session, (HttpSession) null);
        when(response.isCommitted()).thenReturn(false);
        final RuntimeException boom = new RuntimeException("before the first flush");
        when(executionManager.getPortletOutput(windowId, request, response)).thenThrow(boom);

        try {
            read();
            fail("the failure should have propagated so the filter can redirect");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
    }
}
