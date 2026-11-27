import { execFileSync } from 'node:child_process'
import { writeFileSync } from 'node:fs'
import { join } from 'node:path'

// Registers a brand-new organization with the demo story (scripts/seed-demo.mjs) and hands its code to the tests.
export default async function globalSetup() {
  const org = 'e2e' + Date.now().toString(36)
  const repoRoot = join(import.meta.dirname, '..', '..')
  execFileSync('node', [join(repoRoot, 'scripts', 'seed-demo.mjs'), org], { stdio: 'inherit' })
  writeFileSync(join(import.meta.dirname, '.org'), org)
}
