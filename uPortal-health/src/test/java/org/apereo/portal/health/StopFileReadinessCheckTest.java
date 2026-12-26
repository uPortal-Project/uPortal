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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class StopFileReadinessCheckTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void isNotReadyOnceTheFileIsThere() throws Exception {
        final Path file = folder.getRoot().toPath().resolve("stop");
        final StopFileReadinessCheck check = new StopFileReadinessCheck(file.toString());
        assertTrue(check.isReady());
        Files.createFile(file);
        assertFalse(check.isReady());
        Files.delete(file);
        assertTrue(check.isReady());
    }

    @Test
    public void aFileFromBeforeTheStartDoesNotCount() throws Exception {
        final Path file = folder.newFile("stop").toPath();
        assertTrue(new StopFileReadinessCheck(file.toString()).isReady());
        assertFalse(Files.exists(file));
    }
}
