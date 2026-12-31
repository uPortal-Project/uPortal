import { describe, expect, it } from 'vite-plus/test';
import { createActor, fromPromise } from 'xstate';
import { deferred } from '../../test-support/deferred';
import type { LostPart } from './content-check';
import type * as SourceViewModule from './source-view';
import { htmlEditorMachine } from './up-html-editor.machine';

const LOST: LostPart[] = [{ kind: 'element', name: 'iframe', count: 1 }];
const MODULE = { createSourceView: () => undefined } as unknown as typeof SourceViewModule;

function start() {
    const load = deferred<typeof SourceViewModule>();
    const actor = createActor(
        htmlEditorMachine.provide({
            actors: { loadSourceView: fromPromise(() => load.promise) },
        }),
    );
    actor.start();
    return { actor, load, value: () => actor.getSnapshot().value };
}

/** Lets a settled promise reach the machine. */
const settled = () => new Promise((resolve) => setTimeout(resolve));

describe('the HTML editor machine', () => {
    it.each(['link', 'image', 'caption'] as const)('opens and closes the %s dialog', (dialog) => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog });
        expect(value()).toMatchObject({ editing: { dialog } });
        actor.send({ type: 'dialog.close' });
        expect(value()).toMatchObject({ editing: 'writing' });
    });

    it('goes from a dialog to another one and to the HTML', () => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'dialog.open', dialog: 'image' });
        expect(value()).toMatchObject({ editing: { dialog: 'image' } });
        actor.send({ type: 'source.show' });
        expect(value()).toMatchObject({ editing: { source: 'loading' } });
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'source.show' });
        expect(value()).toMatchObject({ editing: { source: 'loading' } });
    });

    it('says why a dialog refuses its values, until it closes', () => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'dialog.refuse', refusal: 'link-address' });
        expect(value()).toMatchObject({ editing: { dialog: 'link' } });
        expect(actor.getSnapshot().context.refusal).toBe('link-address');
        actor.send({ type: 'dialog.close' });
        expect(actor.getSnapshot().context.refusal).toBeUndefined();
    });

    it('loads the HTML view', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        load.resolve(MODULE);
        await settled();
        expect(value()).toMatchObject({ editing: { source: 'shown' } });
        expect(actor.getSnapshot().context.sourceView).toBe(MODULE);
        actor.send({ type: 'source.hide' });
        expect(value()).toMatchObject({ editing: 'writing' });
    });

    it('goes back when the HTML view does not load, until something else is done', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        load.reject(new Error('offline'));
        await settled();
        expect(value()).toMatchObject({ editing: 'writing' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(true);
        actor.send({ type: 'dialog.open', dialog: 'link' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(false);
    });

    it('says nothing about a failure after the view was closed', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        actor.send({ type: 'source.hide' });
        load.reject(new Error('offline'));
        await settled();
        expect(value()).toMatchObject({ editing: 'writing' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(false);
    });

    it('shows a notice only when a save loses something', () => {
        const { actor, value } = start();
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
        actor.send({ type: 'content.checked', lost: LOST });
        expect(value()).toMatchObject({ notice: 'short' });
        expect(actor.getSnapshot().context.lost).toBe(LOST);
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
    });

    it('keeps an open list open while the source is typed', () => {
        const { actor, value } = start();
        actor.send({ type: 'content.checked', lost: LOST });
        actor.send({ type: 'notice.toggle' });
        const more: LostPart[] = [...LOST, { kind: 'element', name: 'div', count: 1 }];
        actor.send({ type: 'content.checked', lost: more });
        expect(value()).toMatchObject({ notice: 'list' });
        expect(actor.getSnapshot().context.lost).toBe(more);
        actor.send({ type: 'notice.toggle' });
        expect(value()).toMatchObject({ notice: 'short' });
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
    });
});
