import {beforeEach, expect, test, vi} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

const PORTLETS = Array.from({length: 14}, (_, index) => ({
    id: String(index),
    title: `Portlet ${String(index).padStart(2, '0')}`,
    name: `Portlet ${index}`,
    fname: `portlet-${index}`,
    description: 'For the tests',
}));

let ajax;
let update;

const pane = (name, list, button) => `
    <div class="${name}">
        <input class="portlet-search-input">
        <div class="categories"><h4>Categories</h4></div>
        <div class="pager"></div>
        <ul id="${list}" class="portlet-list">
            <li class="portlet">
                <a class="portlet-thumb-gripper" title="Ziehen"></a>
                <a class="portlet-thumb-link"><span> ${button} </span></a>
            </li>
        </ul>
    </div>`;

/** The parts of gallery.jsp and of a page with two columns that the scripts look for */
function renderPage() {
    document.body.innerHTML = `
        <div class="up-gallery"><div class="gallery-inner">
            ${pane('add-content', 'addContentPortletList', 'Hinzufügen')}
            ${pane('use-content', 'useContentPortletList', 'Verwenden')}
            <div class="skins"><ul class="skins-list"></ul></div>
            <div class="layouts"><ul class="layouts-list"></ul></div>
            <div class="gallery-loader"><span>Laden</span></div>
        </div></div>
        <div id="portalPageBodyColumns">
            <div id="column_c1" class="portal-page-column canAddChildren">
                <div class="portal-page-column-inner">
                    <div id="portlet_locked" class="locked"></div>
                </div>
            </div>
            <div id="column_c2" class="portal-page-column canAddChildren">
                <div class="portal-page-column-inner">
                    <div id="portlet_locked2" class="locked"></div>
                    <div id="portlet_movable" class="movable">
                        <div class="grab-handle"></div>
                    </div>
                </div>
            </div>
        </div>`;
}

function openPanel(options) {
    const gallery = window.up.PortalGallery('.up-gallery', {
        portalContext: '/campus',
        layoutPersistenceUrl: '/campus/api/layout',
        channelRegistryUrl: '/campus/api/portletList',
        ...options,
    });
    gallery.panes.get('add-content').initializeContent();
    return gallery;
}

function shown() {
    return [
        ...document.querySelectorAll(
            '#addContentPortletList .portlet-thumb-titlebar'
        ),
    ].map((title) => title.textContent);
}

function search(term) {
    const input = document.querySelector('.add-content .portlet-search-input');
    input.value = term;
    input.dispatchEvent(new Event('input'));
}

function dragEvent(type) {
    return Object.assign(new Event(type, {bubbles: true, cancelable: true}), {
        dataTransfer: {setData() {}, setDragImage() {}},
    });
}

beforeEach(() => {
    renderPage();
    ajax = vi.fn(({success}) =>
        success({
            registry: {
                categories: [
                    {id: 'c', name: 'Few', channels: PORTLETS.slice(12)},
                ],
                channels: PORTLETS,
            },
        })
    );
    update = vi.fn().mockRejectedValue(new Error('Not saved, so no reload'));
    window.up = {
        jQuery: {ajax},
        defaultNodeIdExtractor: (element) => element.id.split('_')[1],
    };
    window.ModernLayoutPreferencesPersistence = vi.fn(function () {
        this.update = update;
    });
    loadThemeScripts(
        'modern-layout-draggable-manager',
        'modern-portlet-browser',
        'modern-portal-gallery',
        'modern-url-provider',
        'modern-layout-preferences'
    );
});

test('asks the portal under its own path', async () => {
    window.fetch = vi.fn().mockResolvedValue({ok: false});
    const gallery = openPanel();
    await vi.waitFor(() => expect(shown()).toHaveLength(6));

    expect(ajax.mock.calls[0][0].url).toBe('/campus/api/portletList');

    document
        .querySelector('#addContentPortletList .portlet-thumb-link')
        .click();
    expect(window.ModernLayoutPreferencesPersistence).toHaveBeenCalledWith(
        document.body,
        {saveLayoutUrl: '/campus/api/layout'}
    );

    gallery.showPane('skin');
    expect(window.fetch).toHaveBeenCalledWith(
        '/campus/media/skins/respondr/skinList.xml'
    );
    gallery.showPane('layout');
    expect(document.querySelector('.layouts-list').innerHTML).toContain(
        'url(/campus/media/skins/respondr/common/images/layout_100.svg)'
    );
    expect(document.body.innerHTML).not.toContain('/uPortal/');
});

