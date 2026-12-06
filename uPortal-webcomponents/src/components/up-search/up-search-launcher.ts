import { css, html, nothing, type TemplateResult } from 'lit';
import type { PropertyDeclarations } from 'lit';
import { UpElement } from '../../lib/up-element';
import { navigation } from './navigation';
import type { SearchSubmittedDetail } from './up-search-box';
import './up-search-box';

/** Where the launcher sends a query: the search channel, maximized, with `?query=`. */
export function searchUrl(contextPath: string, searchFname: string, query: string): string {
    return `${contextPath}/p/${encodeURIComponent(searchFname)}/max?${new URLSearchParams({ query }).toString()}`;
}

/**
 * The search box of the page header, the web-component replacement of the Search portlet's
 * launcher view. A search opens the search channel (`<up-search>`) maximized with the query; the
 * box suggests portlets as the user types.
 *
 * Attributes: those of {@link UpElement}, plus `search-fname`, the fname of the search channel
 * (`search` unless set; the Search portlet's `searchLaunchFname` preference).
 */
export class UpSearchLauncher extends UpElement {
    static override properties: PropertyDeclarations = {
        searchFname: { attribute: 'search-fname', reflect: true },
    };

    static override styles = [
        ...UpElement.styles,
        css`
            /* The size of the 5.17 header search (Respondr search.scss), in px: Respondr sets the
               root font size to 10px, so Bootstrap's rem tokens would make it 24px tall with
               10px text. A skin sets other values on the element. */
            :host {
                --btn-input-min-height: 34px;
                --btn-input-padding-y: 6px;
                --btn-input-padding-x: 12px;
                --btn-input-font-size: 14px;
                --btn-input-line-height: 20px;
                /* The colors of the 5.17 button, also under the pointer */
                --search-button-bg: #fff;
                --search-button-border-color: #ccc;
                --search-button-color: #333;
            }

            up-search-box {
                --btn-input-min-height: inherit;
                --btn-input-padding-y: inherit;
                --btn-input-padding-x: inherit;
                --btn-input-font-size: inherit;
                --btn-input-line-height: inherit;
            }
        `,
    ];

    declare searchFname: string | undefined;

    override render(): TemplateResult {
        return html`<up-search-box
            icon-button
            locale=${this.locale ?? nothing}
            context-path=${this.contextPath ?? nothing}
            @up-search-submitted=${this.#onSubmitted}
        ></up-search-box>`;
    }

    #onSubmitted = (event: CustomEvent<SearchSubmittedDetail>): void => {
        navigation.assign(
            searchUrl(this.contextPath ?? '', this.searchFname || 'search', event.detail.query),
        );
    };
}

if (!customElements.get('up-search-launcher')) {
    customElements.define('up-search-launcher', UpSearchLauncher);
}

declare global {
    interface HTMLElementTagNameMap {
        'up-search-launcher': UpSearchLauncher;
    }
}
