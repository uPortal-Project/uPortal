/*
 * The dialogs of the theme. They are <dialog class="up-dialog"> elements. A control with
 * data-up-dialog="id" opens one, and a button in it with data-up-close closes it.
 */
'use strict';

window.up = window.up || {};

window.up.dialog = (function () {
    const TABBABLE =
        'a[href], button, input, select, textarea, iframe, [contenteditable], [tabindex]';

    const last = (dialog) =>
        [...dialog.querySelectorAll(TABBABLE)].findLast(
            (element) =>
                element.tabIndex >= 0 &&
                !element.disabled &&
                !element.matches('.up-dialog-edge') &&
                element.checkVisibility()
        ) ?? dialog;

    /**
     * An element before and one after the content, which catch Tab. It would go to the browser's
     * own controls otherwise.
     */
    const addEdges = (dialog) => {
        const [start, end] = [
            () => last(dialog).focus(),
            () => dialog.focus(),
        ].map((onFocus) => {
            const edge = document.createElement('div');
            edge.className = 'up-dialog-edge';
            edge.tabIndex = 0;
            edge.addEventListener('focus', onFocus);
            return edge;
        });
        dialog.prepend(start);
        dialog.append(end);
        // From the dialog itself, Tab goes to the content, and back to its end
        dialog.addEventListener('focus', () => {
            start.tabIndex = -1;
        });
        dialog.addEventListener('blur', () => {
            start.tabIndex = 0;
        });
        dialog.addEventListener('keydown', (event) => {
            if (
                event.key === 'Tab' &&
                event.shiftKey &&
                event.target === dialog
            ) {
                event.preventDefault();
                last(dialog).focus();
            }
        });
    };

    /**
     * A click beside the window or on a button with data-up-close. Selecting text in the window
     * and letting go beside it is no such click. The listeners are on the dialog, because Safari
     * on a phone sends no click for plain text to the page.
     */
    const addClosing = (dialog) => {
        let pressed;
        dialog.addEventListener('pointerdown', (event) => {
            pressed = event.target;
        });
        dialog.addEventListener('click', (event) => {
            const beside =
                event.target === dialog &&
                pressed === dialog &&
                !('upStatic' in dialog.dataset);
            if (beside || event.target.closest('[data-up-close]')) {
                dialog.close();
            }
        });
    };

    const ready = new WeakSet();

    /**
     * Shows the dialog over the page, which a user can't reach meanwhile. The dialog gets the
     * event "up:open" with the control that opened it, and "close" when it is closed.
     */
    const open = (dialog, opener) => {
        if (dialog.open) return;
        if (!ready.has(dialog)) {
            ready.add(dialog);
            addEdges(dialog);
            addClosing(dialog);
        }
        const page = document.documentElement;
        page.style.setProperty(
            '--up-scrollbar-width',
            `${window.innerWidth - page.clientWidth}px`
        );
        dialog.tabIndex = -1;
        dialog.setAttribute('aria-modal', 'true');
        dialog.showModal();
        // A screen reader then reads the title first, and not only the first button
        dialog.focus();
        dialog.dispatchEvent(new CustomEvent('up:open', {detail: {opener}}));

        dialog.addEventListener(
            'close',
            () => {
                // The browser can't return the focus to a control in a menu that is closed now
                if (!opener?.isConnected || opener.checkVisibility()) return;
                opener
                    .closest('.dropdown-menu')
                    ?.parentElement.querySelector('[data-up-menu]')
                    ?.focus();
            },
            {once: true}
        );
    };

    const close = (dialog) => dialog.close();

    document.addEventListener(
        'click',
        (event) => {
            const opener = event.target.closest('[data-up-dialog]');
            if (!opener) return;
            event.preventDefault();
            const dialog = [...document.querySelectorAll('dialog')].find(
                ({id}) => id === opener.dataset.upDialog
            );
            if (dialog) open(dialog, opener);
        },
        true
    );

    return {open, close};
})();
