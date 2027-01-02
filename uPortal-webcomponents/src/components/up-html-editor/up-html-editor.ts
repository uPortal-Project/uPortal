import { Editor, getMarkRange, type JSONContent } from '@tiptap/core';
import {
    AllSelection,
    NodeSelection,
    Selection,
    TextSelection,
    type EditorState,
    type SelectionBookmark,
    type Transaction,
} from '@tiptap/pm/state';
import { findTable } from '@tiptap/pm/tables';
import {
    css,
    html,
    nothing,
    type PropertyDeclarations,
    type PropertyValues,
    type TemplateResult,
} from 'lit';
import { keyed } from 'lit/directives/keyed.js';
import type { Messages } from '../../lib/i18n';
import { isComposing } from '../../lib/keyboard';
import { UpElement } from '../../lib/up-element';
import { ActorController } from '../../state/actor-controller';
import { isAlternativeText, isLinkAddress, isNewImageAddress, normalizeAddress } from './addresses';
import { checkContent, mergeLost, type LostPart } from './content-check';
import {
    cleanContent,
    contentExtensions,
    parseContent,
    positive,
    serializeContent,
} from './content-schema';
import { formatSource } from './format-source';
import { HTML_EDITOR_MESSAGES } from './messages';
import type { SourceView } from './source-view';
import { toolbarGroups, type ToolbarButton } from './toolbar';
import { htmlEditorMachine, type DialogName } from './up-html-editor.machine';

interface DialogTarget {
    /** Another one each time a dialog opens, so that its fields start afresh. */
    readonly key: symbol;
    readonly selection: SelectionBookmark;
    /** Nothing was selected, so that there is nothing to lose. */
    readonly empty: boolean;
    /** Where the table of a caption is. */
    readonly table: number | undefined;
    readonly attributes: DialogValues;
}

type DialogValues = Readonly<Record<string, string | number | null | undefined>>;

/** What a dialog changes: the whole link around the cursor, or what is selected. */
function targetSelection(editor: Editor, dialog: DialogName): Selection {
    const { doc, schema, selection } = editor.state;
    const link = schema.marks['link'];
    // A cursor beside a link is not in it, and gets a new one
    if (dialog === 'link' && selection.empty && link && editor.isActive('link')) {
        const range = getMarkRange(selection.$from, link);
        return range ? TextSelection.create(doc, range.from, range.to) : selection;
    }
    // Text that is added later isn't selected
    return selection instanceof AllSelection
        ? TextSelection.between(selection.$from, selection.$to)
        : selection;
}

/** The table around the selection, or the first one in it. */
function selectedTable({ doc, selection }: EditorState): number | undefined {
    let table = findTable(selection.$from)?.pos;
    doc.nodesBetween(selection.from, selection.to, (node, position) => {
        if (node.type.name === 'table') {
            table ??= position;
        }
    });
    return table;
}

function openTarget(editor: Editor, dialog: DialogName): DialogTarget {
    const { state } = editor;
    const { selection } = state;
    const target = targetSelection(editor, dialog);
    const table = dialog === 'caption' ? selectedTable(state) : undefined;
    const image =
        selection instanceof NodeSelection && selection.node.type.name === 'image'
            ? selection.node.attrs
            : {};
    const attributes = {
        link: () => editor.getAttributes('link'),
        // Nothing for an image that isn't there yet
        image: () => image,
        caption: () => (table === undefined ? {} : (state.doc.nodeAt(table)?.attrs ?? {})),
    }[dialog]();
    return {
        key: Symbol(dialog),
        selection: target.getBookmark(),
        empty: target.empty,
        table,
        attributes,
    };
}

/** Details of the `up-content-changed` event. */
export interface ContentChangedDetail {
    html: string;
}

