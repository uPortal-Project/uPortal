import { describe, expect, it } from 'vite-plus/test';
import { remScaleHost, scaleRem } from './rem-scale';

describe('scaleRem', () => {
    it('rewrites each rem length as a multiple of --up-rem', () => {
        expect(scaleRem('--btn-input-min-height: 2.375rem; gap: .5rem;')).toBe(
            '--btn-input-min-height: calc(2.375 * var(--up-rem)); gap: calc(.5 * var(--up-rem));',
        );
    });

    it('keeps the sign of a negative length', () => {
        expect(scaleRem('box-shadow: 0 .125rem .25rem -.0625rem black')).toBe(
            'box-shadow: 0 calc(.125 * var(--up-rem)) calc(.25 * var(--up-rem)) calc(-.0625 * var(--up-rem)) black',
        );
    });

    it('rewrites the rem lengths inside clamp() and leaves other units alone', () => {
        expect(scaleRem('font-size: clamp(1.125rem, 1rem + 0.625vw, 1.25rem)')).toBe(
            'font-size: clamp(calc(1.125 * var(--up-rem)), calc(1 * var(--up-rem)) + 0.625vw, calc(1.25 * var(--up-rem)))',
        );
        expect(scaleRem('width: 12px; font-size: 1.5em; .remove { color: red }')).toBe(
            'width: 12px; font-size: 1.5em; .remove { color: red }',
        );
    });

    it('leaves the rem lengths in at-rule preludes alone', () => {
        expect(scaleRem('@media (width >= 40rem) { .a { gap: 1rem } }')).toBe(
            '@media (width >= 40rem) { .a { gap: calc(1 * var(--up-rem)) } }',
        );
        expect(scaleRem('@container (width < 30rem) { .b { margin: -2rem } }')).toBe(
            '@container (width < 30rem) { .b { margin: calc(-2 * var(--up-rem)) } }',
        );
    });
});

describe('remScaleHost', () => {
    it('leaves the page rem unscaled unless the page sets --up-rem-scale', () => {
        expect(remScaleHost).toContain('var(--up-rem-scale, 1)');
    });
});
