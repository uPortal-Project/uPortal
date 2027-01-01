import fs from 'node:fs';
import path from 'node:path';

const SCRIPTS = path.join(
    import.meta.dirname,
    '../../main/webapp/media/skins/common/javascript/uportal'
);

/**
 * Runs scripts of the theme as the page does: they are plain scripts that put what they define on
 * window. Leave out the extension.
 */
export function loadThemeScripts(...names) {
    for (const name of names) {
        // The scripts are the code under test, from this repository
        window.eval(fs.readFileSync(path.join(SCRIPTS, `${name}.js`), 'utf8'));
    }
}
