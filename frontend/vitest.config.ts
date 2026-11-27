import { mergeConfig } from 'vite'
import { defineConfig } from 'vitest/config'
import viteConfig from './vite.config.ts'

export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: 'jsdom',
      include: ['src/**/*.test.{ts,tsx}'], // e2e/ is Playwright's (npm run e2e)
      setupFiles: ['./src/test/setup.ts'],
      restoreMocks: true,
    },
  }),
)
