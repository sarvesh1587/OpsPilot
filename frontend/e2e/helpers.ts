import { readFileSync, existsSync } from 'node:fs'
import { join } from 'node:path'
import { expect, type Page } from '@playwright/test'

const repoRoot = join(import.meta.dirname, '..', '..')
function fromEnvFile(key: string): string | undefined {
  const file = join(repoRoot, '.env')
  if (!existsSync(file)) return undefined
  const line = readFileSync(file, 'utf8').split(/\r?\n/).find((l) => l.startsWith(key + '='))
  return line?.slice(key.length + 1).trim().replace(/^(['"])(.*)\1$/, '$2')
}
export const env = (key: string) => process.env[key] || fromEnvFile(key) || ''

export const org = () => readFileSync(join(import.meta.dirname, '.org'), 'utf8').trim()
export const email = (name: string) => `${name}@${org()}.example`

export async function signIn(page: Page, name: string) {
  // map tiles come from the internet; tests never depend on (or load) them
  await page.route(/tile\.openstreetmap\.org/, (r) => r.abort())
  await page.goto('/login')
  await page.getByLabel('Organization code').fill(org())
  await page.getByLabel('Email').fill(email(name))
  await page.getByLabel('Password').fill(env('OPSPILOT_DEMO_PASSWORD'))
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Hello|नमस्ते/ })).toBeVisible()
}

export const nav = (page: Page, name: string) =>
  page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name, exact: true }).click()

/** Tomorrow's date (yyyy-mm-dd) in the organization's time zone, for datetime-local inputs. */
export const tomorrow = () => new Date(Date.now() + 86400e3).toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' })
