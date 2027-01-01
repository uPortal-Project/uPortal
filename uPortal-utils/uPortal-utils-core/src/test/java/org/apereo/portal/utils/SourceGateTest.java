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
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.net.ConnectException;
import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.concurrent.TimeUnit;
import javax.naming.AuthenticationException;
import javax.naming.CommunicationException;
import javax.naming.InterruptedNamingException;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

public class SourceGateTest {

    private static final RuntimeException UNREACHABLE =
            new IllegalStateException("no context", new CommunicationException("read timed out"));

    private final Logger log = mock(Logger.class);
    private long now = Long.MAX_VALUE - 5; // It may overflow
    private final SourceGate gate = new SourceGate("ldap", Duration.ofSeconds(10), () -> now, log);

    private void seconds(int seconds) {
        now += TimeUnit.SECONDS.toNanos(seconds);
    }

    private boolean fail(Throwable failure) {
        try (SourceGate.Question question = gate.ask()) {
            return question.failed(failure);
        }
    }

    @Test
    public void afterThePauseOneCallerAsks() {
        assertTrue(fail(UNREACHABLE));
        seconds(9);
        assertNull(gate.ask());
        seconds(1);
        try (SourceGate.Question first = gate.ask()) {
            assertNotNull(first);
            seconds(60);
            assertNull(gate.ask(), "while the first one waits");
            assertTrue(first.failed(new IllegalStateException(new ConnectException("refused"))));
        }
        assertNull(gate.ask());
        seconds(10);
        try (SourceGate.Question second = gate.ask()) {
            second.answered();
        }

        assertNotNull(gate.ask());
        assertNotNull(gate.ask());
        verify(log, times(1))
                .warn(contains("only every {} seconds"), any(), any(), contains("read timed out"));
        verify(log, times(1)).info(contains("answers again"), any(Object.class));
        verifyNoMoreInteractions(log);
    }

    /** Two entries for one person, a refused login, or a bug in a mapping */
    @Test
    public void anErrorAboutOnePersonIsAnAnswer() {
        assertFalse(fail(new IllegalStateException("Incorrect result size: 2")));
        assertFalse(fail(new IllegalStateException(new AuthenticationException("49"))));
        assertNotNull(gate.ask());

        fail(UNREACHABLE);
        seconds(10);
        assertFalse(fail(new IllegalStateException("Incorrect result size: 2")));
        assertNotNull(gate.ask(), "The source is back");
        assertNotNull(gate.ask());
    }

    @Test
    public void aFullPoolSaysNothingOfTheSource() {
        final RuntimeException full =
                new IllegalStateException(new NoSuchElementException("Timeout waiting"));
        assertFalse(fail(full));
        assertNotNull(gate.ask());

        fail(UNREACHABLE);
        seconds(10);
        assertFalse(fail(full));
        try (SourceGate.Question next = gate.ask()) {
            assertNotNull(next, "The next one may ask at once");
            assertNull(gate.ask());
        }
    }

    @Test
    public void anInterruptedCallerSaysNothingOfTheSource() {
        for (Exception interruption :
                new Exception[] {new InterruptedNamingException(), new InterruptedException()}) {
            fail(UNREACHABLE);
            seconds(10);
            try (SourceGate.Question first = gate.ask()) {
                assertFalse(first.failed(new IllegalStateException(interruption)));
                assertFalse(first.isAnswered());
            }
            try (SourceGate.Question next = gate.ask()) {
                assertNotNull(next, "The next one may ask at once");
                assertNull(gate.ask());
            }
        }
        verify(log, never()).info(anyString(), any(Object.class));
    }

    @Test
    public void onlyTheSourceAnswers() {
        try (SourceGate.Question question = gate.ask()) {
            assertFalse(question.isAnswered());
            question.failed(UNREACHABLE);
            assertFalse(question.isAnswered());
            question.failed(new IllegalStateException(new NoSuchElementException("full")));
            assertFalse(question.isAnswered());
            question.failed(new IllegalStateException(new AuthenticationException("49")));
            assertTrue(question.isAnswered());
        }
        try (SourceGate.Question question = gate.ask()) {
            question.answered();
            assertTrue(question.isAnswered());
        }
    }

    /** With an anonymous login, this is how commons-pool reports a silent directory */
    @Test
    public void aNewConnectionThatFailsItsTestTakesTheSourceAway() {
        assertTrue(
                fail(
                        new IllegalStateException(
                                new NoSuchElementException("Unable to validate object"))));
        assertNull(gate.ask());
    }

    /** One query times out, and the source answered others meanwhile */
    @Test
    public void aSlowQueryDoesNotTakeTheSourceAway() {
        try (SourceGate.Question slow = gate.ask();
                SourceGate.Question other = gate.ask()) {
            other.answered();
            assertFalse(slow.failed(UNREACHABLE));
        }
        assertNotNull(gate.ask());
    }

    /** All asked before the first of them failed */
    @Test
    public void laterFailuresOfTheSameTimeDoNotMakeThePauseLonger() {
        try (SourceGate.Question first = gate.ask();
                SourceGate.Question second = gate.ask()) {
            first.failed(UNREACHABLE);
            seconds(9);
            assertTrue(second.failed(UNREACHABLE));
        }
        seconds(1);
        assertNotNull(gate.ask());
        verify(log, times(1)).warn(anyString(), any(), any(), any());
    }

    /** An Error, for example */
    @Test
    public void aCallerThatNeverDecidesDoesNotBlockTheNext() {
        fail(UNREACHABLE);
        seconds(10);
        gate.ask().close();
        assertNotNull(gate.ask());
    }

    @Test
    public void aPauseOfZeroTurnsItOff() {
        final SourceGate off = new SourceGate("ldap", Duration.ZERO, () -> now, log);
        try (SourceGate.Question question = off.ask()) {
            assertFalse(question.failed(UNREACHABLE));
        }
        assertNotNull(off.ask());
    }
}
