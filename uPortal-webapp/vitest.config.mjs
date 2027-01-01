import {defineConfig} from 'vitest/config';

// Unit tests of the theme's scripts: npm run test-js, or ./gradlew :npm_run_test-js
export default defineConfig({
    test: {
        root: import.meta.dirname,
        environment: 'jsdom',
        include: ['src/test/javascript/**/*.test.js'],
    },
});
