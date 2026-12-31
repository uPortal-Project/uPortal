/** The toolbar's buttons: what each shows, does, and when it is pressed or can be used. */
import type { ChainedCommands, Command, Editor } from '@tiptap/core';
import type { ResolvedPos } from '@tiptap/pm/model';
import { findTable } from '@tiptap/pm/tables';
import type { DialogName } from './up-html-editor.machine';

export interface ToolbarButton {
    readonly name: string;
    /** The message key after `html.editor.`; the button's name and tooltip. */
    readonly message: string;
    readonly argument?: number;
    /** What the button shows. */
    readonly glyph: string;
    /** Whether it points along the line, so it is mirrored in right-to-left locales. */
    readonly mirrored?: boolean;
    readonly run?: (chain: ChainedCommands) => ChainedCommands;
    readonly dialog?: DialogName;
    /** Whether the formatting is on at the selection; without it the button isn't a toggle. */
    readonly pressed?: (editor: Editor) => boolean;
    readonly enabled?: (editor: Editor) => boolean;
}

function hasHeaderRow(selected: ResolvedPos): boolean {
    const firstRow = findTable(selected)?.node.firstChild;
    return firstRow?.children.every((cell) => cell.type.name === 'tableHeader') === true;
}

/** Says of header cells that don't say it what they are for: those of a header row for a column. */
const scopeHeaders: Command = ({ tr }) => {
    const found = findTable(tr.selection.$from);
    const headerRow = hasHeaderRow(tr.selection.$from);
    found?.node.forEach((row, rowOffset, rowIndex) => {
        row.forEach((cell, cellOffset) => {
            if (cell.type.name === 'tableHeader' && cell.attrs['scope'] === null) {
                tr.setNodeAttribute(
                    found.start + rowOffset + 1 + cellOffset,
                    'scope',
                    headerRow && rowIndex === 0 ? 'col' : 'row',
                );
            }
        });
    });
    return true;
};

const mark = (name: string, glyph: string, type = name): ToolbarButton => ({
    name,
    message: name,
    glyph,
    run: (chain) => chain.toggleMark(type),
    pressed: (editor) => editor.isActive(type),
    enabled: (editor) => editor.can().toggleMark(type),
});

const heading = (level: 2 | 3 | 4): ToolbarButton => ({
    name: `heading-${level}`,
    message: 'heading',
    argument: level,
    glyph: `H${level}`,
    run: (chain) => chain.toggleHeading({ level }),
    pressed: (editor) => editor.isActive('heading', { level }),
});

const GROUPS: readonly (readonly ToolbarButton[])[] = [
    [
        {
            name: 'undo',
            message: 'undo',
            glyph: '↶',
            mirrored: true,
            run: (chain) => chain.undo(),
            enabled: (editor) => editor.can().undo(),
        },
        {
            name: 'redo',
            message: 'redo',
            glyph: '↷',
            mirrored: true,
            run: (chain) => chain.redo(),
            enabled: (editor) => editor.can().redo(),
        },
    ],
    [
        {
            name: 'paragraph',
            message: 'paragraph',
            glyph: '¶',
            run: (chain) => chain.setParagraph(),
            pressed: (editor) => editor.isActive('paragraph'),
        },
        heading(2),
        heading(3),
        heading(4),
    ],
    [
        mark('bold', 'B'),
        mark('italic', 'I'),
        mark('strike', 'S'),
        mark('code', '</>'),
        mark('subscript', 'x₂'),
        mark('superscript', 'x²'),
        {
            name: 'clear',
            message: 'clear',
            glyph: 'T×',
            run: (chain) => chain.unsetAllMarks().clearNodes(),
        },
    ],
    [
        {
            name: 'bullet-list',
            message: 'bullet.list',
            glyph: '•≡',
            run: (chain) => chain.toggleBulletList(),
            pressed: (editor) => editor.isActive('bulletList'),
        },
        {
            name: 'ordered-list',
            message: 'ordered.list',
            glyph: '1≡',
            run: (chain) => chain.toggleOrderedList(),
            pressed: (editor) => editor.isActive('orderedList'),
        },
        {
            name: 'outdent',
            message: 'outdent',
            glyph: '⇤',
            mirrored: true,
            run: (chain) => chain.liftListItem('listItem'),
            enabled: (editor) => editor.can().liftListItem('listItem'),
        },
        {
            name: 'indent',
            message: 'indent',
            glyph: '⇥',
            mirrored: true,
            run: (chain) => chain.sinkListItem('listItem'),
            enabled: (editor) => editor.can().sinkListItem('listItem'),
        },
        {
            name: 'quote',
            message: 'quote',
            glyph: '❝',
            run: (chain) => chain.toggleBlockquote(),
            pressed: (editor) => editor.isActive('blockquote'),
        },
        {
            name: 'code-block',
            message: 'code.block',
            glyph: '{ }',
            run: (chain) => chain.toggleCodeBlock(),
            pressed: (editor) => editor.isActive('codeBlock'),
        },
        {
            name: 'line',
            message: 'line',
            glyph: '―',
            run: (chain) => chain.setHorizontalRule(),
        },
    ],
    [
        {
            name: 'link',
            message: 'link',
            glyph: '🔗︎',
            dialog: 'link',
            pressed: (editor) => editor.isActive('link'),
            enabled: (editor) => !editor.isActive('codeBlock') && !editor.isActive('image'),
        },
        {
            name: 'unlink',
            message: 'unlink',
            glyph: '⛓︎×',
            run: (chain) => chain.extendMarkRange('link').unsetMark('link'),
            enabled: (editor) => editor.isActive('link'),
        },
        {
            name: 'image',
            message: 'image',
            glyph: '▣',
            dialog: 'image',
            enabled: (editor) => !editor.isActive('codeBlock'),
        },
        {
            name: 'table',
            message: 'table',
            glyph: '▦',
            run: (chain) =>
                chain.insertTable({ rows: 3, cols: 3, withHeaderRow: true }).command(scopeHeaders),
            enabled: (editor) => !editor.isActive('table'),
        },
    ],
];

/** Shown while the selection is in a table. */
const TABLE_GROUP: readonly ToolbarButton[] = [
    {
        name: 'row-add',
        message: 'row.add',
        glyph: '↧+',
        run: (chain) => chain.addRowAfter().command(scopeHeaders),
    },
    { name: 'row-delete', message: 'row.delete', glyph: '↧×', run: (chain) => chain.deleteRow() },
    {
        name: 'column-add',
        message: 'column.add',
        glyph: '↦+',
        run: (chain) => chain.addColumnAfter().command(scopeHeaders),
    },
    {
        name: 'column-delete',
        message: 'column.delete',
        glyph: '↦×',
        run: (chain) => chain.deleteColumn(),
    },
    {
        name: 'header-row',
        message: 'header.row',
        glyph: 'TH',
        run: (chain) => chain.toggleHeaderRow().command(scopeHeaders),
        pressed: (editor) => hasHeaderRow(editor.state.selection.$from),
    },
    { name: 'caption', message: 'caption', glyph: '▤', dialog: 'caption' },
    {
        name: 'table-delete',
        message: 'table.delete',
        glyph: '▦×',
        run: (chain) => chain.deleteTable(),
    },
];

export function toolbarGroups(editor: Editor): readonly (readonly ToolbarButton[])[] {
    return editor.isActive('table') ? [...GROUPS, TABLE_GROUP] : GROUPS;
}
