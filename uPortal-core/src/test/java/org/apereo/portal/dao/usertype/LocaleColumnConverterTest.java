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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Locale;
import org.junit.jupiter.api.Test;

public class LocaleColumnConverterTest {

    private final LocaleColumnConverter converter = new LocaleColumnConverter();

    @Test
    public void keepsStoredLocales() {
        for (final String stored :
                new String[] {
                    "", "de", "de_DE", "de_DE_EURO", "no_NO_NY", "fr__EURO", "de_DE_POSIX_X"
                }) {
            final Locale locale = converter.convertToEntityAttribute(stored);
            assertEquals(stored, converter.convertToDatabaseColumn(locale));
        }
    }

    @Test
    public void readsLanguageCountryAndVariant() {
        assertEquals(new Locale("de"), converter.convertToEntityAttribute("de"));
        assertEquals(Locale.GERMANY, converter.convertToEntityAttribute("de_DE"));
        assertEquals(new Locale("no", "NO", "NY"), converter.convertToEntityAttribute("no_NO_NY"));
    }

    @Test
    public void keepsNull() {
        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
    }
}