test('gets the URLs of the portal from LayoutPreferences, as a moved portlet does', async () => {
    // Without jQuery UI nothing is draggable, so the test moves the portlet
    const {jQuery} = window.up;
    window.up.jQuery = undefined;
    document.body.insertAdjacentHTML(
        'beforeend',
        '<div id="toolbar_movable"></div>'
    );
    const urls = {
        portalContext: '/campus',
        layoutPersistenceUrl: '/campus/api/layout',
        channelRegistryUrl: '/campus/api/portletList',
    };
    const {components} = window.up.LayoutPreferences(document.body, urls);
    expect(components.gallery.options).toMatchObject(urls);

    window.ModernLayoutPreferencesPersistence.mockClear();
    window.up.confirm = vi.fn().mockResolvedValue(false);
    const moved = document.querySelector('#portlet_movable');
    components.portletReorderer.options.onAfterMove(moved);
    expect(window.ModernLayoutPreferencesPersistence).toHaveBeenCalledWith(
        document.body,
        {saveLayoutUrl: '/campus/api/layout', showErrors: false}
    );
    expect(update.mock.calls[0][0]).toEqual({
        action: 'movePortlet',
        method: 'appendAfter',
        elementID: 'locked2',
        sourceID: 'movable',
    });
    await vi.waitFor(() => expect(window.up.confirm).toHaveBeenCalled());
    window.up.jQuery = jQuery;
});

test('goes back to the first page for a search and for a category', async () => {
    openPanel();
    await vi.waitFor(() => expect(shown()).toHaveLength(6));
    const nextPage = () =>
        document.querySelector('.add-content .pager-button-down-inner').click();

    nextPage();
    search('portlet 03');
    expect(shown()).toEqual(['Portlet 03']);

    search('');
    nextPage();
    const categories = document.querySelectorAll(
        '.add-content .category-choice-link'
    );
    categories[1].click();
    expect(shown()).toEqual(['Portlet 12', 'Portlet 13']);
});

test("takes its texts from the page and the theme's messages", async () => {
    openPanel({messages: {allCategories: 'Alle', column: 'Spalte'}});
    await vi.waitFor(() => expect(shown()).toHaveLength(6));

    const pane = document.querySelector('.add-content');
    const text = (selector) => pane.querySelector(selector).textContent.trim();
    expect(text('.portlet-thumb-link')).toBe('Hinzufügen');
    expect(text('.category-choice-link')).toBe('Alle');
    expect(pane.querySelector('.portlet-thumb-gripper').title).toBe('Ziehen');
});

test('shows a quote and an angle bracket in its texts as they are', async () => {
    const odd = 'A "quoted" <b>text</b> & more';
    const texts = document.querySelectorAll(
        '.portlet-thumb-link span, .gallery-loader span'
    );
    for (const element of texts) element.textContent = odd;
    document.querySelector('.portlet-thumb-gripper').title = odd;
    const gallery = openPanel({messages: {column: odd, fullWidth: odd}});
    const pane = document.querySelector('.add-content');
    const text = (selector) =>
        document.querySelector(selector).textContent.trim();

    await vi.waitFor(() => expect(shown()).toHaveLength(6));
    expect(text('.add-content .portlet-thumb-link')).toBe(odd);
    expect(pane.querySelector('.portlet-thumb-gripper').title).toBe(odd);

    gallery.showPane('layout');
    expect(text('.layouts-list .layout-titlebar')).toBe(`1 ${odd}`);
    expect(text('.layouts-list .layout-description')).toBe(odd);

    gallery.showLoading();
    expect(text('#addContentPortletList .loading-text')).toBe(odd);
});

test.each([
    ['c1', 'c1', 'appendAfter'],
    ['c2', 'movable', 'insertBefore'],
])(
    'adds a portlet dropped below a locked one in column %s',
    async (column, elementID, position) => {
        openPanel();
        await vi.waitFor(() => expect(shown()).toHaveLength(6));
        const portlet = document.querySelector(
            '#addContentPortletList .portlet'
        );
        await vi.waitFor(() => expect(portlet.draggable).toBe(true));

        portlet.dispatchEvent(dragEvent('dragstart'));
        document
            .querySelector(`#column_${column} .layout-draggable-drop-target`)
            .dispatchEvent(dragEvent('drop'));

        expect(update).toHaveBeenCalledWith({
            action: 'addPortlet',
            channelID: '0',
            elementID,
            position,
        });
    }
);
