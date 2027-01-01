import {existsSync, readFileSync, readdirSync} from 'node:fs';
import path from 'node:path';
import postcss from 'postcss';
import {describe, expect, test} from 'vitest';

const WEBAPP = path.resolve(import.meta.dirname, '../../..');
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
});
