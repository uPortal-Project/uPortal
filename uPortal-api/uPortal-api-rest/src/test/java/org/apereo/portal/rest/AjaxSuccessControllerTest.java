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
package org.apereo.portal.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public class AjaxSuccessControllerTest {

    @InjectMocks private AjaxSuccessController ajaxSuccessController;

    @BeforeEach
    public void setup() throws Exception {
        ajaxSuccessController = new AjaxSuccessController();
    }

    @Test
    public void testSendJsonSuccess() {

        String body = ajaxSuccessController.sendJsonSuccess(null, null);
        String expectedResponse = "{\"success\":\"true\"}";
        assertEquals(expectedResponse, body);
    }

    @Test
    public void answersReadingRequestsOnly() throws Exception {
        final MockMvc mvc = MockMvcBuilders.standaloneSetup(ajaxSuccessController).build();
        mvc.perform(get("/ajax-success"))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"success\":\"true\"}"));
        mvc.perform(head("/ajax-success")).andExpect(status().isOk());
        mvc.perform(options("/ajax-success"))
                .andExpect(status().isOk())
                .andExpect(header().string("Allow", "GET,HEAD,OPTIONS"));
        mvc.perform(post("/ajax-success")).andExpect(status().isMethodNotAllowed());
    }
}
