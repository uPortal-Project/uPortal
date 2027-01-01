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

import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.PortalException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Performs merging of PLF into ILF for DLM.
 *
 * @since 2.5
 */
public class PLFIntegrator {

    private static Logger LOG = LoggerFactory.getLogger(PLFIntegrator.class);

    public static void mergePLFintoILF(Document plf, Document ilf, IntegrationResult result)
            throws PortalException {
        // we want to use the root folders located as the single child of
        // the layout elements which are the document elements.
        Element plfLayout = plf.getDocumentElement();
        Element plfRoot = (Element) plfLayout.getFirstChild();
        Element ilfLayout = ilf.getDocumentElement();
        Element ilfRoot = (Element) ilfLayout.getFirstChild();

        // A deleted folder can hold nodes that the user moved to another folder before. They wait
        // here until the position set of that folder places them.
        Element movedNodes = ilf.createElement("movedNodes");
        ilfLayout.appendChild(movedNodes);

        DeleteManager.applyAndUpdateDeleteSet(plf, ilf, movedNodes, result);
        ParameterEditManager.applyAndUpdateParmEditSet(plf, ilf, result);

        if (null == plfRoot) {
            throw new RuntimeException(
                    "The PLF layout root element is missing, so it appears "
                            + "that the database has been corrupted.");
        }

        NodeInfoTracker tracker = new NodeInfoTracker();
        MovedFolders movedFolders = new MovedFolders(movedNodes);
        applyChildChanges(plfRoot, ilfRoot, result, tracker, movedFolders);
        mergeMovedFolders(ilfRoot, result, tracker, movedFolders);
    }

