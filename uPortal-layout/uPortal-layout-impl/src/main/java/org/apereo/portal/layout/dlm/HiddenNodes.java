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
package org.apereo.portal.layout.dlm;

import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The nodes of fragments that a user has changes to and doesn't see now, because the fragment
 * doesn't apply to the user or because of a missing permission. The user's changes to them stay in
 * the plf for as long as the node is in its fragment.
 *
 * @since 6.0
 */
@NullMarked
final class HiddenNodes {

    private HiddenNodes() {}

    /** The ids of the fragments' nodes that the plf has changes to and the ilf doesn't have. */
    static Set<String> getNotShown(Document plf, Document ilf) {
        final Set<String> ids = new HashSet<>();
        collectIds(plf.getDocumentElement(), ids);
        ids.removeIf(id -> ilf.getElementById(id) != null);
        return ids;
    }

    private static void collectIds(Element element, Set<String> ids) {
        final String id = getFragmentNodeId(element);
        if (!id.isEmpty()) {
            ids.add(id);
        }
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element) {
                collectIds((Element) child, ids);
            }
        }
    }

    /** The node that the element of the plf is a change to, or an empty string. */
    private static String getFragmentNodeId(Element element) {
        final String id;
        switch (element.getNodeName()) {
            case Constants.ELM_POSITION:
            case Constants.ELM_DELETE:
                id = element.getAttribute(Constants.ATT_NAME);
                break;
            case Constants.ELM_PARM_EDIT:
                id = element.getAttribute(Constants.ATT_TARGET);
                break;
            default:
                id = element.getAttribute(Constants.ATT_ID);
        }
        return id.startsWith(Constants.FRAGMENT_ID_USER_PREFIX) ? id : "";
    }

    /**
     * Removes the changes to nodes that are gone for good, as the merge does. What a folder that is
     * gone holds for other nodes of fragments takes the place of the folder.
     */
    static void removeChanges(Element parent, Set<String> gone) {
        Node child = parent.getFirstChild();
        while (child != null) {
            Node next = child.getNextSibling();
            if (child instanceof Element) {
                final Element element = (Element) child;
                if (gone.contains(getFragmentNodeId(element))) {
                    next = replaceWithOtherNodes(element, next);
                } else if (element.hasChildNodes()) {
                    removeChanges(element, gone);
                    // A set of positions, deletes or parameters, or a folder without changes
                    if (!element.hasChildNodes()
                            && element.getNodeName().startsWith(Constants.NS)) {
                        parent.removeChild(element);
                    }
                }
            }
            child = next;
        }
    }

    /** Returns the first node that took the place of the folder, or else the next one after it. */
    private static @Nullable Node replaceWithOtherNodes(Element gone, @Nullable Node next) {
        final Node parent = gone.getParentNode();
        Node first = next;
        Node child = gone.getLastChild();
        while (child != null) {
            final Node previous = child.getPreviousSibling();
            if (child instanceof Element
                    && !child.getNodeName().startsWith(Constants.NS)
                    && !getFragmentNodeId((Element) child).isEmpty()) {
                parent.insertBefore(child, first);
                first = child;
            }
            child = previous;
        }
        parent.removeChild(gone);
        return first;
    }
}
