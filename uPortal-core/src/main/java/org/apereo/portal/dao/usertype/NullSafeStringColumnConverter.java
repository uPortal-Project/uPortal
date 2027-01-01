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
package org.apereo.portal.dao.usertype;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import jakarta.persistence.PersistenceException;

/**
 * Stores a string with a {@value #NOT_NULL_PREFIX} in front, so that an empty string and null stay
 * apart on Oracle, which stores an empty string as NULL. Null is stored as NULL.
 *
 * <p>For a map of strings whose keys have the prefix too, add the converter twice, with the {@code
 * attributeName} "key" and "value".
 */
@Converter
public class NullSafeStringColumnConverter implements AttributeConverter<String, String> {
    public static final char NOT_NULL_PREFIX = '_';

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return attribute == null ? null : NOT_NULL_PREFIX + attribute;
    }

    @Override
    public String convertToEntityAttribute(String column) {
        if (column == null) {
            return null;
        }
        if (column.isEmpty() || column.charAt(0) != NOT_NULL_PREFIX) {
            throw new PersistenceException(
                    "Persistent storage of "
                            + this.getClass().getName()
                            + " corrupted, database contained string ["
                            + column
                            + "] which should be prefixed by: "
                            + NOT_NULL_PREFIX);
        }
        return column.substring(1);
    }
}