    /**
     * Merges the user's changes to the folders that waited in the "movedNodes" element. This comes
     * after the position sets had their say, because the changes to a folder can take other nodes
     * into it. If the folder isn't placed, those have to stay where they are.
     */
    private static void mergeMovedFolders(
            Element ilfRoot,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {
        // a merged folder can place another one that waits
        List<Element> placed = movedFolders.takePlaced(ilfRoot.getOwnerDocument());
        while (!placed.isEmpty()) {
            for (Element plfFolder : placed) {
                mergeMovedFolder(plfFolder, ilfRoot, result, tracker, movedFolders);
            }
            placed = movedFolders.takePlaced(ilfRoot.getOwnerDocument());
        }

        // What no position set placed goes with the deleted folder
        movedFolders.nodes.getParentNode().removeChild(movedFolders.nodes);
        for (Element plfFolder : movedFolders.changes) {
            mergeMovedFolder(plfFolder, ilfRoot, result, tracker, movedFolders);
        }
    }

    private static void mergeMovedFolder(
            Element plfFolder,
            Element ilfRoot,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {
        String id = plfFolder.getAttribute(Constants.ATT_ID);
        // it may have gone from the plf together with a folder that the user can't add anymore
        if (plfFolder.getOwnerDocument().getElementById(id) != plfFolder) return;
        Element plfParent = (Element) plfFolder.getParentNode();
        mergeFolder(plfFolder, plfParent, ilfRoot, result, tracker, movedFolders);
    }

    /** The folders that wait for a position set, and the plf's folders with changes to them. */
    private static class MovedFolders {
        private final Element nodes;
        private final List<Element> changes = new ArrayList<>();

        MovedFolders(Element nodes) {
            this.nodes = nodes;
        }

        boolean isWaiting(Element ilfNode) {
            Node node = ilfNode;
            while (node != null && node != nodes) node = node.getParentNode();
            return node != null;
        }

        /** Takes the changes to folders that a position set has placed by now. */
        List<Element> takePlaced(Document ilf) {
            List<Element> placed = new ArrayList<>();
            for (Element change : changes) {
                if (!isWaiting(ilf.getElementById(change.getAttribute(Constants.ATT_ID)))) {
                    placed.add(change);
                }
            }
            changes.removeAll(placed);
            return placed;
        }
    }

    private static void applyChildChanges(
            Element plfParent,
            Element ilfParent,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {

        Element positions = null;
        Element node = (Element) plfParent.getFirstChild();

        while (node != null) {
            Element nextNode = (Element) node.getNextSibling();

            if (node.getNodeName().equals("folder"))
                mergeFolder(node, plfParent, ilfParent, result, tracker, movedFolders);
            else if (node.getNodeName().equals(Constants.ELM_POSITION_SET)) positions = node;
            else if (node.getNodeName().equals("channel"))
                mergeChannel(node, plfParent, ilfParent, result, tracker, movedFolders);
            node = nextNode;
        }

        if (positions != null) {
            IntegrationResult posResult = new IntegrationResult();
            if (LOG.isInfoEnabled()) LOG.info("applying positions");
            PositionManager.applyPositions(ilfParent, positions, posResult, tracker);
            if (!posResult.isChangedILF()) {
                if (LOG.isInfoEnabled()) LOG.info("removing positionSet");
                plfParent.removeChild(positions);
                result.setChangedPLF(true);
            } else {
                result.setChangedILF(true);
                if (posResult.isChangedPLF()) result.setChangedPLF(true);
            }
        }
    }

    private static void mergeChannel(
            Element plfChild,
            Element plfParent,
            Element ilfParent,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {

        String id = plfChild.getAttribute(Constants.ATT_ID);

        if (id.startsWith(Constants.FRAGMENT_ID_USER_PREFIX)) {
            // incorporated channel - if a copy of an inc'd channel is in the
            // plf it is because either it has attribute edits. It does not
            // imply movement.
            // That is accomplished by the position set. So see if it still
            // exists in the ilf for applying changes

            Document ilf = ilfParent.getOwnerDocument();
            Element original = ilf.getElementById(id);

            if (original == null) {
                // not there anymore, discard from plf
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
                return;
            }

            // found it, apply changes and see if they had any affect
            boolean attributeChanged = false;
            IntegrationResult childChanges = new IntegrationResult();

            attributeChanged = EditManager.applyEditSet(plfChild, original);
            applyChildChanges(plfChild, original, childChanges, tracker, movedFolders);

            if (attributeChanged == false && !childChanges.isChangedILF()) {
                // no changes were used so remove this guy from plf.
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
            } else result.setChangedILF(true);
            // need to pass on up whether PLF changed in called methods
            if (childChanges.isChangedPLF()) result.setChangedPLF(true);
        } else // plf channel
        {
            if (LOG.isInfoEnabled()) LOG.info("merging into ilf channel " + id);

            if (ilfParent.getAttribute(Constants.ATT_ADD_CHILD_ALLOWED).equals("false")) {
                if (LOG.isInfoEnabled())
                    LOG.info("removing from plf disallowed add of channel " + id);
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
            } else {
                appendChild(plfChild, ilfParent, true);
                result.setChangedILF(true);
            }
        }
    }

    private static void mergeFolder(
            Element plfChild,
            Element plfParent,
            Element ilfParent,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {

        String id = plfChild.getAttribute(Constants.ATT_ID);

        if (id.startsWith(Constants.FRAGMENT_ID_USER_PREFIX)) {
            // incorporated folder - if a copy of an inc'd folder is in the
            // plf it is because either it has attribute edits or there are
            // nested child changes to be applied. It does not imply movement.
            // That is accomplished by the position set. So see if it still
            // exists in the ilf for applying changes

            Document ilf = ilfParent.getOwnerDocument();
            Element original = ilf.getElementById(id);

            if (original == null) {
                // not there anymore, discard from plf
                keepMovedNodes(plfChild, plfParent, ilfParent, result, tracker, movedFolders);
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
                return;
            }

            if (movedFolders.isWaiting(original)) {
                movedFolders.changes.add(plfChild);
                // so that the plf's parent stays until then
                result.setChangedILF(true);
                return;
            }

            // found it, apply changes and see if they had any affect
            boolean attributeChanged = false;
            IntegrationResult childChanges = new IntegrationResult();

            attributeChanged = EditManager.applyEditSet(plfChild, original);
            applyChildChanges(plfChild, original, childChanges, tracker, movedFolders);

            if (attributeChanged == false && !childChanges.isChangedILF()) {
                // no changes were used so remove this guy from plf.
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
            } else result.setChangedILF(true);
            // need to pass on up whether PLF changed in called methods
            if (childChanges.isChangedPLF()) result.setChangedPLF(true);
        } else {
            // plf folder - the real node. What is being portrayed in this
            // case is a plf node that is supposed to be added into the ilf
            // parent

            if (ilfParent.getAttribute(Constants.ATT_ADD_CHILD_ALLOWED).equals("false")) {
                // nope, delete directive from plf
                if (LOG.isInfoEnabled()) LOG.info("removing folder from plf " + id);
                plfParent.removeChild(plfChild);
                result.setChangedPLF(true);
                return;
            }
            Element ilfChild = appendChild(plfChild, ilfParent, false);
            result.setChangedILF(true);

            IntegrationResult childChanges = new IntegrationResult();
            applyChildChanges(plfChild, ilfChild, childChanges, tracker, movedFolders);

            if (childChanges.isChangedPLF()) result.setChangedPLF(true);
        }
    }

    /**
     * Merges what a folder that isn't there anymore holds for nodes that are still in the ilf, and
     * puts it in the place of the folder. Those nodes left the folder before it went, moved by the
     * user or by the fragment's owner. Everything else goes with the folder.
     */
    private static void keepMovedNodes(
            Element plfFolder,
            Element plfParent,
            Element ilfParent,
            IntegrationResult result,
            NodeInfoTracker tracker,
            MovedFolders movedFolders)
            throws PortalException {
        Element node = (Element) plfFolder.getFirstChild();
        while (node != null) {
            Element nextNode = (Element) node.getNextSibling();
            boolean incorporated =
                    node.getAttribute(Constants.ATT_ID)
                            .startsWith(Constants.FRAGMENT_ID_USER_PREFIX);

            if (incorporated && node.getNodeName().equals("folder"))
                mergeFolder(node, plfFolder, ilfParent, result, tracker, movedFolders);
            else if (incorporated && node.getNodeName().equals("channel"))
                mergeChannel(node, plfFolder, ilfParent, result, tracker, movedFolders);
            else plfFolder.removeChild(node);
            node = nextNode;
        }
        while (plfFolder.hasChildNodes()) {
            plfParent.insertBefore(plfFolder.getFirstChild(), plfFolder);
        }
    }

    /** This method copies a plf node and any of its children into the passed in compViewParent. */
    static Element appendChild(Element plfChild, Element parent, boolean copyChildren) {
        Document document = parent.getOwnerDocument();
        Element copy = (Element) document.importNode(plfChild, false);
        parent.appendChild(copy);

        // set the identifier for the doc if warranted
        String id = copy.getAttribute(Constants.ATT_ID);
        if (id != null && !id.equals("")) copy.setIdAttribute(Constants.ATT_ID, true);

        if (copyChildren) {
            NodeList children = plfChild.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (children.item(i) instanceof Element)
                    appendChild((Element) children.item(i), copy, true);
            }
        }
        return copy;
    }
}
