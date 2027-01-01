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
package org.apereo.portal.json.rendering;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.servlet.ServletException;
import java.io.IOException;
import org.apereo.portal.rest.layout.LayoutJsonV1RenderingController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class LayoutJsonV1RedirectControllerTest {

    @InjectMocks LayoutJsonV1RedirectController layoutJsonV1RedirectController;
    MockHttpServletResponse res;
    MockHttpServletRequest req;

    @BeforeEach
    public void setup() {
        layoutJsonV1RedirectController = new LayoutJsonV1RedirectController();
        res = new MockHttpServletResponse();
        req = new MockHttpServletRequest();
        MockitoAnnotations.initMocks(this);
    }

    @Test
    public void testV1RenderRequest() throws ServletException, IOException {
        String str = "redirect:/api" + LayoutJsonV1RenderingController.URL;
        String returnStr = layoutJsonV1RedirectController.v1RenderRequest(req, res);
        assertEquals(str, returnStr);
    }
}
