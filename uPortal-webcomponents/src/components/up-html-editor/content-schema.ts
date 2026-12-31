/**
 * What the editor can write. Everything here survives a save of the Simple Content portlet, whose
 * content policy removes other elements and attributes; content.browser.test.ts holds the
 * whole list. There are no style and no class attributes.
 *
 * Tiptap's own link, image and table extensions write more than that (target, rel, column widths),
 * so this module defines or overrides them.
 */
import { getSchema, Mark, Node, type AnyExtension } from '@tiptap/core';
import {
    DOMParser as SchemaParser,
    DOMSerializer,
    type Node as DocumentNode,
} from '@tiptap/pm/model';
import type { Schema } from '@tiptap/pm/model';
import { Subscript } from '@tiptap/extension-subscript';
import { Superscript } from '@tiptap/extension-superscript';
import { Table, TableCell, TableHeader, TableRow } from '@tiptap/extension-table';
import { StarterKit } from '@tiptap/starter-kit';
import { isImageAddress, isLinkAddress, normalizeAddress } from './addresses';

/** The attributes that have a value, so an absent one isn't written as `alt="null"`. */
function present(attributes: Record<string, unknown>): Record<string, string> {
    return Object.fromEntries(
        Object.entries(attributes)
            .filter(([, value]) => value !== null && value !== undefined)
            .map(([name, value]) => [name, String(value)]),
    );
}

/** Reads an address the way the editor writes it. */
const address =
    (name: 'href' | 'src') =>
    (element: HTMLElement): string =>
        normalizeAddress(element.getAttribute(name) ?? '');

/** The number when it is a positive whole number, as sizes and spans are. */
export function positive(value: string | null): number | null {
    return value !== null && /^[1-9]\d{0,4}$/.test(value) ? Number(value) : null;
}

const Link = Mark.create({
    name: 'link',
    // Outside every other mark, so a link stays in one piece when a part of it is bold or code
    priority: 1000,
    inclusive: false,
    addAttributes() {
        return { href: { default: null, parseHTML: address('href') } };
    },
    parseHTML() {
        return [
            {
                tag: 'a[href]',
                getAttrs: (element) => isLinkAddress(address('href')(element)) && null,
            },
        ];
    },
    renderHTML({ HTMLAttributes }) {
        return ['a', present(HTMLAttributes), 0];
    },
});

const Image = Node.create({
    name: 'image',
    group: 'inline',
    inline: true,
    draggable: true,
    addAttributes() {
        return {
            src: { default: null, parseHTML: address('src') },
            alt: {
                // Absent isn't the same as empty, which says that the image is only decoration
                default: null,
                parseHTML: (element: HTMLElement) =>
                    element.getAttribute('alt')?.replaceAll(/[<>{}]/g, '') ?? null,
            },
            width: {
                default: null,
                parseHTML: (element) => positive(element.getAttribute('width')),
            },
            height: {
                default: null,
                parseHTML: (element) => positive(element.getAttribute('height')),
            },
        };
    },
    parseHTML() {
        return [
            {
                tag: 'img[src]',
                getAttrs: (element) => isImageAddress(address('src')(element)) && null,
            },
        ];
    },
    renderHTML({ HTMLAttributes }) {
        return ['img', present(HTMLAttributes)];
    },
});

function captionText(caption: Element | null): string {
    const copy = caption?.cloneNode(true);
    if (!(copy instanceof Element)) {
        return '';
    }
    for (const lineBreak of copy.querySelectorAll('br')) {
        lineBreak.replaceWith(' ');
    }
    return copy.textContent.replaceAll(/\s+/g, ' ').trim();
}

/** A table with its caption, which is text of the table rather than something to type in. */
const CaptionedTable = Table.extend({
    addAttributes() {
        return {
            caption: {
                default: '',
                parseHTML: (element: HTMLElement) =>
                    captionText(element.querySelector(':scope > caption')),
                rendered: false,
            },
        };
    },
    parseHTML() {
        return [{ tag: 'table' }, { tag: 'caption', ignore: true }];
    },
    renderHTML({ node }) {
        const caption = String(node.attrs['caption']);
        return caption === ''
            ? ['table', ['tbody', 0]]
            : ['table', ['caption', caption], ['tbody', 0]];
    },
    addKeyboardShortcuts() {
        return {
            ...this.parent?.(),
            // From the last cell Tab leaves the text, where Tiptap would add a row
            Tab: () => this.editor.commands.goToNextCell(),
        };
    },
}).configure({ resizable: false, View: null });

