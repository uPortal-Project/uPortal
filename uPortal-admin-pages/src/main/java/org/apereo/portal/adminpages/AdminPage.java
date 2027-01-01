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

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Marks a controller of an admin page. It gets the requests under {@code /admin/<fname>} for every
 * portlet definition that leads to the page, so the paths of its methods are relative to that. A
 * page can have more than one controller.
 *
 * <p>The fname says which definition the request is for. A site can have published the portlet more
 * than once, with other preferences and permissions each time.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Controller
@RequestMapping("/{" + AdminPage.FNAME + "}")
public @interface AdminPage {

    /**
     * The path variable with the fname of the portlet definition. Spring also binds path variables
     * to the properties of a form, so no form may have a property with this name.
     */
    String FNAME = "adminPageFname";

    /** The page's name, which the init parameter {@code adminPage} in {@code portlet.xml} has. */
    String value();
}
