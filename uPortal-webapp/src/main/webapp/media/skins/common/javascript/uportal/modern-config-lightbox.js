/*
 * Modern replacement for configuration lightbox functionality
 * Replaces up-config-lightbox.js with vanilla JavaScript implementation
 */
'use strict';

class ModernConfigLightbox {
    constructor(options = {}) {
        this.options = {
            selectors: {
                editLinks: '[data-lightbox-url]',
                lightbox: '#config-lightbox',
                title: '#config-lightbox .modal-title',
                loading: '#config-lightbox .loading',
                content: '#config-lightbox .modal-body-content',
            },
            lightboxOptions: {
                backdrop: 'static',
                show: true,
            },
            ...options,
        };

        this.modal = null;
        // The link of the form that was opened last
        this.opened = null;
        // The elements behind the open window, which it made inert
        this.behind = [];
        this.init();
    }

    init() {
        this.bindEvents();
    }

    bindEvents() {
        document.addEventListener('click', (event) => {
            // An admin page is in a shadow root, and outside of it event.target is only its host
            const link = event
                .composedPath()
                .find(
                    (node) =>
                        node instanceof Element &&
                        node.matches(this.options.selectors.editLinks)
                );
            if (!link) return;

            event.preventDefault();
            event.stopPropagation();

            this.openLightbox(link);
        });
    }

    async openLightbox(link) {
        const url = link.dataset.lightboxUrl;
        const title = link.dataset.lightboxTitle;
        this.opened = link;

        if (!url) {
            console.error('No lightbox URL found');
            return;
        }

        // Set title if provided
        if (title) {
            const titleElement = document.querySelector(
                this.options.selectors.title
            );
            if (titleElement) {
                titleElement.textContent = title;
            }
        }

        // Show loading, hide content
        const loadingElement = document.querySelector(
            this.options.selectors.loading
        );
        const contentElement = document.querySelector(
            this.options.selectors.content
        );

        if (contentElement) contentElement.style.display = 'none';
        if (loadingElement) loadingElement.style.display = 'block';

        // Show modal
        const lightboxElement = document.querySelector(
            this.options.selectors.lightbox
        );
        if (lightboxElement) {
            this.prepareLightbox(lightboxElement, link);
            this.modal = bootstrap.Modal.getOrCreateInstance(
                lightboxElement,
                this.options.lightboxOptions
            );
            this.modal.show();
        }

        try {
            const content = await this.loadContent(url);
            // Another form was opened meanwhile
            if (this.opened !== link) return;
            this.processContent(content);

            // Hide loading, show content
            if (loadingElement) {
                loadingElement.style.opacity = '0';
                loadingElement.style.transition = 'opacity 0.3s';
                setTimeout(() => {
                    loadingElement.style.display = 'none';
                    loadingElement.style.opacity = '1';
                }, 300);
            }

            if (contentElement) {
                contentElement.style.display = 'block';
                contentElement.style.opacity = '0';
                contentElement.style.transition = 'opacity 0.3s';
                setTimeout(() => {
                    contentElement.style.opacity = '1';
                }, 50);
            }
        } catch (error) {
            console.error('Error loading lightbox content:', error);
            // Fallback to classic inline method
            window.location.href = link.href;
        }
    }

    /**
     * Makes the window usable with a keyboard and a screen reader. It needs a tabindex, or
     * Bootstrap can't move the focus into it.
     */
    prepareLightbox(lightboxElement, link) {
        const title = document.querySelector(this.options.selectors.title);
        if (title) {
            title.id = title.id || 'config-lightbox-title';
            lightboxElement.setAttribute('aria-labelledby', title.id);
        }
        lightboxElement.tabIndex = -1;

        const path = this.pathOf(link);
        this.disableBehind(lightboxElement);
        // Bootstrap sends the focus back into the window when it gets to an element outside. All of
        // those are inert, so Tab would leave the page. These two elements catch it.
        const edges = [0, 1].map(() => {
            const edge = document.createElement('div');
            edge.tabIndex = 0;
            return edge;
        });
        lightboxElement.before(edges[0]);
        lightboxElement.after(edges[1]);
        lightboxElement.addEventListener(
            'hidden.bs.modal',
            () => {
                for (const edge of edges) edge.remove();
                this.enableBehind();
                this.returnFocus(path);
            },
            {once: true}
        );
    }

    /** Everything on the page that is neither the window nor around it. */
    disableBehind(lightboxElement) {
        for (
            let element = lightboxElement;
            element !== document.body && element.parentElement;
            element = element.parentElement
        ) {
            for (const sibling of element.parentElement.children) {
                if (sibling !== element && !sibling.inert) {
                    sibling.inert = true;
                    this.behind.push(sibling);
                }
            }
        }
    }

