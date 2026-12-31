import { describe, expect, it } from 'vite-plus/test';
import {
    isAlternativeText,
    isImageAddress,
    isLinkAddress,
    isNewImageAddress,
    normalizeAddress,
} from './addresses';
import { checkContent } from './content-check';
import { cleanContent, contentExtensions } from './content-schema';
import { formatSource } from './format-source';
import { getSchema } from '@tiptap/core';
import { DOMSerializer } from '@tiptap/pm/model';

/**
 * Everything the editor may write, by element. The Simple Content portlet keeps all of it on a
 * save. Add nothing here that its content policy removes.
 */
const WRITTEN: Record<string, string[]> = {
    ...Object.fromEntries(
        'p h1 h2 h3 h4 h5 h6 ul ol li blockquote hr pre code br strong em s sub sup table caption tbody tr'
            .split(' ')
            .map((name) => [name, []]),
    ),
    a: ['href'],
    img: ['src', 'alt', 'width', 'height'],
    th: ['scope', 'colspan', 'rowspan'],
    td: ['colspan', 'rowspan'],
};

/** Every element with every attribute, stored as other editors and hands write it. */
const EVERYTHING =
    '<h1>1</h1><h2>2</h2><h3>3</h3><h4>4</h4><h5>5</h5><h6>6</h6>' +
    '<p style="text-align:center" class="lead" id="x" lang="fr">a <b>b</b> <i>c</i> <strike>d</strike> <u>e</u>' +
    ' <code>f</code> x<sub>2</sub><sup>3</sup><br>' +
    '<a href="/x" target="_blank" rel="noopener" title="t" class="btn">g</a></p>' +
    '<ul class="x"><li style="color:red">h<ul><li>i</li></ul></li></ul><ol start="3" type="a"><li>j</li></ol>' +
    '<blockquote cite="/y"><p>k</p></blockquote><hr class="z"><pre class="l"><code class="language-js">l\n  m</code></pre>' +
    '<p><img src="/i.png" alt="What\'s new? 50% &amp; &quot;more&quot;" width="20" height="10" style="float:right" onerror="x()"></p>' +
    '<table border="1" style="width:500px" summary="s"><caption>n</caption><colgroup><col width="9"></colgroup>' +
    '<thead><tr><th scope="col" width="5">o</th><th scope="row" rowspan="1">p</th></tr></thead>' +
    '<tbody><tr><td colspan="2" rowspan="2" align="center">q</td></tr><tr></tr></tbody></table>';

function elementsOf(html: string): Element[] {
    return [...new DOMParser().parseFromString(html, 'text/html').body.querySelectorAll('*')];
}

