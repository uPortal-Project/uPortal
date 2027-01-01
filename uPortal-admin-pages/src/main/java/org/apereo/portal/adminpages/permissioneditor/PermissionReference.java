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
package org.apereo.portal.adminpages.permissioneditor;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.jspecify.annotations.Nullable;
import org.springframework.web.util.UriUtils;

/** The permission that is edited, as it is in the URL of the {@link PermissionEditorController}. */
public class PermissionReference implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String owner;
    private final String activity;
    private final String target;
    private final String back;

    /**
     * @param owner the fname of the permission's owner
     * @param activity the fname of the activity
     * @param target the key of the target
     * @param back where the Back link leads, after the page's own path, such as {@code
     *     /permissions?group=local.1}
     */
    public PermissionReference(String owner, String activity, String target, String back) {
        this.owner = owner;
        this.activity = activity;
        this.target = target;
        this.back = back;
    }

    public String getOwner() {
        return owner;
    }

    public String getActivity() {
        return activity;
    }

    public String getTarget() {
        return target;
    }

    public String getBack() {
        return back;
    }

    /** The URL of the editor for this permission, relative to the portal's context path. */
    public String getUrl(AdminPageFrame page) {
        return getUrl(page, null);
    }

    /**
     * The same URL, which also shows people and groups that have no assignment.
     *
     * @param shown the id of the draft with the {@link ShownPrincipals}, or {@code null}
     */
    String getUrl(AdminPageFrame page, @Nullable String shown) {
        final StringBuilder url =
                new StringBuilder(page.getPath())
                        .append(PermissionEditorController.PATH)
                        .append('?');
        add(url, "owner", owner);
        add(url, "activity", activity);
        add(url, "target", target);
        add(url, "back", back);
        if (shown != null) {
            add(url, "shown", shown);
        }
        return url.substring(0, url.length() - 1);
    }

    private static void add(StringBuilder url, String name, String value) {
        url.append(name)
                .append('=')
                .append(UriUtils.encode(value, StandardCharsets.UTF_8))
                .append('&');
    }
}
