import {beforeAll, beforeEach, expect, test, vi} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

const find = (selector) => document.querySelector(selector);

beforeAll(() => {
    Element.prototype.checkVisibility ??= () => true;
    // jsdom doesn't show a dialog over the page
    HTMLDialogElement.prototype.showModal = function () {
        this.open = true;
    };
    HTMLDialogElement.prototype.close = function () {
        this.open = false;
        this.dispatchEvent(new Event('close'));
    };
    loadThemeScripts('modern-dialogs');
});

beforeEach(() => {
    document.body.innerHTML = `
        <div><a id="menu" href="#" data-up-menu></a>
            <ul class="dropdown-menu"><li><a id="opener" href="#" data-up-dialog="one:x" data-url="u"><i></i></a></li></ul></div>
        <dialog id="one:x" class="up-dialog"><div id="window"><button data-up-close><i id="x"></i></button></div></dialog>
        <dialog id="static" class="up-dialog" data-up-static></dialog>`;
});

const dialog = () => find('dialog');
const open = () => find('#opener i').click();

test('a click on a control opens its dialog and tells it the control', () => {
    const opened = vi.fn();
    dialog().addEventListener('up:open', opened);
    open();
    expect(dialog().open).toBe(true);
    expect(document.activeElement).toBe(dialog());
    expect(opened.mock.calls[0][0].detail.opener.dataset.url).toBe('u');
    open();
    expect(opened).toHaveBeenCalledOnce();
});

const press = (selector, target = selector) => {
    find(selector).dispatchEvent(new Event('pointerdown', {bubbles: true}));
    find(target).click();
};

test.each([
    ['the button to close it', '#x', false],
    ['a place beside the window', 'dialog', false],
    ['the window', '#window', true],
])('a click on %s', (_name, selector, staysOpen) => {
    open();
    press(selector);
    expect(dialog().open).toBe(staysOpen);
});

test('a static dialog stays open after a click beside its window', () => {
    window.up.dialog.open(find('#static'));
    press('#static');
    expect(find('#static').open).toBe(true);
});

// The browser sends that click to the element around both places
test('selecting text beyond the edge of the window keeps the dialog open', () => {
    open();
    press('#window', 'dialog');
    expect(dialog().open).toBe(true);
});

test('Tab goes round in the dialog, in both directions', () => {
    open();
    const [start, end] = dialog().querySelectorAll('.up-dialog-edge');
    expect([dialog().firstElementChild, dialog().lastElementChild]).toEqual([
        start,
        end,
    ]);
    // Tab from the dialog itself goes to its content
    expect(start.tabIndex).toBe(-1);
    find('#x').parentElement.focus();
    expect(start.tabIndex).toBe(0);
    end.focus();
    expect(document.activeElement).toBe(dialog());
    find('#x').parentElement.focus();
    start.focus();
    expect(document.activeElement).toBe(find('#x').parentElement);

    dialog().focus();
    const back = new KeyboardEvent('keydown', {
        key: 'Tab',
        shiftKey: true,
        bubbles: true,
        cancelable: true,
    });
    dialog().dispatchEvent(back);
    expect(back.defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(find('#x').parentElement);

    // However often it is opened
    dialog().close();
    open();
    expect(dialog().querySelectorAll('.up-dialog-edge')).toHaveLength(2);
});

test('a script opens a dialog without a control', () => {
    window.up.dialog.open(dialog());
    dialog().close();
    expect(dialog().open).toBe(false);
});

test('the focus goes to the toggle of the menu that had the control', () => {
    open();
    const visible = vi
        .spyOn(Element.prototype, 'checkVisibility')
        .mockReturnValue(false);
    dialog().close();
    visible.mockRestore();
    expect(document.activeElement.id).toBe('menu');
});
