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
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * The import and export tools use the portal's own contexts, without its scheduled tasks. This
 * looks at the bean definitions. The context isn't refreshed, because that needs the portal's
 * database.
 */
public class ScheduledTasksOfToolsTest {

    @Test
    public void aToolDoesNotRunTheTasksOfThePortal() {
        final GenericApplicationContext portal = new GenericApplicationContext();
        new XmlBeanDefinitionReader(portal).loadBeanDefinitions("/properties/contexts/*.xml");
        assertEquals(1, scheduledTasks(portal), "The tasks of schedulerContext.xml");

        final GenericApplicationContext tool =
                PortalApplicationContextLocator.createContextOfTool("/properties/contexts/*.xml");

        assertTrue(tool.containsBeanDefinition("userImporterExporter"));
        assertEquals(0, scheduledTasks(tool));
    }

    private static int scheduledTasks(GenericApplicationContext context) {
        return context.getDefaultListableBeanFactory()
                .getBeanNamesForType(ScheduledTaskRegistrar.class, true, false)
                .length;
    }
}
