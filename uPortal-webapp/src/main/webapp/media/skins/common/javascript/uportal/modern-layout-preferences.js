/*
 * Modern replacement for Fluid-based LayoutPreferences component
 * Replaces up-layout-preferences.js with vanilla JavaScript implementation
 */
'use strict';

/**
 * Use the theme's messages, which are in the user's language, for every failed layout change.
 */
function usePersistenceMessages({persistenceError, persistenceErrorClose}) {
    const {messages} = window.ModernLayoutPreferencesPersistence;
    if (persistenceError) {
        messages.error = persistenceError;
    }
    if (persistenceErrorClose) {
        messages.close = persistenceErrorClose;
    }
}

class LayoutPreferences {
    constructor(container, options = {}) {
        this.container =
            typeof container === 'string'
                ? document.querySelector(container)
                : container;
        this.options = {
            tabContext: 'header',
            numberOfPortlets: 0,
            portalContext: '/uPortal',
            layoutPersistenceUrl: '/uPortal/api/layout',
            channelRegistryUrl: '/uPortal/api/portletList',
            mediaPath: null,
            currentSkin: null,
            gallerySelector: '.up-gallery',
            columnWidthClassPattern: /col-md-/,
            messages: {
                confirmRemoveTab: 'Are you sure you want to remove this tab?',
                confirmRemovePortlet:
                    'Are you sure you want to remove this portlet?',
                movePortletError: 'Error moving portlet. Reload page?',
                addTabLabel: 'Add Tab',
            },
            ...options,
        };

        this.components = {};
        this.init();
    }

    init() {
        // Initialize persistence and URL provider
        usePersistenceMessages(this.options.messages);
        this.persistence = new LayoutPreferencesPersistence(this.container, {
            saveLayoutUrl: this.options.layoutPersistenceUrl,
        });

        this.urlProvider = new UrlProvider(this.container, {
            portalContext: this.options.portalContext,
        });

        // Initialize components
        this.initializeGallery();
        this.initializeTabManager();
        this.initializePortletReorderer();
        this.initializePortletDeletion();
    }

    initializeGallery() {
        if (
            this.options.gallerySelector &&
            document.querySelector(this.options.gallerySelector)
        ) {
            this.components.gallery = new window.up.PortalGallery(
                this.options.gallerySelector,
                {
                    isOpen: false,
                    portalContext: this.options.portalContext,
                    layoutPersistenceUrl: this.options.layoutPersistenceUrl,
                    channelRegistryUrl: this.options.channelRegistryUrl,
                    messages: this.options.messages,
                }
            );
            // Store global reference for PortletBrowser access
            window.up.gallery = this.components.gallery;
        }
    }

    initializeTabManager() {
        const tabNavigation = document.querySelector('#portalNavigation');
        if (tabNavigation) {
            this.components.tabManager = new TabManager('#portalNavigation', {
                onTabEdit: (newValue) => {
                    this.persistence.update(
                        {
                            action: 'renameTab',
                            tabId: this.getActiveTabId(),
                            tabName: newValue,
                        },
                        () => {
                            // Success callback - stay on current page, no navigation needed
                        },
                        (error) => {
                            // Error callback - handle failure
                            console.error('Tab rename failed:', error);
                        }
                    );
                },
                onTabRemove: async (tabContainer) => {
                    if (
                        !(await window.up.confirm(
                            this.options.messages.confirmRemoveTab
                        ))
                    ) {
                        return false;
                    }

                    const id = window.up.defaultNodeIdExtractor(tabContainer);
                    this.persistence.update(
                        {
                            action: 'removeElement',
                            elementID: id,
                        },
                        () => {
                            window.location =
                                this.urlProvider.getPortalHomeUrl();
                        }
                    );
                },
                onTabAdd: (tabLabel, columns, tabGroup) => {
                    this.persistence.update(
                        {
                            action: 'addTab',
                            tabName: tabLabel,
                            widths: columns,
                            tabGroup: tabGroup,
                        },
                        (data) => {
                            const tabUrl = this.urlProvider.getTabUrl(
                                data.tabId
                            );
                            window.location = tabUrl;
                        }
                    );
                },
                onTabMove: (sourceId, method, elementId, tabPosition) => {
                    this.persistence.update({
                        action: 'moveTab',
                        sourceID: sourceId,
                        method: method,
                        elementID: elementId,
                        tabPosition: tabPosition,
                    });
                },
                tabContext: this.options.tabContext,
                numberOfPortlets: this.options.numberOfPortlets,
                addTabLabel: this.options.messages.addTabLabel,
            });
        }
    }

