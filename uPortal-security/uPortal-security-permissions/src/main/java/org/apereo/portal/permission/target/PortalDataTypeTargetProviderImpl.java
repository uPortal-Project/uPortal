/**
 * Licensed to Jasig under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Jasig
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.permission.target;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Locale;
import org.apereo.portal.io.xml.IPortalDataHandlerService;
import org.apereo.portal.io.xml.IPortalDataType;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The types of data that can be exported, as targets of the import, export and delete permissions.
 * It asks for the types each time. While the portal starts, this provider may be created before the
 * data handler has its importers and exporters, and the list is empty until then.
 */
public class PortalDataTypeTargetProviderImpl implements IPermissionTargetProvider {

    @Autowired private IPortalDataHandlerService portalDataHandlerService;

    @Override
    public IPermissionTarget getTarget(String key) {
        for (IPortalDataType type : portalDataHandlerService.getExportPortalDataTypes()) {
            if (type.getTypeId().equals(key)) {
                return toTarget(type);
            }
        }
        return null;
    }

    @Override
    public Collection<IPermissionTarget> searchTargets(String term) {
        final String lowerCaseTerm = term.toLowerCase(Locale.ROOT);
        final Collection<IPermissionTarget> matching = new ArrayList<>();
        for (IPortalDataType type : portalDataHandlerService.getExportPortalDataTypes()) {
            if (type.getTypeId().toLowerCase(Locale.ROOT).contains(lowerCaseTerm)) {
                matching.add(toTarget(type));
            }
        }
        return matching;
    }

    /** The type's id is both the key and the name. */
    private static IPermissionTarget toTarget(IPortalDataType type) {
        final String typeId = type.getTypeId();
        return new PermissionTargetImpl(typeId, typeId, IPermissionTarget.TargetType.DATA_TYPE);
    }
}
