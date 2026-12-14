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

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a batch: remove a key or the entries of a tag, copy a value, clear a region, or
 * clear every region.
 */
final class Invalidation {

    enum Kind {
        REMOVE(1),
        CLEAR(2),
        CLEAR_ALL(3),
        REMOVE_TAGGED(4),
        COPY(5);

        /** The kind's byte in a batch. */
        final byte code;

        Kind(int code) {
            this.code = (byte) code;
        }

        static @Nullable Kind of(byte code) {
            for (Kind kind : values()) {
                if (kind.code == code) {
                    return kind;
                }
            }
            return null;
        }
    }

    static final Invalidation CLEAR_ALL = new Invalidation(Kind.CLEAR_ALL, "", null, null);

    private final Kind kind;
    private final String region;
    private final byte @Nullable [] key;
    private final byte @Nullable [] value;

    private Invalidation(Kind kind, String region, byte @Nullable [] key, byte @Nullable [] value) {
        this.kind = kind;
        this.region = region;
        this.key = key;
        this.value = value;
    }

    /** A removal of the key whose Java serialized form is {@code key}. */
    static Invalidation remove(String region, byte[] key) {
        return new Invalidation(Kind.REMOVE, region, key.clone(), null);
    }

    /** A removal of every entry whose tag, in Java serialized form, is {@code tag}. */
    static Invalidation removeTagged(String region, byte[] tag) {
        return new Invalidation(Kind.REMOVE_TAGGED, region, tag.clone(), null);
    }

    static Invalidation clear(String region) {
        return new Invalidation(Kind.CLEAR, region, null, null);
    }

    /** A put of the value whose serialized form is {@code value}, for a {@code COPY} region. */
    static Invalidation copy(String region, byte[] key, byte[] value) {
        return new Invalidation(Kind.COPY, region, key.clone(), value.clone());
    }

    Kind getKind() {
        return kind;
    }

    /** The region, or an empty string for {@link Kind#CLEAR_ALL}. */
    String getRegion() {
        return region;
    }

    /** The serialized key of a {@link Kind#REMOVE}, or tag of a {@link Kind#REMOVE_TAGGED}. */
    byte[] getKey() {
        if (key == null) {
            throw new IllegalStateException(kind + " has no key");
        }
        return key.clone();
    }

    /** The serialized value of a {@link Kind#COPY}. */
    byte[] getValue() {
        if (value == null) {
            throw new IllegalStateException(kind + " has no value");
        }
        return value.clone();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof Invalidation)) {
            return false;
        }
        final Invalidation that = (Invalidation) other;
        return kind == that.kind
                && region.equals(that.region)
                && Arrays.equals(key, that.key)
                && Arrays.equals(value, that.value);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * kind.hashCode() + region.hashCode()) + Arrays.hashCode(key))
                + Arrays.hashCode(value);
    }

    @Override
    public String toString() {
        return kind == Kind.CLEAR_ALL ? "CLEAR_ALL" : kind + " " + region;
    }
}
