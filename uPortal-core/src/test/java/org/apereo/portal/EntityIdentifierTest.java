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
package org.apereo.portal;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

public class EntityIdentifierTest {

    /**
     * Two Class objects of the same name stand for the same type in two runs of the portal, because
     * a Class has another hash in each.
     */
    @Test
    public void theHashDependsOnTheNameOfTheTypeAndNotOnItsClassObject() throws Exception {
        final Class<? extends IBasicEntity> type = Entity.class;
        final Class<? extends IBasicEntity> again = loadAgain(type);
        assertNotSame(type, again);
        assertEquals(type.getName(), again.getName());

        assertEquals(
                new EntityIdentifier("admin", type).hashCode(),
                new EntityIdentifier("admin", again).hashCode());
    }

    @Test
    public void theHashDependsOnTheTypeAndTheKey() {
        final int hash = new EntityIdentifier("admin", Entity.class).hashCode();
        assertNotEquals(hash, new EntityIdentifier("admin", IBasicEntity.class).hashCode());
        assertNotEquals(hash, new EntityIdentifier("student", Entity.class).hashCode());
        assertNotEquals(hash, new EntityIdentifier("admin", null).hashCode());
    }

    private interface Entity extends IBasicEntity {}

    private static Class<? extends IBasicEntity> loadAgain(Class<? extends IBasicEntity> type)
            throws Exception {
        final ClassLoader loader =
                new ClassLoader(type.getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve)
                            throws ClassNotFoundException {
                        if (!name.equals(type.getName()) || findLoadedClass(name) != null) {
                            return super.loadClass(name, resolve);
                        }
                        final String file = "/" + name.replace('.', '/') + ".class";
                        try (InputStream in = type.getResourceAsStream(file)) {
                            final byte[] bytes = in.readAllBytes();
                            return defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    }
                };
        return loader.loadClass(type.getName()).asSubclass(IBasicEntity.class);
    }
}
