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
 * Stores an fname as it is, and refuses one that {@link FunctionalNameType} doesn't accept, both
 * when it is written or used as a query parameter and when it is read.
 *
 * <p>The exception is a {@link PersistenceException} because Hibernate passes that type on to the
 * caller as it is. It wraps any other exception of a converter in one with a general message.
 */
@Converter
public class FunctionalNameColumnConverter implements AttributeConverter<String, String> {
    @Override
    public String convertToDatabaseColumn(String attribute) {
        return attribute == null ? null : check("Value being stored", attribute);
    }

    @Override
    public String convertToEntityAttribute(String column) {
        return column == null ? null : check("Value from database", column);
    }

    private static String check(String source, String fname) {
        if (!FunctionalNameType.isValid(fname)) {
            throw new PersistenceException(
                    source
                            + " '"
                            + fname
                            + "' does not validate against pattern: "
                            + FunctionalNameType.VALID_FNAME_PATTERN.pattern());
        }
        return fname;
    }
}