/**
 * An editor for the HTML of a form's text box.
 *
 * ```html
 * <up-html-editor context-path="/uPortal" label="Content">
 *   <textarea name="content">…</textarea>
 * </up-html-editor>
 * ```
 *
 * The text box stays in the page and holds the value that the form sends. Without the component it
 * is a plain text box for the HTML. With it, the box is hidden and gets the editor's HTML whenever
 * the content changes; content that nobody changes stays as it was stored.
 *
 * The editor writes only what `content-schema.ts` lists. A notice names what stored content has
 * besides, before a save removes it. The HTML view shows and takes HTML, and what is typed there
 * goes through the same schema.
 *
 * Keyboard: the toolbar is one stop for Tab, and arrow keys, Home and End move in it. Alt+F10 goes
 * from the text to the toolbar and Escape goes back. In a table Tab goes from cell to cell and
 * leaves after the last one; in a list it indents where that is possible.
 *
 * Attributes: those of {@link UpElement}, and `label`, the name of the text for screen readers.
 *
 * Events: `up-content-changed` with the new HTML.
 *
 * Styling: the parts `toolbar`, `text`, `source`, `dialog` and `notice`, and the custom properties
 * `--up-html-editor-border`, `--up-html-editor-toolbar-bg`, `--up-html-editor-pressed-bg`,
 * `--up-html-editor-min-size` and `--up-html-editor-max-size`.
 */
export class UpHtmlEditor extends UpElement {
    static override properties: PropertyDeclarations = {
        label: {},
    };

    static override styles = [
        ...UpElement.styles,
        css`
            :host {
                --_border: var(--up-html-editor-border, 1px solid var(--border-color));
                border: var(--_border);
            }

            /* The page's own styles must not show the text box again */
            ::slotted([hidden]) {
                display: none !important;
            }

            .toolbar {
                display: flex;
                flex-wrap: wrap;
                gap: var(--spacer-1);
                padding: var(--spacer-1);
                background: var(--up-html-editor-toolbar-bg, var(--bg-1));
                border-block-end: var(--_border);
            }

            .group {
                display: flex;
                flex-wrap: wrap;
                padding-inline-end: var(--spacer-1);
                border-inline-end: var(--_border);
            }

            .group:last-child {
                border-inline-end: 0;
            }

            .tool {
                min-inline-size: max(24px, calc(2 * var(--up-rem)));
                min-block-size: max(24px, calc(2 * var(--up-rem)));
                padding: 0 var(--spacer-1);
                color: inherit;
                white-space: nowrap;
                background: transparent;
                border: 1px solid transparent;
            }

            .tool:hover {
                border-color: currentColor;
            }

            .tool[aria-pressed='true'] {
                background: var(--up-html-editor-pressed-bg, var(--bg-3));
                border-color: currentColor;
            }

            .tool[aria-disabled='true'] {
                cursor: default;
                border-color: transparent;
                opacity: 0.5;
            }

            .tool:focus-visible {
                outline: 2px solid currentColor;
                outline-offset: 1px;
            }

            /* Symbols, not text: the button's name says what it does */
            .mirror-rtl {
                display: inline-block;
            }

            [data-glyph]::before {
                content: attr(data-glyph);
            }

            [data-tool='bold'] {
                font-weight: bold;
            }

            [data-tool='italic'] {
                font-style: italic;
            }

            [data-tool='strike'] {
                text-decoration: line-through;
            }

            .text,
            .source {
                min-block-size: var(--up-html-editor-min-size, calc(12 * var(--up-rem)));
                max-block-size: var(--up-html-editor-max-size, 70vh);
                overflow: auto;
            }

            .panel {
                display: grid;
                gap: var(--spacer-2);
                padding: var(--spacer-3);
                border-block-end: var(--_border);
            }

            .panel p {
                margin: 0;
            }

            .actions {
                display: flex;
                gap: var(--spacer-2);
            }

            .result {
                max-block-size: calc(20 * var(--up-rem));
                overflow: auto;
                white-space: pre-wrap;
            }

            .ProseMirror {
                position: relative;
                min-block-size: inherit;
                padding: var(--spacer-3);
                overflow-wrap: break-word;
                white-space: break-spaces;
                font-variant-ligatures: none;
            }

            .ProseMirror:focus-visible {
                outline: 2px solid currentColor;
                outline-offset: -2px;
            }

            .ProseMirror pre {
                white-space: pre-wrap;
            }

            .ProseMirror li {
                position: relative;
            }

            .ProseMirror li > p {
                margin-block-end: 0;
            }

            .ProseMirror img {
                max-inline-size: 100%;
            }

            .ProseMirror table {
                margin-block-end: var(--spacer-3);
                border-collapse: collapse;
            }

            .ProseMirror th,
            .ProseMirror td {
                min-inline-size: calc(3 * var(--up-rem));
                padding: var(--spacer-1) var(--spacer-2);
                border: 1px solid var(--border-color);
            }

            .ProseMirror :is(th, td) > p {
                margin: 0;
            }

            .ProseMirror .selectedCell,
            .ProseMirror .ProseMirror-selectednode {
                outline: 2px solid currentColor;
            }

            .ProseMirror-separator {
                display: inline;
            }

            .ProseMirror-gapcursor {
                position: absolute;
                display: none;
                pointer-events: none;
            }

            .ProseMirror-focused .ProseMirror-gapcursor {
                display: block;
            }

            .ProseMirror-gapcursor::after {
                position: absolute;
                inset-block-start: -2px;
                display: block;
                inline-size: 20px;
                border-block-start: 1px solid currentColor;
                content: '';
            }
        `,
    ];

