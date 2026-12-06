import { afterEach, beforeEach, describe, expect, it } from 'vite-plus/test';
import { clearMessageCache, MESSAGES_PATH } from '../../lib/i18n';
import { FetchStub, json } from '../../test-support/fetch-stub';
import { cleanupFixtures, fixture } from '../../test-support/fixture';
import { RESET_PATH } from './layout-reset-api';
import './up-reset-my-layout';
import type { UpResetMyLayout } from './up-reset-my-layout';

// The component's sizes on the root font size of the page. The other browser tests run on the
// browser's 16 px root. The Respondr skin sets `html { font-size: 10px }`, `body { font-size:
// 14px }` and `:root { --up-rem-scale: 1.4 }`, and a rem in a shadow root resolves against that
// html element.
const API = `/uPortal${RESET_PATH}`;
const ATTRIBUTES =
    'locale="en-US" window-state="normal" context-path="/uPortal" fname="reset-my-layout"';

beforeEach(() => {
    clearMessageCache();
    new FetchStub()
        .on('GET', `/uPortal${MESSAGES_PATH}`, json({ messages: {} }))
        .on('GET', API, json({ userName: 'student' }));
});

afterEach(() => {
    cleanupFixtures();
    document.documentElement.style.removeProperty('font-size');
    document.documentElement.style.removeProperty('--up-rem-scale');
    document.body.style.removeProperty('font-size');
});

/** The font size and height of the component's primary button, in CSS pixels. */
async function buttonSize(): Promise<{ fontSize: number; height: number }> {
    const element = await fixture<UpResetMyLayout>(
        `<up-reset-my-layout ${ATTRIBUTES}></up-reset-my-layout>`,
    );
    await expect.poll(() => element.shadowRoot?.querySelector('.reset-now')).not.toBeNull();
    const button = element.shadowRoot?.querySelector('.reset-now') as HTMLElement;
    return {
        fontSize: parseFloat(getComputedStyle(button).fontSize),
        height: button.getBoundingClientRect().height,
    };
}

describe('<up-reset-my-layout> on the root font size of the page', () => {
    it('renders a button at the size of the 5.17 portlets on the 10 px root of Respondr', async () => {
        // As Respondr's common.scss does: the factor on the document root, not on the element,
        // reaches the shadow root by inheritance
        document.documentElement.style.fontSize = '10px';
        document.documentElement.style.setProperty('--up-rem-scale', '1.4');
        document.body.style.fontSize = '14px';

        // Bootstrap 6's --body-font-size 1rem and --btn-input-min-height 2.375rem on a 14 px rem.
        // The 5.17 portlets' buttons were 14 px text and 34 px tall.
        expect(await buttonSize()).toEqual({ fontSize: 14, height: 33.5 });
    });

    it('renders the size Bootstrap 6 intends on a 16 px root that sets no factor', async () => {
        expect(await buttonSize()).toEqual({ fontSize: 16, height: 38 });
    });
});
