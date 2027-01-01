import { build } from 'vite-plus';
import { describe, expect, it } from 'vite-plus/test';

/** The JavaScript and CSS that `vp build` writes in the matching files, read in memory. */
async function builtCode(files = /./): Promise<string> {
    const result = await build({
        configFile: 'vite.config.ts',
        logLevel: 'silent',
        build: { write: false },
    });
    const outputs = Array.isArray(result) ? result : [result];
    const code: string[] = [];
    for (const output of outputs) {
        if (!('output' in output)) {
            throw new TypeError('expected a finished build, not a watcher');
        }
        for (const file of output.output.filter(({ fileName }) => files.test(fileName))) {
            code.push(file.type === 'chunk' ? file.code : String(file.source));
        }
    }
    return code.join('\n');
}

describe('the built stylesheets', () => {
    // The build's CSS minifier turns :dir(rtl) into a list of :lang() selectors for older
    // browsers. Firefox and WebKit don't match :lang() inside a shadow root, so such a rule
    // never applies there: select arrows stayed on the right in Arabic and Hebrew.
    it('select right-to-left rules without :lang()', async () => {
        const code = await builtCode();
        expect(code).toContain('--control-select-bg-position:left');
        expect(code.match(/:lang\([^)]*\)/g) ?? []).toEqual([]);
    }, 60_000);

    // Without a css target that has light-dark(), the minifier writes variables that a
    // prefers-color-scheme media query sets, whatever color scheme the portal page has.
    it('follow the color scheme of the page, not of the operating system', async () => {
        const code = await builtCode();
        expect(code).toContain('light-dark(');
        expect(code).not.toContain('--lightningcss-');
    }, 60_000);

    // The admin pages link their stylesheet as a file, so nothing scales it in the browser
    it('scale every rem of the admin pages', async () => {
        const css = await builtCode(/up-admin-pages.*\.css$/);
        expect(css).toContain('var(--up-rem)');
        expect(css.match(/[\d.]+rem\b(?! \* var\(--up-rem-scale)/g) ?? []).toEqual([]);
    }, 60_000);
});