    enableBehind() {
        for (const element of this.behind) {
            element.inert = false;
        }
        this.behind = [];
    }

    /** The link and everything around it, also outside the shadow root of an admin page. */
    pathOf(link) {
        const path = [];
        let element = link;
        while (element) {
            path.push(element);
            element = element.parentElement || element.getRootNode().host;
        }
        return path;
    }

    /**
     * Back to the link. When a script has hidden or removed it, the focus goes to the portlet, or
     * to what is left around it.
     */
    returnFocus(path) {
        const [link] = path;
        const left = path.filter(
            (element) => element.isConnected && element.checkVisibility()
        );
        const target = left.includes(link)
            ? link
            : left.find((element) => element.matches('.up-portlet-wrapper')) ||
              left[0];
        if (!target) return;
        if (target !== link) {
            target.tabIndex = -1;
        }
        target.focus();
    }

    async loadContent(url) {
        const response = await fetch(url, {
            method: 'GET',
            headers: {
                'Content-Type': 'text/html',
            },
        });

        if (!response.ok) {
            throw new Error(`HTTP ${response.status}: ${response.statusText}`);
        }

        return await response.text();
    }

    processContent(content) {
        const contentElement = document.querySelector(
            this.options.selectors.content
        );
        if (!contentElement) return;

        // Create temporary container to process HTML
        const temporaryDiv = document.createElement('div');
        temporaryDiv.innerHTML = content;

        // Rewrite form action URLs
        for (const form of temporaryDiv.querySelectorAll('form')) {
            const action = form.getAttribute('action');
            if (action) {
                form.setAttribute(
                    'action',
                    this.convertExclusiveUrlToPageUrl(action)
                );
            }
        }

        // Rewrite link href URLs
        for (const link of temporaryDiv.querySelectorAll('a')) {
            const href = link.getAttribute('href');
            if (href) {
                link.setAttribute(
                    'href',
                    this.convertExclusiveUrlToPageUrl(href)
                );
            }
        }

        // This button relies on the form's own script, which runs in the window only if it is a
        // module. A Cancel that submits its form or follows a link works without this.
        for (const button of temporaryDiv.querySelectorAll(
            'button[type="button"].cancelButton'
        )) {
            button.addEventListener('click', () => this.hide());
        }

        // Clear content and append processed HTML
        contentElement.innerHTML = '';
        contentElement.append(temporaryDiv);
        this.runModules(temporaryDiv);
    }

    /**
     * Runs the module scripts of the form, such as the one that puts the HTML editor in. A script
     * runs only when it is created in the page, so each one is created again. Other scripts don't
     * run, because they can change things outside the form.
     */
    runModules(container) {
        for (const script of container.querySelectorAll(
            'script[type="module"]'
        )) {
            const copy = document.createElement('script');
            for (const {name, value} of script.attributes) {
                copy.setAttribute(name, value);
            }
            // Those that aren't async run in their order, as in a page
            copy.async = script.hasAttribute('async');
            copy.textContent = script.textContent;
            script.replaceWith(copy);
        }
    }

    convertExclusiveUrlToPageUrl(url) {
        if (!url) return url;

        let newUrl = url;
        let currentPagePortletId = null;
        let portletId = null;
        let state = 'normal';

        // Extract current page portlet ID
        const currentMatches = /\/p\/([^/]+)\//.exec(window.location.pathname);
        if (currentMatches && currentMatches[1]) {
            currentPagePortletId = currentMatches[1];
        }

        // Extract URL portlet ID
        const urlMatches = /\/p\/([^/]+)\//.exec(url);
        if (urlMatches && urlMatches[1]) {
            portletId = urlMatches[1];
        }

        // Try to retain state if editing the same portlet
        if (currentPagePortletId && portletId === currentPagePortletId) {
            const stateMatches =
                /\/(normal|maximized|exclusive|detached)\/render\.uP/.exec(
                    window.location.pathname
                );
            if (stateMatches && stateMatches[1]) {
                state = stateMatches[1];
            }
        }

        // Replace exclusive state with determined state
        newUrl = url.replace('/exclusive/', `/${state}/`);

        return newUrl;
    }

    hide() {
        if (this.modal) {
            this.modal.hide();
        }
    }
}

// Global initialization
window.up = window.up || {};
window.up.lightboxConfig = {
    init: function (options) {
        if (!window.up.modernConfigLightbox) {
            window.up.modernConfigLightbox = new ModernConfigLightbox(options);
        }
        return window.up.modernConfigLightbox;
    },
};

// Auto-initialize with default options
document.addEventListener('DOMContentLoaded', () => {
    window.up.lightboxConfig.init();
});
