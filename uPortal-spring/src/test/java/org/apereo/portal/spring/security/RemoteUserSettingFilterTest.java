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
package org.apereo.portal.spring.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class RemoteUserSettingFilterTest {
    @TempDir public File folder;

    /** The file is read as UTF-8 whatever the JVM's default charset (MOD-I275) */
    @Test
    public void readsTheUserNameAsUtf8() throws Exception {
        final File file = Files.createFile(folder.toPath().resolve("remoteUser")).toFile();
        Files.write(file.toPath(), "josé.núñez\n".getBytes(StandardCharsets.UTF_8));
        final MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("remoteUserFile", file.getAbsolutePath());
        final RemoteUserSettingFilter filter = new RemoteUserSettingFilter();
        filter.init(config);

        final AtomicReference<String> remoteUser = new AtomicReference<>();
        final FilterChain chain =
                (request, response) ->
                        remoteUser.set(((HttpServletRequest) request).getRemoteUser());
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertEquals("josé.núñez", remoteUser.get());
    }

    /** The header has the name of the user of the file, whatever the client sends. */
    @Test
    public void theUserOfTheFileReplacesTheHeaderOfTheClient() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("REMOTE_USER", "admin");
        request.addHeader("Accept", "text/html");

        final HttpServletRequest seen = filter("student\n", request);

        assertEquals("student", seen.getRemoteUser());
        assertEquals("student", seen.getHeader("REMOTE_USER"));
        assertEquals(
                Collections.singletonList("student"),
                Collections.list(seen.getHeaders("REMOTE_USER")));
        assertEquals(
                1, Collections.frequency(Collections.list(seen.getHeaderNames()), "REMOTE_USER"));
        assertEquals("text/html", seen.getHeader("Accept"));
    }

    @Test
    public void anEmptyFileLeavesTheRequestAsItIs() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteUser("staff");
        assertSame(request, filter(" \n", request));
    }

    private HttpServletRequest filter(String user, HttpServletRequest request) throws Exception {
        final File file = Files.createFile(folder.toPath().resolve("remoteUser")).toFile();
        Files.write(file.toPath(), user.getBytes(StandardCharsets.UTF_8));
        final MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("remoteUserFile", file.getAbsolutePath());
        final RemoteUserSettingFilter filter = new RemoteUserSettingFilter();
        filter.init(config);
        final MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }
}
