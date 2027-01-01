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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apereo.portal.AuthorizationException;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

public class RestExceptionAdviceTest {

    private final MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new Failing())
                    .setControllerAdvice(new RestExceptionAdvice())
                    .build();

    @Test
    public void missingRightIsForbidden() throws Exception {
        mvc.perform(get("/runtime-authorization"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(""));
    }

    @Test
    public void aWrappedServerFaultStaysAServerError() {
        // AuthorizationException that wraps a cause is a server fault, not a denial: the advice
        // must not turn it into 403. It leaves the controller, which is a 500 to the client.
        final Throwable thrown =
                assertThrows(Throwable.class, () -> mvc.perform(get("/authorization")));
        boolean wrapsAuthorizationException = false;
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            if (t instanceof AuthorizationException) {
                wrapsAuthorizationException = true;
            }
        }
        assertTrue(
                wrapsAuthorizationException,
                "a wrapped AuthorizationException must not become 403");
    }

    @Test
    public void unusableInputIsABadRequest() throws Exception {
        mvc.perform(get("/input"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));
        mvc.perform(post("/file")).andExpect(status().isBadRequest());
    }

    @Controller
    private static class Failing {

        @GetMapping("/authorization")
        public void failAuthorization() {
            // A wrapped server fault, as RDBMPermissionImpl/AuthorizationImpl throw it
            throw new AuthorizationException("permission store down", new RuntimeException("db"));
        }

        @GetMapping("/runtime-authorization")
        public void failRuntimeAuthorization() {
            throw new RuntimeAuthorizationException();
        }

        @GetMapping("/input")
        public void failInput() {
            throw new InvalidInputException("unknown");
        }

        @PostMapping("/file")
        public void takeFile(@RequestParam("file") MultipartFile file) {
            // A request without a file doesn't get here
        }
    }
}
