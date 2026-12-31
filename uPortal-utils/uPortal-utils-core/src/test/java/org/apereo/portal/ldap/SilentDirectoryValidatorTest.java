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
package org.apereo.portal.ldap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.naming.directory.DirContext;
import org.junit.jupiter.api.Test;
import org.springframework.ldap.pool2.DirContextType;
import org.springframework.ldap.pool2.validation.DirContextValidator;

public class SilentDirectoryValidatorTest {

    private final DirContextValidator directory = mock(DirContextValidator.class);
    private long now = Long.MAX_VALUE - 5; // It may overflow
    private final SilentDirectoryValidator validator =
            new SilentDirectoryValidator(directory, () -> now);

    @Test
    public void aSilentDirectoryIsWaitedForOnce() {
        final List<DirContext> idle = idleConnections(4);
        answerAfter(Duration.ofSeconds(5), false);
        for (final DirContext connection : idle) {
            assertFalse(test(connection));
        }
        asked(4 + 1);
    }

    /** A firewall dropped the idle ones, and the directory is fine */
    @Test
    public void aNewConnectionIsAlwaysTested() {
        final List<DirContext> idle = idleConnections(2);
        answerAfter(Duration.ofSeconds(5), false);
        assertFalse(test(idle.get(0)));
        assertFalse(test(idle.get(1)));

        answerAfter(Duration.ZERO, true);
        assertTrue(test(mock(DirContext.class)));
        asked(2 + 2);
    }

    @Test
    public void theNextTestIsAfterThePause() {
        final List<DirContext> idle = idleConnections(2);
        answerAfter(Duration.ofSeconds(5), false);
        assertFalse(test(idle.get(0)));
        now += Duration.ofSeconds(10).toNanos();
        answerAfter(Duration.ZERO, true);
        assertTrue(test(idle.get(1)));
        asked(2 + 2);
    }

    /** For example, all of them after a restart of the directory */
    @Test
    public void aClosedConnectionSaysNothingOfTheOthers() {
        final List<DirContext> idle = idleConnections(2);
        answerAfter(Duration.ofMillis(5), false);
        assertFalse(test(idle.get(0)));
        answerAfter(Duration.ofMillis(5), true);
        assertTrue(test(idle.get(1)));
        asked(2 + 2);
    }

    /** They have passed the test of a new connection */
    private List<DirContext> idleConnections(int count) {
        answerAfter(Duration.ZERO, true);
        final List<DirContext> connections = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            connections.add(mock(DirContext.class));
            assertTrue(test(connections.get(i)));
        }
        return connections;
    }

    private void answerAfter(Duration wait, boolean valid) {
        when(directory.validateDirContext(any(), any()))
                .thenAnswer(
                        i -> {
                            now += wait.toNanos();
                            return valid;
                        });
    }

    private boolean test(DirContext connection) {
        return validator.validateDirContext(DirContextType.READ_ONLY, connection);
    }

    private void asked(int times) {
        verify(directory, times(times)).validateDirContext(any(), any());
    }
}
