import {beforeEach, expect, test, vi} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

let answers;
let follow;

/** An answer of the portal, as fetch gives it. */
const page = (html, {url = '/', type = 'text/html;charset=UTF-8'} = {}) => ({
    ok: true,
    url: new URL(url, window.location.href).href,
    headers: new Headers({'Content-Type': type}),
    text: async () => html,
});

const content = () => document.querySelector('.modal-body-content');
const link = (name) => document.querySelector(`#${name}`);
const settled = () => new Promise((resolve) => setTimeout(resolve));

beforeEach(() => {
    document.body.innerHTML = `
        <a id="a" data-lightbox-url="/a" href="/a-page">A</a>
        <a id="b" data-lightbox-url="/b" href="/b-page">B</a>
        <a id="other" data-lightbox-url="https://example.org/c" href="/c-page">C</a>
        <div id="config-lightbox"><div class="modal-body-content"></div></div>`;
    window.bootstrap = {Modal: {getOrCreateInstance: () => ({show: vi.fn()})}};
    // jsdom has no layout
    Element.prototype.checkVisibility ??= () => true;
    answers = [];
    window.fetch = vi.fn(
        () =>
            new Promise((resolve, reject) => {
                answers.push({resolve, reject});
            })
    );
    // One for the page, which every test shares
    if (!window.up?.lightboxConfig) loadThemeScripts('modern-config-lightbox');
    const lightbox = window.up.lightboxConfig.init();
    follow = vi.spyOn(lightbox, 'follow').mockImplementation(() => {});
    follow.mockClear();
});

test('creates the module scripts of a form again, and only those', async () => {
    link('a').click();
    answers[0].resolve(
        page(`
            <script type="module" src="/m.js" data-a="1" "></script>
            <script type="module">const a = '&lt;';</script>
            <script id="classic">window.classic = true;</script>`)
    );
    const created = vi.spyOn(document, 'createElement');
    await vi.waitFor(() =>
        expect(document.querySelector('#classic')).not.toBeNull()
    );

    const made = () =>
        created.mock.results
            .map(({value}) => value)
            .filter((element) => element.localName === 'script');
    // The second waits for the file of the first
    await settled();
    expect(made()).toHaveLength(1);
    made()[0].dispatchEvent(new Event('load'));
    await settled();
    const scripts = made();
    created.mockRestore();
    expect(scripts.map((script) => script.isConnected)).toEqual([true, true]);
    expect(scripts.map((script) => script.type)).toEqual(['module', 'module']);
    expect(scripts[0].getAttribute('src')).toBe('/m.js');
    expect(scripts[0].dataset.a).toBe('1');
    expect(scripts[1].textContent).toBe("const a = '&lt;';");
    expect(window.classic).toBeUndefined();
    expect(content().querySelectorAll('script')).toHaveLength(3);
    // The stray quotation mark is no reason to leave the page
    expect(follow).not.toHaveBeenCalled();
});

test.each([
    ['goes on after a file that does not load', false, 2],
    ['runs nothing more once the window is closed', true, 1],
])('%s', async (_name, closed, count) => {
    link('a').click();
    answers[0].resolve(
        page(`<script type="module" src="/m.js"></script>
            <script type="module" data-second></script>`)
    );
    await vi.waitFor(() =>
        expect(content().querySelector('script')).not.toBeNull()
    );
    const second = content().querySelector('[data-second]');
    if (closed) {
        document
            .querySelector('#config-lightbox')
            .dispatchEvent(new Event('hidden.bs.modal'));
    }
    content().querySelector('script').dispatchEvent(new Event('error'));
    await settled();
    // A script that ran was replaced by the one that was created
    expect(second.isConnected).toBe(count === 1);
});

