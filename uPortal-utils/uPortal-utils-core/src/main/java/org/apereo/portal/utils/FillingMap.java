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

import java.io.Serializable;
import java.util.HashMap;
import java.util.function.Supplier;

/**
 * A map that creates and keeps a value when {@link #get} asks for a key that it doesn't have. A
 * form can then bind {@code attributes['name'].value} without knowing the names before. The other
 * methods show only what is there.
 */
public class FillingMap<K, V> extends HashMap<K, V> {
    /** Creates a missing value */
    public interface Factory<V> extends Supplier<V>, Serializable {}

    private static final long serialVersionUID = 1L;

    private final Factory<V> factory;

    /**
     * @param factory creates the values. It is serializable, because forms are kept in the session
     */
    public FillingMap(Factory<V> factory) {
        this.factory = factory;
    }

    @Override
    @SuppressWarnings("unchecked")
    public V get(Object key) {
        if (!containsKey(key)) {
            put((K) key, factory.get());
        }
        return super.get(key);
    }
}
