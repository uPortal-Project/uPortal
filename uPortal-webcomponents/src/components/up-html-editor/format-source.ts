/**
 * Lays HTML out for the source view: each block on its own line, nested blocks indented. The line
 * breaks are only between blocks, where they mean nothing.
 */
import { parseInert } from './content-schema';

const BLOCKS = new Set(
    'p h1 h2 h3 h4 h5 h6 ul ol li blockquote pre hr table caption tbody tr th td'.split(' '),
);

function isBlock(node: ChildNode): node is Element {
    return node instanceof Element && BLOCKS.has(node.localName);
}

function lines(parent: Element, indent: string): string[] {
    const result: string[] = [];
    let inline = '';
    const flush = (): void => {
        if (inline.trim() !== '') {
            result.push(indent + inline.trim());
        }
        inline = '';
    };
    for (const node of parent.childNodes) {
        if (!isBlock(node)) {
            const holder = parent.ownerDocument.createElement('div');
            holder.append(node.cloneNode(true));
            inline += holder.innerHTML;
            continue;
        }
        flush();
        if (node.localName !== 'pre' && [...node.childNodes].some(isBlock)) {
            const open = node.outerHTML.slice(0, node.outerHTML.indexOf('>') + 1);
            result.push(
                indent + open,
                ...lines(node, `${indent}  `),
                `${indent}</${node.localName}>`,
            );
        } else {
            result.push(indent + node.outerHTML);
        }
    }
    flush();
    return result;
}

export function formatSource(html: string): string {
    return lines(parseInert(html), '').join('\n');
}
