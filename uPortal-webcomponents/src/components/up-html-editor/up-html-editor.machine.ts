/**
 * The states of `<up-html-editor>`, as an XState machine (MOD-D31).
 *
 * A pure module: no DOM. The text itself lives in the two editors, which the element drives; the
 * machine knows which of them shows, which dialog is open and what a save would lose.
 *
 * ```
 * editing
 *   writing          the formatted text and its toolbar
 *   dialog           the same with a dialog
 *     link           for a link's address
 *     image          for an image
 *     caption        for a table's caption
 *   source           the HTML; the toolbar only leads back
 *     loading        its module is on the way; a failure leads back to writing
 *     shown
 * notice
 *   none             a save loses nothing
 *   short            a save loses something: a sentence and a button for the list
 *   list             the same with the list and the HTML that a save writes
 * ```
 */
import { assign, fromPromise, setup, stateIn } from 'xstate';
import type { LostPart } from './content-check';
import { loadSourceView } from './load-source-view';
import type * as SourceViewModule from './source-view';

export type DialogName = 'link' | 'image' | 'caption';

/** Why a dialog refuses its values. */
export type Refusal = 'link-address' | 'image-address' | 'image-description';

export interface HtmlEditorContext {
    /** What a save loses of the stored content, and of the HTML that is being typed. */
    lost: readonly LostPart[];
    refusal: Refusal | undefined;
    /** The HTML view couldn't be loaded. */
    sourceFailed: boolean;
    sourceView: typeof SourceViewModule | undefined;
}

export type HtmlEditorEvent =
    | { type: 'dialog.open'; dialog: DialogName }
    | { type: 'dialog.refuse'; refusal: Refusal }
    | { type: 'dialog.close' }
    | { type: 'source.show' }
    | { type: 'source.hide' }
    /** Content was opened, or typed in the source view. */
    | { type: 'content.checked'; lost: readonly LostPart[] }
    | { type: 'notice.toggle' };

export const htmlEditorMachine = setup({
    // oxlint-disable-next-line typescript/no-unnecessary-type-assertion, typescript/no-unsafe-type-assertion -- XState reads the machine's types from it
    types: {} as {
        context: HtmlEditorContext;
        events: HtmlEditorEvent;
    },
    actors: { loadSourceView: fromPromise(() => loadSourceView()) },
    guards: {
        opens: (_, params: { opened: DialogName; dialog: DialogName }) =>
            params.opened === params.dialog,
        losesNothing: (_, { lost }: { lost: readonly LostPart[] }) => lost.length === 0,
    },
    actions: {
        check: assign((_, { lost }: { lost: readonly LostPart[] }) => ({ lost })),
        accept: assign({ refusal: undefined, sourceFailed: false }),
        refuse: assign((_, { refusal }: { refusal: Refusal }) => ({ refusal })),
        fail: assign({ sourceFailed: true }),
    },
}).createMachine({
    id: 'htmlEditor',
    type: 'parallel',
    context: { lost: [], refusal: undefined, sourceFailed: false, sourceView: undefined },
    states: {
        editing: {
            initial: 'writing',
            on: {
                'dialog.open': [
                    {
                        guard: {
                            type: 'opens',
                            params: ({ event }) => ({ opened: event.dialog, dialog: 'link' }),
                        },
                        target: '.dialog.link',
                        actions: 'accept',
                    },
                    {
                        guard: {
                            type: 'opens',
                            params: ({ event }) => ({ opened: event.dialog, dialog: 'image' }),
                        },
                        target: '.dialog.image',
                        actions: 'accept',
                    },
                    { target: '.dialog.caption', actions: 'accept' },
                ],
                'source.show': { target: '.source', actions: 'accept' },
            },
            states: {
                writing: {},
                dialog: {
                    initial: 'link',
                    on: {
                        'dialog.refuse': {
                            actions: {
                                type: 'refuse',
                                params: ({ event }) => ({ refusal: event.refusal }),
                            },
                        },
                        'dialog.close': { target: 'writing', actions: 'accept' },
                    },
                    states: { link: {}, image: {}, caption: {} },
                },
                source: {
                    initial: 'loading',
                    on: {
                        // The buttons for these are not there
                        'dialog.open': {},
                        'source.show': {},
                        'source.hide': 'writing',
                    },
                    states: {
                        loading: {
                            invoke: {
                                id: 'loadSourceView',
                                src: 'loadSourceView',
                                onDone: {
                                    target: 'shown',
                                    actions: assign({ sourceView: ({ event }) => event.output }),
                                },
                                onError: {
                                    target: '#htmlEditor.editing.writing',
                                    actions: 'fail',
                                },
                            },
                        },
                        shown: {},
                    },
                },
            },
        },
        notice: {
            initial: 'none',
            on: {
                'content.checked': [
                    {
                        guard: {
                            type: 'losesNothing',
                            params: ({ event }) => ({ lost: event.lost }),
                        },
                        target: '.none',
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                    {
                        // Typing in the source view keeps an open list open
                        guard: stateIn({ notice: 'list' }),
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                    {
                        target: '.short',
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                ],
            },
            states: {
                none: {},
                short: { on: { 'notice.toggle': 'list' } },
                list: { on: { 'notice.toggle': 'short' } },
            },
        },
    },
});

export type HtmlEditorMachine = typeof htmlEditorMachine;