describe('the content schema', () => {
    it('writes nothing that is not on the list', () => {
        const found = elementsOf(cleanContent(EVERYTHING));
        for (const element of found) {
            expect(Object.keys(WRITTEN)).toContain(element.localName);
            for (const attribute of element.attributes) {
                expect(WRITTEN[element.localName], element.outerHTML).toContain(attribute.name);
            }
        }
        // And the sample reaches the whole list
        expect([...new Set(found.map((element) => element.localName))].toSorted()).toEqual(
            Object.keys(WRITTEN).toSorted(),
        );
    });

    it('has no node, mark or attribute that is not on the list', () => {
        const schema = getSchema(contentExtensions);
        const serializer = DOMSerializer.fromSchema(schema);
        const written = [
            ...Object.values(schema.nodes)
                .filter((type) => !type.isText && type.name !== 'doc')
                .map((type) => serializer.serializeNode(type.create())),
            ...Object.values(schema.marks).map((type) =>
                serializer.serializeNode(schema.text('x', [type.create()])),
            ),
        ];
        for (const root of written) {
            const element = root as Element;
            for (const each of [element, ...element.querySelectorAll('*')]) {
                expect(Object.keys(WRITTEN)).toContain(each.localName);
                expect(WRITTEN[each.localName]).toEqual(
                    expect.arrayContaining(each.getAttributeNames()),
                );
            }
        }
        const attributes = Object.values(schema.nodes).flatMap((type) =>
            Object.keys(type.spec.attrs ?? {}).map((name) => `${type.name} ${name}`),
        );
        expect(attributes.toSorted()).toEqual([
            'heading level',
            'image alt',
            'image height',
            'image src',
            'image width',
            'table caption',
            'tableCell colspan',
            'tableCell colwidth',
            'tableCell rowspan',
            'tableHeader colspan',
            'tableHeader colwidth',
            'tableHeader rowspan',
            'tableHeader scope',
        ]);
    });

    it('writes the same again for what it wrote', () => {
        const once = cleanContent(EVERYTHING);
        expect(cleanContent(once)).toBe(once);
        expect(cleanContent(formatSource(once))).toBe(once);
    });

    it.each([
        '',
        '<p>a</p>',
        '<ul><li>one<ul><li>nested</li></ul></li><li>two</li></ul>',
        '<ul><li><p>one</p><p>two</p></li></ul>',
        '<pre><code>a\n  b\n</code></pre>',
        '<table><caption>Hours</caption><tbody><tr><th scope="row">a</th><td>b</td></tr></tbody></table>',
        '<table><tbody><tr><td><p></p></td><td>b</td></tr></tbody></table>',
        '<p><a href="https://example.org/a?b=1&amp;c=2#d">x</a> <a href="mailto:a@example.org">y</a></p>',
        '<p>é 図 😀 &lt;b&gt; a&nbsp;b</p>',
        // Blocks at the start of a list item
        '<ol><li><h3>One</h3><p>x</p></li><li><h3>Two</h3></li></ol>',
        '<ul><li><blockquote><p>a</p></blockquote></li><li><pre><code>b</code></pre></li><li><hr></li></ul>',
        '<ul><li><ul><li>a</li></ul></li></ul>',
        '<ul><li><table><tbody><tr><td>a</td></tr></tbody></table></li></ul>',
        // Header cells keep the scope they have, or have none
        '<table><tbody><tr><th>Mon</th><td>9</td></tr></tbody></table>',
        '<table><tbody><tr><th scope="rowgroup">Mon</th><td>9</td></tr></tbody></table>',
        // An image without a description isn't the same as a decorative one
        '<p><img src="/i.png"><img src="/i.png" alt=""></p>',
        '<p><a href="/x"><img src="/i.png" alt="a"></a></p>',
        '<p><a href="/x"><code>foo</code></a> <a href="/y">see <code>foo</code> <strong>now</strong></a></p>',
        '<p>a<br>b</p>',
    ])('keeps %s as it is', (html) => {
        expect(cleanContent(html)).toBe(html);
        expect(checkContent(html)).toEqual({ html, lost: [] });
    });

    it('drops scripts, frames and unsafe addresses', () => {
        expect(
            cleanContent(
                '<script>x()</script><p onclick="x()">a<iframe src="/f"></iframe></p>' +
                    '<p><a href="javascript:x()">b</a><img src="javascript:x()"><img src="data:x">' +
                    '<a href="tel:1">c</a><a href="//example.org">d</a></p><style>p{}</style>',
            ),
        ).toBe('<p>a</p><p>bcd</p>');
    });

    it('keeps the words of a caption apart', () => {
        expect(
            cleanContent(
                '<table><caption>Room<br>Hours</caption><tbody><tr><td>a</td></tr></tbody></table>',
            ),
        ).toContain('<caption>Room Hours</caption>');
    });

    it('encodes parentheses in addresses and drops angle brackets and braces from descriptions', () => {
        expect(
            cleanContent(
                '<p><a href="/a_(b)">x</a><img src="/i(1).png" alt="a &lt;b&gt; {c}"></p>',
            ),
        ).toBe('<p><a href="/a_%28b%29">x</a><img src="/i%281%29.png" alt="a b c"></p>');
    });
});

