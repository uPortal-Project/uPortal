import { afterEach, beforeEach, expect, it, vi } from 'vite-plus/test';
import { userEvent } from 'vite-plus/test/browser';
import { axeViolations } from '../../test-support/axe';
import { deferred, type Deferred } from '../../test-support/deferred';
import { cleanupFixtures, fixture } from '../../test-support/fixture';
import type * as SourceViewModule from './source-view';
import './up-html-editor';
import type { UpHtmlEditor } from './up-html-editor';

const loader = vi.hoisted(() => ({
    load: (): Promise<unknown> => Promise.reject(new Error('offline')),
}));
vi.mock('./load-source-view', () => ({ loadSourceView: () => loader.load() }));

let load: Deferred<typeof SourceViewModule>;
beforeEach(() => {
    load = deferred();
    loader.load = () => load.promise;
});
afterEach(cleanupFixtures);

async function open(): Promise<UpHtmlEditor> {
    const element = await fixture<UpHtmlEditor>(
        '<up-html-editor locale="en-US"><textarea name="content">&lt;p class="x">a&lt;/p></textarea></up-html-editor>',
    );
    await find(element, '[data-tool="source"]');
    return element;
}

const find = (element: UpHtmlEditor, selector: string) =>
    vi.waitFor(() => {
        const found = element.shadowRoot?.querySelector<HTMLElement>(selector);
        expect(found, selector).toBeTruthy();
        return found as HTMLElement;
    });

it('stays in the formatted text and says so when the HTML view does not load', async () => {
    const element = await open();
    await userEvent.click(await find(element, '[data-tool="source"]'));
    expect(await find(element, '.source[aria-busy="true"]')).toBeTruthy();
    load.reject(new Error('offline'));
    const failure = await find(element, '.failure');
    expect(failure.getAttribute('role')).toBe('alert');
    expect(failure.textContent).toContain('could not be loaded');
    // The notice about the content is still there
    expect((await find(element, '[part="notice"]')).textContent).toContain('doesn’t keep');
    expect((await find(element, '.ProseMirror')).checkVisibility()).toBe(true);
    expect(element.shadowRoot?.activeElement).toBe(await find(element, '[data-tool="source"]'));
    expect(await axeViolations(element)).toEqual([]);
});

it.each(['resolve', 'reject'] as const)(
    'stays in the formatted text when it was closed before the promises %s',
    async (settle) => {
        const element = await open();
        (await find(element, '[data-tool="source"]')).click();
        (await find(element, '[data-tool="source-done"]')).click();
        await find(element, '[data-tool="bold"]');
        if (settle === 'resolve') {
            load.resolve(await import('./source-view'));
        } else {
            load.reject(new Error('offline'));
        }
        await new Promise((resolve) => setTimeout(resolve));
        await element.updateComplete;
        expect(element.shadowRoot?.querySelector('.cm-content, .failure')).toBeNull();
        expect(await find(element, '[data-tool="bold"]')).toBeTruthy();
    },
);

it('shows one view when the element is moved while it loads', async () => {
    const element = await open();
    (await find(element, '[data-tool="source"]')).click();
    await element.updateComplete;
    const place = document.createElement('div');
    element.before(place);
    place.append(element);
    load.resolve(await import('./source-view'));
    await find(element, '.cm-content');
    expect(element.shadowRoot?.querySelectorAll('.cm-content').length).toBe(1);
});
