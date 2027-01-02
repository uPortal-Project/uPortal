import { afterEach, beforeEach, describe, expect, it, vi } from 'vite-plus/test';
import { userEvent } from 'vite-plus/test/browser';
import { clearMessageCache, MESSAGES_PATH } from '../../lib/i18n';
import { axeViolations } from '../../test-support/axe';
import { FetchStub, json } from '../../test-support/fetch-stub';
import { cleanupFixtures, fixture } from '../../test-support/fixture';
import './up-html-editor';
import type { ContentChangedDetail, UpHtmlEditor } from './up-html-editor';

beforeEach(() => {
    clearMessageCache();
    new FetchStub().on('GET', `/uPortal${MESSAGES_PATH}`, json({ messages: {} }));
});

afterEach(cleanupFixtures);

const escaped = (html: string): string =>
    html.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;');

const markup = (content: string, attributes = ''): string =>
    `<up-html-editor locale="en-US" context-path="/uPortal" label="Content" ${attributes}>` +
    `<textarea name="content" aria-label="HTML">${escaped(content)}</textarea></up-html-editor>`;

/** An editor whose text box has the id that every other one has too. */
const sameId = (value: string): string =>
    `<up-html-editor locale="en-US" context-path="/uPortal"><textarea id="same" name="content">${value}</textarea></up-html-editor>`;

async function open(content: string, attributes = ''): Promise<UpHtmlEditor> {
    const element = await fixture<UpHtmlEditor>(markup(content, attributes));
    await vi.waitFor(() => {
        expect(tool(element, 'bold')).toBeTruthy();
    });
    return element;
}

function find(element: UpHtmlEditor, selector: string): HTMLElement {
    const found = element.shadowRoot?.querySelector<HTMLElement>(selector);
    if (!found) {
        throw new Error(`nothing matches ${selector}`);
    }
    return found;
}

const tool = (element: UpHtmlEditor, name: string) => find(element, `[data-tool="${name}"]`);
const input = (element: UpHtmlEditor, selector: string): string =>
    (find(element, selector) as HTMLInputElement).value;
const text = (element: UpHtmlEditor) => find(element, '.ProseMirror');
const stored = (element: UpHtmlEditor): string => element.querySelector('textarea')?.value ?? '';
const parsed = (element: UpHtmlEditor) =>
    new DOMParser().parseFromString(stored(element), 'text/html');
const focused = (element: UpHtmlEditor) => element.shadowRoot?.activeElement;

/** Selects all the text of the first element that matches in the edited text. */
async function select(element: UpHtmlEditor, selector: string, collapse = false): Promise<void> {
    text(element).focus();
    const target = find(element, `.ProseMirror ${selector}`);
    // The selection of a shadow root, which Chromium keeps apart from the document's. WebKit takes
    // nodes of a shadow root only in this method, not as a range.
    const root = element.shadowRoot as unknown as { getSelection: () => Selection };
    root.getSelection().setBaseAndExtent(
        target,
        0,
        target,
        collapse ? 0 : target.childNodes.length,
    );
    await new Promise((resolve) => setTimeout(resolve, 30));
    await element.updateComplete;
}

/** The editor takes the focus back to the text in the next frame. */
async function textFocused(element: UpHtmlEditor): Promise<void> {
    await vi.waitFor(() => {
        expect(focused(element)).toBe(text(element));
    });
}

/**
 * Clicks a button of the toolbar. The focus goes on to the text or a dialog in the next frame, and
 * a key that is pressed before would reach the toolbar.
 */
async function press(element: UpHtmlEditor, name: string): Promise<void> {
    const button = tool(element, name);
    await userEvent.click(button);
    await vi.waitFor(() => {
        expect(focused(element)).not.toBe(button);
    });
    // ProseMirror can set the selection again until 20 ms after it got the focus, and in WebKit
    // Tiptap does so in the next frame. A key that moves the cursor before has no effect then. A
    // person isn't that fast.
    await new Promise((resolve) => setTimeout(resolve, 30));
    await element.updateComplete;
}

async function fill(element: UpHtmlEditor, values: Record<string, string>): Promise<void> {
    for (const [name, value] of Object.entries(values)) {
        // One after the other, as a person fills a form
        // oxlint-disable-next-line no-await-in-loop
        await userEvent.fill(find(element, `.panel [name="${name}"]`), value);
    }
    await userEvent.click(find(element, '.panel [type="submit"]'));
    await element.updateComplete;
}

/** Counts the Escapes that reach the target. */
const escapes = (target: EventTarget | null | undefined) => {
    const seen = vi.fn();
    target?.addEventListener('keydown', (event) => {
        if ((event as KeyboardEvent).key === 'Escape') {
            seen();
        }
    });
    return seen;
};

/** The editor in a form, and what the form sent. */
async function inForm(content: string) {
    const element = await open(content);
    const form = document.createElement('form');
    element.before(form);
    form.append(element);
    await vi.waitFor(() => tool(element, 'bold'));
    const sent: (string | null)[] = [];
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        sent.push(new FormData(form).get('content') as string);
    });
    return { form, element, sent };
}