describe('addresses', () => {
    it.each([
        'https://example.org',
        'http://example.org/a',
        'mailto:a@example.org',
        '/uPortal/p/x',
        'a/b',
        'page.html',
        './a',
        '../a',
        '?a=b',
        '#part-1',
        'page#sec',
        '%C3%A9.html',
        '~u/x',
    ])('accepts the link %s', (address) => {
        expect(isLinkAddress(address)).toBe(true);
    });

    it.each([
        '',
        'javascript:x()',
        'JaVaScRiPt:x()',
        'data:text/html,x',
        'tel:+1555',
        'ftp://example.org',
        '//example.org',
        'https://',
        '#',
        ':x',
        String.raw`/\example.org`,
        String.raw`https:\\example.org`,
        '/{a}',
        "/it's",
    ])('refuses the link %s', (address) => {
        expect(isLinkAddress(address)).toBe(false);
    });

    it('takes images from https and this site only', () => {
        expect(['https://example.org/i.png', '/i.png'].every(isNewImageAddress)).toBe(true);
        expect(isNewImageAddress('http://example.org/i.png')).toBe(false);
        // Stored content keeps an image that is there already
        expect(isImageAddress('http://example.org/i.png')).toBe(true);
        expect(['mailto:a@b.c', '#a', 'data:image/png,x', ''].some(isImageAddress)).toBe(false);
    });

    it('trims and encodes', () => {
        expect(normalizeAddress('  /a b_(c) ')).toBe('/a%20b_%28c%29');
        expect(normalizeAddress("https://example.org/Rubik's?a=[1]|*’")).toBe(
            'https://example.org/Rubik%27s?a=%5B1%5D%7C%2A%E2%80%99',
        );
        expect(normalizeAddress('/a?t=10:30&u=https://x.org')).toBe(
            '/a?t=10%3A30&u=https%3A//x.org',
        );
        expect(isLinkAddress(normalizeAddress(String.raw`/\example.org`))).toBe(false);
        expect(isLinkAddress(normalizeAddress('/{a}'))).toBe(false);
        expect(normalizeAddress('/a\n/b\tc')).toBe('/a/bc');
        expect(isLinkAddress(normalizeAddress('/\t/example.org'))).toBe(false);
        expect(normalizeAddress('/é/図?q=%41#z')).toBe('/é/図?q=%41#z');
        expect(isAlternativeText('What\'s new? 50% & "more"')).toBe(true);
        expect(['a<b', 'a>b', '{a', 'a}'].some(isAlternativeText)).toBe(false);
    });
});

