import {expect, test, vi} from 'vitest';
import {loadThemeScripts} from './theme-scripts.js';

/** With the Spring profile stub-events, the page has no data about its portlets */
test('reports a click on an external link in a portlet without data', () => {
    const gtag = vi.fn();
    window.up = {
        gtag,
        analytics: {
            model: {defaultConfig: {propertyId: 'G-1'}},
            pageData: {},
            portletData: {},
        },
    };
    document.body.innerHTML = `
        <div class="up-portlet-windowId-content-wrapper w1">
            <a href="https://example.org/" target="_blank">Elsewhere</a>
        </div>`;
    loadThemeScripts('modern-ga');
    document.dispatchEvent(new Event('DOMContentLoaded'));
    gtag.mockClear();

    document.querySelector('a').click();

    expect(gtag).toHaveBeenCalledExactlyOnceWith(
        'event',
        'page_view',
        expect.objectContaining({
            event_category: 'Outbound Link',
            event_action: 'https://example.org/',
            page_title: 'Portlet: w1',
            page_location: '/portlet/w1',
        })
    );
});
