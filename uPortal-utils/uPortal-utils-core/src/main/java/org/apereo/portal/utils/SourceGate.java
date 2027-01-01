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

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import javax.naming.CommunicationException;
import javax.naming.InterruptedNamingException;
import javax.naming.ServiceUnavailableException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Keeps the portal from asking a source again and again that can't be reached. After such a failure
 * nobody asks it for a while. Then one caller does, and the others go on without the source until
 * that caller has an answer.
 *
 * <p>Only a failure to reach the source counts. An error about one entry, such as two records where
 * one is expected, is an answer. So is a success of another caller in the meantime: one slow query
 * doesn't take the source away from everybody.
 *
 * <p>A source of person attributes and a group store both use it, so it lives beside {@link
 * SourceFailures}, the channel through which a gated call keeps a user's stored layout. A caller
 * whose library reports an outage in some other way than the directory ones the built-in test knows
 * passes its own test to the longer constructor.
 *
 * @since 6.0
 */
@NullMarked
public final class SourceGate {

    /** From commons-pool. It has no other sign of this case */
    private static final String NEW_CONNECTION_FAILED = "Unable to validate object";

    private final String source;
    private final Duration pause;
    private final LongSupplier nanoTime;
    private final Logger logger;

    /** A caller's own test for "couldn't reach the source"; null uses the built-in one. */
    private final @Nullable Predicate<Throwable> unreachable;

    // All guarded by this
    private boolean away;
    private @Nullable Question asking; // The one after the pause
    private long askAgainAt;
    private long answers;

    /**
     * A gate whose built-in test knows the ways a directory reports an outage.
     *
     * @param pause how long nobody asks a source that can't be reached. Zero turns this off.
     */
    public SourceGate(String source, Duration pause, LongSupplier nanoTime, Logger logger) {
        this(source, pause, nanoTime, logger, null);
    }

    /**
     * A gate for a source whose library reports an outage in some way the built-in test does not
     * know, such as a web service that answers with a status code rather than throwing a socket
     * exception.
     *
     * @param unreachable the caller's test: true when the throwable means the source could not be
     *     reached, false when it is the source answering, even with an error about one entry
     */
    public SourceGate(
            String source,
            Duration pause,
            LongSupplier nanoTime,
            Logger logger,
            @Nullable Predicate<Throwable> unreachable) {
        this.source = source;
        this.pause = pause;
        this.nanoTime = nanoTime;
        this.logger = logger;
        this.unreachable = unreachable;
    }

    /**
     * @return null if the source is left out now. Otherwise the caller asks it, and closes the
     *     question afterwards.
     */
    public synchronized @Nullable Question ask() {
        if (away) {
            if (asking != null || nanoTime.getAsLong() - askAgainAt < 0) {
                return null;
            }
            asking = new Question(answers);
            return asking;
        }
        return new Question(answers);
    }

    private synchronized void sourceAnswered() {
        answers++;
        if (away) {
            logger.info("The source '{}' answers again", source);
        }
        away = false;
        asking = null;
    }

    /**
     * @return whether the source is left out from now on, or still is
     */
    private synchronized boolean notReached(Question question, Throwable cause) {
        if (pause.isZero() || pause.isNegative() || answers != question.answersBefore) {
            return false;
        }
        if (!away) {
            logger.warn(
                    "The source '{}' didn't answer, so the portal goes on without it, and asks it"
                            + " again only every {} seconds. Meanwhile it keeps the stored layout of"
                            + " each user who would lose changes: {}",
                    source,
                    pause.toSeconds(),
                    cause.toString());
        }
        if (!away || asking == question) {
            askAgainAt = nanoTime.getAsLong() + pause.toNanos();
            asking = null;
        }
        away = true;
        return true;
    }

    private synchronized void closed(Question question) {
        if (asking == question) {
            asking = null;
        }
    }

    private static boolean isUnreachable(Throwable failure) {
        return failure instanceof CommunicationException
                || failure instanceof ServiceUnavailableException
                || failure instanceof SocketException
                || failure instanceof SocketTimeoutException
                || failure instanceof UnknownHostException;
    }

    /** One question to the source. */
    public final class Question implements AutoCloseable {
        private final long answersBefore;
        private volatile boolean answered;

        private Question(long answersBefore) {
            this.answersBefore = answersBefore;
        }

        public void answered() {
            answered = true;
            sourceAnswered();
        }

        /**
         * @return whether the source answered this question, even if with an error. It didn't if
         *     the source couldn't be reached, the pool of connections was full, or the thread was
         *     interrupted.
         */
        public boolean isAnswered() {
            return answered;
        }

        /**
         * @return whether the source is left out now, because it couldn't be reached
         */
        public boolean failed(Throwable failure) {
            if (unreachable != null) {
                if (unreachable.test(failure)) {
                    return SourceGate.this.notReached(this, failure);
                }
                answered();
                return false;
            }
            int depth = 0;
            for (Throwable cause = failure;
                    cause != null && depth < 20;
                    cause = cause.getCause(), depth++) {
                if (isUnreachable(cause)) {
                    return SourceGate.this.notReached(this, cause);
                }
                if (cause instanceof InterruptedNamingException
                        || cause instanceof InterruptedException) {
                    return false; // The caller stopped waiting
                }
                if (cause instanceof NoSuchElementException) {
                    // A pool of connections. A new one that fails its test had no answer from the
                    // source. A full pool says nothing of the source
                    return NEW_CONNECTION_FAILED.equals(cause.getMessage())
                            && SourceGate.this.notReached(this, cause);
                }
            }
            answered();
            return false;
        }

        @Override
        public void close() {
            SourceGate.this.closed(this);
        }
    }
}
