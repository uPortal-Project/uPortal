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
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.initMocks;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import org.apereo.portal.character.stream.CharacterEventBufferReader;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.events.IPortletExecutionEventFactory;
import org.apereo.portal.url.IUrlSyntaxProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

/** Unit tests for DynamicRenderingPipeline. */
public class DynamicRenderingPipelineTest {

    @Mock IUrlSyntaxProvider urlSyntaxProvider;

    @Mock CharacterPipelineComponent characterPipelineComponent;

    @Mock IPortletExecutionEventFactory portalEventFactory;

    @Mock HttpServletRequest request;

    @Mock HttpServletResponse response;

    @Mock HttpSession session;

    @BeforeEach
    public void beforeTests() {
        initMocks(this);
    }

    /** Test that DynamicRenderingPipeline has a friendly toString() implementation. */
    @Test
    public void hasFriendlyToString() {

        when(urlSyntaxProvider.toString()).thenReturn("String representing urlSyntaxProvider.");
        when(characterPipelineComponent.toString())
                .thenReturn("String representing characterPipelineComponent.");

        final DynamicRenderingPipeline dynamicRenderingPipeline = new DynamicRenderingPipeline();
        dynamicRenderingPipeline.setUrlSyntaxProvider(urlSyntaxProvider);
        dynamicRenderingPipeline.setPipeline(characterPipelineComponent);

        final String friendlyToString =
                "DynamicRenderingPipeline using url syntax provider "
                        + "[String representing urlSyntaxProvider.] and wrapping pipeline component "
                        + "[String representing characterPipelineComponent.].";

        assertEquals(friendlyToString, dynamicRenderingPipeline.toString());
    }

    private DynamicRenderingPipeline newPipeline() throws Exception {
        final DynamicRenderingPipeline pipeline = new DynamicRenderingPipeline();
        pipeline.setUrlSyntaxProvider(urlSyntaxProvider);
        pipeline.setPipeline(characterPipelineComponent);
        pipeline.setPortalEventFactory(portalEventFactory);
        // An empty page: the writer loop does nothing, so the test doesn't depend on timing.
        when(characterPipelineComponent.getEventReader(request, response))
                .thenReturn(
                        new PipelineEventReaderImpl<>(
                                new CharacterEventBufferReader(
                                        Collections.<CharacterEvent>emptyList().listIterator())));
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        return pipeline;
    }

    /** The render event is published as usual when the session is still there. */
    @Test
    public void publishesTheRenderEventNormally() throws Exception {
        final DynamicRenderingPipeline pipeline = newPipeline();
        when(request.getSession(false)).thenReturn(session);

        pipeline.renderState(request, response);

        verify(portalEventFactory).publishPortalRenderEvent(any(), any(), any(), anyLong(), any());
    }

    /**
     * When the session signed out while the page was streaming, publishing the render event fails
     * for want of a session. The page has already gone out whole, so the failure is dropped rather
     * than turned into an error.
     */
    @Test
    public void dropsTheRenderEventWhenSignedOutAndCommitted() throws Exception {
        final DynamicRenderingPipeline pipeline = newPipeline();
        // A session before the render; gone by the time the event is published; response committed.
        when(request.getSession(false)).thenReturn(session, (HttpSession) null);
        when(response.isCommitted()).thenReturn(true);
        doThrow(
                        new IllegalStateException(
                                "Cannot create a session after the response has been committed"))
                .when(portalEventFactory)
                .publishPortalRenderEvent(any(), any(), any(), anyLong(), any());

        // Must not throw.
        pipeline.renderState(request, response);
    }

    /** A failure while the session is still live is rethrown, not swallowed. */
    @Test
    public void rethrowsTheRenderEventFailureInALiveSession() throws Exception {
        final DynamicRenderingPipeline pipeline = newPipeline();
        when(request.getSession(false)).thenReturn(session);
        when(response.isCommitted()).thenReturn(true);
        final RuntimeException boom = new RuntimeException("a real failure");
        doThrow(boom)
                .when(portalEventFactory)
                .publishPortalRenderEvent(any(), any(), any(), anyLong(), any());

        try {
            pipeline.renderState(request, response);
            fail("the failure should have propagated");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
    }
}
