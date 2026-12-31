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
package org.apereo.portal.health;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public class ReadinessControllerTest {

    private final AtomicBoolean database = new AtomicBoolean(true);
    private final AtomicBoolean cluster = new AtomicBoolean(true);
    private final MockMvc mockMvc =
            MockMvcBuilders.standaloneSetup(
                            new ReadinessController(
                                    List.of(check("database", database), check("cluster", cluster)),
                                    new WarmUp(false, "", "", "PT1M")))
                    .build();

    @Test
    public void isReadyWhenEveryCheckIs() throws Exception {
        mockMvc.perform(get("/health-check/ready"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string("{\"ready\":true}"));
        mockMvc.perform(head("/health-check/ready")).andExpect(status().isOk());
    }

    @Test
    public void saysWhatItWaitsForAndGetsReadyAgain() throws Exception {
        database.set(false);
        cluster.set(false);
        mockMvc.perform(get("/health-check/ready"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(
                        content()
                                .string(
                                        "{\"ready\":false,\"waitingFor\":[\"cluster\",\"database\"]}"));
        database.set(true);
        cluster.set(true);
        mockMvc.perform(get("/health-check/ready")).andExpect(status().isOk());
    }

    @Test
    public void isLiveWithoutADatabase() throws Exception {
        database.set(false);
        mockMvc.perform(get("/health-check/live"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string("{\"live\":true}"));
    }

    @Test
    public void startsNoSession() throws Exception {
        for (String path : List.of("/health-check/ready", "/health-check/live")) {
            assertNull(mockMvc.perform(get(path)).andReturn().getRequest().getSession(false));
        }
    }

    private static IReadinessCheck check(String name, AtomicBoolean ready) {
        return new IReadinessCheck() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public boolean isReady() {
                return ready.get();
            }
        };
    }
}
