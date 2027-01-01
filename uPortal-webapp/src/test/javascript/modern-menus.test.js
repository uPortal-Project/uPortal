import {beforeAll, beforeEach, expect, test} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

const find = (selector) => document.querySelector(selector);
const expanded = (id) => find(id).getAttribute('aria-expanded');
const shown = (id) => find(`${id} + ul`).classList.contains('show');

/** As a browser sends it to the element with the focus */
const press = (key) => {
    const event = new KeyboardEvent('keydown', {
        key,
        bubbles: true,
        cancelable: true,
    });
    document.activeElement.dispatchEvent(event);
    return event;
};

beforeAll(() => {
    // jsdom has no layout
    Element.prototype.checkVisibility ??= () => true;
    loadThemeScripts('modern-menus', 'modern-flyout-nav');
});

beforeEach(() => {
    document.body.innerHTML = `
        <div><a id="a" href="#" data-up-menu aria-expanded="false">A</a>
            <ul class="dropdown-menu"><li><a id="a1" href="#">1</a></li><li><a id="a2" href="#">2</a></li></ul></div>
        <div><a id="b" href="#" data-up-menu aria-expanded="false">B</a>
            <ul class="dropdown-menu"><li><a id="b1" href="#">1</a></li></ul></div>
        <div><a id="bootstrap" href="#" data-bs-toggle="dropdown">C</a>
            <ul class="dropdown-menu"></ul></div>
        <button id="after"></button>`;
});

test('a click opens a menu, and a second click closes it', () => {
    find('#a').click();
    expect([expanded('#a'), shown('#a')]).toEqual(['true', true]);
    find('#a').click();
    expect([expanded('#a'), shown('#a')]).toEqual(['false', false]);
});

test.each([
    ['on another menu', '#b'],
    ['on an entry', '#a1'],
    ['elsewhere on the page', 'body'],
])('a click %s closes the open menu', (_name, selector) => {
    find('#a').click();
    find(selector).click();
    expect([expanded('#a'), shown('#a')]).toEqual(['false', false]);
});

test('leaves the menus of Bootstrap alone', () => {
    find('#bootstrap').click();
    expect(shown('#bootstrap')).toBe(false);
});

test('the arrow keys open the menu and go through its entries', () => {
    find('#a').focus();
    const visited = [
        'ArrowDown',
        'ArrowDown',
        'ArrowDown',
        'ArrowUp',
        'Home',
        'End',
    ].map((key) => {
        expect(press(key).defaultPrevented).toBe(true);
        return document.activeElement.id;
    });
    expect(shown('#a')).toBe(true);
    expect(visited).toEqual(['a1', 'a2', 'a1', 'a2', 'a1', 'a2']);
});

test('Escape closes the menu and goes back to its toggle', () => {
    find('#a').click();
    find('#a2').focus();
    press('Escape');
    expect(shown('#a')).toBe(false);
    expect(document.activeElement.id).toBe('a');
    // A closed menu leaves the key to others
    expect(press('Escape').defaultPrevented).toBe(false);
});

test('the space bar works on the toggle only', () => {
    find('#a').focus();
    press(' ');
    expect(shown('#a')).toBe(true);
    find('#a1').focus();
    expect(press(' ').defaultPrevented).toBe(false);
});

test('leaving the menu with Tab closes it', () => {
    find('#a').click();
    find('#a1').focus();
    expect(shown('#a')).toBe(true);
    find('#after').focus();
    expect(shown('#a')).toBe(false);
});

test('a tap on plain text closes the menu, and one in the menu does not', () => {
    find('#a').click();
    const tap = (selector) =>
        find(selector).dispatchEvent(new Event('pointerdown', {bubbles: true}));
    tap('#a1');
    expect(shown('#a')).toBe(true);
    tap('body');
    expect(shown('#a')).toBe(false);
});

test('a script around the toggle cannot keep the click away', () => {
    find('#a').parentElement.addEventListener('click', (event) =>
        event.stopPropagation()
    );
    find('#a').click();
    expect(shown('#a')).toBe(true);
});

test('a held space bar counts once, and a button gets its own click', () => {
    find('#a').focus();
    press(' ');
    const held = new KeyboardEvent('keydown', {
        key: ' ',
        repeat: true,
        bubbles: true,
        cancelable: true,
    });
    find('#a').dispatchEvent(held);
    expect([shown('#a'), held.defaultPrevented]).toEqual([true, true]);

    find('#b').outerHTML =
        '<button id="b" data-up-menu aria-expanded="false"></button>';
    find('#b').focus();
    expect(press(' ').defaultPrevented).toBe(false);
});

test.each([
    ['above when there is more room', 700, true],
    ['below when there is no room above either', 10, false],
])('opens %s', (_name, top, above) => {
    const menu = find('#a + ul');
    find('#a').getBoundingClientRect = () => ({top});
    menu.getBoundingClientRect = () => ({top: top + 20, bottom: top + 900});
    find('#a').click();
    expect(menu.classList.contains('up-menu-above')).toBe(above);
});

test('a flyout menu opens under the pointer and with a click', () => {
    const container = find('#a').parentElement;
    find('#a').classList.add('dropdown-toggle');
    find('#a + ul').classList.add('portal-subnav-list');
    window.uportal.flyoutmenu(container);
    const states = [
        () => container.dispatchEvent(new Event('mouseenter')),
        () => container.dispatchEvent(new Event('mouseleave')),
        () => find('#a').click(),
        () => find('#a').click(),
    ].map((act) => {
        act();
        return [expanded('#a'), shown('#a')];
    });
    expect(states).toEqual([
        ['true', true],
        ['false', false],
        ['true', true],
        ['false', false],
    ]);
});
