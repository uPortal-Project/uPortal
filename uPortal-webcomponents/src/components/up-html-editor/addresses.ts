/**
 * Which addresses a link or an image may have, and how they are written. The portlet that saves
 * the content keeps the same ones, so nothing that the editor accepts is lost on the way.
 */

const SCHEME = /^[a-z][a-z0-9+.-]*:/i;
/** Characters that an address is written with; {@link normalizeAddress} encodes the others. */
const LOCAL = /^[\p{L}\p{N}.#@$%+&;\-_~,?=/!]+$/u;
const OTHER_SITE = /^(?:https?:\/\/|mailto:)[\p{L}\p{N}][\p{L}\p{N}.#@$%+&;:\-_~,?=/!]*$/iu;

function encode(character: string): string {
    return [...new TextEncoder().encode(character)]
        .map((byte) => `%${byte.toString(16).toUpperCase().padStart(2, '0')}`)
        .join('');
}

/**
 * The address without the spaces around it, and with every unusual character percent-encoded.
 * Backslashes and braces stay, so that an address with one is refused: browsers read `/\host` as
 * another site, and braces aren't part of a finished address.
 */
export function normalizeAddress(address: string): string {
    const encoded = address
        .trim()
        // Browsers leave these out
        .replaceAll(/[\t\n\r]/g, '')
        .replaceAll(/[^\p{L}\p{N}.#@$%+&;:\-_~,?=/!\\{}]/gu, (character) =>
            /\s/.test(character) ? '%20' : encode(character),
        );
    return SCHEME.test(encoded) ? encoded : encoded.replaceAll(':', '%3A');
}

/** A path, query or anchor of this site; not `//host`, which is another site. */
function isLocal(address: string): boolean {
    return LOCAL.test(address) && !address.startsWith('//') && address !== '#';
}

/** http(s) and mailto addresses, paths on this site and anchors on the page. */
export function isLinkAddress(address: string): boolean {
    return SCHEME.test(address) ? OTHER_SITE.test(address) : isLocal(address);
}

/** http(s) addresses and paths on this site: what an image in stored content may have. */
export function isImageAddress(address: string): boolean {
    return isLinkAddress(address) && !/^(?:mailto:|#)/i.test(address);
}

/** What the image dialog accepts: as {@link isImageAddress}, but no unencrypted address. */
export function isNewImageAddress(address: string): boolean {
    return isImageAddress(address) && !/^http:/i.test(address);
}

/** An image's description is plain text without angle brackets and braces. */
export function isAlternativeText(text: string): boolean {
    return !/[<>{}]/.test(text);
}