async function showSource(element: UpHtmlEditor): Promise<HTMLElement> {
    await press(element, 'source');
    return vi.waitFor(() => find(element, '.cm-content'));
}

describe('opening content', () => {
    it('hides the text box and leaves what it holds alone', async () => {
        const content = '<p class="lead">Hello <b>you</b></p>';
        const element = await open(content);
        expect(element.querySelector('textarea')?.checkVisibility()).toBe(false);
        expect(text(element).textContent).toBe('Hello you');
        expect(stored(element)).toBe(content);
        expect(element.value).toBe(content);
    });

    it('names the text and has no accessibility violation', async () => {
        const element = await open('<h2>a</h2><p>b</p>');
        expect(text(element).getAttribute('role')).toBe('textbox');
        expect(text(element).getAttribute('aria-label')).toBe('Content');
        expect(await axeViolations(element)).toEqual([]);
    });

    it('works without a text box and names the text itself', async () => {
        const element = await fixture<UpHtmlEditor>(
            '<up-html-editor locale="en-US" context-path="/uPortal"></up-html-editor>',
        );
        await vi.waitFor(() => {
            expect(text(element).getAttribute('aria-label')).toBe('Content');
        });
        await userEvent.click(text(element));
        await userEvent.keyboard('Hi');
        expect(element.value).toBe('<p>Hi</p>');
    });

    it('keeps two editors with the same text box id apart', async () => {
        const host = await fixture<UpHtmlEditor>(`<form>${sameId('one')}${sameId('two')}</form>`);
        const [first, second] = [...host.querySelectorAll('up-html-editor')];
        if (first === undefined || second === undefined) {
            throw new Error('two editors expected');
        }
        await vi.waitFor(() => tool(second, 'bold'));
        await userEvent.click(text(second));
        await userEvent.keyboard('{Control>}a{/Control}changed');
        expect(new FormData(host as unknown as HTMLFormElement).getAll('content')).toEqual([
            'one',
            '<p>changed</p>',
        ]);
    });

    it('goes on after it is moved in the page', async () => {
        const element = await open('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{End}b');
        const place = document.createElement('div');
        element.parentElement?.append(place);
        place.append(element);
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('ab');
        });
        const source = await showSource(element);
        element.parentElement?.parentElement?.append(element);
        await vi.waitFor(() => {
            expect(find(element, '.cm-content')).not.toBe(source);
        });
        expect(find(element, '.cm-content').textContent).toBe('<p>ab</p>');
    });
});