    initializePortletReorderer() {
        // Check if chrome toolbars exist on the layout
        if (document.querySelectorAll('[id*=toolbar_]').length > 0) {
            this.components.portletReorderer = new PortletReorderer(
                '#portalPageBodyColumns',
                {
                    selectors: {
                        columns: '.portal-page-column-inner',
                        modules: '.up-portlet-wrapper',
                        lockedModules: '.locked:not(.up-fragment-admin)',
                        dropWarning: '#portalDropWarning',
                        grabHandle: '[id*=toolbar_] .grab-handle',
                    },
                    onAfterMove: (movedNode) => {
                        let method = 'insertBefore';
                        let target = null;

                        const nextPortlets =
                            movedNode.parentNode.querySelectorAll(
                                '[id^=portlet_]'
                            );
                        const movedIndex =
                            Array.from(nextPortlets).indexOf(movedNode);

                        if (movedIndex < nextPortlets.length - 1) {
                            target = nextPortlets[movedIndex + 1];
                        } else if (movedIndex > 0) {
                            target = nextPortlets[movedIndex - 1];
                            method = 'appendAfter';
                        } else {
                            target = movedNode.parentNode;
                        }

                        const options = {
                            action: 'movePortlet',
                            method: method,
                            elementID: window.up.defaultNodeIdExtractor(target),
                            sourceID:
                                window.up.defaultNodeIdExtractor(movedNode),
                        };

                        // Handle the persistence result properly with async callbacks
                        const persistence =
                            new window.ModernLayoutPreferencesPersistence(
                                document.body,
                                {
                                    saveLayoutUrl:
                                        this.options.layoutPersistenceUrl,
                                    // The dialog below tells the user
                                    showErrors: false,
                                }
                            );

                        persistence
                            .update(options, () => {
                                // Success - operation completed successfully
                            })
                            .catch(async (error) => {
                                // Error - show error dialog and offer reload
                                console.error('Move failed:', error);
                                if (error.reloading) return;
                                if (
                                    await window.up.confirm(
                                        this.options.messages.movePortletError
                                    )
                                ) {
                                    location.reload();
                                }
                            });

                        // Revert the Move Portlet menu item and hide the grab handle
                        const moveOptionsItem = movedNode.querySelector(
                            '.up-portlet-control.move'
                        );
                        if (moveOptionsItem) {
                            moveOptionsItem.textContent =
                                moveOptionsItem.dataset.moveText;
                        }
                        const grabHandle = movedNode.querySelector(
                            '.up-portlet-titlebar .grab-handle'
                        );
                        if (grabHandle) {
                            grabHandle.classList.add('hidden');
                        }
                    },
                }
            );

            // Store drag manager reference for external access
            this.dragManager = this.components.portletReorderer;
        }
    }

    initializePortletDeletion() {
        // Portlet deletion
        document.addEventListener('click', async (event_) => {
            if (event_.target.matches('a[id*=removePortlet_]')) {
                event_.preventDefault();

                const id = window.up.defaultNodeIdExtractor(event_.target);
                if (
                    !(await window.up.confirm(
                        this.options.messages.confirmRemovePortlet
                    ))
                ) {
                    return false;
                }

                const portletElement = document.querySelector(`#portlet_${id}`);
                const subnavElement = document.querySelector(
                    `#portalSubnavLink_${id}`
                );

                if (portletElement) portletElement.remove();
                if (subnavElement) subnavElement.remove();

                this.persistence.update({
                    action: 'removeElement',
                    elementID: id,
                });

                return false;
            }
        });
    }

    getActiveTabId() {
        const activeTab = document.querySelector(
            '#portalNavigationList li.active'
        );
        return activeTab ? window.up.defaultNodeIdExtractor(activeTab) : null;
    }

    showMessage(message, type, callback) {
        const messageDiv = document.querySelector('#portalPageBodyMessage');
        if (message && type && messageDiv) {
            const delay = type === 'error' ? 5000 : 2000;
            messageDiv.innerHTML = `<p>${message}</p>`;
            messageDiv.className = type;
            messageDiv.style.display = 'block';

            setTimeout(() => {
                messageDiv.style.opacity = '0';
                setTimeout(() => {
                    messageDiv.style.display = 'none';
                    messageDiv.style.opacity = '1';
                    if (callback) callback();
                }, 400);
            }, delay);
        } else if (callback) {
            callback();
        }
    }
}

