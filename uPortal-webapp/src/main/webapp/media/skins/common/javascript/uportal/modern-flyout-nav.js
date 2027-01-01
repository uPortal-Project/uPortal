/*
 * Modern replacement for Fluid FlyoutNav
 * Handles navigation flyout menus with hover interactions
 */
'use strict';

class ModernFlyoutNav {
    constructor(container, options = {}) {
        this.container =
            typeof container === 'string'
                ? document.querySelector(container)
                : container;
        this.options = {
            orientation: 'horizontal',
            horzalign: 'left',
            vertalign: 'bottom',
            offset: 0,
            selectors: {
                flyoutMenu: '.menu',
                flyoutList: '.portal-subnav-list',
                dropdownToggle: '.portal-navigation-dropdown',
            },
            styles: {
                onTop: 'on-top',
            },
            ...options,
        };

        this.flyoutMenu = null;
        this.flyoutList = null;

        this.init();
    }

    init() {
        this.flyoutMenu = this.container.querySelector(
            this.options.selectors.flyoutMenu
        );
        this.flyoutList = this.container.querySelector(
            this.options.selectors.flyoutList
        );
        const dropdownToggle = this.container.querySelector(
            this.options.selectors.dropdownToggle
        );

        if (!this.flyoutMenu || !this.flyoutList) {
            return; // No flyout elements found
        }

        this.dropdownToggle = dropdownToggle;
        this.bindEvents();
    }

    bindEvents() {
        // modern-menus.js opens the menu with a click or a key
        this.container.addEventListener('mouseenter', () => this.openFlyout());
        this.container.addEventListener('mouseleave', () => this.closeFlyout());
    }

    openFlyout() {
        if (this.dropdownToggle && this.flyoutList.innerHTML.trim() !== '') {
            up.menus.open(this.dropdownToggle);
            this.calculatePosition();
        }
    }

    closeFlyout() {
        if (this.dropdownToggle) up.menus.close(this.dropdownToggle);
    }

    calculatePosition() {
        const containerRect = this.container.getBoundingClientRect();
        const flyoutRect = this.flyoutMenu.getBoundingClientRect();

        let top, left;

        if (this.options.orientation === 'horizontal') {
            // Horizontal orientation
            left =
                this.options.horzalign === 'left'
                    ? 0
                    : containerRect.width - flyoutRect.width;

            top =
                this.options.vertalign === 'bottom'
                    ? containerRect.height - this.options.offset
                    : -flyoutRect.height;
        } else {
            // Vertical orientation
            left =
                this.options.horzalign === 'left'
                    ? -flyoutRect.width
                    : containerRect.width;

            top =
                this.options.vertalign === 'bottom'
                    ? 0
                    : -(flyoutRect.height - containerRect.height);
        }

        this.flyoutMenu.style.top = `${top}px`;
        this.flyoutMenu.style.left = `${left}px`;
    }
}

// Global initialization function to replace Fluid component
window.uportal = window.uportal || {};
window.uportal.flyoutmenu = function (container, options) {
    return new ModernFlyoutNav(container, options);
};
