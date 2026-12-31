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
package org.apereo.portal.i18n.dao.jpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Locale;
import org.junit.jupiter.api.Test;

public class MessageImplTest {

    private final MessageImpl message = new MessageImpl("greeting", Locale.ENGLISH, "Hello");

    @Test
    public void messagesWithTheSameCodeAndLocaleAreEqual() {
        final MessageImpl same = new MessageImpl("greeting", Locale.ENGLISH, "Hello");

        assertEquals(message, same);
        assertEquals(message.hashCode(), same.hashCode());
    }

    @Test
    public void valueIsNotPartOfTheKey() {
        final MessageImpl translatedAgain = new MessageImpl("greeting", Locale.ENGLISH, "Hi");

        assertEquals(message, translatedAgain);
        assertEquals(message.hashCode(), translatedAgain.hashCode());
    }

    @Test
    public void codeAndLocaleTellMessagesApart() {
        assertNotEquals(message, new MessageImpl("farewell", Locale.ENGLISH, "Hello"));
        assertNotEquals(message, new MessageImpl("greeting", Locale.FRENCH, "Hello"));
    }

    @Test
    public void otherObjectsAreNotEqual() {
        assertNotEquals(message, null);
        assertNotEquals(message, "greeting");
    }
}