const span = (name: 'colspan' | 'rowspan') => ({
    default: 1,
    parseHTML: (element: HTMLElement) => positive(element.getAttribute(name)) ?? 1,
    renderHTML: (attributes: Record<string, unknown>) =>
        attributes[name] === 1 ? {} : { [name]: attributes[name] },
});

/** prosemirror-tables needs the attribute, but no width is read or written. */
const colwidth = { default: null, parseHTML: () => null, rendered: false };

const Cell = TableCell.extend({
    addAttributes() {
        return { colspan: span('colspan'), rowspan: span('rowspan'), colwidth };
    },
});

const HeaderCell = TableHeader.extend({
    addAttributes() {
        return {
            colspan: span('colspan'),
            rowspan: span('rowspan'),
            colwidth,
            scope: {
                default: null,
                parseHTML: (element: HTMLElement) => {
                    const scope = element.getAttribute('scope') ?? '';
                    return ['row', 'col', 'rowgroup', 'colgroup'].includes(scope) ? scope : null;
                },
            },
        };
    },
});

/** The extensions of the editor; the schema that {@link cleanContent} uses is made from them. */
export const contentExtensions: AnyExtension[] = [
    StarterKit.configure({ link: false, underline: false, trailingNode: false }).extend({
        addExtensions() {
            return (this.parent?.() ?? []).map((extension) => {
                switch (extension.name) {
                    // An ordered list's start number and a code block's language don't survive a save
                    case 'orderedList':
                        return extension.extend({
                            addAttributes: () => ({}),
                            renderHTML: () => ['ol', 0],
                        });
                    case 'codeBlock':
                        return extension.extend({
                            addAttributes: () => ({}),
                            renderHTML: () => ['pre', ['code', 0]],
                        });
                    // An item may start with a heading, a table or a quote
                    case 'listItem':
                        return extension.extend({ content: 'block+' });
                    // Code may be a link, or bold
                    case 'code':
                        return extension.extend({ excludes: '' });
                    default:
                        return extension;
                }
            });
        },
    }),
    Subscript,
    Superscript,
    Link,
    Image,
    CaptionedTable,
    TableRow,
    Cell,
    HeaderCell,
];

let schema: Schema | undefined;

/** Reads HTML without running or loading anything in it. */
export function parseInert(html: string): HTMLElement {
    return new DOMParser().parseFromString(html, 'text/html').body;
}

/** The content as an editor document; what the schema has no place for is left out. */
export function parseContent(html: string): DocumentNode {
    schema ??= getSchema(contentExtensions);
    return SchemaParser.fromSchema(schema).parse(parseInert(html));
}

/** The document as HTML, as compact as the portlet stores it. */
export function serializeContent(content: DocumentNode): string {
    const inert = document.implementation.createHTMLDocument('');
    inert.body.append(
        DOMSerializer.fromSchema(content.type.schema).serializeFragment(content.content, {
            document: inert,
        }),
    );
    // A list item or cell with one paragraph holds its text directly. An empty paragraph stays,
    // because the portlet removes a cell that has nothing in it.
    for (const paragraph of inert.body.querySelectorAll(
        'li > p:first-child, td > p:only-child, th > p:only-child',
    )) {
        const alone = paragraph.matches(':not(:has(~ :not(ul, ol)))');
        if (alone && paragraph.hasChildNodes()) {
            paragraph.replaceWith(...paragraph.childNodes);
        }
    }
    const html = inert.body.innerHTML;
    return html === '<p></p>' ? '' : html;
}

/** The HTML the editor writes for this content. */
export function cleanContent(html: string): string {
    return serializeContent(parseContent(html));
}
