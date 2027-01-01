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
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.persistence.PersistenceException;
import java.util.Locale;
import org.apereo.portal.i18n.Message;
import org.apereo.portal.i18n.dao.IMessageDao;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class JpaMessageDaoTest extends BasePortalJpaDaoTest {

    @Autowired private IMessageDao messageDao;

    /** The same persistence context can still be used, as the rest of a request does. */
    @Test
    public void canChangeAMessageAfterItCouldNotBeAdded() {
        execute(() -> messageDao.createMessage("code", Locale.FRENCH, "first"));

        execute(
                () -> {
                    assertThrows(
                            PersistenceException.class,
                            () -> messageDao.createMessage("code", Locale.FRENCH, "second"));
                    final Message message = messageDao.getMessage("code", Locale.FRENCH);
                    message.setValue("second");
                    return messageDao.updateMessage(message);
                });

        assertEquals(
                "second", execute(() -> messageDao.getMessage("code", Locale.FRENCH).getValue()));
    }

    /** Hibernate 7 refuses to read such a locale by itself. */
    @Test
    public void readsLocaleWithShortVariant() {
        final Locale nynorsk = new Locale("no", "NO", "NY");
        execute(() -> messageDao.createMessage("code", nynorsk, "value"));

        final Message message = execute(() -> messageDao.getMessage("code", nynorsk));

        assertEquals("value", message.getValue());
        assertEquals(nynorsk, message.getLocale());
    }
}
