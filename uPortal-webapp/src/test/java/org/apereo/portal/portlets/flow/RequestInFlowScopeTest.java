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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.portlets.account.UserAccountHelper;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.webflow.engine.Flow;
import org.springframework.webflow.engine.builder.FlowAssembler;
import org.springframework.webflow.engine.builder.model.FlowModelFlowBuilder;
import org.springframework.webflow.engine.impl.FlowExecutionImplFactory;
import org.springframework.webflow.engine.model.builder.DefaultFlowModelHolder;
import org.springframework.webflow.engine.model.builder.xml.XmlFlowModelBuilder;
import org.springframework.webflow.engine.model.registry.FlowModelHolder;
import org.springframework.webflow.execution.FlowExecution;
import org.springframework.webflow.test.MockExternalContext;
import org.springframework.webflow.test.MockFlowBuilderContext;

/**
 * No web flow may put the request into a scope that outlives it. Web Flow keeps the flash scope of
 * an action request in the session until the next page is rendered, and Spring Session can't write
 * a request to Redis.
 */
public class RequestInFlowScopeTest {

    private static final Path FLOWS = Paths.get("src/main/webapp/WEB-INF/flows");

    private final UserAccountHelper userAccountHelper = mock(UserAccountHelper.class);
    private final HttpServletRequest servletRequest = mock(HttpServletRequest.class);

    /** Web Flow's own base class for this, AbstractXmlFlowExecutionTests, needs JUnit 3. */
    private FlowExecution startForgotPassword() {
        final MockFlowBuilderContext context = new MockFlowBuilderContext("forgot-password");
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getPortletHttpRequest(any())).thenReturn(servletRequest);
        context.registerBean("portalRequestUtils", portalRequestUtils);
        context.registerBean("userAccountHelper", userAccountHelper);
        final FlowModelHolder model =
                new DefaultFlowModelHolder(
                        new XmlFlowModelBuilder(
                                new FileSystemResource(
                                        FLOWS.resolve("forgot-password/forgot-password.xml"))));
        final Flow flow =
                new FlowAssembler(new FlowModelFlowBuilder(model), context).assembleFlow();
        final FlowExecution execution = new FlowExecutionImplFactory().createFlowExecution(flow);
        execution.start(null, new MockExternalContext());
        return execution;
    }

    @Test
    public void testForgotPasswordLeavesASessionThatCanBeStored() throws IOException {
        final FlowExecution execution = startForgotPassword();

        // A portlet's action request, which can't render the next page
        final MockExternalContext action =
                new MockExternalContext() {
                    @Override
                    public boolean isResponseAllowed() {
                        return false;
                    }
                };
        action.setNativeRequest(mock(javax.portlet.ActionRequest.class));
        action.setEventId("sendReset");
        action.putRequestParameter("username", "student");
        execution.resume(action);

        assertEquals("sendTokenSuccess", execution.getActiveSession().getState().getId());
        verify(userAccountHelper).requestPasswordReset(servletRequest, "student");
        new ObjectOutputStream(new ByteArrayOutputStream()).writeObject(execution.getFlashScope());
    }

    @Test
    public void testNoFlowKeepsTheRequest() throws IOException {
        final Pattern kept =
                Pattern.compile(
                        "<set\\s+name=\"(flash|view|flow|conversation)Scope\\.\\w+\"\\s+value=\""
                                + "(portalRequestUtils\\.getPortletHttpRequest\\(.*?\\)"
                                + "|externalContext\\.(getNativeRequest\\(\\)|nativeRequest))\"");
        final List<Path> flows;
        try (Stream<Path> files = Files.walk(FLOWS)) {
            flows = files.filter(f -> f.toString().endsWith(".xml")).collect(Collectors.toList());
        }
        assertFalse(flows.isEmpty());
        final List<String> found = new ArrayList<>();
        for (final Path flow : flows) {
            final Matcher matcher =
                    kept.matcher(new String(Files.readAllBytes(flow), StandardCharsets.UTF_8));
            while (matcher.find()) {
                found.add(flow.getFileName() + ": " + matcher.group());
            }
        }
        assertEquals(Collections.emptyList(), found);
    }
}
