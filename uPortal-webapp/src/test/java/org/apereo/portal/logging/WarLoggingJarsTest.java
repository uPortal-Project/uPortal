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
package org.apereo.portal.logging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * The jars in WEB-INF/lib that SLF4J needs fit together. When they don't, SLF4J starts without a
 * provider and the portal logs nothing, or two bridges send each message back and forth. The check
 * goes by what is in a jar and not by its name.
 */
public class WarLoggingJarsTest {

    private static final String API = "org/slf4j/LoggerFactory.class";
    private static final String API_2 = "org/slf4j/spi/SLF4JServiceProvider.class";
    private static final String PROVIDER_2 = "META-INF/services/org.slf4j.spi.SLF4JServiceProvider";
    private static final String BINDING_1 = "org/slf4j/impl/StaticLoggerBinder.class";

    /** Classes that send another logging API to SLF4J, and those that send SLF4J to that API. */
    private static final Map<String, List<String>> LOOPS =
            Map.of(
                    "org/apache/commons/logging/impl/SLF4JLogFactory.class",
                    List.of(
                            "org/slf4j/impl/JCLLoggerFactory.class",
                            "org/slf4j/jcl/JCLLoggerFactory.class"),
                    "org/slf4j/bridge/SLF4JBridgeHandler.class",
                    List.of(
                            "org/slf4j/impl/JDK14LoggerFactory.class",
                            "org/slf4j/jul/JDK14LoggerFactory.class"),
                    "org/apache/log4j/Log4jLoggerFactory.class",
                    List.of(
                            "org/slf4j/impl/Log4jLoggerFactory.class",
                            "org/slf4j/impl/Reload4jLoggerFactory.class",
                            "org/slf4j/reload4j/Reload4jLoggerFactory.class"),
                    "org/apache/logging/slf4j/SLF4JLoggerContextFactory.class",
                    List.of("org/apache/logging/slf4j/Log4jLoggerFactory.class"));

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** What is wrong with the jars, in one line for each problem. */
    static List<String> problems(List<File> jars) throws IOException {
        final List<String> problems = new ArrayList<>();
        final List<String> apis = with(jars, API);
        final List<String> providers = with(jars, PROVIDER_2);
        if (apis.size() != 1) {
            problems.add("One slf4j-api is needed, and there are " + apis);
        }
        if (providers.size() != 1) {
            problems.add("One provider for SLF4J 2 is needed, and there are " + providers);
        }
        if (with(jars, API_2).isEmpty()) {
            problems.add(
                    "The slf4j-api is of version 1 and finds no provider for version 2: " + apis);
        }
        // The slf4j-api of version 1 is built without this class
        for (String binding : with(jars, BINDING_1)) {
            problems.add("SLF4J 2 ignores a binding for version 1: " + binding);
        }
        for (Map.Entry<String, List<String>> loop : LOOPS.entrySet()) {
            for (String toSlf4j : with(jars, loop.getKey())) {
                for (String fromSlf4j : with(jars, loop.getValue().toArray(new String[0]))) {
                    problems.add("A loop: " + toSlf4j + " and " + fromSlf4j);
                }
            }
        }
        return problems;
    }

    private static List<String> with(List<File> jars, String... entries) throws IOException {
        final List<String> names = new ArrayList<>();
        for (File jar : jars) {
            try (ZipFile zip = new ZipFile(jar)) {
                if (Stream.of(entries).anyMatch(entry -> zip.getEntry(entry) != null)) {
                    names.add(jar.getName());
                }
            }
        }
        return names;
    }

    @Test
    public void theJarsOfTheWarFitTogether() throws Exception {
        // From build.gradle: a file with the path of each jar that the war task puts in WEB-INF/lib
        final String property = "org.apereo.portal.warJars";
        final String list = System.getProperty(property);
        assertNotNull(
                "The system property " + property + " is missing. Run the test with Gradle.", list);
        final List<File> jars =
                Files.readAllLines(Paths.get(list)).stream()
                        .map(File::new)
                        .filter(file -> file.getName().endsWith(".jar"))
                        .collect(Collectors.toList());
        assertFalse(jars.isEmpty());
        assertEquals(List.of(), problems(jars));
    }

    private File jar(String name, String... entries) throws IOException {
        final File jar = new File(folder.getRoot(), name);
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(jar))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
            }
        }
        return jar;
    }

    private File api2() throws IOException {
        return jar("slf4j-api-2.jar", API, API_2);
    }

    private File logback2() throws IOException {
        return jar("logback-2.jar", PROVIDER_2);
    }

    @Test
    public void findsAnApiOfAnotherGenerationThanTheProvider() throws Exception {
        final File api1 = jar("slf4j-api-1.jar", API);
        assertEquals(
                List.of(
                        "The slf4j-api is of version 1 and finds no provider for version 2:"
                                + " [slf4j-api-1.jar]"),
                problems(List.of(api1, logback2())));
        assertEquals(
                List.of(
                        "One provider for SLF4J 2 is needed, and there are []",
                        "SLF4J 2 ignores a binding for version 1: logback-1.jar"),
                problems(List.of(api2(), jar("logback-1.jar", BINDING_1))));
    }

    @Test
    public void findsASecondProviderOrApi() throws Exception {
        assertEquals(
                List.of(
                        "One slf4j-api is needed, and there are [slf4j-api-2.jar, bundle.jar]",
                        "One provider for SLF4J 2 is needed, and there are"
                                + " [logback-2.jar, slf4j-simple-2.jar]"),
                problems(
                        List.of(
                                api2(),
                                logback2(),
                                jar("slf4j-simple-2.jar", PROVIDER_2),
                                jar("bundle.jar", API))));
    }

    @Test
    public void findsABindingForVersion1NextToAGoodProvider() throws Exception {
        assertEquals(
                List.of("SLF4J 2 ignores a binding for version 1: slf4j-log4j12.jar"),
                problems(List.of(api2(), logback2(), jar("slf4j-log4j12.jar", BINDING_1))));
    }

    @Test
    public void findsEachLoop() throws Exception {
        for (Map.Entry<String, List<String>> loop : LOOPS.entrySet()) {
            for (String fromSlf4j : loop.getValue()) {
                assertEquals(
                        List.of("A loop: to.jar and from.jar"),
                        problems(
                                List.of(
                                        api2(),
                                        logback2(),
                                        jar("to.jar", loop.getKey()),
                                        jar("from.jar", fromSlf4j))));
            }
        }
    }
}
