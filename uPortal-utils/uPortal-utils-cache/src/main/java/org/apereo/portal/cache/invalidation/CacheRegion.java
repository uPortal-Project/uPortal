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

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * The settings of one cache: its name, size, expiry and what it sends to the other nodes. The
 * regions are built in code from a list, so a region name such as Hibernate's {@code
 * Entity##NaturalId} never has to be valid in a configuration file.
 */
public final class CacheRegion {

    /** The size of a region without a limit on its entries. */
    public static final long UNBOUNDED = -1;

    private final String name;
    private final long maximumSize;
    private final @Nullable Duration timeToLive;
    private final @Nullable Duration timeToIdle;
    private final boolean perEntryExpiry;
    private final ReplicationMode replication;
    private final boolean forwardOnly;
    private final @Nullable EvictionListener evictionListener;
    private final @Nullable EntryTagger tagger;
    private final Set<String> tagTypes;

    private CacheRegion(Builder builder) {
        this.name = builder.name;
        this.maximumSize = builder.maximumSize;
        this.timeToLive = builder.timeToLive;
        this.timeToIdle = builder.timeToIdle;
        this.perEntryExpiry = builder.perEntryExpiry;
        this.replication = builder.replication;
        this.forwardOnly = builder.forwardOnly;
        this.evictionListener = builder.evictionListener;
        this.tagger = builder.tagger;
        this.tagTypes = builder.tagTypes;
    }

    public static Builder named(String name) {
        return new Builder(name);
    }

    public String getName() {
        return name;
    }

    /** The most entries the region keeps, or {@link #UNBOUNDED}. */
    public long getMaximumSize() {
        return maximumSize;
    }

    /** How long an entry lives after it was written, or null for no limit. */
    public @Nullable Duration getTimeToLive() {
        return timeToLive;
    }

    /** How long an entry lives after it was last read or written, or null for no limit. */
    public @Nullable Duration getTimeToIdle() {
        return timeToIdle;
    }

    /** Whether a put may give the entry its own time to live. */
    public boolean hasPerEntryExpiry() {
        return perEntryExpiry;
    }

    public ReplicationMode getReplication() {
        return replication;
    }

    /** Whether a copied number replaces only a smaller one, as for update timestamps. */
    public boolean isForwardOnly() {
        return forwardOnly;
    }

    public @Nullable EvictionListener getEvictionListener() {
        return evictionListener;
    }

    /** What {@link InvalidatingCache#evictTagged(Object)} groups the entries by, or null. */
    public @Nullable EntryTagger getTagger() {
        return tagger;
    }

    /**
     * The types of the tags that the region's entries have on any node, or an empty set when they
     * aren't known. A removal by a tag of another type needs no message to the other nodes.
     */
    public Set<String> getTagTypes() {
        return tagTypes;
    }

    @Override
    public String toString() {
        return name
                + "[size="
                + maximumSize
                + ", ttl="
                + timeToLive
                + ", tti="
                + timeToIdle
                + ", perEntryExpiry="
                + perEntryExpiry
                + ", "
                + replication
                + (forwardOnly ? ", forwardOnly" : "")
                + (tagger == null ? "" : ", tagged" + tagTypes)
                + "]";
    }

    public static final class Builder {
        private final String name;
        private long maximumSize = 1000;
        private @Nullable Duration timeToLive;
        private @Nullable Duration timeToIdle;
        private boolean perEntryExpiry;
        private ReplicationMode replication = ReplicationMode.LOCAL;
        private boolean forwardOnly;
        private @Nullable EvictionListener evictionListener;
        private @Nullable EntryTagger tagger;
        private Set<String> tagTypes = Collections.emptySet();

        private Builder(String name) {
            this.name = Objects.requireNonNull(name, "name");
        }

        /**
         * The most entries the region keeps. It must be positive: Caffeine reads 0 as "keep
         * nothing", where Ehcache 2 read it as "no limit". Use {@link #unbounded()} for that.
         */
        public Builder maximumSize(long maximumSize) {
            if (maximumSize < 1) {
                throw new IllegalArgumentException(
                        name
                                + ": size "
                                + maximumSize
                                + " must be positive; use unbounded() for no limit");
            }
            this.maximumSize = maximumSize;
            return this;
        }

        /** No limit on the number of entries, as Ehcache 2's size 0. */
        public Builder unbounded() {
            this.maximumSize = UNBOUNDED;
            return this;
        }

        public Builder timeToLive(Duration timeToLive) {
            this.timeToLive = positive(timeToLive);
            return this;
        }

        public Builder timeToIdle(Duration timeToIdle) {
            this.timeToIdle = positive(timeToIdle);
            return this;
        }

        /**
         * Lets a put give its entry its own time to live ({@link InvalidatingCache#put(Object,
         * Object, Duration)}), which then applies in place of the region's time to live and time to
         * idle. Those apply to the other entries.
         */
        public Builder perEntryExpiry() {
            this.perEntryExpiry = true;
            return this;
        }

        public Builder replication(ReplicationMode replication) {
            this.replication = Objects.requireNonNull(replication, "replication");
            return this;
        }

        /**
         * Lets a put from another node replace a {@code Long} only with a larger one, for a region
         * of update timestamps. Such a region copies its puts, and its entries don't expire: a
         * missing timestamp reads as "never changed".
         */
        public Builder forwardOnly() {
            this.forwardOnly = true;
            return this;
        }

        public Builder onEviction(EvictionListener evictionListener) {
            this.evictionListener = Objects.requireNonNull(evictionListener, "evictionListener");
            return this;
        }

        /**
         * Lets {@link InvalidatingCache#evictTagged(Object)} remove every entry with a tag, such as
         * every entry of one person, on every node.
         */
        public Builder taggedBy(EntryTagger tagger) {
            this.tagger = Objects.requireNonNull(tagger, "tagger");
            return this;
        }

        /** Names every type of tag that the entries can have ({@link #getTagTypes()}). */
        public Builder tagTypes(Collection<String> tagTypes) {
            this.tagTypes = Collections.unmodifiableSet(new TreeSet<>(tagTypes));
            return this;
        }

        public CacheRegion build() {
            if (perEntryExpiry && replication == ReplicationMode.COPY) {
                throw new IllegalArgumentException(
                        name + ": a region with per-entry expiry can't copy its puts");
            }
            if (forwardOnly && (timeToLive != null || timeToIdle != null || perEntryExpiry)) {
                throw new IllegalArgumentException(
                        name + ": the entries of a forward-only region can't expire");
            }
            return new CacheRegion(this);
        }

        private Duration positive(Duration duration) {
            if (duration.isNegative() || duration.isZero()) {
                throw new IllegalArgumentException(name + ": expiry must be positive: " + duration);
            }
            return duration;
        }
    }
}
