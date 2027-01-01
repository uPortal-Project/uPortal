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
package org.apereo.portal.adminpages.toggleresourcesaggregation;

import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.web.skin.ResourcesAggregationHelper;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Switches the skin between one aggregated file per type and its single files. The setting is the
 * whole portal's and lasts until Tomcat restarts.
 */
@AdminPage("toggle-resources-aggregation")
public class ToggleResourcesAggregationController {

    private final ResourcesAggregationHelper resourcesAggregationHelper;

    public ToggleResourcesAggregationController(
            ResourcesAggregationHelper resourcesAggregationHelper) {
        this.resourcesAggregationHelper = resourcesAggregationHelper;
    }

    @GetMapping
    public String show(Model model) {
        model.addAttribute("enabled", resourcesAggregationHelper.isAggregationEnabled());
        return "toggle-resources-aggregation/show";
    }

    @PostMapping
    public String update(
            @RequestParam boolean enabled,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        resourcesAggregationHelper.setAggregationEnabled(enabled);
        Notice.success(redirectAttributes, "admin.toggle-resources-aggregation.saved");
        return "redirect:" + page.getPath();
    }
}
