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
package org.apereo.portal.i18n;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The language that a user chose for the session. It has a session attribute of its own, because
 * the {@link LocaleManager} belongs to the user instance, which isn't stored with the session. With
 * sessions in Redis, each request makes a new one.
 */
public final class SessionLocales {

    private static final String ATTRIBUTE = SessionLocales.class.getName();

    private SessionLocales() {}

    /** Sets the locales for this request and the later ones of the session. */
    public static void choose(
            HttpServletRequest request, LocaleManager localeManager, List<Locale> locales) {
        localeManager.setSessionLocales(locales);
        request.getSession().setAttribute(ATTRIBUTE, new ArrayList<>(locales));
    }

    /** Gives a new locale manager what was chosen earlier in the session. */
    @SuppressWarnings("unchecked")
    public static void restore(HttpServletRequest request, LocaleManager localeManager) {
        final HttpSession session = request.getSession(false);
        final Object locales = session == null ? null : session.getAttribute(ATTRIBUTE);
        if (locales != null) {
            localeManager.setSessionLocales((List<Locale>) locales);
        }
    }
}
