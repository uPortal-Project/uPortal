/**
 * Model-based tests: @xstate/graph walks the editor's machine and the real `<up-html-editor>`
 * replays each path in Chromium. After every step the toolbar, the dialogs, the HTML view, the
 * notice and the focus must match the machine's state, and axe must find nothing in the state the
 * path reaches.
 */
import { getShortestPaths, type StatePath } from '@xstate/graph';
import { afterEach, describe, expect, it, vi } from 'vite-plus/test';
import { userEvent } from 'vite-plus/test/browser';
import type { SnapshotFrom } from 'xstate';
import { axeViolations } from '../../test-support/axe';
import { deferred, type Deferred } from '../../test-support/deferred';
import { cleanupFixtures, fixture } from '../../test-support/fixture';
import type { LostPart } from './content-check';
import * as sourceView from './source-view';
import './up-html-editor';
import type { UpHtmlEditor } from './up-html-editor';
import {
    htmlEditorMachine,
    type DialogName,
    type Refusal,
    type HtmlEditorEvent,
    type HtmlEditorMachine,
} from './up-html-editor.machine';

type Snapshot = SnapshotFrom<HtmlEditorMachine>;
type Path = StatePath<Snapshot, HtmlEditorEvent>;

const CELL = '<table><tbody><tr><td>a</td></tr></tbody></table>';
const LOST: LostPart[] = [{ kind: 'element', name: 'iframe', count: 1 }];
const DIALOGS: readonly DialogName[] = ['link', 'image', 'caption'];
const REFUSALS: Record<DialogName, readonly Refusal[]> = {
    link: ['link-address'],
    image: ['image-address', 'image-description'],
    caption: [],
};
/** What the module's loading ends with; the browser test settles the promise. */
type LoadEvent =
    | { type: 'xstate.done.actor.loadSourceView'; output: typeof sourceView }
    | { type: 'xstate.error.actor.loadSourceView'; error: unknown };

const loader = vi.hoisted(() => ({ load: (): Promise<unknown> => Promise.reject(new Error()) }));
vi.mock('./load-source-view', () => ({ loadSourceView: () => loader.load() }));
let load: Deferred<typeof sourceView>;

const openDialog = (snapshot: Snapshot): DialogName | undefined =>
    DIALOGS.find((dialog) => snapshot.matches({ editing: { dialog } }));

function eventsIn(snapshot: Snapshot): HtmlEditorEvent[] {
    const dialog = openDialog(snapshot);
    const loaded: LoadEvent[] = [
        { type: 'xstate.done.actor.loadSourceView', output: sourceView },
        { type: 'xstate.error.actor.loadSourceView', error: new Error('offline') },
    ];
    return [
        ...DIALOGS.map((name): HtmlEditorEvent => ({ type: 'dialog.open', dialog: name })),
        ...(dialog === undefined ? [] : REFUSALS[dialog]).map((refusal): HtmlEditorEvent => ({
            type: 'dialog.refuse',
            refusal,
        })),
        { type: 'dialog.close' },
        { type: 'source.show' },
        { type: 'source.hide' },
        { type: 'notice.toggle' },
        ...(loaded as unknown as HtmlEditorEvent[]),
    ];
}

const stateKey = ({ value, context }: Snapshot): string =>
    JSON.stringify([value, context.refusal, context.sourceFailed]);

/** The paths once the element has read the text box; content that loses nothing changes no state. */
function paths(lost?: LostPart[]): Path[] {
    const opened: HtmlEditorEvent[] = lost === undefined ? [] : [{ type: 'content.checked', lost }];
    return getShortestPaths(htmlEditorMachine, {
        events: (snapshot) => [...opened, ...eventsIn(snapshot)],
        serializeState: stateKey,
    }).filter((path) => lost === undefined || path.steps[1]?.event.type === 'content.checked');
}

/** What a person does on the path: everything but the start and the reading of the text box. */
function userSteps(path: Path): Path['steps'] {
    return path.steps.slice(1).filter(({ event }) => event.type !== 'content.checked');
}

function find(element: UpHtmlEditor, selector: string): HTMLElement {
    const found = element.shadowRoot?.querySelector<HTMLElement>(selector);
    if (!found) {
        throw new Error(`nothing matches ${selector}`);
    }
    return found;
}

/** Fills the open dialog with values that it refuses for this reason. */
async function refuse(element: UpHtmlEditor, refusal: Refusal): Promise<void> {
    const address = find(element, '[name="address"]');
    await userEvent.fill(address, refusal === 'image-description' ? '/i.png' : 'tel:1');
    if (refusal === 'image-description') {
        await userEvent.fill(find(element, '[name="description"]'), 'a < b');
    }
    await userEvent.click(find(element, '.panel [type="submit"]'));
}

