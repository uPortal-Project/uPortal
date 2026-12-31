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

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.http.Cookie;
import java.util.concurrent.Callable;
import org.apereo.portal.portlet.dao.IPortletCookieDao;
import org.apereo.portal.portlet.om.IPortalCookie;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Tests for {@link JpaPortletCookieDaoImpl}. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class JpaPortletCookieDaoImplTest extends BasePortalJpaDaoTest {

    @Autowired private IPortletCookieDao portletCookieDao;

    @Test
    public void testPortalCookieLifeCycle() {
        final String value =
                this.execute(
                        new Callable<String>() {
                            @Override
                            public String call() throws Exception {
                                final IPortalCookie portalCookie =
                                        portletCookieDao.createPortalCookie(1);
                                assertNotNull(portalCookie);

                                final String cookieValue = portalCookie.getValue();
                                assertNotNull(cookieValue);
                                assertEquals(40, cookieValue.length());
                                assertEquals(0, portalCookie.getPortletCookies().size());
                                assertNotNull(portalCookie.getCreated());
                                assertNotNull(portalCookie.getExpires());

                                return cookieValue;
                            }
                        });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IPortalCookie portalCookie = portletCookieDao.getPortalCookie(value);
                        assertNotNull(portalCookie);

                        Cookie cookie2 = new Cookie("cookieName2", "cookieValue2");

                        portletCookieDao.addOrUpdatePortletCookie(portalCookie, cookie2);

                        return null;
                    }
                });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IPortalCookie portalCookie = portletCookieDao.getPortalCookie(value);
                        assertNotNull(portalCookie);

                        long expirationDelay =
                                portalCookie.getExpires().toEpochMilli()
                                        - System.currentTimeMillis();
                        if (expirationDelay > 0) {
                            Thread.sleep(Math.max(500, expirationDelay));
                        }

                        portletCookieDao.purgeExpiredCookies(1);

                        return null;
                    }
                });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IPortalCookie portalCookie = portletCookieDao.getPortalCookie(value);
                        assertNull(portalCookie);

                        return null;
                    }
                });
    }
}
