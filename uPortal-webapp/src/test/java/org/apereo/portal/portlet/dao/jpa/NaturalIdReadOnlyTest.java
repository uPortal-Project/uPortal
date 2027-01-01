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
package org.apereo.portal.portlet.dao.jpa;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * What a cached natural id finds is read-only if that is the session's default, as in the read-only
 * transactions of Spring. If the id isn't cached, Hibernate always reads an entity that can be
 * changed.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class NaturalIdReadOnlyTest extends BasePortalJpaDaoTest {

    @Autowired private IPortletTypeDao portletTypeDao;

    @Test
    public void aCachedNaturalIdKeepsTheDefaultOfTheSession() {
        executeInTransaction(() -> portletTypeDao.createPortletType("ReadOnly", "cpd"));
        executeInTransaction(() -> portletTypeDao.getPortletType("ReadOnly"));

        for (final boolean readOnly : new boolean[] {true, false}) {
            executeInTransaction(
                    () -> {
                        final Session session = getEntityManager().unwrap(Session.class);
                        session.setDefaultReadOnly(readOnly);
                        final IPortletType type = portletTypeDao.getPortletType("ReadOnly");
                        assertEquals(readOnly, session.isReadOnly(type));
                        assertEquals(readOnly, session.isDefaultReadOnly());
                        return null;
                    });
        }
    }
}
