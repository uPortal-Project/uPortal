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
package org.apereo.portal.io.xml.entitytype;

import org.apereo.portal.EntityTypes;
import org.apereo.portal.IBasicEntity;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;

/** Adds an entity type that the portal doesn't have yet. */
public class EntityTypeImporter extends AbstractDom4jImporter {

    private EntityTypes entityTypes;

    public void setEntityTypes(EntityTypes entityTypes) {
        this.entityTypes = entityTypes;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final String name = data.second.valueOf("name").trim();
        try {
            entityTypes.addEntityTypeIfNecessary(
                    entityClass(name), data.second.valueOf("desc-name"));
        } catch (Exception e) {
            throw new IllegalArgumentException("Can't import the entity type '" + name + "'", e);
        }
    }

    /** The class of a type may also be no {@link IBasicEntity}, such as {@link Object}. */
    @SuppressWarnings("unchecked")
    private static Class<? extends IBasicEntity> entityClass(String name)
            throws ClassNotFoundException {
        return (Class<? extends IBasicEntity>) Class.forName(EntityTypeIds.currentName(name));
    }
}
