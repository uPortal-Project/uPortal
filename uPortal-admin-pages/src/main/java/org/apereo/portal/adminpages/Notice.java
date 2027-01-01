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

import java.io.Serializable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * A message that {@code layout.html} shows at the top of the page that follows a form post, such as
 * "The group was saved." It is a message key and its arguments, so the text comes in the user's
 * language. It waits in the session between the two requests.
 */
public class Notice implements Serializable {

    private static final long serialVersionUID = 1L;

    /** The name in the model, and so the variable in {@code layout.html}. */
    static final String ATTRIBUTE = "adminNotice";

    private final String theme;
    private final String code;
    private final String[] arguments;

    private Notice(String theme, String code, String... arguments) {
        this.theme = theme;
        this.code = code;
        this.arguments = arguments;
    }

    /** Tells the user, on the page after the redirect, that what they asked for was done. */
    public static void success(
            RedirectAttributes redirectAttributes, String code, String... arguments) {
        redirectAttributes.addFlashAttribute(ATTRIBUTE, new Notice("success", code, arguments));
    }

    /** Tells the user, on the page after the redirect, why it isn't the page they asked for. */
    public static void warning(
            RedirectAttributes redirectAttributes, String code, String... arguments) {
        redirectAttributes.addFlashAttribute(ATTRIBUTE, new Notice("warning", code, arguments));
    }

    /** The color theme of Bootstrap for the message. */
    public String getTheme() {
        return theme;
    }

    public String getCode() {
        return code;
    }

    public String[] getArguments() {
        return arguments.clone();
    }
}
