/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by uPortal (see uPortal-pluto/README.md)
package org.apache.pluto.container;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


/**
 * @author <a href="mailto:ate@douma.nu">Ate Douma</a>
 * @version $Id: PortletRequestContextService.java 753592 2009-03-14 03:17:03Z ate $
 */
public interface PortletRequestContextService
{
    PortletRequestContext getPortletActionRequestContext(PortletContainer container, HttpServletRequest containerRequest,
                                                         HttpServletResponse containerResponse, PortletWindow window);

    PortletRequestContext getPortletEventRequestContext(PortletContainer container, HttpServletRequest containerRequest,
                                                        HttpServletResponse containerResponse, PortletWindow window);

    PortletResourceRequestContext getPortletResourceRequestContext(PortletContainer container,
                                                                   HttpServletRequest containerRequest,
                                                                   HttpServletResponse containerResponse, PortletWindow window);

    PortletRequestContext getPortletRenderRequestContext(PortletContainer container, HttpServletRequest containerRequest,
                                                         HttpServletResponse containerResponse, PortletWindow window);

    PortletActionResponseContext getPortletActionResponseContext(PortletContainer container,
                                                                 HttpServletRequest containerRequest,
                                                                 HttpServletResponse containerResponse, PortletWindow window);

    PortletEventResponseContext getPortletEventResponseContext(PortletContainer container, HttpServletRequest containerRequest,
                                                               HttpServletResponse containerResponse, PortletWindow window);

    PortletResourceResponseContext getPortletResourceResponseContext(PortletContainer container,
                                                                     HttpServletRequest containerRequest,
                                                                     HttpServletResponse containerResponse, PortletWindow window);

    PortletRenderResponseContext getPortletRenderResponseContext(PortletContainer container,
                                                                 HttpServletRequest containerRequest,
                                                                 HttpServletResponse containerResponse, PortletWindow window);
}