    declare label: string | undefined;

    readonly #machine = new ActorController(this, htmlEditorMachine);
    #editor: Editor | undefined;
    #sourceView: SourceView | undefined;
    /** The HTML of the content as the form would send it. */
    #value = '';
    /** The text box whose content is being edited. */
    #box: HTMLTextAreaElement | null | undefined;
    /** What a save loses of the stored content, whatever is edited meanwhile. */
    #lost: readonly LostPart[] = [];
    /** The text and the selection while the element is moved in the page. */
    #moved: { doc: JSONContent; selection: unknown } | undefined;
    /** The position of the toolbar's button that Tab goes to. */
    #tool = 0;
    /** What the open dialog changes, whatever is selected or typed meanwhile. */
    #target: DialogTarget | undefined;
    /** The target whose dialog has got the focus. */
    #focused: DialogTarget['key'] | undefined;
    /** The page's form is being sent, so the focus stays where it is. */
    #sending = false;
    /** The document or shadow root of the element, where the events of the page's form end. */
    #root: Node | undefined;
    #sourceFailed = false;

    constructor() {
        super();
        // In a window around the editor, Escape would close it and lose what was typed
        this.addEventListener('keydown', (event) => {
            if (event.key === 'Escape') {
                event.stopPropagation();
            }
        });
    }

    /** The content's HTML, as stored until someone changes it. */
    get value(): string {
        return this.#value;
    }

    protected override get defaultMessages(): Messages {
        return HTML_EDITOR_MESSAGES;
    }

