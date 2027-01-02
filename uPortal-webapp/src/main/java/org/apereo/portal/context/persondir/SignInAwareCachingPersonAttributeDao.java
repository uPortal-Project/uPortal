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
package org.apereo.portal.context.persondir;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.sf.ehcache.Ehcache;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.ParentGroupsCacheGuard;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.cache.MapCacheProvider;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.CachingPersonAttributeDaoImpl;

/**
 * Stores the attributes of a person only if the person didn't sign in since it began to read them.
 */
class SignInAwareCachingPersonAttributeDao extends CachingPersonAttributeDaoImpl {

    /** The question that this thread asks, if it is about one person. */
    private final ThreadLocal<Question> current = new ThreadLocal<>();

    SignInAwareCachingPersonAttributeDao(Ehcache cache) {
        setUserInfoCache(new SignInAwareCache(cache));
    }

    @Override
    public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
            Map<String, List<Object>> seed, IPersonAttributeDaoFilter filter) {
        // A source can ask for another person meanwhile
        final Question outer = current.get();
        try (Question question = new Question(getUsername(seed))) {
            current.set(question);
            return super.getPeopleWithMultivaluedAttributes(seed, filter);
        } finally {
            if (outer == null) {
                current.remove();
            } else {
                current.set(outer);
            }
        }
    }

    /** Null if the question isn't about one person. */
    private String getUsername(Map<String, List<Object>> seed) {
        final List<Object> values = seed.get(getUsernameAttributeProvider().getUsernameAttribute());
        return values != null && values.size() == 1 && values.get(0) instanceof String
                ? (String) values.get(0)
                : null;
    }

    private static final class Question implements AutoCloseable {
        private final String username;
        private ParentGroupsCacheGuard.Read read;

        private Question(String username) {
            this.username = username;
        }

        private void isNotInTheCache() {
            if (username != null && read == null) {
                read = ParentGroupsCacheGuard.read(new EntityIdentifier(username, IPerson.class));
            }
        }

        private void store(Runnable put) {
            if (read == null) {
                put.run();
            } else {
                read.store(put);
            }
        }

        @Override
        public void close() {
            if (read != null) {
                read.close();
            }
        }
    }

    /** The superclass looks into it, asks the sources if there is nothing, and puts the answer. */
    private final class SignInAwareCache
            extends MapCacheProvider<Serializable, Set<IPersonAttributes>> {

        private SignInAwareCache(Ehcache cache) {
            super(cache);
        }

        @Override
        public Set<IPersonAttributes> get(Object key) {
            final Set<IPersonAttributes> cached = super.get(key);
            final Question question = current.get();
            if (cached == null && question != null) {
                question.isNotInTheCache();
            }
            return cached;
        }

        @Override
        public Set<IPersonAttributes> put(Serializable key, Set<IPersonAttributes> value) {
            final Set<IPersonAttributes> old = super.get(key);
            current.get().store(() -> super.put(key, value));
            return old;
        }
    }
}
