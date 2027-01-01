/**
 * The source view: CodeMirror with HTML highlighting. The element loads this module when the view
 * is first shown, so a page that only formats text doesn't load it.
 */
import { defaultKeymap, history, historyKeymap } from '@codemirror/commands';
import { html } from '@codemirror/lang-html';
import { defaultHighlightStyle, syntaxHighlighting } from '@codemirror/language';
import { EditorState } from '@codemirror/state';
import { drawSelection, EditorView, keymap, lineNumbers } from '@codemirror/view';

export interface SourceViewOptions {
    readonly parent: HTMLElement;
    readonly root: ShadowRoot;
    readonly text: string;
    readonly changed: (text: string) => void;
}

export interface SourceView {
    readonly label: (label: string) => void;
    readonly focus: () => void;
    readonly destroy: () => void;
}

export function createSourceView(options: SourceViewOptions): SourceView {
    const view = new EditorView({
        parent: options.parent,
        root: options.root,
        state: EditorState.create({
            doc: options.text,
            extensions: [
                lineNumbers(),
                history(),
                drawSelection(),
                EditorView.lineWrapping,
                html({ autoCloseTags: false }),
                syntaxHighlighting(defaultHighlightStyle, { fallback: true }),
                // No binding for Tab: it moves the focus on, as everywhere else on the page
                keymap.of([...defaultKeymap, ...historyKeymap]),
                EditorView.updateListener.of((update) => {
                    if (update.docChanged) {
                        options.changed(update.state.doc.toString());
                    }
                }),
            ],
        }),
    });
    return {
        label: (label) => {
            if (view.contentDOM.getAttribute('aria-label') !== label) {
                view.contentDOM.setAttribute('aria-label', label);
            }
        },
        focus: () => {
            view.focus();
        },
        destroy: () => {
            view.destroy();
        },
    };
}
