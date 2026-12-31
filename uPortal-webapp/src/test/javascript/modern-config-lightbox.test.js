import {expect, test, vi} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

test('creates the module scripts of a form again, and only those', async () => {
    document.body.innerHTML = `
        <a data-lightbox-url="/uPortal/p/a/exclusive/render.uP" href="/x">Configure</a>
        <div id="config-lightbox"><div class="modal-body-content"></div></div>`;
    window.bootstrap = {Modal: {getOrCreateInstance: () => ({show: vi.fn()})}};
    window.fetch = vi.fn().mockResolvedValue({
        ok: true,
        text: async () => `
            <form action="/uPortal/p/a/exclusive/action.uP"></form>
            <script type="module" src="/m.js" data-a="1"></script>
            <script type="module">const a = '&lt;';</script>
            <script id="other">window.other = true;</script>`,
    });
    loadThemeScripts('modern-config-lightbox');
    window.up.lightboxConfig.init();
    const created = vi.spyOn(document, 'createElement');

    document.querySelector('a').click();
    await vi.waitFor(() =>
        expect(document.querySelector('#other')).not.toBeNull()
    );

    const scripts = created.mock.results
        .map(({value}) => value)
        .filter((element) => element.localName === 'script');
    expect(scripts.map((script) => script.isConnected)).toEqual([true, true]);
    expect(scripts.map((script) => script.type)).toEqual(['module', 'module']);
    expect(scripts[0].getAttribute('src')).toBe('/m.js');
    expect(scripts[0].dataset.a).toBe('1');
    expect(scripts.map((script) => script.async)).toEqual([false, false]);
    expect(scripts[1].textContent).toBe("const a = '&lt;';");
    expect(window.other).toBeUndefined();
    expect(
        document.querySelectorAll('.modal-body-content script')
    ).toHaveLength(3);
});

test('shows the form that was opened last, whichever answer comes first', async () => {
    document.body.innerHTML = `
        <a data-lightbox-url="/a" href="/a">A</a>
        <a data-lightbox-url="/b" href="/b">B</a>
        <div id="config-lightbox"><div class="modal-body-content"></div></div>`;
    window.bootstrap = {Modal: {getOrCreateInstance: () => ({show: vi.fn()})}};
    const answers = {};
    window.fetch = (url) =>
        new Promise((resolve) => {
            answers[url] = () =>
                resolve({ok: true, text: async () => `<p>${url}</p>`});
        });
    loadThemeScripts('modern-config-lightbox');
    window.up.lightboxConfig.init();
    const [first, second] = document.querySelectorAll('a');

    first.click();
    second.click();
    const content = document.querySelector('.modal-body-content');
    answers['/b']();
    await vi.waitFor(() => expect(content.textContent).toBe('/b'));
    answers['/a']();
    await new Promise((resolve) => setTimeout(resolve));

    expect(content.textContent).toBe('/b');
});
