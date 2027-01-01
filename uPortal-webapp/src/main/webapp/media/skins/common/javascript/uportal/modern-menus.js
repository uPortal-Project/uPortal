/*
 * The menus of the theme, such as the Options of a portlet. A toggle has data-up-menu, and its menu
 * is the .dropdown-menu beside it.
 */
'use strict';

window.up = window.up || {};

window.up.menus = (function () {
    const TOGGLE = '[data-up-menu]';

    const menuOf = (toggle) =>
        toggle.parentElement.querySelector(':scope > .dropdown-menu');

    const isOpen = (toggle) => toggle.getAttribute('aria-expanded') === 'true';

    const setOpen = (toggle, open) => {
        toggle.setAttribute('aria-expanded', String(open));
        toggle.classList.toggle('show', open);
        const menu = menuOf(toggle);
        if (!menu) return;
        menu.classList.toggle('show', open);
        menu.classList.remove('up-menu-above');
        if (!open) return;
        // Above its toggle when there is more room than below
        const above = toggle.getBoundingClientRect().top;
        const {top, bottom} = menu.getBoundingClientRect();
        menu.classList.toggle(
            'up-menu-above',
            bottom > window.innerHeight && above > window.innerHeight - top
        );
    };

    const closeAll = (except) => {
        for (const toggle of document.querySelectorAll(
            `${TOGGLE}[aria-expanded="true"]`
        )) {
            if (toggle !== except) setOpen(toggle, false);
        }
    };

    /** The toggle of the menu that the element is in, or the element itself if it is one. */
    const toggleOf = (element) =>
        element.closest(TOGGLE) ??
        element
            .closest('.dropdown-menu')
            ?.parentElement.querySelector(`:scope > ${TOGGLE}`);

    const move = (toggle, key) => {
        const items = [...menuOf(toggle).querySelectorAll('a, button')].filter(
            (item) => item.checkVisibility()
        );
        if (items.length === 0) return;
        const index = items.indexOf(document.activeElement);
        const next = {
            ArrowDown: index + 1,
            ArrowUp: index < 0 ? -1 : index - 1,
            Home: 0,
            End: -1,
        }[key];
        items.at(next % items.length).focus();
    };

    // In the capture phase, so that a script of a portlet can't keep the event from the menus
    document.addEventListener(
        'click',
        (event) => {
            const toggle = event.target.closest(TOGGLE);
            closeAll(toggle);
            if (!toggle) return;
            event.preventDefault();
            setOpen(toggle, !isOpen(toggle));
        },
        true
    );

    // A tap beside the menu. Safari on a phone sends no click for one on plain text.
    document.addEventListener(
        'pointerdown',
        (event) => closeAll(toggleOf(event.target)),
        true
    );

    document.addEventListener(
        'keydown',
        (event) => {
            const toggle = toggleOf(event.target);
            if (!toggle) return;
            const onToggle = event.target === toggle;

            if (event.key === 'Escape' && isOpen(toggle)) {
                setOpen(toggle, false);
                toggle.focus();
            } else if (event.key === ' ' && onToggle && toggle.matches('a')) {
                // The space bar presses a button, but not a link with the role of one
                if (!event.repeat) setOpen(toggle, !isOpen(toggle));
            } else if (
                ['ArrowDown', 'ArrowUp'].includes(event.key) ||
                (['Home', 'End'].includes(event.key) && !onToggle)
            ) {
                if (!isOpen(toggle)) setOpen(toggle, true);
                move(toggle, event.key);
            } else {
                return;
            }
            event.preventDefault();
        },
        true
    );

    // Tab leaves the menu
    document.addEventListener('focusin', (event) => {
        closeAll(toggleOf(event.target));
    });

    return {
        open: (toggle) => setOpen(toggle, true),
        close: (toggle) => setOpen(toggle, false),
    };
})();
