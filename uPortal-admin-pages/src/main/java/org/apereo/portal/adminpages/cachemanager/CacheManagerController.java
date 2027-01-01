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
package org.apereo.portal.adminpages.cachemanager;

import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.utils.cache.CacheDetails;
import org.apereo.portal.utils.cache.CacheManagementHelper;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Lists the portal's caches with their use, shows the statistics of one, and empties one or all
 * after a question. It reaches the caches only through {@link CacheManagementHelper}, so it doesn't
 * depend on the cache provider.
 */
@AdminPage("cache-manager")
public class CacheManagerController {

    private final CacheManagementHelper cacheManagementHelper;

    public CacheManagerController(CacheManagementHelper cacheManagementHelper) {
        this.cacheManagementHelper = cacheManagementHelper;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("caches", cacheManagementHelper.getAllCacheStatistics());
        return "cache-manager/list";
    }

    @GetMapping("/statistics")
    public String showStatistics(@RequestParam String cache, Model model) {
        model.addAttribute("cache", cache);
        model.addAttribute("statistics", requireCache(cache));
        return "cache-manager/statistics";
    }

    @GetMapping("/empty")
    public String askToEmpty(@RequestParam String cache, Model model) {
        requireCache(cache);
        model.addAttribute("cache", cache);
        return "cache-manager/empty";
    }

    @PostMapping("/empty")
    public String empty(
            @RequestParam String cache,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        requireCache(cache);
        cacheManagementHelper.clearCache(cache);
        Notice.success(redirectAttributes, "admin.cache-manager.emptied", cache);
        return "redirect:" + page.getPath();
    }

    @GetMapping("/empty-all")
    public String askToEmptyAll() {
        return "cache-manager/empty-all";
    }

    @PostMapping("/empty-all")
    public String emptyAll(AdminPageFrame page, RedirectAttributes redirectAttributes) {
        cacheManagementHelper.clearAllCaches();
        Notice.success(redirectAttributes, "admin.cache-manager.emptied-all");
        return "redirect:" + page.getPath();
    }

    private CacheDetails requireCache(String name) {
        final CacheDetails details = cacheManagementHelper.getCacheStatistics(name);
        if (details == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return details;
    }
}
