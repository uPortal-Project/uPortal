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
package org.apereo.portal.adminpages.portletadministration;

import java.util.List;

/** What the user searches the list of portlets for, as it is in the URL. */
public class PortletQuery {

    /** The numbers of portlets that a page of the list can have. */
    static final List<Integer> SIZES = List.of(5, 10, 20, 50);

    private static final int DEFAULT_SIZE = 10;

    private String q = "";
    private String state = "";
    private List<String> category = List.of();
    private String sort = "name";
    private boolean descending;
    private String page = "1";
    private String size = Integer.toString(DEFAULT_SIZE);

    /** Words that the name, the type or the state of a portlet has to have. */
    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    /** The name of a lifecycle state, or an empty text for all. */
    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    /** The keys of categories. A portlet has to be in one of them. */
    public List<String> getCategory() {
        return category;
    }

    public void setCategory(List<String> category) {
        this.category = category;
    }

    /** {@code name}, {@code type} or {@code state}. */
    public String getSort() {
        return sort;
    }

    public void setSort(String sort) {
        this.sort = sort;
    }

    public boolean isDescending() {
        return descending;
    }

    public void setDescending(String descending) {
        this.descending = Boolean.parseBoolean(descending);
    }

    /** The page as the URL has it. {@link PortletList} finds the one to show. */
    public String getPage() {
        return page;
    }

    public void setPage(String page) {
        this.page = page;
    }

    public int getSize() {
        return SIZES.stream()
                .filter(allowed -> allowed.toString().equals(size))
                .findFirst()
                .orElse(DEFAULT_SIZE);
    }

    public void setSize(String size) {
        this.size = size;
    }
}
