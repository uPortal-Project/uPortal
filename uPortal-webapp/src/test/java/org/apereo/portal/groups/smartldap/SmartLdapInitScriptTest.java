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
package org.apereo.portal.groups.smartldap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** A site can have its own init.crn, and a new uPortal doesn't change that. */
public class SmartLdapInitScriptTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(SmartLdapGroupStore.class);

    @Before
    public void listen() {
        log.start();
        logger.addAppender(log);
    }

    @After
    public void stopListening() {
        logger.detachAppender(log);
    }

    @Test
    public void theFileOfThePortalGivesNoWarning() throws Exception {
        assertTrue(shipped(), shipped().contains("ldap-search"));
        assertEquals(List.of(), warningsAtStartup(getClass().getResource("init.crn")));
    }

    @Test
    public void aFileWithTheOldSearchGivesAWarning() throws Exception {
        final String withOldSearch =
                shipped()
                        .replaceFirst("<for-each items=[^>]*>", "<ldap-search filter=\"x\">")
                        .replaceFirst("(?s)</for-each>(?!.*</for-each>)", "</ldap-search>");
        final File own = folder.newFile("init.crn");
        FileUtils.writeStringToFile(own, withOldSearch, StandardCharsets.UTF_8);

        final List<String> warnings = warningsAtStartup(own.toURI().toURL());

        assertEquals(1, warnings.size());
        assertTrue(
                warnings.get(0),
                warnings.get(0)
                        .contains(own.getPath() + " reads the LDAP groups with <ldap-search>"));
    }

    private static String shipped() throws Exception {
        return IOUtils.toString(
                SmartLdapInitScriptTest.class.getResource("init.crn"), StandardCharsets.UTF_8);
    }

    private List<String> warningsAtStartup(URL initScript) {
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        ReflectionTestUtils.setField(store, "initScript", initScript);
        ReflectionTestUtils.invokeMethod(store, "postConstruct");
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }
}