async function replay(element: UpHtmlEditor, event: HtmlEditorEvent | LoadEvent): Promise<void> {
    switch (event.type) {
        case 'dialog.refuse':
            await refuse(element, event.refusal);
            return;
        case 'xstate.done.actor.loadSourceView':
            load.resolve(sourceView);
            await vi.waitFor(() => find(element, '.cm-content'));
            return;
        case 'xstate.error.actor.loadSourceView':
            load.reject(new Error('offline'));
            await vi.waitFor(() => find(element, '.failure'));
            return;
        case 'dialog.open':
            find(element, `[data-tool="${event.dialog}"]`).click();
            return;
        case 'dialog.close':
            await userEvent.click(find(element, '.cancel'));
            return;
        case 'source.show':
            await userEvent.click(find(element, '[data-tool="source"]'));
            return;
        case 'source.hide':
            await userEvent.click(find(element, '[data-tool="source-done"]'));
            return;
        case 'notice.toggle':
            await userEvent.click(find(element, '.lost-toggle'));
            return;
        default:
            throw new Error(`no way to replay ${event.type}`);
    }
}

function expectRendered(element: UpHtmlEditor, snapshot: Snapshot, opened = false): void {
    const root = element.shadowRoot;
    const source = snapshot.matches({ editing: 'source' });
    expect(find(element, '.text').checkVisibility()).toBe(!source);
    expect(find(element, '.source').checkVisibility()).toBe(source);
    expect(root?.querySelector('[data-tool="bold"]') === null).toBe(source);

    expect(find(element, '.source').getAttribute('aria-busy')).toBe(
        snapshot.matches({ editing: { source: 'loading' } }) ? 'true' : null,
    );
    expect(root?.querySelector('.cm-content') === null).toBe(
        !snapshot.matches({ editing: { source: 'shown' } }),
    );
    expect(root?.querySelector('.failure') === null).toBe(!snapshot.context.sourceFailed);

    const dialog = openDialog(snapshot);
    const panel = root?.querySelector<HTMLElement>('form.panel') ?? null;
    expect(panel?.dataset['dialog']).toBe(dialog);
    if (panel !== null && opened) {
        expect(panel.contains(root?.activeElement ?? null)).toBe(true);
    }

    const { refusal } = snapshot.context;
    expect(root?.querySelector('#refusal') === null).toBe(refusal === undefined);
    expect(root?.querySelector('[aria-invalid="true"]')?.getAttribute('name')).toBe(
        refusal && (refusal === 'image-description' ? 'description' : 'address'),
    );

    const toggle = root?.querySelector('.lost-toggle') ?? null;
    expect(toggle === null).toBe(snapshot.matches({ notice: 'none' }));
    if (toggle !== null) {
        const open = snapshot.matches({ notice: 'list' });
        expect(toggle.getAttribute('aria-expanded')).toBe(String(open));
        expect(root?.querySelector('.lost') !== null).toBe(open);
    }
}

function describePath(path: Path): string {
    const events = userSteps(path).map(({ event }) =>
        event.type === 'dialog.open' ? event.dialog : event.type,
    );
    return `${stateKey(path.state)} after ${events.join(' > ') || 'opening'}`;
}

async function walk(path: Path, content: string): Promise<UpHtmlEditor> {
    loader.load = () => {
        load = deferred();
        return load.promise;
    };
    const element = await fixture<UpHtmlEditor>(
        `<up-html-editor locale="en-US" label="Content"><textarea aria-label="HTML">${content.replaceAll('<', '&lt;')}</textarea></up-html-editor>`,
    );
    await vi.waitFor(() => find(element, '[data-tool="bold"]'));
    // Into the table's cell, where all three dialogs can open
    await userEvent.click(find(element, '.ProseMirror td'));
    await vi.waitFor(() => find(element, '[data-tool="caption"]'));
    await userSteps(path).reduce(async (previous, step) => {
        await previous;
        await replay(element, step.event);
        await vi.waitFor(() => {
            expectRendered(element, step.state, step.event.type === 'dialog.open');
        });
        if (step.event.type === 'source.hide') {
            await userEvent.click(find(element, '.ProseMirror td'));
        }
    }, Promise.resolve());
    expectRendered(element, path.state);
    return element;
}

afterEach(cleanupFixtures);

describe('up-html-editor model', () => {
    const clean = paths();
    const lossy = paths(LOST);

    it('reaches every state of the machine', () => {
        const values = new Set(
            [...clean, ...lossy].map((path) => JSON.stringify(path.state.value)),
        );
        const expected = [
            'writing',
            ...DIALOGS.map((dialog) => ({ dialog })),
            { source: 'loading' },
            { source: 'shown' },
        ].flatMap((editing) =>
            ['none', 'short', 'list'].map((notice) => JSON.stringify({ editing, notice })),
        );
        expect([...values].toSorted()).toEqual(expected.toSorted());
    });

    it.each(clean.map((path) => [describePath(path), path] as const))(
        'renders %s',
        async (_name, path) => {
            expect(await axeViolations(await walk(path, CELL))).toEqual([]);
        },
    );

    it.each(lossy.map((path) => [describePath(path), path] as const))(
        'renders %s',
        async (_name, path) => {
            const element = await walk(path, `${CELL}<iframe src="/f"></iframe>`);
            expect(await axeViolations(element)).toEqual([]);
        },
    );
});