describe('the form and its text box', () => {
    it('follows a reset of the form', async () => {
        const { form, element } = await inForm('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('b');
        expect(element.value).not.toBe('<p>a</p>');
        form.reset();
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('a');
        });
        expect(element.value).toBe('<p>a</p>');
        expect(stored(element)).toBe('<p>a</p>');

        const source = await showSource(element);
        await userEvent.keyboard('{Control>}a{/Control}<p>c</p>');
        expect(source.innerText).toContain('c');
        form.reset();
        await vi.waitFor(() => {
            expect(find(element, '.cm-content').innerText.trim()).toBe('<p>a</p>');
        });
    });

    it('takes a text box that arrives later', async () => {
        const element = await fixture<UpHtmlEditor>(
            '<up-html-editor locale="en-US"></up-html-editor>',
        );
        await vi.waitFor(() => tool(element, 'bold'));
        const later = document.createElement('textarea');
        later.value = '<p class="x">stored</p>';
        element.append(later);
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('stored');
        });
        expect(later.hidden).toBe(true);
        expect(later.value).toBe('<p class="x">stored</p>');
        await element.updateComplete;
        expect(find(element, '[part="notice"]')).toBeTruthy();
    });

    it('waits for the whole page before it takes the text box', async () => {
        const readyState = vi.spyOn(document, 'readyState', 'get').mockReturnValue('loading');
        const element = await fixture<UpHtmlEditor>(markup('<p>a'));
        const box = element.querySelector('textarea');
        await new Promise((resolve) => setTimeout(resolve, 20));
        expect(box?.hidden).toBe(false);
        box?.append(' b</p>');
        readyState.mockRestore();
        document.dispatchEvent(new Event('DOMContentLoaded'));
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('a b');
        });
    });

    it('has nothing to undo after a reset', async () => {
        const { form, element } = await inForm('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('b');
        form.reset();
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('a');
        });
        await element.updateComplete;
        expect(tool(element, 'undo').getAttribute('aria-disabled')).toBe('true');
    });

    it('leaves the focus where it is when the HTML view is shown', async () => {
        const { form, element } = await inForm('<p>a</p>');
        const other = document.createElement('input');
        form.append(other);
        tool(element, 'source').click();
        other.focus();
        await vi.waitFor(() => find(element, '.cm-content'));
        expect(document.activeElement).toBe(other);
    });

    it('shows a new text box that comes while the element is moved', async () => {
        const { form, element } = await inForm('<p>old</p>');
        const other = document.createElement('textarea');
        other.value = '<p>new</p>';
        element.querySelector('textarea')?.replaceWith(other);
        element.remove();
        await new Promise((resolve) => setTimeout(resolve, 20));
        form.append(element);
        await vi.waitFor(() => {
            expect(text(element).textContent).toBe('new');
        });
        expect(other.value).toBe('<p>new</p>');
    });

    it('closes an open dialog when the form is reset', async () => {
        const { form, element, sent } = await inForm('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{End} more words');
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/x');
        form.reset();
        await vi.waitFor(() => {
            expect(element.shadowRoot?.querySelector('.panel')).toBeNull();
        });
        form.requestSubmit();
        expect(sent).toEqual(['<p>a</p>']);
    });

    it('works in another shadow root', async () => {
        const { form, element, sent } = await inForm('<p>abc</p>');
        const host = document.createElement('div');
        form.before(host);
        host.attachShadow({ mode: 'open' }).append(form);
        await vi.waitFor(() => tool(element, 'bold'));
        await select(element, 'p');
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/x');
        form.requestSubmit();
        expect(sent).toEqual(['<p><a href="/x">abc</a></p>']);
        form.reset();
        await vi.waitFor(() => {
            expect(element.value).toBe('<p>abc</p>');
        });

        const outside = document.createElement('input');
        host.before(outside);
        tool(element, 'source').click();
        outside.focus();
        await vi.waitFor(() => find(element, '.cm-content'));
        expect(document.activeElement).toBe(outside);
        outside.remove();
    });

    it('goes to the refused field, whichever editor has it', async () => {
        const { form, element, sent } = await inForm('<p>abc</p>');
        const second = await open('<p>def</p>');
        form.append(second);
        await vi.waitFor(() => tool(second, 'bold'));
        for (const [editor, address] of [
            [element, 'tel:1'],
            [second, '/2'],
        ] as const) {
            tool(editor, 'link').click();
            // oxlint-disable-next-line no-await-in-loop
            await editor.updateComplete;
            (find(editor, '[name="address"]') as HTMLInputElement).value = address;
        }
        form.requestSubmit();
        await vi.waitFor(() => {
            expect(focused(element)).toBe(find(element, '[name="address"]'));
        });
        await new Promise((resolve) => setTimeout(resolve, 50));
        expect(document.activeElement).toBe(element);
        expect(sent).toEqual([]);
    });

    it('sends what was typed in an open dialog', async () => {
        const { form, element, sent } = await inForm('<p>abc</p>');
        await select(element, 'p');
        await press(element, 'link');
        // Nothing typed: the dialog doesn't stop the form
        form.requestSubmit();
        await userEvent.fill(find(element, '[name="address"]'), '/x');
        form.requestSubmit();
        expect(sent).toEqual(['<p>abc</p>', '<p><a href="/x">abc</a></p>']);
    });

    it('is not sent while an open dialog refuses what was typed', async () => {
        const { form, element, sent } = await inForm('<p>abc</p>');
        await select(element, 'p');
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), 'tel:1');
        form.requestSubmit();
        await element.updateComplete;
        expect(sent).toEqual([]);
        expect(find(element, '#refusal').getAttribute('role')).toBe('alert');
        expect(focused(element)).toBe(find(element, '[name="address"]'));
    });

    it('sends what is typed in the HTML view', async () => {
        const { form, element, sent } = await inForm('<p>abc</p>');
        await showSource(element);
        await userEvent.keyboard('{Control>}a{/Control}<p>d</p>');
        form.requestSubmit();
        expect(sent).toEqual(['<p>d</p>']);
    });

    it('keeps the selection for an open dialog when the element is moved', async () => {
        const { form, element } = await inForm('<p>abc</p>');
        await select(element, 'p');
        await press(element, 'link');
        const place = document.createElement('div');
        form.append(place);
        place.append(element);
        await element.updateComplete;
        await vi.waitFor(() => tool(element, 'bold'));
        await fill(element, { address: '/x' });
        expect(stored(element)).toBe('<p><a href="/x">abc</a></p>');
    });
});