    #text(key: string, ...args: (string | number)[]): string {
        return this.msg(`html.editor.${key}`, ...args);
    }

    get #textarea(): HTMLTextAreaElement | null {
        return this.querySelector('textarea');
    }

    override connectedCallback(): void {
        super.connectedCallback();
        document.addEventListener('DOMContentLoaded', this.#pageParsed);
        this.#root = this.getRootNode();
        this.#root.addEventListener('reset', this.#pageReset);
        this.#root.addEventListener('submit', this.#pageSubmit, { capture: true });
        this.requestUpdate();
    }

    override disconnectedCallback(): void {
        super.disconnectedCallback();
        document.removeEventListener('DOMContentLoaded', this.#pageParsed);
        this.#root?.removeEventListener('reset', this.#pageReset);
        this.#root?.removeEventListener('submit', this.#pageSubmit, { capture: true });
        if (this.#editor !== undefined) {
            const { doc, selection } = this.#editor.state;
            // oxlint-disable-next-line typescript/no-unsafe-type-assertion -- its own JSON
            this.#moved = { doc: doc.toJSON() as JSONContent, selection: selection.toJSON() };
        }
        this.#editor?.destroy();
        this.#editor = undefined;
        this.#sourceView?.destroy();
        this.#sourceView = undefined;
    }

    protected override updated(changed: PropertyValues<this>): void {
        super.updated(changed);
        // Until the page is parsed, the text box may hold only a part of its content
        if (!this.isConnected || document.readyState === 'loading') {
            return;
        }
        if (this.#box === undefined) {
            this.#take();
        }
        if (this.#editor === undefined) {
            this.#editor = this.#createEditor();
            // The toolbar shows the state of the editor, which exists only now
            this.requestUpdate();
        }
        const { context } = this.#machine.snapshot;
        if (this.#machine.snapshot.matches({ editing: { source: 'shown' } })) {
            this.#showSource();
        }
        const key = this.#target?.key;
        if (key !== undefined && key !== this.#focused) {
            this.renderRoot.querySelector<HTMLElement>('.panel input')?.focus();
        }
        this.#focused = key;
        if (context.sourceFailed && !this.#sourceFailed && this.#hasFocus()) {
            this.renderRoot.querySelector<HTMLElement>('[data-tool="source"]')?.focus();
        }
        this.#sourceFailed = context.sourceFailed;
        this.#editor.view.dom.setAttribute('aria-label', this.label || this.#text('label'));
        this.#sourceView?.label(this.#text('source.label'));
    }

    /** Whether nobody has moved on to something else on the page or in the editor. */
    #hasFocus(): boolean {
        let active = document.activeElement;
        while (active !== null && active !== this && active.shadowRoot?.activeElement) {
            active = active.shadowRoot.activeElement;
        }
        if (active !== this) {
            return active === null || active === document.body;
        }
        const inside = this.shadowRoot?.activeElement ?? null;
        return inside === null || inside.closest('.toolbar') !== null;
    }

    /** Takes the content of the text box: at the start, and when there is another one. */
    #take(): void {
        const textarea = this.#textarea;
        this.#box = textarea;
        if (textarea !== null) {
            textarea.hidden = true;
        }
        this.#value = textarea?.value ?? '';
        this.#lost = checkContent(this.#value).lost;
        this.#machine.send({ type: 'content.checked', lost: this.#lost });
    }

    /** Takes the content again and shows it. */
    #retake(): void {
        this.#take();
        this.#moved = undefined;
        this.#dropTarget();
        // Another editor, so that undo doesn't bring back what is no longer there
        this.#editor?.destroy();
        this.#editor = undefined;
        this.#sourceView?.destroy();
        this.#sourceView = undefined;
        this.requestUpdate();
    }

    readonly #pageParsed = (): void => {
        this.requestUpdate();
    };

    readonly #slotChanged = (): void => {
        const textarea = this.#textarea;
        if (this.#box !== undefined && textarea !== null && textarea !== this.#box) {
            this.#retake();
        }
    };

    readonly #pageReset = (event: Event): void => {
        if (event.target === this.#box?.form) {
            // The form's fields change after the event
            setTimeout(() => {
                if (this.isConnected && this.#box?.value !== this.#value) {
                    this.#retake();
                }
            });
        }
    };

    /** Applies what was typed in an open dialog, or stops the page's form when that is refused. */
    readonly #pageSubmit = (event: Event): void => {
        const panel = this.renderRoot.querySelector<HTMLFormElement>('.panel');
        if (event.target !== this.#box?.form || panel === null) {
            return;
        }
        const fields = [...panel.querySelectorAll('input')];
        if (fields.some((field) => field.value !== field.defaultValue)) {
            this.#sending = true;
            panel.requestSubmit();
            this.#sending = false;
            if (this.#target !== undefined) {
                event.preventDefault();
                event.stopImmediatePropagation();
                void this.updateComplete.then(() => {
                    panel.querySelector<HTMLElement>('[aria-invalid]')?.focus();
                });
            }
        }
    };

    #createEditor(): Editor {
        const moved = this.#moved;
        this.#moved = undefined;
        const editor = new Editor({
            element: this.#place('.text'),
            extensions: contentExtensions,
            content: moved?.doc ?? parseContent(this.#value).toJSON(),
            // The component's own styles hold what the editor needs; the page's head stays as it is
            injectCSS: false,
            editorProps: {
                attributes: {
                    role: 'textbox',
                    'aria-multiline': 'true',
                    'aria-describedby': 'keys',
                },
            },
            onTransaction: ({ transaction, appendedTransactions }) => {
                for (const each of [transaction, ...appendedTransactions]) {
                    this.#follow(each);
                }
                this.requestUpdate();
            },
            onUpdate: ({ editor: { state } }) => {
                this.#write(serializeContent(state.doc));
            },
        });
        if (moved !== undefined) {
            const { state, view } = editor;
            view.dispatch(state.tr.setSelection(Selection.fromJSON(state.doc, moved.selection)));
        }
        return editor;
    }

    #place(selector: string): HTMLElement {
        const place = this.renderRoot.querySelector<HTMLElement>(selector);
        if (place === null) {
            throw new Error(`up-html-editor has no ${selector}`);
        }
        return place;
    }

    #write(value: string): void {
        this.#value = value;
        if (this.#box) {
            this.#box.value = value;
        }
        this.emit('up-content-changed', { html: value } satisfies ContentChangedDetail);
    }

    #showSource(): void {
        const root = this.shadowRoot;
        const { sourceView } = this.#machine.snapshot.context;
        if (root === null || sourceView === undefined || this.#sourceView !== undefined) {
            return;
        }
        this.#sourceView = sourceView.createSourceView({
            parent: this.#place('.source'),
            root,
            text: formatSource(cleanContent(this.#value)),
            changed: (text) => {
                const { html: written, lost } = checkContent(text);
                this.#write(written);
                this.#machine.send({
                    type: 'content.checked',
                    lost: mergeLost([...this.#lost, ...lost]),
                });
            },
        });
        if (this.#hasFocus()) {
            this.#sourceView.focus();
        }
    }

    #hideSource(): void {
        this.#sourceView?.destroy();
        this.#sourceView = undefined;
        this.#machine.send({ type: 'source.hide' });
        this.#machine.send({ type: 'content.checked', lost: this.#lost });
        const editor = this.#editor;
        const content = parseContent(this.#value);
        if (
            editor !== undefined &&
            serializeContent(editor.state.doc) !== serializeContent(content)
        ) {
            editor.commands.setContent(content.toJSON(), { emitUpdate: false });
        }
        void this.updateComplete.then(() => editor?.commands.focus());
    }

    readonly #textKeydown = (event: KeyboardEvent): void => {
        if (!isComposing(event) && event.altKey && event.key === 'F10') {
            event.preventDefault();
            this.#tools()[this.#tool]?.focus();
        }
    };

    #tools(): HTMLElement[] {
        return [...this.renderRoot.querySelectorAll<HTMLElement>('.tool')];
    }

    /**
     * Makes the editor read the current selection before the focus leaves the text. On a busy page,
     * the browser's own event can come after the click, and the button would then act on the old
     * selection.
     */
    readonly #toolbarMousedown = (): void => {
        document.dispatchEvent(new Event('selectionchange'));
    };

    readonly #toolbarKeydown = (event: KeyboardEvent): void => {
        const tools = this.#tools();
        const last = tools.length - 1;
        const forward = this.dir === 'rtl' ? 'ArrowLeft' : 'ArrowRight';
        const back = this.dir === 'rtl' ? 'ArrowRight' : 'ArrowLeft';
        const moves: Record<string, number> = {
            [forward]: this.#tool === last ? 0 : this.#tool + 1,
            [back]: this.#tool === 0 ? last : this.#tool - 1,
            Home: 0,
            End: last,
        };
        const target = moves[event.key];
        if (target !== undefined) {
            event.preventDefault();
            this.#tool = target;
            tools[target]?.focus();
            this.requestUpdate();
        } else if (event.key === 'Escape') {
            event.preventDefault();
            if (this.#sourceView === undefined) {
                this.#editor?.commands.focus();
            } else {
                this.#sourceView.focus();
            }
        } else if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
            // WebKit would move the cursor in the text, and the focus with it
            event.preventDefault();
        }
    };

    /**
     * In WebKit the selection in the text still takes what is typed while something else has the
     * focus, such as a button of the toolbar. This event comes before each change, by a key or not.
     */
    readonly #textBeforeinput = (event: InputEvent): void => {
        if (!this.shadowRoot?.activeElement?.closest('.text')) {
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    };

    #use(button: ToolbarButton, editor: Editor, index: number): void {
        this.#tool = index;
        if (button.enabled?.(editor) === false) {
            return;
        }
        if (button.dialog !== undefined) {
            this.#machine.send({ type: 'dialog.open', dialog: button.dialog });
            this.#target = openTarget(editor, button.dialog);
            this.requestUpdate();
            return;
        }
        button.run?.(editor.chain().focus()).run();
    }

    /** Keeps the target of the open dialog in place, or closes the dialog when it is deleted. */
    #follow({ mapping, before, doc }: Transaction): void {
        const target = this.#target;
        if (target === undefined || mapping.maps.length === 0) {
            return;
        }
        let selection = target.selection.map(mapping);
        const old = target.selection.resolve(before);
        if (old instanceof TextSelection && !old.empty) {
            // What is typed at its ends isn't a part of it
            const from = mapping.map(old.from, 1);
            const to = Math.max(from, mapping.map(old.to, -1));
            selection = TextSelection.create(doc, from, to).getBookmark();
        }
        const { table } = target;
        const deleted =
            table === undefined
                ? !target.empty && selection.resolve(doc).empty
                : mapping.mapResult(table + 1).deletedAcross;
        if (deleted) {
            this.#dropTarget();
        } else {
            this.#target = {
                ...target,
                selection,
                table: table === undefined ? undefined : mapping.map(table),
            };
        }
    }

    #dropTarget(): void {
        this.#target = undefined;
        this.#machine.send({ type: 'dialog.close' });
    }

    #closeDialog(): void {
        this.#dropTarget();
        if (!this.#sending) {
            this.#editor?.commands.focus();
        }
    }

    readonly #dialogKeydown = (event: KeyboardEvent): void => {
        if (event.key === 'Escape' && !isComposing(event)) {
            event.preventDefault();
            this.#closeDialog();
        }
    };

    #submit(event: SubmitEvent, apply: (field: (name: string) => string) => boolean): void {
        event.preventDefault();
        const form = event.currentTarget;
        const data = form instanceof HTMLFormElement ? new FormData(form) : new FormData();
        const done = apply((name) => {
            const value = data.get(name);
            return typeof value === 'string' ? value : '';
        });
        if (done) {
            this.#closeDialog();
        }
    }

    /** Selects again what was selected when the dialog opened. */
    #selectTarget(): void {
        const { state, view } = this.#editor ?? {};
        if (state !== undefined && this.#target !== undefined) {
            view?.dispatch(state.tr.setSelection(this.#target.selection.resolve(state.doc)));
        }
    }

    #applyLink(field: (name: string) => string): boolean {
        const href = normalizeAddress(field('address'));
        if (!isLinkAddress(href)) {
            this.#machine.send({ type: 'dialog.refuse', refusal: 'link-address' });
            return false;
        }
        this.#selectTarget();
        const editor = this.#editor;
        const mark = { type: 'link', attrs: { href } };
        if (editor?.state.selection.empty === true && !editor.isActive('link')) {
            editor.commands.insertContent({ type: 'text', text: href, marks: [mark] });
        } else {
            editor?.chain().extendMarkRange('link').setMark('link', { href }).run();
        }
        return true;
    }

    #applyImage(field: (name: string) => string): boolean {
        const src = normalizeAddress(field('address'));
        const alt = field('description').trim();
        const { attributes } = this.#target ?? {};
        if (!isNewImageAddress(src) && src !== attributes?.['src']) {
            this.#machine.send({ type: 'dialog.refuse', refusal: 'image-address' });
            return false;
        }
        if (!isAlternativeText(alt)) {
            this.#machine.send({ type: 'dialog.refuse', refusal: 'image-description' });
            return false;
        }
        const attrs = {
            src,
            alt,
            width: positive(field('width')),
            height: positive(field('height')),
        };
        this.#selectTarget();
        const editor = this.#editor;
        if (attributes?.['src'] === undefined) {
            editor?.commands.insertContent({ type: 'image', attrs });
        } else {
            editor?.commands.updateAttributes('image', attrs);
        }
        return true;
    }

    #applyCaption(field: (name: string) => string): boolean {
        const { state, view } = this.#editor ?? {};
        const table = this.#target?.table;
        if (state !== undefined && table !== undefined) {
            view?.dispatch(state.tr.setNodeAttribute(table, 'caption', field('caption').trim()));
        }
        return true;
    }

    override render(): TemplateResult {
        const snapshot = this.#machine.snapshot;
        const source = snapshot.matches({ editing: 'source' });
        return html`
            <div
                class="toolbar"
                part="toolbar"
                role="toolbar"
                aria-label=${this.#text('toolbar')}
                @mousedown=${this.#toolbarMousedown}
                @keydown=${this.#toolbarKeydown}
            >
                ${source ? this.#renderSourceTool() : this.#renderTools()}
            </div>
            ${keyed(this.#target?.key, this.#renderDialog())} ${this.#renderNotice()}
            <p id="keys" class="visually-hidden">${this.#text('keys')}</p>
            <div
                class="text"
                part="text"
                ?hidden=${source}
                @keydown=${this.#textKeydown}
                @beforeinput=${{ handleEvent: this.#textBeforeinput, capture: true }}
            ></div>
            <div
                class="source"
                part="source"
                dir="ltr"
                aria-busy=${snapshot.matches({ editing: { source: 'loading' } }) ? 'true' : nothing}
                ?hidden=${!source}
                @keydown=${this.#textKeydown}
            ></div>
            <slot @slotchange=${this.#slotChanged}></slot>
        `;
    }

    #renderTools(): TemplateResult | typeof nothing {
        const editor = this.#editor;
        if (editor === undefined) {
            return nothing;
        }
        const groups = toolbarGroups(editor);
        const count = groups.reduce((sum, group) => sum + group.length, 1);
        this.#tool = Math.min(this.#tool, count - 1);
        let index = 0;
        return html`${groups.map(
                (group) =>
                    html`<div class="group">
                        ${group.map((button) => this.#renderTool(button, editor, index++))}
                    </div>`,
            )}
            <div class="group">
                <button
                    type="button"
                    class="tool"
                    data-tool="source"
                    tabindex=${this.#tool === count - 1 ? 0 : -1}
                    @click=${() => {
                        this.#tool = 0;
                        this.#target = undefined;
                        this.#machine.send({ type: 'source.show' });
                    }}
                >
                    ${this.#text('source')}
                </button>
            </div>`;
    }

    #renderTool(button: ToolbarButton, editor: Editor, index: number): TemplateResult {
        const name = this.#text(
            button.message,
            ...(button.argument === undefined ? [] : [button.argument]),
        );
        const pressed = button.pressed?.(editor);
        return html`<button
            type="button"
            class="tool"
            data-tool=${button.name}
            title=${name}
            aria-label=${name}
            aria-pressed=${pressed === undefined ? nothing : String(pressed)}
            aria-disabled=${button.enabled?.(editor) === false ? 'true' : nothing}
            tabindex=${index === this.#tool ? 0 : -1}
            @click=${() => {
                this.#use(button, editor, index);
            }}
        >
            <span
                aria-hidden="true"
                class=${button.mirrored === true ? 'mirror-rtl' : nothing}
                data-glyph=${button.glyph}
            ></span>
        </button>`;
    }

    #renderSourceTool(): TemplateResult {
        return html`<button
            type="button"
            class="tool"
            data-tool="source-done"
            @click=${() => {
                this.#hideSource();
            }}
        >
            ${this.#text('source.done')}
        </button>`;
    }

    #renderDialog(): TemplateResult | typeof nothing {
        const snapshot = this.#machine.snapshot;
        const attributes = this.#target?.attributes ?? {};
        if (snapshot.matches({ editing: { dialog: 'link' } })) {
            return this.#renderPanel(
                'link',
                (field) => this.#applyLink(field),
                this.#renderField('address', 'address', attributes['href']),
            );
        }
        if (snapshot.matches({ editing: { dialog: 'image' } })) {
            return this.#renderPanel(
                'image',
                (field) => this.#applyImage(field),
                html`${this.#renderField('address', 'address', attributes['src'])}
                    ${this.#renderField('description', 'description', attributes['alt'])}
                    <p id="help">${this.#text('description.help')}</p>
                    ${this.#renderField('width', 'width', attributes['width'], 'number')}
                    ${this.#renderField('height', 'height', attributes['height'], 'number')}`,
            );
        }
        if (snapshot.matches({ editing: { dialog: 'caption' } })) {
            return this.#renderPanel(
                'caption',
                (field) => this.#applyCaption(field),
                this.#renderField('caption', 'caption', attributes['caption']),
            );
        }
        return nothing;
    }

    #renderPanel(
        dialog: DialogName,
        apply: (field: (name: string) => string) => boolean,
        fields: TemplateResult,
    ): TemplateResult {
        const { refusal } = this.#machine.snapshot.context;
        return html`<form
            class="panel"
            part="dialog"
            data-dialog=${dialog}
            aria-label=${this.#text(dialog)}
            novalidate
            @keydown=${this.#dialogKeydown}
            @submit=${(event: SubmitEvent) => {
                this.#submit(event, apply);
            }}
        >
            ${fields}
            ${
                refusal === undefined
                    ? nothing
                    : html`<p id="refusal" class="alert theme-danger" role="alert">
                          ${this.#text(`refuse.${refusal}`)}
                      </p>`
            }
            <div class="actions">
                <button type="submit" class="btn-solid theme-primary btn-sm">
                    ${this.#text('apply')}
                </button>
                <button
                    type="button"
                    class="btn-outline theme-secondary btn-sm cancel"
                    @click=${() => {
                        this.#closeDialog();
                    }}
                >
                    ${this.#text('cancel')}
                </button>
            </div>
        </form>`;
    }

    #renderField(
        name: string,
        message: string,
        value: DialogValues[string],
        type = 'text',
    ): TemplateResult {
        const { refusal } = this.#machine.snapshot.context;
        const refused =
            (name === 'address' && refusal !== undefined && refusal !== 'image-description') ||
            (name === 'description' && refusal === 'image-description');
        const describedBy = [
            ...(name === 'description' ? ['help'] : []),
            ...(refused ? ['refusal'] : []),
        ].join(' ');
        return html`<label class="form-label" for=${name}>${this.#text(message)}</label>
            <input
                class="form-control"
                id=${name}
                name=${name}
                type=${type}
                dir=${name === 'address' ? 'ltr' : nothing}
                min=${type === 'number' ? 1 : nothing}
                autocomplete="off"
                aria-invalid=${refused ? 'true' : nothing}
                aria-describedby=${describedBy || nothing}
                .defaultValue=${String(value ?? '')}
            />`;
    }

    #renderNotice(): TemplateResult {
        const snapshot = this.#machine.snapshot;
        const { lost, sourceFailed } = snapshot.context;
        const loses = !snapshot.matches({ notice: 'none' });
        const open = snapshot.matches({ notice: 'list' });
        return html`${
                sourceFailed
                    ? html`<div class="panel alert theme-danger failure" role="alert">
                          <p>${this.#text('source.fail')}</p>
                      </div>`
                    : nothing
            }
            <div
                class=${loses ? 'panel alert theme-warning' : nothing}
                part=${loses ? 'notice' : nothing}
            >
                <div role="status">${loses ? html`<p>${this.#text('notice')}</p>` : nothing}</div>
                ${loses ? this.#renderLost(lost, open) : nothing}
            </div>`;
    }

    #renderLost(lost: readonly LostPart[], open: boolean): TemplateResult {
        return html`<div class="actions">
                <button
                    type="button"
                    class="btn-outline theme-secondary btn-sm lost-toggle"
                    aria-expanded=${open ? 'true' : 'false'}
                    @click=${() => {
                        this.#machine.send({ type: 'notice.toggle' });
                    }}
                >
                    ${this.#text(open ? 'notice.hide' : 'notice.show')}
                </button>
            </div>
            ${
                open
                    ? html`<ul class="lost">
                              ${lost.map((part) => html`<li>${this.#describe(part)}</li>`)}
                          </ul>
                          <p id="result-label">${this.#text('result')}</p>
                          <pre
                              class="result"
                              dir="ltr"
                              tabindex="0"
                              role="region"
                              aria-labelledby="result-label"
                          >
${formatSource(cleanContent(this.#value))}</pre>`
                    : nothing
            }`;
    }

    #describe({ kind, name, on = '', count }: LostPart): string {
        switch (kind) {
            case 'element':
                return this.#text('lost.element', name, count);
            case 'attribute':
                return this.#text('lost.attribute', name, on, count);
            case 'text':
                return this.#text('lost.text', name);
            default:
                return this.#text('lost.nesting');
        }
    }
}

if (!customElements.get('up-html-editor')) {
    customElements.define('up-html-editor', UpHtmlEditor);
}

declare global {
    interface HTMLElementTagNameMap {
        'up-html-editor': UpHtmlEditor;
    }
}