describe('checkContent', () => {
    it('lists what a save would lose', () => {
        const { html, lost } = checkContent(
            '<style>p{}</style><div class="row"><p class="lead">a <b>b</b></p></div>' +
                '<p class="x"><iframe src="/f" width="5"></iframe><span style="color:red">c</span></p>',
        );
        expect(html).toBe('<p>a <strong>b</strong></p><p>c</p>');
        expect(lost).toEqual([
            { kind: 'element', name: 'style', count: 1 },
            { kind: 'element', name: 'div', count: 1 },
            { kind: 'element', name: 'iframe', count: 1 },
            { kind: 'element', name: 'span', count: 1 },
            { kind: 'attribute', name: 'class', on: 'p', count: 2 },
        ]);
    });

    it('names an attribute that only some elements lose', () => {
        expect(
            checkContent(
                '<p><a href="tel:1">c</a> <a class="btn" target="_blank" href="/x">d</a></p>',
            ).lost,
        ).toEqual([
            { kind: 'element', name: 'a', count: 1 },
            { kind: 'attribute', name: 'href', on: 'a', count: 1 },
            { kind: 'attribute', name: 'class', on: 'a', count: 1 },
            { kind: 'attribute', name: 'target', on: 'a', count: 1 },
        ]);
    });

    it('names changed descriptions, comments and line breaks in captions', () => {
        expect(
            checkContent(
                '<!-- a --><p><img src="/i" alt="a {b}"><img src="/i" alt="{c}"></p>' +
                    '<table><caption>a<br>b</caption><tbody><tr><td rowspan="1" colspan="1">c</td></tr></tbody></table>',
            ).lost,
        ).toEqual([
            { kind: 'element', name: '<!-- -->', count: 1 },
            { kind: 'element', name: 'br', count: 1 },
            { kind: 'attribute', name: 'alt', on: 'img', count: 2 },
        ]);
    });

    it('counts formatting by the text that has it', () => {
        expect(
            checkContent(
                '<p><b>a</b><b>b</b><a href="/x">c</a><a href="/x">d</a> <strong><b>e</b></strong>' +
                    '<i><b>f</b></i><b>g</b></p>',
            ).lost,
        ).toEqual([]);
        expect(
            checkContent(
                '<table><caption><code>a</code></caption><tbody><tr><td>b</td></tr></tbody></table><pre>c</pre>',
            ).lost,
        ).toEqual([{ kind: 'element', name: 'code', count: 1 }]);
        expect(checkContent('<p><a name="top"></a>a</p>').lost).toContainEqual({
            kind: 'element',
            name: 'a',
            count: 1,
        });
    });

    it('names the attributes of code in a code block', () => {
        expect(checkContent('<pre><code class="language-js">a</code></pre>').lost).toEqual([
            { kind: 'attribute', name: 'class', on: 'code', count: 1 },
        ]);
    });

    it('does not name formatting that only loses a part of its text', () => {
        expect(
            checkContent(
                '<p><a href="/x"><img src="data:x">Home</a> <b>a<script>x()</script></b></p>' +
                    '<p><b>Note <object>gone</object></b></p>',
            ).lost.map(({ name }) => name),
        ).toEqual(['script', 'img', 'object', 'gone']);
    });

    it('names only the words that are lost', () => {
        expect(
            checkContent(
                '<p><span>Hel</span>lo foo<label>bar</label></p><object>gone</object>',
            ).lost.at(-1),
        ).toEqual({
            kind: 'text',
            name: 'gone',
            count: 1,
        });
    });

    it('says that the nesting changes when nothing else does', () => {
        expect(checkContent('<h2><ul><li>a</li></ul></h2><h2>b</h2>').lost).toEqual([
            { kind: 'nesting', name: '', count: 1 },
        ]);
    });

    it('finds nothing in the same content written another way', () => {
        expect(
            checkContent(
                '<p>\n <b>a <i>b</i></b>\n</p>\n<table>\n<thead><tr><th>c</th></tr></thead></table>' +
                    '<ul>\n <li>\n<p>d</p>\n</li></ul><p><a href=" /a (b) ">e</a></p>text' +
                    '<table><tbody><tr><td>f</td></tr></tbody><caption>g</caption></table><pre>h<br>i</pre>',
            ).lost,
        ).toEqual([]);
    });

    it('lists lost words, but not those of scripts', () => {
        expect(
            checkContent('<p>a</p><object>Red wine</object><script>white()</script>').lost,
        ).toEqual([
            { kind: 'element', name: 'script', count: 1 },
            { kind: 'element', name: 'object', count: 1 },
            { kind: 'text', name: 'Red wine', count: 2 },
        ]);
    });
});

describe('formatSource', () => {
    it('puts blocks on lines of their own', () => {
        expect(
            formatSource(
                '<p>a <strong>b</strong></p><ul><li>c<ul><li>d</li></ul></li></ul><pre><code>e\n  f</code></pre><hr>',
            ),
        ).toBe(
            [
                '<p>a <strong>b</strong></p>',
                '<ul>',
                '  <li>',
                '    c',
                '    <ul>',
                '      <li>d</li>',
                '    </ul>',
                '  </li>',
                '</ul>',
                '<pre><code>e\n  f</code></pre>',
                '<hr>',
            ].join('\n'),
        );
    });

    it('lays out text without a block and nothing at all', () => {
        expect(formatSource('a <em>b</em>')).toBe('a <em>b</em>');
        expect(formatSource('')).toBe('');
    });
});
