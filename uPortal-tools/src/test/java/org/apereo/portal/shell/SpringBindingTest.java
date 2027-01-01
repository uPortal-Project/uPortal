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
package org.apereo.portal.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import groovy.lang.GroovyShell;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.GenericApplicationContext;

/** Runs Groovy scripts with the beans of the portal as their variables. */
public class SpringBindingTest {

    @TempDir public File folder;

    private final GenericApplicationContext context = new GenericApplicationContext();

    private SpringBinding binding;

    @BeforeEach
    public void setUp() {
        context.registerBean("helper", Helper.class, Helper::new);
        context.refresh();
        binding = new SpringBinding(context);
        binding.setVariable("logger", PortalShell.LOGGER);
    }

    @AfterEach
    public void tearDown() {
        context.close();
    }

    @Test
    public void aScriptCallsBeansByName() throws IOException {
        final Object result =
                run(
                        """
                        def path(String name) {
                            "${name}/data"
                        }
                        String type = 'user'
                        [helper.export(path('portal'), new File('out'), ["${type}"] as Set, true),
                            helper.export(' ', null, null, false)].join(' and ')
                        """);

        assertEquals("portal/data out [user] true and   null null false", result);
    }

    @Test
    public void aScriptKeepsItsOwnVariables() throws IOException {
        assertEquals(List.of(3, PortalShell.LOGGER), run("total = 1 + 2; [total, logger]"));
        assertEquals(3, binding.getVariable("total"));
    }

    @Test
    public void aScriptCannotReplaceABean() {
        assertThrows(IllegalArgumentException.class, () -> run("helper = 1"));
    }

    /** As PortalShell does */
    private Object run(String script) throws IOException {
        final File file = new File(folder, "script.groovy");
        Files.writeString(file.toPath(), script);
        return new GroovyShell(binding).run(file, new String[] {"-s", file.getPath()});
    }

    public static class Helper {
        public String export(String path, File file, Set<String> types, boolean all) {
            return path + " " + file + " " + types + " " + all;
        }
    }
}
