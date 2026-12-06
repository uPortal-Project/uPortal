/**
 * Rewrites every rem length in a stylesheet as a multiple of `--up-rem`, which {@link remScaleHost}
 * sets on each component's host.
 *
 * A rem in a shadow root resolves against the page's `html` element. The Respondr skin sets
 * `html { font-size: 10px }`, so Bootstrap 6's rem tokens (`--body-font-size: 1rem`,
 * `--btn-input-min-height: 2.375rem`) and the rules that use rem directly would render at 62.5
 * percent of the size Bootstrap intends.
 *
 * At-rule preludes, such as `@media (width >= 40rem)`, stay as they are: `var()` isn't allowed
 * there, and a rem in a media query resolves against the browser's initial font size anyway.
 */
export function scaleRem(cssText: string): string {
    return cssText.replace(
        /(@[\w-]+[^{;]*)|(-?\d*\.?\d+)rem\b/g,
        (_match: string, prelude: string | undefined, length: string | undefined) =>
            prelude ?? `calc(${length} * var(--up-rem))`,
    );
}

/**
 * The length one rem of a component stands for: the page's rem times `--up-rem-scale`, 1 unless
 * the page sets it. A skin that changes the root font size sets the factor on `:root`, and it
 * inherits into every shadow root: Respondr sets the root to 10px and the factor next to it.
 */
export const remScaleHost = ':host { --up-rem: calc(1rem * var(--up-rem-scale, 1)); }';