class FocusedLayoutPreferences {
    constructor(container, options = {}) {
        this.container =
            typeof container === 'string'
                ? document.querySelector(container)
                : container;
        this.options = {
            portalContext: '/uPortal',
            layoutPersistenceUrl: '/uPortal/api/layout',
            messages: {},
            ...options,
        };

        this.init();
    }

    init() {
        usePersistenceMessages(this.options.messages);
        this.persistence = new LayoutPreferencesPersistence(this.container, {
            saveLayoutUrl: this.options.layoutPersistenceUrl,
        });

        this.urlProvider = new UrlProvider(this.container, {
            portalContext: this.options.portalContext,
        });

        this.initializeFocusedContentDialog();
    }

    initializeFocusedContentDialog() {
        const dialogLink = document.querySelector('#focusedContentDialogLink');
        const dialog = document.querySelector('.focused-content-dialog');
        const form = dialog?.querySelector('form');
        if (!dialogLink || !form) return;

        dialogLink.addEventListener('click', (event) => {
            event.preventDefault();
            window.up.jQuery(dialog).dialog({width: 500, modal: true});
        });

        // The browser asks for a tab if the user chose none
        for (const tab of form.querySelectorAll('[name=targetTab]')) {
            tab.required = true;
        }

        form.addEventListener('submit', async (event) => {
            event.preventDefault();

            const tabId = form.querySelector('[name=targetTab]:checked')?.value;
            // The user has no tab that takes portlets, and the dialog says so
            if (!tabId) return;

            try {
                await this.persistence.update({
                    action: 'addPortlet',
                    channelID: form.portletId.value,
                    elementID: tabId,
                });
            } catch {
                // The user has seen the message by now
                return;
            }
            window.location = this.urlProvider.getTabUrl(tabId);
        });
    }
}

// Placeholder classes for dependencies that need to be modernized separately
class LayoutPreferencesPersistence {
    constructor(container, options = {}) {
        try {
            const modern = new window.ModernLayoutPreferencesPersistence(
                container,
                options
            );
            Object.setPrototypeOf(this, Object.getPrototypeOf(modern));
            Object.assign(this, modern);
        } catch (error) {
            console.error(
                'Error during LayoutPreferencesPersistence initialization:',
                error
            );
            throw error;
        }
    }
}

class UrlProvider {
    constructor(container, options = {}) {
        return new window.ModernUrlProvider(container, options);
    }
}

class TabManager {
    constructor(selector, options = {}) {
        // Use ModernTabManager instead of old Fluid implementation
        return new window.ModernTabManager(selector, options);
    }
}

class PortletReorderer {
    constructor(selector, options = {}) {
        this.container =
            typeof selector === 'string'
                ? document.querySelector(selector)
                : selector;
        this.options = {
            onAfterMove: null,
            pseudoDropTargetLabel: 'Drop Here',
            ...options,
            selectors: {
                columns: '.portal-page-column-inner',
                modules: '.up-portlet-wrapper',
                grabHandle: '[id*=toolbar_] .grab-handle',
                portlet: '[id*=portlet_]',
                pseudoDropTarget: '.layout-draggable-drop-target',
                ...options.selectors,
            },
        };
        this.dropTargetMarkup = `<div class="layout-draggable-drop-target"><span>${this.options.pseudoDropTargetLabel}</span></div>`;
        this.draggedEl = null;
        this.mouseMoveHandler = null;
        this.setup();
    }

