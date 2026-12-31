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

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/** A form with a property that has the name of something in the page's URL. */
public class AdminPageFormTest {

    public static class PortletForm {
        private String fname = "stored";

        public String getFname() {
            return fname;
        }

        public void setFname(String fname) {
            this.fname = fname;
        }
    }

    @AdminPage("demo-page")
    public static class FormController {
        @PostMapping("/step")
        public ResponseEntity<String> save(@ModelAttribute PortletForm form) {
            return ResponseEntity.ok(form.getFname());
        }
    }

    @Test
    public void keepsTheFnameOfAFormThatDoesNotSendIt() throws Exception {
        final AdminPagesMvc mvc =
                new AdminPagesMvc("demo-page").withController(FormController.class);

        mvc.performWithCsrf(ADMIN, post("/uPortal/admin/demo-page/step"))
                .andExpect(content().string("stored"));
        mvc.performWithCsrf(ADMIN, post("/uPortal/admin/demo-page/step").param("fname", "sent"))
                .andExpect(content().string("sent"));
    }
}
