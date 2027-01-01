/** Loads the HTML view, in a module of its own so that tests can hold it back or let it fail. */
import type * as SourceViewModule from './source-view';

export type SourceViewLoader = () => Promise<typeof SourceViewModule>;

export const loadSourceView: SourceViewLoader = () => import('./source-view');
