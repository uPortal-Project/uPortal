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
package org.apereo.portal.portlets.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.layout.IUserLayoutHelper;
import org.apereo.portal.utils.web.flow.PortalConversionService;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.webflow.core.collection.LocalAttributeMap;
import org.springframework.webflow.engine.builder.FlowAssembler;
import org.springframework.webflow.engine.builder.model.FlowModelFlowBuilder;
import org.springframework.webflow.engine.impl.FlowExecutionImplFactory;
import org.springframework.webflow.engine.model.builder.DefaultFlowModelHolder;
import org.springframework.webflow.engine.model.builder.xml.XmlFlowModelBuilder;
import org.springframework.webflow.execution.FlowExecution;
import org.springframework.webflow.test.MockExternalContext;
import org.springframework.webflow.test.MockFlowBuilderContext;

/** The flow for the flows of sites, which give it a person from the portal's attribute sources. */
public class ResetUserLayoutFlowTest {

    @Test
    public void aFlowOfASiteCanResetTheLayoutOfAPerson() {
        final IUserLayoutHelper layouts = mock(IUserLayoutHelper.class);
        final MockFlowBuilderContext context = new MockFlowBuilderContext("reset-user-layout");
        context.getFlowBuilderServices().setConversionService(new PortalConversionService());
        context.registerBean("userLayoutHelper", layouts);
        final FlowModelFlowBuilder flow =
                new FlowModelFlowBuilder(
                        new DefaultFlowModelHolder(
                                new XmlFlowModelBuilder(
                                        new FileSystemResource(
                                                "src/main/webapp/WEB-INF/flows/reset-user-layout/"
                                                        + "reset-user-layout.xml"))));
        final FlowExecution execution =
                new FlowExecutionImplFactory()
                        .createFlowExecution(new FlowAssembler(flow, context).assembleFlow());
        final PersonAttributes amy =
                new SimplePersonAttributes("amy", Map.of("username", List.of("amy")));

        execution.start(new LocalAttributeMap<Object>("person", amy), new MockExternalContext());
        assertEquals("reset-confirm", execution.getActiveSession().getState().getId());
        resume(execution, "confirm");
        verify(layouts).resetUserLayout(amy);
        assertEquals("reset-result", execution.getActiveSession().getState().getId());
        resume(execution, "continue");
        assertTrue(execution.hasEnded());
    }

    private static void resume(FlowExecution execution, String event) {
        final MockExternalContext request = new MockExternalContext();
        request.setEventId(event);
        execution.resume(request);
    }
}
