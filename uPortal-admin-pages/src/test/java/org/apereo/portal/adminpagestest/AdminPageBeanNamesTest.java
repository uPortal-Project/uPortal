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
package org.apereo.portal.adminpagestest;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPagesConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Outside the package of the admin pages, because each controller there has to have its page in
 * {@code portlet.xml}.
 */
public class AdminPageBeanNamesTest {

    @AdminPage("demo-page")
    public static class ListController {}

    @AdminPage("demo-page")
    public static class EditController {}

    @Test
    public void aPageCanHaveMoreThanOneController() {
        final ComponentScan componentScan =
                AdminPagesConfiguration.class.getAnnotation(ComponentScan.class);
        final GenericApplicationContext context = new GenericApplicationContext();
        final ClassPathBeanDefinitionScanner scanner = new ClassPathBeanDefinitionScanner(context);
        scanner.setBeanNameGenerator(BeanUtils.instantiateClass(componentScan.nameGenerator()));

        scanner.scan(getClass().getPackageName());

        assertTrue(context.containsBeanDefinition(ListController.class.getName()));
        assertTrue(context.containsBeanDefinition(EditController.class.getName()));
    }
}