describe('writing', () => {
    it('puts the new HTML into the text box and tells the page', async () => {
        const element = await open('<p class="lead">a</p>');
        const details: ContentChangedDetail[] = [];
        element.addEventListener('up-content-changed', (event) => {
            details.push((event as CustomEvent<ContentChangedDetail>).detail);
        });
        await userEvent.click(text(element));
        await userEvent.keyboard('{End}b');
        expect(stored(element)).toBe('<p>ab</p>');
        expect(details.at(-1)).toEqual({ html: '<p>ab</p>' });
    });

    it.each([
        ['bold', '<p><strong>a</strong></p>'],
        ['italic', '<p><em>a</em></p>'],
        ['strike', '<p><s>a</s></p>'],
        ['code', '<p><code>a</code></p>'],
        ['subscript', '<p><sub>a</sub></p>'],
        ['superscript', '<p><sup>a</sup></p>'],
        ['heading-2', '<h2>a</h2>'],
        ['heading-3', '<h3>a</h3>'],
        ['heading-4', '<h4>a</h4>'],
        ['bullet-list', '<ul><li>a</li></ul>'],
        ['ordered-list', '<ol><li>a</li></ol>'],
        ['quote', '<blockquote><p>a</p></blockquote>'],
        ['code-block', '<pre><code>a</code></pre>'],
    ])('%s writes %s, shows it, and takes it back', async (name, expected) => {
        const element = await open('<p>a</p>');
        await select(element, 'p');
        expect(tool(element, name).getAttribute('aria-pressed')).toBe('false');
        await press(element, name);
        expect(stored(element)).toBe(expected);
        expect(tool(element, name).getAttribute('aria-pressed')).toBe('true');
        await press(element, name);
        expect(stored(element)).toBe('<p>a</p>');
    });

    it('takes only what it keeps of pasted HTML', async () => {
        const element = await open('<p>a</p>');
        await select(element, 'p');
        const data = new DataTransfer();
        data.setData(
            'text/html',
            '<p class="x" style="color:red">b <b>c</b><img src="javascript:x()" onerror="x()"></p><script>x()</script>',
        );
        const paste = new ClipboardEvent('paste', { bubbles: true, cancelable: true });
        // Firefox gives an event from a script an empty clipboard, whatever it is made with
        Object.defineProperty(paste, 'clipboardData', { value: data });
        text(element).dispatchEvent(paste);
        expect(stored(element)).toBe('<p>b <strong>c</strong></p>');
    });

    it('undoes and redoes a change', async () => {
        const element = await open('<p>a</p>');
        expect(tool(element, 'undo').getAttribute('aria-disabled')).toBe('true');
        await select(element, 'p');
        await press(element, 'bold');
        await press(element, 'undo');
        expect(stored(element)).toBe('<p>a</p>');
        await press(element, 'redo');
        expect(stored(element)).toBe('<p><strong>a</strong></p>');
    });

    it('turns a heading into a paragraph, adds a line and removes formatting', async () => {
        const element = await open('<h2><strong>a</strong></h2>');
        await select(element, 'h2');
        await press(element, 'paragraph');
        expect(stored(element)).toBe('<p><strong>a</strong></p>');
        await press(element, 'clear');
        expect(stored(element)).toBe('<p>a</p>');
        await userEvent.keyboard('{End}');
        await press(element, 'line');
        expect(stored(element)).toContain('<p>a</p><hr>');
    });

    it('uses the current cursor when a click comes before the selectionchange event', async () => {
        const element = await open('<p>alpha</p>');
        await select(element, 'p');
        const root = element.shadowRoot as unknown as { getSelection: () => Selection };
        const button = tool(element, 'line');
        // What a click does, in one go, so that the browser can't send its event in between
        root.getSelection().collapseToEnd();
        button.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, composed: true }));
        button.focus();
        button.click();
        expect(stored(element)).toBe('<p>alpha</p><hr><p></p>');
    });

    it('indents list items, and only those that can be', async () => {
        const element = await open('<ul><li>a</li><li>b</li></ul>');
        await select(element, 'li:nth-child(2) p', true);
        await press(element, 'indent');
        expect(stored(element)).toBe('<ul><li>a<ul><li>b</li></ul></li></ul>');
        expect(tool(element, 'indent').getAttribute('aria-disabled')).toBe('true');
        // Playwright doesn't click a button that says it is disabled
        tool(element, 'indent').click();
        expect(stored(element)).toBe('<ul><li>a<ul><li>b</li></ul></li></ul>');
        await press(element, 'outdent');
        expect(stored(element)).toBe('<ul><li>a</li><li>b</li></ul>');
    });

    it('edits a table', async () => {
        const element = await open('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{End}');
        await press(element, 'table');
        const table = () => new DOMParser().parseFromString(stored(element), 'text/html');
        const size = () => [
            table().querySelectorAll('tr').length,
            table().querySelectorAll('tr:last-child > *').length,
        ];
        expect(size()).toEqual([3, 3]);
        expect(table().querySelectorAll('th[scope="col"]').length).toBe(3);
        // Tab goes from cell to cell
        await userEvent.keyboard('a{Tab}b{Tab}c');
        expect(await axeViolations(element)).toEqual([]);

        await press(element, 'row-add');
        await press(element, 'column-add');
        expect(size()).toEqual([4, 4]);
        await press(element, 'column-delete');
        await press(element, 'row-delete');
        expect(size()).toEqual([3, 3]);
        await press(element, 'caption');
        await fill(element, { caption: ' Hours ' });
        expect(table().querySelector('caption')?.textContent).toBe('Hours');
        await press(element, 'caption');
        expect(input(element, '[name="caption"]')).toBe('Hours');
        await userEvent.click(find(element, '.cancel'));
        // The header row was the one that is deleted above
        expect(tool(element, 'header-row').getAttribute('aria-pressed')).toBe('false');
        await press(element, 'header-row');
        expect(tool(element, 'header-row').getAttribute('aria-pressed')).toBe('true');
        expect(table().querySelectorAll('th[scope="col"]').length).toBe(3);
        await press(element, 'header-row');
        expect(table().querySelector('th')).toBeNull();
        await press(element, 'table-delete');
        expect(stored(element)).not.toContain('table');
        // The buttons for tables leave with it, and Tab still has a button to go to
        expect(element.shadowRoot?.querySelector('[data-tool="caption"]')).toBeNull();
        expect(element.shadowRoot?.querySelectorAll('.tool[tabindex="0"]').length).toBe(1);
    });
});

const scopes = (element: UpHtmlEditor) =>
    [...parsed(element).querySelectorAll('th')].map((cell) => cell.getAttribute('scope'));

