import { defineConfig } from 'vite-plus';
import { playwright } from 'vite-plus/test/browser-playwright';
import { remScaleHost, scaleRem } from './src/lib/styles/rem-scale';

/**
 * The components to build, by custom element name. Each one is an entry,
 * src/components/<name>/<name>.ts, that the portal loads by its name through the build manifest
 * (build/dist/manifest.json; see WebComponentModuleResolver in uPortal-rendering).
 */
const components = [
    'up-favorites',
    'up-popular-portlets',
    'up-self-edit-account',
    'up-background-preference',
    'up-user-locale',
    'up-session-timeout',
    'up-search',
    'up-reset-my-layout',
    'up-html-editor',
];

// Node's own types are not a dependency
declare const process: { readonly env: Readonly<Record<string, string | undefined>> };

function testBrowser(name = 'chromium') {
    if (name !== 'chromium' && name !== 'firefox' && name !== 'webkit') {
        throw new Error(`TEST_BROWSER is ${name}, not chromium, firefox or webkit`);
    }
    return name;
}

export default defineConfig({
    plugins: [
        {
            // The components' stylesheet is scaled when they load it (shared-styles.ts). The admin
            // pages link theirs as a file, so the build scales it.
            name: 'uportal:scale-page-styles',
            transform: (code, id) =>
                id.endsWith('/src/pages/up-admin-pages.scss')
                    ? { code: scaleRem(code) + remScaleHost, map: null }
                    : undefined,
        },
    ],
    // Built files import each other relatively, so the bundle works under any context path
    base: './',
    build: {
        outDir: 'build/dist',
        emptyOutDir: true,
        target: 'es2023',
        // The first versions with light-dark(). For older ones the build turns it into variables
        // that follow the operating system's dark mode, and then a component is dark on a light
        // portal page.
        cssTarget: ['chrome123', 'edge123', 'firefox120', 'safari17.5'],
        // build/dist/manifest.json maps each entry name to its content-hashed file
        manifest: 'manifest.json',
        rolldownOptions: {
            input: {
                ...Object.fromEntries(
                    components.map((name) => [name, `src/components/${name}/${name}.ts`]),
                ),
                // The stylesheet of the server-rendered admin pages (uPortal-admin-pages)
                'up-admin-pages': 'src/pages/up-admin-pages.scss',
            },
            output: {
                entryFileNames: 'assets/[name]-[hash].js',
                chunkFileNames: 'assets/[name]-[hash].js',
                assetFileNames: 'assets/[name]-[hash][extname]',
                // XState in one shared chunk that every component imports, so a page with
                // several components loads it once (MOD-D31)
                codeSplitting: {
                    groups: [
                        { name: 'xstate', test: /[\\/]node_modules[\\/]xstate[\\/]/ },
                        // Lit, the base library and the shared stylesheet, which every component
                        // uses: one chunk for all of them
                        {
                            name: 'shared',
                            test: /[\\/](src[\\/](lib|state)|node_modules[\\/](lit|lit-html|lit-element|@lit[\\/][^\\/]+))[\\/]/,
                        },
                    ],
                },
            },
        },
    },
    test: {
        // Restore globals stubbed with vi.stubGlobal (fetch) after every test
        unstubGlobals: true,
        projects: [
            {
                extends: true,
                test: {
                    name: 'unit',
                    include: ['src/**/*.unit.test.ts'],
                    environment: 'node',
                },
            },
            {
                extends: true,
                test: {
                    name: 'browser',
                    include: ['src/**/*.browser.test.ts'],
                    browser: {
                        enabled: true,
                        headless: true,
                        provider: playwright(),
                        // CI runs some of the tests in the other two as well, see CI.yml
                        instances: [{ browser: testBrowser(process.env['TEST_BROWSER']) }],
                        screenshotFailures: false,
                    },
                },
            },
        ],
        coverage: {
            provider: 'v8',
            include: ['src/**/*.ts'],
            exclude: ['src/**/*.test.ts', 'src/test-support/**'],
            reportsDirectory: 'build/coverage',
            reporter: ['text', 'html', 'lcov', 'json-summary'],
            // Every file, not just the total, as MOD-D20 asks per package
            thresholds: {
                perFile: true,
                lines: 90,
                branches: 90,
                functions: 90,
                statements: 90,
            },
        },
    },
    lint: {
        ignorePatterns: ['build/**', 'node_modules/**'],
        // uportal/logical-css: no physical CSS (margin-left, text-align: right, …), so the
        // components mirror in right-to-left locales (src/lint/logical-css.ts)
        jsPlugins: ['./src/lint/logical-css.ts'],
        rules: { 'uportal/logical-css': 'error' },
        categories: {
            correctness: 'error',
            suspicious: 'error',
            perf: 'error',
        },
        options: {
            typeAware: true,
            typeCheck: true,
            denyWarnings: true,
            reportUnusedDisableDirectives: 'error',
        },
        overrides: [
            {
                // Tests narrow DOM queries and mocks on purpose; a wrong guess fails the test
                files: ['src/**/*.test.ts', 'src/test-support/**'],
                rules: { 'typescript/no-unsafe-type-assertion': 'off' },
            },
        ],
    },
    fmt: {
        ignorePatterns: ['build/**', 'node_modules/**', 'package-lock.json'],
        singleQuote: true,
        printWidth: 100,
    },
});
