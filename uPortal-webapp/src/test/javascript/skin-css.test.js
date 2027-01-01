import {existsSync, readFileSync, readdirSync} from 'node:fs';
import path from 'node:path';
import postcss from 'postcss';
import {describe, expect, test} from 'vitest';

const WEBAPP = path.resolve(import.meta.dirname, '../../..');
const ROOT = path.resolve(WEBAPP, '..');
const SKINS = path.resolve(WEBAPP, 'src/main/webapp/media/skins/respondr');
const FILES = readdirSync(`${SKINS}/common/css`).filter(
    (name) => name.endsWith('.css') && name !== 'font-awesome.css'
);

const declarations = FILES.flatMap((file) => {
    const found = [];
    const css = readFileSync(`${SKINS}/common/css/${file}`, 'utf8');
    postcss.parse(css, {from: file}).walkDecls(({prop, value, source}) => {
        found.push({prop, value, place: `${file}:${source.start.line}`});
    });
    return found;
});

const modulesIn = (directory) =>
    readdirSync(directory)
        .filter((name) => name.startsWith('uPortal-'))
        .map((name) => `${directory}/${name}`);

/** The pages and scripts of uPortal, and its Java code, without XML comments. */
const sources = () => {
    const modules = modulesIn(ROOT).flatMap((directory) => [
        directory,
        ...modulesIn(directory),
    ]);
    return [
        `${WEBAPP}/src/main/webapp/WEB-INF`,
        `${WEBAPP}/src/main/resources/layout/theme/respondr`,
        `${WEBAPP}/src/main/webapp/media/skins/common/javascript/uportal`,
        ...modules.map((directory) => `${directory}/src/main/java`),
    ]
        .filter((directory) => existsSync(directory))
        .flatMap((directory) =>
            readdirSync(directory, {recursive: true})
                .filter((name) => /\.(jsp|tag|xsl|js|java)$/.test(name))
                .map((name) => ({
                    name,
                    text: readFileSync(
                        `${directory}/${name}`,
                        'utf8'
                    ).replaceAll(/<!--.*?-->/gs, ''),
                }))
        );
};

const COLORS =
    '(primary|secondary|success|danger|warning|info|light|dark|default)';

/** Names that can be nothing but a class, wherever they stand */
const OLD_NAMES = new RegExp(
    `(?<![\\w:-])(${[
        `(btn|btn-outline|alert|label|badge|panel|text-bg|list-group-item)-${COLORS}`,
        'table-(danger|success|warning|info|condensed)',
        'text-(danger|success|warning|info|muted)',
        '(col|offset|order|d)-(xs|sm|md|lg|xl|xxl)-(?:[\\w-]*)',
        'modal-(dialog|content|header|title|body|footer)',
        'dropdown-(menu|item|toggle|divider|header)',
        'form-select(-sm|-lg)?|btn-block|navbar-(header|collapse)|mw-100|bg-light',
        'alert-dismissible|clearfix|pull-left|pull-right|control-label|help-block',
    ].join('|')})(?![\\w-])`,
    'g'
);

/** Names that are also words, so only what is in a class attribute or can get there counts */
const OLD_WORDS = /^(hidden|hide|lead|caret|modal|dropdown|label|panel|well)$/;
const CLASSES = [
    /\b(?:class|cssClass|className) ?= ?(["'`])(.*?)\1/gs,
    /\b(?:add|remove|toggle)Class\((["'])(.*?)\1/g,
    /\b(classList\.\w+)\(([^)]*)\)/g,
    /<xsl:(when|otherwise|attribute|variable|with-param)\b[^>]*>([^<>]+)</g,
];

const oldNames = ({name, text}) => [
    ...[...text.matchAll(OLD_NAMES)].map(([word]) => `${name}: ${word}`),
    ...CLASSES.flatMap((pattern) =>
        [...text.matchAll(pattern)].flatMap(({2: value}) =>
            value
                .split(/[^\w:-]+/)
                .filter((word) => OLD_WORDS.test(word))
                .map((word) => `${name}: ${word}`)
        )
    ),
];

describe('the files of the skin', () => {
    test('are all in the list of the build', () => {
        const build = readFileSync(`${WEBAPP}/build.gradle`, 'utf8');
        const [, list] = /def skinCssFiles = \[([^\]]*)]/.exec(build);
        const listed = [...list.matchAll(/'([\w-]+)'/g)].map(
            ([, name]) => `${name}.css`
        );

        expect(listed.toSorted()).toEqual(FILES.toSorted());
    });

    // A browser keeps such a declaration until it computes the value, and then it drops the
    // property, and the declaration of a rule before it too
    test('read only variables of uPortal that one of them sets', () => {
        const set = new Set(declarations.map(({prop}) => prop));
        const unknown = declarations.flatMap(({value, place}) =>
            [...value.matchAll(/var\(\s*(--up-[\w-]+)\s*\)/g)]
                .filter(([, name]) => !set.has(name))
                .map(([, name]) => `${place} ${name}`)
        );

        expect(unknown).toEqual([]);
    });

    test('name images of the skin that exist, as seen from the joined file', () => {
        const missing = declarations.flatMap(({value, place}) =>
            [...value.matchAll(/url\("(\.[^"]+)"\)/g)]
                .filter(([, url]) => !existsSync(path.resolve(SKINS, url)))
                .map(([, url]) => `${place} ${url}`)
        );

        expect(missing).toEqual([]);
    });

    // A declaration with var() and a misspelled border style takes the border away
    test('have borders with a style that CSS knows', () => {
        const borders = declarations.filter(
            ({prop, value}) =>
                /^border(-(top|bottom|inline-start|inline-end))?$/.test(prop) &&
                value.includes('var(')
        );

        expect(borders).not.toEqual([]);
        expect(
            borders.filter(
                ({value}) => !/\b(solid|dashed|dotted)\b/.test(value)
            )
        ).toEqual([]);
    });

    // old-class-names.css has the old names for portlets only
    test("find the class names of Bootstrap 6 in uPortal's pages", () => {
        const files = sources();

        expect(files.length).toBeGreaterThan(500);
        expect(files.flatMap((file) => oldNames(file))).toEqual([]);
    });

    test.each([
        ['<div class="col-md-6">'],
        [`return 'col-md-' + width`],
        [`dom: '<"row"<"col-6 col-sm-8"i>>'`],
        ['#id .btn.btn-primary.disabled {'],
        [`$(x).closest('.dropdown-menu')`],
        [`element.classList.add('d-none', 'hidden')`],
        ['<xsl:when test="x">hidden</xsl:when>'],
        [String.raw`append("<span class=\"label label-info\">")`],
    ])('would find the old name in %s', (text) => {
        expect(oldNames({name: 'x', text})).not.toEqual([]);
    });
});
