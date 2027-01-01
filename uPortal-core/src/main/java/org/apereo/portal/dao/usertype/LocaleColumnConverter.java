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
import java.util.Locale;

/**
 * Stores a locale as {@link Locale#toString()}, such as {@code de_DE}, and reads any text back, as
 * Hibernate did up to version 6.
 *
 * <p>Hibernate 7 reads a locale with {@link Locale.Builder}, which refuses a variant of fewer than
 * five characters. A message for {@code no_NO_NY} or {@code de_DE_EURO} could then no longer be
 * read.
 */
@Converter
public class LocaleColumnConverter implements AttributeConverter<Locale, String> {
    @Override
    public String convertToDatabaseColumn(Locale attribute) {
        return attribute == null ? null : attribute.toString();
    }

    @Override
    public Locale convertToEntityAttribute(String column) {
        if (column == null) {
            return null;
        }
        final String[] parts = column.split("_", 3);
        return new Locale(
                parts[0], parts.length > 1 ? parts[1] : "", parts.length > 2 ? parts[2] : "");
    }
}
