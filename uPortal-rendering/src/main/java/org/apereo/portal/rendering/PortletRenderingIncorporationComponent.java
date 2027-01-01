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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.function.Supplier;
import org.apereo.portal.character.stream.CharacterEventReader;
import org.apereo.portal.character.stream.FilteringCharacterEventReader;
import org.apereo.portal.character.stream.events.CharacterDataEventImpl;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.character.stream.events.PortletContentPlaceholderEvent;
import org.apereo.portal.character.stream.events.PortletHeaderPlaceholderEvent;
import org.apereo.portal.character.stream.events.PortletLinkPlaceholderEvent;
import org.apereo.portal.character.stream.events.PortletNewItemCountPlaceholderEvent;
import org.apereo.portal.character.stream.events.PortletTitlePlaceholderEvent;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.rendering.IPortletExecutionManager;
import org.apereo.portal.utils.cache.CacheKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

/** Inserts the results of portlet's rendering into the character stream */
public class PortletRenderingIncorporationComponent extends CharacterPipelineComponentWrapper {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private IPortletExecutionManager portletExecutionManager;

    @Autowired
    public void setPortletExecutionManager(IPortletExecutionManager portletExecutionManager) {
        this.portletExecutionManager = portletExecutionManager;
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.rendering.PipelineComponent#getCacheKey(jakarta.servlet.http.HttpServletRequest, jakarta.servlet.http.HttpServletResponse)
     */
    @Override
    public CacheKey getCacheKey(HttpServletRequest request, HttpServletResponse response) {
        /*
         * TODO do all the portlet cache keys need to be included here?
         * Probably for this to be useful
         */
        return this.wrappedComponent.getCacheKey(request, response);
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.rendering.PipelineComponent#getEventReader(jakarta.servlet.http.HttpServletRequest, jakarta.servlet.http.HttpServletResponse)
     */
    @Override
    public PipelineEventReader<CharacterEventReader, CharacterEvent> getEventReader(
            HttpServletRequest request, HttpServletResponse response) {
        final PipelineEventReader<CharacterEventReader, CharacterEvent> pipelineEventReader =
                this.wrappedComponent.getEventReader(request, response);

        final CharacterEventReader eventReader = pipelineEventReader.getEventReader();
        final PortletIncorporatingEventReader portletIncorporatingEventReader =
                new PortletIncorporatingEventReader(eventReader, request, response);

        final Map<String, String> outputProperties = pipelineEventReader.getOutputProperties();
        return new PipelineEventReaderImpl<CharacterEventReader, CharacterEvent>(
                portletIncorporatingEventReader, outputProperties);
    }

    private class PortletIncorporatingEventReader extends FilteringCharacterEventReader {
        private final HttpServletRequest request;
        private final HttpServletResponse response;
        private final boolean hadSession;

        public PortletIncorporatingEventReader(
                CharacterEventReader delegate,
                HttpServletRequest request,
                HttpServletResponse response) {
            super(delegate);
            this.request = request;
            this.response = response;
            // Whether the request had a session before its page began to render.
            this.hadSession = request.getSession(false) != null;
        }

        @Override
        protected CharacterEvent filterEvent(CharacterEvent event, boolean peek) {
            switch (event.getEventType()) {
                case PORTLET_HEADER:
                    {
                        final IPortletWindowId portletWindowId =
                                ((PortletHeaderPlaceholderEvent) event).getPortletWindowId();
                        return incorporate(
                                () ->
                                        portletExecutionManager.getPortletHeadOutput(
                                                portletWindowId, this.request, this.response));
                    }
                case PORTLET_CONTENT:
                    {
                        final IPortletWindowId portletWindowId =
                                ((PortletContentPlaceholderEvent) event).getPortletWindowId();
                        return incorporate(
                                () ->
                                        portletExecutionManager.getPortletOutput(
                                                portletWindowId, this.request, this.response));
                    }
                case PORTLET_TITLE:
                    {
                        final IPortletWindowId portletWindowId =
                                ((PortletTitlePlaceholderEvent) event).getPortletWindowId();
                        return incorporate(
                                () ->
                                        portletExecutionManager.getPortletTitle(
                                                portletWindowId, this.request, this.response));
                    }
                case PORTLET_NEW_ITEM_COUNT:
                    {
                        final IPortletWindowId portletWindowId =
                                ((PortletNewItemCountPlaceholderEvent) event).getPortletWindowId();
                        return incorporate(
                                () ->
                                        String.valueOf(
                                                portletExecutionManager.getPortletNewItemCount(
                                                        portletWindowId,
                                                        this.request,
                                                        this.response)));
                    }
                case PORTLET_LINK:
                    {
                        final PortletLinkPlaceholderEvent linkPlaceholderEvent =
                                (PortletLinkPlaceholderEvent) event;
                        final IPortletWindowId portletWindowId =
                                linkPlaceholderEvent.getPortletWindowId();
                        final String defaultPortletUrl =
                                linkPlaceholderEvent.getDefaultPortletUrl();
                        return incorporate(
                                () ->
                                        portletExecutionManager.getPortletLink(
                                                portletWindowId,
                                                defaultPortletUrl,
                                                this.request,
                                                this.response));
                    }
                default:
                    {
                        return event;
                    }
            }
        }

        /**
         * Insert the portlet's output, or leave the portlet out when its session signed out while
         * the page was already streaming. Once the response is committed the output can't be
         * recovered, and the sign-out can land during the wait for the portlet's worker, so the
         * manager call (including personalize, which needs the session) throws. When the request
         * had a session that is now gone and the response is committed, write nothing for that
         * portlet so the rest of the page still goes out; any other failure is rethrown.
         */
        private CharacterEvent incorporate(Supplier<String> output) {
            try {
                return CharacterDataEventImpl.create(output.get());
            } catch (RuntimeException e) {
                if (SignOutDuringRender.sessionEndedAfterCommit(hadSession, request, response)) {
                    logger.debug(
                            "A sign-out ended the session while its page was streaming; leaving this portlet out of the page",
                            e);
                    return CharacterDataEventImpl.create("");
                }
                throw e;
            }
        }
    }
}
