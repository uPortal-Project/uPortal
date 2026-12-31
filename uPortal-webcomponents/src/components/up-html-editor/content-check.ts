/**
 * What saving would change in stored content: the check behind the editor's notice, and the one a
 * site can run over all its content before an upgrade.
 */
import { normalizeAddress } from './addresses';
import { cleanContent } from './content-schema';

/** Something that the editor doesn't keep. */
export interface LostPart {
    readonly kind: 'element' | 'attribute' | 'text' | 'nesting';
    /** `iframe`; `class` with the element in {@link on}; the words that are lost. */
    readonly name: string;
    /** The element that has the attribute. */
    readonly on?: string;
    readonly count: number;
}

export interface ContentCheck {
    /** The HTML that a save would write. */
    readonly html: string;
    /** What the stored content has and {@link html} doesn't; empty when nothing is lost. */
    readonly lost: readonly LostPart[];
}

/** Elements the editor writes under another name, without a loss. */
const SAME: Readonly<Record<string, string>> = { b: 'strong', i: 'em', strike: 's', del: 's' };
/** Elements that may come and go around the same text. */
const GROUPING = new Set(['tbody', 'thead', 'tfoot', 'colgroup', 'col', 'p']);
/** Elements whose nesting and order say something. */
const BLOCKS = 'h1,h2,h3,h4,h5,h6,ul,ol,li,blockquote,pre,hr,table,caption,tr,th,td,img'.split(',');
const COMMENT = '<!-- -->';

interface Inventory {
    readonly elements: Map<string, number>;
    readonly attributes: Map<string, number>;
    readonly words: Map<string, number>;
    /** The text without spaces, which moving it between elements doesn't change. */
    readonly text: string;
    /** The blocks with the text in them, without spaces. */
    readonly outline: string;
}

function add(counts: Map<string, number>, key: string): void {
    counts.set(key, (counts.get(key) ?? 0) + 1);
}

/** The attribute with its value, or undefined when it says only what is so without it. */
function attributeKey(name: string, { name: attribute, value }: Attr): string | undefined {
    if ((attribute === 'rowspan' || attribute === 'colspan') && value === '1') {
        return undefined;
    }
    const written = attribute === 'href' || attribute === 'src' ? normalizeAddress(value) : value;
    return `${name} ${attribute} ${written}`;
}

function inventory(html: string): Inventory {
    const elements = new Map<string, number>();
    const attributes = new Map<string, number>();
    const words = new Map<string, number>();
    const parsed = new DOMParser().parseFromString(html, 'text/html');
    // The same content written another way
    for (const caption of parsed.querySelectorAll('table > caption')) {
        caption.parentElement?.prepend(caption);
    }
    for (const lineBreak of parsed.querySelectorAll('pre br')) {
        lineBreak.replaceWith('\n');
    }
    // Scripts, styles and comments at the start end up outside the body
    const comments = parsed.createNodeIterator(parsed, NodeFilter.SHOW_COMMENT);
    while (comments.nextNode() !== null) {
        add(elements, COMMENT);
    }
    for (const element of parsed.querySelectorAll('head > *, body *')) {
        const name = SAME[element.localName] ?? element.localName;
        if (!GROUPING.has(name)) {
            add(elements, name);
        }
        for (const attribute of element.attributes) {
            const key = attributeKey(name, attribute);
            if (key !== undefined) {
                add(attributes, key);
            }
        }
    }
    for (const element of parsed.querySelectorAll('script, style')) {
        element.remove();
    }
    const texts = parsed.createNodeIterator(parsed.body, NodeFilter.SHOW_TEXT);
    for (let node = texts.nextNode(); node !== null; node = texts.nextNode()) {
        for (const word of (node.nodeValue ?? '').match(/\S+/g) ?? []) {
            add(words, word);
        }
    }
    return {
        elements,
        attributes,
        words,
        text: parsed.body.textContent.replaceAll(/\s/g, ''),
        outline: outline(parsed.body),
    };
}

function outline(parent: Node): string {
    let result = '';
    for (const node of parent.childNodes) {
        if (node instanceof Element) {
            const block = BLOCKS.includes(node.localName);
            result += block ? `<${node.localName}>${outline(node)}</>` : outline(node);
        } else if (node.nodeType === Node.TEXT_NODE) {
            result += (node.nodeValue ?? '').replaceAll(/\s/g, '');
        }
    }
    return result;
}

function missing(before: Map<string, number>, after: Map<string, number>): [string, number][] {
    return [...before]
        .map(([key, count]): [string, number] => [key, count - (after.get(key) ?? 0)])
        .filter(([, count]) => count > 0);
}

/** Adds up what is lost in the same way, such as the same attribute with several values. */
export function mergeLost(parts: readonly LostPart[]): LostPart[] {
    const merged = new Map<string, LostPart>();
    for (const part of parts) {
        const key = `${part.kind} ${part.name} ${part.on ?? ''}`;
        const known = merged.get(key);
        merged.set(key, known ? { ...known, count: known.count + part.count } : part);
    }
    return [...merged.values()];
}

/** Compares content with what the editor would write for it. */
export function checkContent(stored: string): ContentCheck {
    const html = cleanContent(stored);
    const before = inventory(stored);
    const after = inventory(html);
    const lost: LostPart[] = missing(before.elements, after.elements).map(([name, count]) => ({
        kind: 'element',
        name,
        count,
    }));
    const nested = !lost.some(({ name }) => BLOCKS.includes(name));
    for (const [key, count] of missing(before.attributes, after.attributes)) {
        const [on = '', name = ''] = key.split(' ', 2);
        // An element that is never kept takes its attributes with it
        if (after.elements.has(on) || GROUPING.has(on)) {
            lost.push({ kind: 'attribute', name, on, count });
        }
    }
    const words = before.text === after.text ? [] : missing(before.words, after.words);
    if (words.length > 0) {
        lost.push({
            kind: 'text',
            name: words.map(([word]) => word).join(' '),
            count: words.length,
        });
    } else if (nested && before.outline !== after.outline) {
        lost.push({ kind: 'nesting', name: '', count: 1 });
    }
    return { html, lost: mergeLost(lost) };
}
