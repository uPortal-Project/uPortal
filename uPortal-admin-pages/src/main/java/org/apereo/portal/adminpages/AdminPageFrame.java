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
package org.apereo.portal.adminpages;

import java.util.Locale;
import java.util.regex.Pattern;
import org.apereo.portal.i18n.LocaleDirection;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.security.IPerson;

/**
 * What the templates, the controllers and {@link AdminPageView} need to know about the page of the
 * current request. A controller's method gets it as an argument ({@link
 * AdminPageArgumentResolver}).
 */
public class AdminPageFrame {

    /** The request attribute, and so the variable in the templates. */
    static final String ATTRIBUTE = "adminPage";

    /** The stylesheet's name in the build manifest of uPortal-webcomponents. */
    static final String STYLESHEET = "up-admin-pages";

    private static final Pattern PATH = Pattern.compile("/[A-Za-z0-9_-][A-Za-z0-9_/-]*");
    private static final Pattern PARAMETERS = Pattern.compile("[^\\s\\\\#]*");

    private final IPortletDefinition definition;
    private final IPerson person;
    private final String stylesheet;
    private final Locale locale;

    AdminPageFrame(
            IPortletDefinition definition, IPerson person, String stylesheet, Locale locale) {
        this.definition = definition;
        this.person = person;
        this.stylesheet = stylesheet;
        this.locale = locale;
    }

    /** The portlet definition that the URL names. Its channel shows the page. */
    public IPortletDefinition getDefinition() {
        return definition;
    }

    /**
     * Where the page is, relative to the portal's context path, such as {@code /admin/my-reports}.
     * Every link, form and redirect of the page starts with it.
     */
    public String getPath() {
        return AdminPageRegistry.getPath(definition);
    }

    /**
     * Whether the value is a path below a page's own, with or without parameters, such as {@code
     * /groups?key=local.1}. A page checks a path that it gets from a request before it links or
     * redirects to it, because {@code /../} would lead out of the page.
     */
    public static boolean isPathOfPage(String value) {
        final String[] parts = value.split("\\?", 2);
        return PATH.matcher(parts[0]).matches()
                && (parts.length == 1 || PARAMETERS.matcher(parts[1]).matches());
    }

    /** The user, who may see the definition. */
    public IPerson getPerson() {
        return person;
    }

    /** The URL of the pages' stylesheet. */
    public String getStylesheet() {
        return stylesheet;
    }

    /** The user's language, for the {@code lang} attribute. */
    public String getLanguage() {
        return locale.toLanguageTag();
    }

    /** {@code ltr} or {@code rtl}, for the {@code dir} attribute. */
    public String getDirection() {
        return LocaleDirection.of(locale);
    }
}
