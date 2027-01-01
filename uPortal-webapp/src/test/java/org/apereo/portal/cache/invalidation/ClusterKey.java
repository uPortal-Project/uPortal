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
package org.apereo.portal.cache.invalidation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A keystore for jgroups.xml, made with the command that the upgrade guide has. */
final class ClusterKey {

    static final String PASSWORD = "cluster-test";

    private ClusterKey() {}

    /** Makes a keystore of the given name, and returns its path. */
    static String create(Path folder, String name) throws Exception {
        // An earlier run can have left one, which keytool doesn't replace
        Files.deleteIfExists(folder.resolve(name));
        final String path = folder.resolve(name).toString();
        final Process keytool =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "keytool")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                "uportal",
                                "-keyalg",
                                "EC",
                                "-dname",
                                "CN=uPortal cluster",
                                "-validity",
                                "3650",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                path,
                                "-storepass",
                                PASSWORD)
                        .redirectErrorStream(true)
                        .start();
        final String output =
                new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, keytool.waitFor(), output);
        return path;
    }
}
