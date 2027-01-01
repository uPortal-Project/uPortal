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
package org.apereo.portal.io.xml.portlet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Converts the portlet definitions in the portal's database that belong to portlets replaced by web
 * components, with the rules of {@link WebComponentConversion}. It is for a database that the copy
 * tool didn't copy. Only the definition, its parameters and the Web Component portlet type change.
 *
 * <p>uPortal-start's {@code dataConvertPortlets} task calls it by its bean name.
 */
@Component("storedPortletDefinitionConverter")
public class StoredPortletDefinitionConverter {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final IPortletDefinitionDao portletDefinitionDao;
    private final IPortletTypeRegistry portletTypeRegistry;

    // For the proxy that adds the transaction
    protected StoredPortletDefinitionConverter() {
        this(null, null);
    }

    @Autowired
    public StoredPortletDefinitionConverter(
            IPortletDefinitionDao portletDefinitionDao, IPortletTypeRegistry portletTypeRegistry) {
        this.portletDefinitionDao = portletDefinitionDao;
        this.portletTypeRegistry = portletTypeRegistry;
    }

    /**
     * Converts every such definition in one transaction, and logs each setting that a component
     * can't honor.
     *
     * @return the fnames of the converted definitions
     */
    @Transactional
    public List<String> convertAll() {
        final List<String> converted = new ArrayList<>();
        for (IPortletDefinition definition : portletDefinitionDao.getPortletDefinitions()) {
            if (convert(definition)) {
                converted.add(definition.getFName());
            }
        }
        logger.info("Converted {} portlet definitions: {}", converted.size(), converted);
        return converted;
    }

    private boolean convert(IPortletDefinition definition) {
        if (!definition.getPortletDescriptorKey().isFrameworkPortlet()) {
            return false;
        }
        final Map<String, String> parameters = new HashMap<>();
        for (IPortletDefinitionParameter parameter : definition.getParameters()) {
            parameters.put(parameter.getName(), parameter.getValue());
        }
        final Map<String, List<String>> preferences = new HashMap<>();
        for (IPortletPreference preference : definition.getPortletPreferences()) {
            final String[] values = preference.getValues();
            preferences.put(
                    preference.getName(), values == null ? List.of() : Arrays.asList(values));
        }
        final String oldPortlet = definition.getPortletDescriptorKey().getPortletName();
        final Optional<WebComponentConversion> found =
                WebComponentConversion.of(oldPortlet, parameters, preferences);
        if (!found.isPresent()) {
            return false;
        }

        final WebComponentConversion conversion = found.get();
        definition.setType(webComponentType());
        definition.getPortletDescriptorKey().setPortletName(WebComponentConversion.PORTLET_NAME);
        conversion.getRemovedParameters().forEach(definition::removeParameter);
        conversion.getAddedParameters().forEach(definition::addParameter);
        portletDefinitionDao.savePortletDefinition(definition);
        logger.info(
                "Portlet {} named the {} portlet; it now shows the web component {}",
                definition.getFName(),
                oldPortlet,
                conversion.getTagName());
        for (String setting : conversion.getUnsupported()) {
            logger.warn(
                    "Portlet {} was converted to the web component {}, which can't honor this"
                            + " setting: {}",
                    definition.getFName(),
                    conversion.getTagName(),
                    setting);
        }
        return true;
    }

    private IPortletType webComponentType() {
        final IPortletType existing =
                portletTypeRegistry.getPortletType(WebComponentConversion.TYPE_NAME);
        if (existing != null) {
            return existing;
        }
        final IPortletType type =
                portletTypeRegistry.createPortletType(
                        WebComponentConversion.TYPE_NAME, WebComponentConversion.TYPE_URI);
        type.setDescription(WebComponentConversion.TYPE_DESCRIPTION);
        return portletTypeRegistry.savePortletType(type);
    }
}