test('waits only for files that are not async', async () => {
    link('a').click();
    answers[0].resolve(
        page(`<script type="module"></script>
            <script type="module" src="/a.js" async></script>
            <script type="module" src="/b.js"></script>
            <script type="module" data-last></script>`)
    );
    await vi.waitFor(() =>
        expect(content().querySelector('script')).not.toBeNull()
    );
    const last = content().querySelector('[data-last]');
    await settled();
    expect(last.isConnected).toBe(true);
    content().querySelector('[src="/b.js"]').dispatchEvent(new Event('load'));
    await settled();
    expect(last.isConnected).toBe(false);
});

test('goes on when a script takes the next one out of the form', async () => {
    link('a').click();
    answers[0].resolve(
        page(`<script type="module" src="/a.js"></script>
            <script type="module" src="/b.js"></script>
            <script type="module" data-last></script>`)
    );
    await vi.waitFor(() =>
        expect(content().querySelector('script')).not.toBeNull()
    );
    const last = content().querySelector('[data-last]');
    content().querySelector('[src="/b.js"]').remove();
    content().querySelector('[src="/a.js"]').dispatchEvent(new Event('load'));
    await settled();
    expect(last.isConnected).toBe(false);
});

test('keeps the form when its scripts cannot be run', async () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    const failure = new Error('no script');
    const replaceWith = vi
        .spyOn(HTMLScriptElement.prototype, 'replaceWith')
        .mockImplementation(() => {
            throw failure;
        });
    link('a').click();
    answers[0].resolve(page('form<script type="module"></script>'));
    await settled();
    replaceWith.mockRestore();
    expect(content().textContent).toBe('form');
    expect(error).toHaveBeenCalledExactlyOnceWith(expect.any(String), failure);
    error.mockRestore();
    expect(follow).not.toHaveBeenCalled();
});

test('shows the form that was opened last, whichever answer comes first', async () => {
    link('a').click();
    link('b').click();
    answers[1].resolve(page('b'));
    await vi.waitFor(() => expect(content().textContent).toBe('b'));
    answers[0].resolve(page('a'));
    await settled();
    expect(content().textContent).toBe('b');
});

test('stays on the page when an earlier answer fails', async () => {
    link('a').click();
    link('b').click();
    answers[1].resolve(page('b'));
    answers[0].reject(new Error('offline'));
    await settled();
    expect(content().textContent).toBe('b');
    expect(follow).not.toHaveBeenCalled();
});

test('shows a form once that was opened twice', async () => {
    link('a').click();
    link('a').click();
    answers[1].resolve(page('second'));
    await vi.waitFor(() => expect(content().textContent).toBe('second'));
    answers[0].resolve(page('first'));
    await settled();
    expect(content().textContent).toBe('second');
});

test.each(['resolve', 'reject'])(
    'does nothing when the window was closed before the answers %s',
    async (settle) => {
        link('a').click();
        document
            .querySelector('#config-lightbox')
            .dispatchEvent(new Event('hidden.bs.modal'));
        answers[0][settle](page('a'));
        await settled();
        expect(content().textContent).toBe('');
        expect(follow).not.toHaveBeenCalled();
    }
);

test('follows the link when the form does not load', async () => {
    link('a').click();
    answers[0].reject(new Error('offline'));
    await settled();
    expect(follow).toHaveBeenCalledExactlyOnceWith(link('a'));
});

test('follows a link to another site and loads nothing from there', () => {
    link('other').click();
    expect(window.fetch).not.toHaveBeenCalled();
    expect(follow).toHaveBeenCalledExactlyOnceWith(link('other'));
});

test.each([
    ['another site', {url: 'https://example.org/'}, false],
    ['JSON', {type: 'application/json'}, false],
    ['another page of this site', {url: '/elsewhere'}, true],
])('looks at where an answer comes from: %s', async (_name, from, shown) => {
    link('a').click();
    answers[0].resolve(page('a', from));
    await settled();
    expect(content().textContent).toBe(shown ? 'a' : '');
    expect(follow).toHaveBeenCalledTimes(shown ? 0 : 1);
});