describe('header cells', () => {
    const HEADER_COLUMN =
        '<table><tbody><tr><th>Mon</th><td>9</td></tr><tr><th>Tue</th><td>8</td></tr></tbody></table>';

    it.each(['row-add', 'column-add'])('stay as they are after %s', async (name) => {
        const element = await open(HEADER_COLUMN);
        await userEvent.click(find(element, '.ProseMirror tr:last-child td'));
        await press(element, name);
        expect(new Set(scopes(element))).toEqual(new Set([null]));
    });

    it('are for their columns in a header row', async () => {
        const element = await open(HEADER_COLUMN);
        await userEvent.click(find(element, '.ProseMirror tr:last-child td'));
        await press(element, 'header-row');
        expect(scopes(element)).toEqual(['col', 'col', null]);
        await press(element, 'header-row');
        expect(scopes(element)).not.toContain('col');
    });
});

describe('links', () => {
    it('links the selected text, changes the address and removes it', async () => {
        const element = await open('<p>abc</p>');
        await select(element, 'p');
        await press(element, 'link');
        expect(focused(element)).toBe(find(element, '[name="address"]'));
        expect(await axeViolations(element)).toEqual([]);
        await fill(element, { address: ' https://example.org/a_(b) ' });
        expect(stored(element)).toBe('<p><a href="https://example.org/a_%28b%29">abc</a></p>');
        await textFocused(element);

        await userEvent.click(find(element, '.ProseMirror a'));
        await element.updateComplete;
        await press(element, 'link');
        expect(input(element, '[name="address"]')).toBe('https://example.org/a_%28b%29');
        await fill(element, { address: '/b' });
        expect(stored(element)).toBe('<p><a href="/b">abc</a></p>');
        await select(element, 'a');
        await press(element, 'unlink');
        expect(stored(element)).toBe('<p>abc</p>');
    });

    it('links code', async () => {
        const element = await open('<p><code>abc</code></p>');
        await select(element, 'code');
        await press(element, 'link');
        await fill(element, { address: '/b' });
        expect(stored(element)).toBe('<p><a href="/b"><code>abc</code></a></p>');
    });

    it('writes the address when nothing is selected', async () => {
        const element = await open('');
        await userEvent.click(text(element));
        await press(element, 'link');
        await fill(element, { address: '/b' });
        expect(stored(element)).toBe('<p><a href="/b">/b</a></p>');
    });

    it.each(['javascript:x()', 'tel:+1555', ''])('refuses %s and says why', async (address) => {
        const element = await open('<p>a</p>');
        await select(element, 'p');
        await press(element, 'link');
        await fill(element, { address });
        const field = find(element, '[name="address"]');
        expect(field.getAttribute('aria-invalid')).toBe('true');
        expect(field.getAttribute('aria-describedby')).toBe('refusal');
        expect(find(element, '#refusal').textContent).toContain('Enter a web address');
        expect(await axeViolations(element)).toEqual([]);
        await userEvent.keyboard('{Escape}');
        await element.updateComplete;
        expect(element.shadowRoot?.querySelector('.panel')).toBeNull();
        expect(stored(element)).toBe('<p>a</p>');
    });
});

describe('images', () => {
    it('adds an image and changes it', async () => {
        const element = await open('');
        await userEvent.click(text(element));
        await press(element, 'image');
        expect(await axeViolations(element)).toEqual([]);
        await fill(element, {
            address: '/i.png',
            description: 'What\'s new? 50% & "more"',
            width: '20',
            height: '',
        });
        expect(stored(element)).toBe(
            '<p><img src="/i.png" alt="What\'s new? 50% &amp; &quot;more&quot;" width="20"></p>',
        );
        // From the text behind it, the arrow key selects the image
        await textFocused(element);
        await userEvent.keyboard('{ArrowLeft}');
        await element.updateComplete;
        await press(element, 'image');
        expect(input(element, '[name="address"]')).toBe('/i.png');
        expect(input(element, '[name="width"]')).toBe('20');
        await fill(element, { description: 'New' });
        expect(stored(element)).toBe('<p><img src="/i.png" alt="New" width="20"></p>');
    });

    it('changes only what the dialog has of a stored image', async () => {
        const element = await open(
            '<p><a href="/x"><img src="http://example.org/i.png" alt="o"></a></p>',
        );
        await userEvent.click(text(element));
        await userEvent.keyboard('{End}{ArrowLeft}');
        await element.updateComplete;
        await press(element, 'image');
        await fill(element, { description: 'New', width: '-5' });
        expect(stored(element)).toBe(
            '<p><a href="/x"><img src="http://example.org/i.png" alt="New"></a></p>',
        );
    });

    it('adds an image in place of several selected ones only when it is told to', async () => {
        const element = await open('<p><img src="/a.png" alt="A"><img src="/b.png" alt="B"></p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{Control>}a{/Control}');
        await element.updateComplete;
        await press(element, 'image');
        // Neither of the two, so nothing of them is changed
        expect(input(element, '[name="address"]')).toBe('');
        await userEvent.click(find(element, '.cancel'));
        expect(stored(element)).toContain('/a.png');
    });

    it('refuses an unencrypted address and a description that a save would lose', async () => {
        const element = await open('');
        await press(element, 'image');
        await fill(element, { address: 'http://example.org/i.png' });
        expect(find(element, '#refusal').textContent).toContain('https://');
        await fill(element, { address: '/i.png', description: 'a <b>' });
        expect(find(element, '[name="description"]').getAttribute('aria-describedby')).toBe(
            'help refusal',
        );
        expect(find(element, '[name="address"]').getAttribute('aria-invalid')).toBeNull();
        expect(stored(element)).toBe('');
    });
});

