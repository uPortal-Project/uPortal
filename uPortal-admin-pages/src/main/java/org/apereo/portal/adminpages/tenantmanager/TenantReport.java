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
package org.apereo.portal.adminpages.tenantmanager;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.tenants.TenantOperationResponse;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/**
 * What each step of a change did. It waits in the session for the page that follows the form post.
 */
public final class TenantReport implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String operation;
    private final boolean imported;
    private final ArrayList<Step> steps = new ArrayList<>();

    /**
     * @param operation the message key of what was done
     * @param importing whether groups were imported, which the portal takes some time to notice
     */
    TenantReport(String operation, boolean importing, List<TenantOperationResponse> responses) {
        this.operation = operation;
        for (final TenantOperationResponse response : responses) {
            steps.add(new Step(response));
        }
        this.imported =
                importing
                        && responses.stream()
                                .noneMatch(
                                        response ->
                                                response.getResult()
                                                        == TenantOperationResponse.Result.ABORT);
    }

    public String getOperation() {
        return operation;
    }

    /** Whether groups were imported and no step aborted. */
    public boolean isImported() {
        return imported;
    }

    public List<Step> getSteps() {
        return List.copyOf(steps);
    }

    /** One step, such as the import of the template data. */
    public static final class Step implements Serializable {

        private static final long serialVersionUID = 1L;

        private final String name;
        private final String result;
        private final ArrayList<Message> messages = new ArrayList<>();

        private Step(TenantOperationResponse response) {
            name = response.getTenantOperationsListener().getName();
            result = response.getResult().name();
            for (final String message : response.getMessages()) {
                messages.add(new Message(message));
            }
        }

        public String getName() {
            return name;
        }

        /** The name of the {@link TenantOperationResponse.Result}. */
        public String getResult() {
            return result;
        }

        public List<Message> getMessages() {
            return List.copyOf(messages);
        }
    }

    /**
     * A text and the list below it, if any. The steps write their lists as HTML, with values in it
     * that aren't escaped. Only the texts are kept, and the template escapes them.
     */
    public static final class Message implements Serializable {

        private static final long serialVersionUID = 1L;

        private final String text;
        private final ArrayList<String> items;

        private Message(String html) {
            final Element body = Jsoup.parseBodyFragment(html).body();
            items = new ArrayList<>(body.select("li").eachText());
            body.select("ul, ol").remove();
            text = body.text();
        }

        public String getText() {
            return text;
        }

        public List<String> getItems() {
            return List.copyOf(items);
        }
    }
}
