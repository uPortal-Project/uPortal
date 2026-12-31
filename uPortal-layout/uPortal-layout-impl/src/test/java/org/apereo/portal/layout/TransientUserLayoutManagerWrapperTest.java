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
package org.apereo.portal.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.events.XMLEvent;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class TransientUserLayoutManagerWrapperTest {

    private static final String CHANNEL_ID = "ctf1";

    private TransientUserLayoutManagerWrapper wrapper;

    @BeforeEach
    public void setUp() {
        startRequest(new MockHttpServletRequest());
        wrapper = createWrapper();
    }

    @AfterEach
    public void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static TransientUserLayoutManagerWrapper createWrapper() {
        final IUserLayoutManager manager = mock(IUserLayoutManager.class);
        when(manager.getRootFolderId()).thenReturn("root");
        when(manager.getUserLayoutReader()).thenAnswer(invocation -> layout());

        final IPortletDefinition definition = mock(IPortletDefinition.class, RETURNS_DEEP_STUBS);
        when(definition.getTitle()).thenReturn("Demo");
        when(definition.getName()).thenReturn("Demo");
        when(definition.getDescription()).thenReturn("Demo");
        when(definition.getFName()).thenReturn("demo");
        when(definition.getPortletDefinitionId().getStringId()).thenReturn("1");

        return new TransientUserLayoutManagerWrapper(manager) {
            @Override
            public boolean isTransientChannel(String subId) {
                return CHANNEL_ID.equals(subId);
            }

            @Override
            protected IPortletDefinition getChannelDefinition(String subId) {
                return definition;
            }
        };
    }

    @Test
    public void addsTheFocusedChannelToTheLayout() throws Exception {
        wrapper.setFocusedId(CHANNEL_ID);

        assertEquals(List.of(CHANNEL_ID), channels(wrapper.getUserLayoutReader()));
    }

    /** The home page still asks for its alerts while the user opens a maximized portlet. */
    @Test
    public void keepsTheFocusedChannelWhenAnotherRequestHasNone() throws Exception {
        wrapper.setFocusedId(CHANNEL_ID);

        onAnotherThread(() -> wrapper.setFocusedId(null));

        assertEquals(List.of(CHANNEL_ID), channels(wrapper.getUserLayoutReader()));
    }

    @Test
    public void leavesOutTheChannelThatAnotherRequestFocuses() throws Exception {
        wrapper.setFocusedId(null);

        onAnotherThread(() -> wrapper.setFocusedId(CHANNEL_ID));

        assertEquals(List.of(), channels(wrapper.getUserLayoutReader()));
    }

    /** The next request may read the layout without setting an id, as /api/v4-3/dlm/layout.json. */
    @Test
    public void forgetsTheFocusedChannelAfterTheRequest() throws Exception {
        wrapper.setFocusedId(CHANNEL_ID);

        startRequest(new MockHttpServletRequest());

        assertEquals(List.of(), channels(wrapper.getUserLayoutReader()));
    }

    /** The servlet that gets a forward binds the request again. */
    @Test
    public void keepsTheFocusedChannelInAForward() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        startRequest(request);
        wrapper.setFocusedId(CHANNEL_ID);

        startRequest(new HttpServletRequestWrapper(request));

        assertEquals(List.of(CHANNEL_ID), channels(wrapper.getUserLayoutReader()));
    }

    /** A request that signs a user in changes to the layout manager of that user. */
    @Test
    public void hidesTheFocusedChannelFromAnotherLayoutManager() throws Exception {
        wrapper.setFocusedId(CHANNEL_ID);

        assertEquals(List.of(), channels(createWrapper().getUserLayoutReader()));
    }

    @Test
    public void hasNoFocusedChannelWithoutARequest() throws Exception {
        RequestContextHolder.resetRequestAttributes();

        wrapper.setFocusedId(CHANNEL_ID);

        assertNull(wrapper.getFocusedId());
        assertEquals(List.of(), channels(wrapper.getUserLayoutReader()));
    }

    private static void startRequest(HttpServletRequest request) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private static void onAnotherThread(Runnable work) {
        CompletableFuture.runAsync(
                        () -> {
                            startRequest(new MockHttpServletRequest());
                            try {
                                work.run();
                            } finally {
                                RequestContextHolder.resetRequestAttributes();
                            }
                        })
                .join();
    }

    private static XMLEventReader layout() throws XMLStreamException {
        return XMLInputFactory.newFactory()
                .createXMLEventReader(
                        new StringReader("<layout ID=\"layout\"><folder ID=\"root\"/></layout>"));
    }

    private static List<String> channels(XMLEventReader reader) throws XMLStreamException {
        final List<String> ids = new ArrayList<>();
        while (reader.hasNext()) {
            final XMLEvent event = reader.nextEvent();
            if (event.isStartElement()
                    && IUserLayoutManager.CHANNEL.equals(
                            event.asStartElement().getName().getLocalPart())) {
                ids.add(event.asStartElement().getAttributeByName(new QName("ID")).getValue());
            }
        }
        return ids;
    }
}