describe('the HTML view', () => {
    it('shows the HTML, takes changes and passes them to the text', async () => {
        const element = await open('<p>a</p><ul><li>b</li></ul>');
        const source = await showSource(element);
        expect(source.getAttribute('aria-label')).toBe('HTML of the content');
        expect(source.innerText.trim().split(/\n+/)).toEqual([
            '<p>a</p>',
            '<ul>',
            '  <li>b</li>',
            '</ul>',
        ]);
        expect(await axeViolations(element)).toEqual([]);
        await userEvent.keyboard(
            '{Control>}a{/Control}<h2>new</h2><p onclick="x()">c<b>d</b></p><script>x()</script>',
        );
        expect(stored(element)).toBe('<h2>new</h2><p>c<strong>d</strong></p>');
        // What was typed and isn't kept is named at once
        expect(find(element, '[part="notice"]').textContent).toContain('doesn’t keep');
        await press(element, 'source-done');
        expect(text(element).querySelector('h2')?.textContent).toBe('new');
        await vi.waitFor(() => {
            expect(focused(element)).toBe(text(element));
        });
        await press(element, 'undo');
    });

    it('changes nothing by being looked at', async () => {
        const content = '<p class="lead">a</p>';
        const element = await open(content);
        await showSource(element);
        await userEvent.keyboard('{Alt>}{F10}{/Alt}');
        expect(focused(element)).toBe(tool(element, 'source-done'));
        await userEvent.keyboard('{Escape}');
        expect(focused(element)).toBe(find(element, '.cm-content'));
        await press(element, 'source-done');
        expect(stored(element)).toBe(content);
    });

    it('lets Tab leave', async () => {
        const element = await open('<p>a</p>');
        await showSource(element);
        await userEvent.keyboard('{Tab}');
        expect(focused(element)).not.toBe(find(element, '.cm-content'));
    });

    it('is written from left to right in every locale', async () => {
        const element = await open('<p dir="rtl">a</p>');
        element.locale = 'ar';
        await showSource(element);
        await userEvent.click(find(element, '.lost-toggle'));
        await element.updateComplete;
        for (const selector of ['.cm-content', '.result']) {
            expect(getComputedStyle(find(element, selector)).direction).toBe('ltr');
        }
    });

    it('goes on naming what the stored content loses', async () => {
        const element = await open('<p class="lead">a</p>');
        await showSource(element);
        await userEvent.keyboard('{Control>}a{/Control}<div>b</div>');
        await userEvent.click(find(element, '.lost-toggle'));
        await element.updateComplete;
        const lost = () =>
            [...(element.shadowRoot?.querySelectorAll('.lost li') ?? [])].map(
                (li) => li.textContent,
            );
        expect(lost()).toEqual(['Attribute class of p: 1', 'Element div: 1']);
        expect(find(element, '.result').textContent).toBe('<p>b</p>');
        await press(element, 'source-done');
        expect(lost()).toEqual(['Attribute class of p: 1']);
    });
});

describe('the notice about content that is not kept', () => {
    it('lists it, shows the result, and has no accessibility violation', async () => {
        const element = await open(
            '<p class="lead">a</p><iframe src="/f"></iframe><object>Red wine</object>',
        );
        const toggle = find(element, '.lost-toggle');
        expect(toggle.getAttribute('aria-expanded')).toBe('false');
        await userEvent.click(toggle);
        await element.updateComplete;
        expect(toggle.getAttribute('aria-expanded')).toBe('true');
        expect(
            [...(element.shadowRoot?.querySelectorAll('.lost li') ?? [])].map(
                (li) => li.textContent,
            ),
        ).toEqual([
            'Element iframe: 1',
            'Element object: 1',
            'Attribute class of p: 1',
            'Text: Red wine',
        ]);
        expect(find(element, '.result').textContent).toBe('<p>a</p>');
        expect(await axeViolations(element)).toEqual([]);
        await userEvent.click(toggle);
        await element.updateComplete;
        expect(element.shadowRoot?.querySelector('.lost')).toBeNull();
    });

    it('shows the result of later changes', async () => {
        const element = await open('<p class="lead">a</p>');
        await userEvent.click(find(element, '.lost-toggle'));
        await userEvent.click(text(element));
        await userEvent.keyboard('{End}b');
        await element.updateComplete;
        expect(find(element, '.result').textContent).toBe('<p>ab</p>');
        expect(find(element, '[role="status"]').textContent).toContain('doesn’t keep');
        expect(find(element, '[role="status"]').querySelector('button')).toBeNull();
    });

    it('names a change of the nesting', async () => {
        const element = await open('<h2><ul><li>a</li></ul></h2><h2>b</h2>');
        await userEvent.click(find(element, '.lost-toggle'));
        await element.updateComplete;
        expect(find(element, '.lost').textContent).toContain('Nesting');
    });

    it('is absent for content that is kept', async () => {
        const element = await open('<p>a</p>');
        expect(element.shadowRoot?.querySelector('[part="notice"]')).toBeNull();
    });
});