    setup() {
        const $ = window.up.jQuery;
        if (!$) return;

        $(this.options.selectors.modules + '.movable').each(function () {
            if ($(this).data('ui-draggable')) $(this).draggable('destroy');
        });
        $(this.options.selectors.columns).each(function () {
            if ($(this).data('ui-droppable')) $(this).droppable('destroy');
        });

        // Droppable needed so revert:invalid works - drop target handles actual placement
        $(this.options.selectors.columns).droppable({
            accept: this.options.selectors.modules + '.movable',
            tolerance: 'pointer',
            drop: (event, ui) => {
                const dropTarget = $(this.options.selectors.pseudoDropTarget);
                const droppedElement = ui.draggable[0];
                if (dropTarget.length > 0) {
                    this.dropped = true;
                    const $element = $(droppedElement).detach();
                    $element.css({
                        position: '',
                        top: '',
                        left: '',
                        width: '',
                        zIndex: '',
                    });
                    dropTarget.replaceWith($element);
                    if (this.options.onAfterMove)
                        this.options.onAfterMove(droppedElement);
                }
            },
        });

        $(this.options.selectors.modules + '.movable').on(
            'mousedown',
            function (event_) {
                const r = this.getBoundingClientRect();
                $(this).draggable('option', 'cursorAt', {
                    left: Math.round(event_.clientX - r.left),
                    top: Math.round(event_.clientY - r.top),
                });
            }
        );
        $(this.options.selectors.modules + '.movable').draggable({
            handle: this.options.selectors.grabHandle,
            cursor: 'move',
            opacity: 0.8,
            helper: 'clone',
            zIndex: 9999,
            revert: false,
            start: (event, ui) => {
                this.dropped = false;
                this.draggedEl = event.currentTarget;
                this.dropColumn = $(this.draggedEl).closest(
                    this.options.selectors.columns
                )[0];
                ui.helper.css({
                    zIndex: 9999,
                    width: $(this.draggedEl).outerWidth(),
                });
                $(this.dropTargetMarkup).insertBefore(this.draggedEl);
                const $next = $(this.draggedEl)
                    .nextAll(this.options.selectors.portlet)
                    .first();
                this.dropInsertBefore = $next.length > 0 ? $next[0] : null;
                this.mouseMoveHandler = (event_) => this.onMouseMove(event_);
                document.addEventListener('mousemove', this.mouseMoveHandler);
            },
            stop: () => {
                document.removeEventListener(
                    'mousemove',
                    this.mouseMoveHandler
                );
                this.mouseMoveHandler = null;
                // If not dropped on a valid target, snap back via the initial drop target
                if (!this.dropped) {
                    const initialTarget = $(
                        this.options.selectors.pseudoDropTarget
                    ).first();
                    if (initialTarget.length > 0) {
                        const $element = $(this.draggedEl).detach();
                        $element.css({
                            position: '',
                            top: '',
                            left: '',
                            width: '',
                            zIndex: '',
                        });
                        initialTarget.replaceWith($element);
                    }
                }
                this.draggedEl = null;
                $(this.options.selectors.pseudoDropTarget).remove();
                setTimeout(() => this.setup(), 0);
            },
        });
    }

    onMouseMove(event_) {
        const $ = window.up.jQuery;

        // Find which column the mouse is over
        let targetColumn = null;
        $(this.options.selectors.columns).each(function () {
            const rect = this.getBoundingClientRect();
            if (
                event_.clientX >= rect.left &&
                event_.clientX <= rect.right &&
                event_.clientY >= rect.top &&
                event_.clientY <= rect.bottom
            ) {
                targetColumn = $(this);
            }
        });
        if (!targetColumn) return;

        // Find insertion point: before the first portlet whose midpoint is below the mouse
        const portlets = targetColumn
            .find(this.options.selectors.portlet)
            .not(this.draggedEl);
        let insertBefore = null;
        portlets.each(function () {
            const rect = this.getBoundingClientRect();
            if (event_.clientY < rect.top + rect.height / 2) {
                insertBefore = this;
                return false;
            }
        });

        // Only move drop target if insertion point has changed
        if (
            this.dropInsertBefore === insertBefore &&
            this.dropColumn === targetColumn[0]
        )
            return;
        this.dropInsertBefore = insertBefore;
        this.dropColumn = targetColumn[0];

        window.up.jQuery(this.options.selectors.pseudoDropTarget).remove();
        const dropTarget = window.up.jQuery(this.dropTargetMarkup);
        if (insertBefore) {
            dropTarget.insertBefore(insertBefore);
        } else {
            targetColumn.append(dropTarget);
        }
    }

    refresh() {
        this.setup();
    }
}

// Global initialization function to replace Fluid component
window.up = window.up || {};
window.up.LayoutPreferences = function (container, options) {
    return new LayoutPreferences(container, options);
};

window.up.FocusedLayoutPreferences = function (container, options) {
    return new FocusedLayoutPreferences(container, options);
};
