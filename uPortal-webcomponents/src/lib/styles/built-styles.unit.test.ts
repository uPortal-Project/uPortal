import { build } from 'vite-plus';
import { describe, expect, it } from 'vite-plus/test';

/** The JavaScript and CSS that `vp build` writes, read in memory. */
async function builtCode(): Promise<string> {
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
        for (const file of output.output) {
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
});