describe('the toolbar and the keyboard', () => {
    it('is one stop for Tab, and arrows, Home and End move in it', async () => {
        const element = await open('<p>a</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{Alt>}{F10}{/Alt}');
        expect(focused(element)).toBe(tool(element, 'undo'));
        await userEvent.keyboard('{ArrowRight}');
        expect(focused(element)).toBe(tool(element, 'redo'));
        await userEvent.keyboard('{End}');
        expect(focused(element)).toBe(tool(element, 'source'));
        await userEvent.keyboard('{ArrowRight}');
        expect(focused(element)).toBe(tool(element, 'undo'));
        await userEvent.keyboard('{ArrowLeft}');
        expect(focused(element)).toBe(tool(element, 'source'));
        await userEvent.keyboard('{Home}x');
        expect(focused(element)).toBe(tool(element, 'undo'));
        expect(element.shadowRoot?.querySelectorAll('.tool[tabindex="0"]').length).toBe(1);
        await userEvent.keyboard('{Escape}');
        await textFocused(element);
    });

    it('keeps the text as it is while the toolbar has the focus', async () => {
        const element = await open('<p>abc</p>');
        await userEvent.click(text(element));
        await userEvent.keyboard('{Alt>}{F10}{/Alt}{ArrowRight}{Home}x{Backspace}{Delete}');
        await userEvent.keyboard('{Control>}{Backspace}{/Control}{ArrowUp}{ArrowDown}');
        expect(focused(element)).toBe(tool(element, 'undo'));
        expect(stored(element)).toBe('<p>abc</p>');
    });

    it('presses a button with Enter and Space, and only once', async () => {
        const element = await open('<p>abc</p>');
        await select(element, 'p');
        for (const key of ['{Enter}', ' ']) {
            tool(element, 'bold').focus();
            // One key after the other, as a person presses them
            // oxlint-disable-next-line no-await-in-loop
            await userEvent.keyboard(key);
            // oxlint-disable-next-line no-await-in-loop
            await textFocused(element);
            // ProseMirror sets the selection again 20 ms after it got the focus, and in WebKit that
            // takes the focus back from the button. A person isn't that fast.
            // oxlint-disable-next-line no-await-in-loop
            await new Promise((resolve) => setTimeout(resolve, 30));
        }
        expect(stored(element)).toBe('<p>abc</p>');
        await press(element, 'undo');
        expect(stored(element)).toBe('<p><strong>abc</strong></p>');
    });

    it('leaves a table after its last cell', async () => {
        const content = '<table><tbody><tr><td>a</td><td>b</td></tr></tbody></table>';
        const element = await open(content);
        await userEvent.click(find(element, '.ProseMirror td'));
        await userEvent.keyboard('{Tab}');
        expect(focused(element)).toBe(text(element));
        await userEvent.keyboard('{Tab}');
        expect(focused(element)).not.toBe(text(element));
        expect(stored(element)).toBe(content);
    });

    it('changes what was selected when the dialog opened', async () => {
        const element = await open('<p>out</p><table><tbody><tr><td>a</td></tr></tbody></table>');
        await userEvent.click(find(element, '.ProseMirror td'));
        await press(element, 'caption');
        await userEvent.fill(find(element, '[name="caption"]'), 'Hours');
        await userEvent.click(find(element, '.ProseMirror > p'));
        await userEvent.keyboard('x');
        await userEvent.click(find(element, '.panel [type="submit"]'));
        expect(stored(element)).toContain('<caption>Hours</caption>');
    });

    it('starts each dialog with its own values', async () => {
        const element = await open('<p><a href="/one">one</a></p><p><a href="/two">two</a></p>');
        await userEvent.click(find(element, '.ProseMirror a'));
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/typed');
        await userEvent.click(find(element, '.ProseMirror p:last-child a'));
        await press(element, 'link');
        expect(input(element, '[name="address"]')).toBe('/two');
        expect(focused(element)).toBe(find(element, '[name="address"]'));
        await userEvent.fill(find(element, '[name="address"]'), '/typed');
        await press(element, 'image');
        expect(input(element, '[name="address"]')).toBe('');
    });

    it('closes a dialog when what it changes is deleted', async () => {
        const cell = '<table><tbody><tr><td>a</td></tr></tbody></table>';
        const element = await open(`${cell}${cell}<p>abc</p>`);
        await userEvent.click(find(element, '.ProseMirror td'));
        await press(element, 'caption');
        await press(element, 'table-delete');
        await element.updateComplete;
        expect(element.shadowRoot?.querySelector('.panel')).toBeNull();
        await userEvent.dblClick(find(element, '.ProseMirror > p'));
        await element.updateComplete;
        await press(element, 'link');
        await userEvent.dblClick(find(element, '.ProseMirror > p'));
        await userEvent.keyboard('{Backspace}');
        await element.updateComplete;
        expect(element.shadowRoot?.querySelector('.panel')).toBeNull();
        expect(stored(element)).not.toContain('caption');
    });

    it('changes the caption it shows, also when everything is selected', async () => {
        const element = await open(
            '<table><caption>old</caption><tbody><tr><td>a</td></tr></tbody></table>',
        );
        await userEvent.click(find(element, '.ProseMirror td'));
        await userEvent.keyboard('{Control>}a{/Control}');
        await element.updateComplete;
        await press(element, 'caption');
        expect(input(element, '[name="caption"]')).toBe('old');
        await fill(element, { caption: 'new' });
        expect(stored(element)).toContain('<caption>new</caption>');
    });

    it('links only what was selected, not what is typed after it', async () => {
        const element = await open('<p>abc</p>');
        await select(element, '> p');
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/x');
        await userEvent.click(text(element));
        await userEvent.keyboard('{End} more');
        await userEvent.click(find(element, '.panel [type="submit"]'));
        expect(stored(element)).toBe('<p><a href="/x">abc</a> more</p>');
    });

    it.each([
        ['End', '<p><a href="/one">one</a><a href="/two">/two</a></p>'],
        ['Home', '<p><a href="/two">/two</a><a href="/one">one</a></p>'],
    ])('adds a link beside another one after %s', async (key, result) => {
        const element = await open('<p><a href="/one">one</a></p>');
        await userEvent.click(text(element));
        // Just after it gets the focus, ProseMirror takes a jump to the start for the browser's own
        await new Promise((resolve) => setTimeout(resolve, 250));
        await userEvent.keyboard(`{${key}}`);
        await new Promise((resolve) => setTimeout(resolve, 30));
        await press(element, 'link');
        expect(input(element, '[name="address"]')).toBe('');
        await fill(element, { address: '/two' });
        expect(stored(element)).toBe(result);
    });

    it('changes the whole link around the cursor, also when it was removed', async () => {
        const element = await open('<p><a href="/one">one</a></p>');
        await userEvent.click(find(element, '.ProseMirror a'));
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/two');
        await press(element, 'unlink');
        await userEvent.click(find(element, '.panel [type="submit"]'));
        expect(stored(element)).toBe('<p><a href="/two">one</a></p>');
    });

    it('changes the same text after a table before it was filled up', async () => {
        const element = await open(
            '<table><tbody><tr><td>a</td></tr><tr><td>b</td><td>c</td></tr></tbody></table><p>word</p>',
        );
        await select(element, '> p');
        await press(element, 'link');
        await userEvent.fill(find(element, '[name="address"]'), '/x');
        await userEvent.click(find(element, '.ProseMirror td'));
        await userEvent.keyboard('x');
        await userEvent.click(find(element, '.panel [type="submit"]'));
        expect(stored(element)).toContain('<p><a href="/x">word</a></p>');
    });

    it('keeps Escape from a window around it', async () => {
        const element = await open('<p>a</p>');
        const inside = escapes(element.shadowRoot);
        const outside = escapes(element.parentElement);
        await userEvent.click(text(element));
        await userEvent.keyboard('{Escape}');
        expect(inside).toHaveBeenCalledTimes(1);
        await press(element, 'link');
        await userEvent.keyboard('{Escape}');
        expect(inside).toHaveBeenCalledTimes(2);
        tool(element, 'bold').focus();
        await userEvent.keyboard('{Escape}');
        expect(inside).toHaveBeenCalledTimes(3);
        await showSource(element);
        await userEvent.keyboard('{Shift>}{End}{/Shift}{Escape}');
        expect(inside).toHaveBeenCalledTimes(4);
        expect(outside).not.toHaveBeenCalled();
    });

    it('goes from one dialog to another', async () => {
        const element = await open('<p>a</p>');
        await press(element, 'link');
        await press(element, 'image');
        expect(find(element, '.panel').dataset['dialog']).toBe('image');
        expect(focused(element)).toBe(find(element, '[name="address"]'));
    });

    it('moves the other way in a right-to-left locale', async () => {
        const element = await open('<p>a</p>', 'locale="ar"');
        element.locale = 'ar';
        await element.updateComplete;
        await userEvent.click(text(element));
        await userEvent.keyboard('{Alt>}{F10}{/Alt}{ArrowLeft}');
        expect(focused(element)).toBe(tool(element, 'redo'));
        await userEvent.keyboard('{ArrowRight}');
        expect(focused(element)).toBe(tool(element, 'undo'));
    });

    it('shows the buttons of a group in one row', async () => {
        const element = await open('<p>a</p>');
        const names = ['link', 'unlink', 'image', 'table'];
        const tops = names.map((name) => tool(element, name).getBoundingClientRect().top);
        expect(new Set(tops).size).toBe(1);
    });

    it('gives every button a name', async () => {
        const element = await open('<p>a</p>');
        for (const button of element.shadowRoot?.querySelectorAll('.tool') ?? []) {
            const name = button.getAttribute('aria-label') ?? button.textContent?.trim() ?? '';
            expect(name).toMatch(/^[A-Z]/);
            expect(name).not.toContain('html.editor');
        }
    });
});
