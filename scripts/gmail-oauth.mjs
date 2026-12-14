#!/usr/bin/env node
// One-time helper for OPSPILOT_MAIL_MODE=gmail-api: lets a Gmail account approve "send email as me" for OpsPilot and
// writes the resulting refresh token into an env file. Run it on your own computer, never on a server.
//
//   node scripts/gmail-oauth.mjs [env-file]        (default: .env.render in the repo root)
//
// The env file must already contain the Google Cloud OAuth client (type "Desktop app"):
//   GMAIL_CLIENT_ID=...        (or OPSPILOT_GMAIL_CLIENT_ID)
//   GMAIL_CLIENT_SECRET=...    (or OPSPILOT_GMAIL_CLIENT_SECRET)
// It adds or replaces OPSPILOT_GMAIL_REFRESH_TOKEN and OPSPILOT_MAIL_FROM (the approving Gmail address).
// Scope gmail.send only: OpsPilot can send mail as that account, but can never read the mailbox.
import { createServer } from 'node:http'
import { readFileSync, writeFileSync } from 'node:fs'
import { randomBytes, createHash } from 'node:crypto'
import { exec } from 'node:child_process'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const file = process.argv[2] || join(root, '.env.render')
const text = readFileSync(file, 'utf8')
const get = (k) => text.match(new RegExp(`^${k}=(.*)$`, 'm'))?.[1].trim()
const clientId = get('OPSPILOT_GMAIL_CLIENT_ID') || get('GMAIL_CLIENT_ID')
const clientSecret = get('OPSPILOT_GMAIL_CLIENT_SECRET') || get('GMAIL_CLIENT_SECRET')
if (!clientId || !clientSecret) {
  console.error(`\n✗ Put GMAIL_CLIENT_ID and GMAIL_CLIENT_SECRET (Google Cloud > Clients > Desktop app) into ${file} first.\n`)
  process.exit(1)
}

const verifier = randomBytes(32).toString('base64url')
const challenge = createHash('sha256').update(verifier).digest('base64url')
const state = randomBytes(16).toString('hex')

const server = createServer(async (req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1')
  if (url.pathname !== '/callback') { res.writeHead(404).end(); return }
  const done = (msg, ok) => {
    res.writeHead(ok ? 200 : 400, { 'Content-Type': 'text/html; charset=utf-8' })
      .end(`<p style="font:18px sans-serif;margin:3em">${msg}</p>`)
    server.close()
    if (!ok) process.exitCode = 1
  }
  if (url.searchParams.get('state') !== state) return done('State mismatch, please run the script again.', false)
  const code = url.searchParams.get('code')
  if (!code) return done('Access was not given: ' + (url.searchParams.get('error') || 'unknown'), false)

  const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ code, client_id: clientId, client_secret: clientSecret, redirect_uri: redirectUri,
      grant_type: 'authorization_code', code_verifier: verifier }),
  })
  const token = await tokenRes.json()
  if (!tokenRes.ok || !token.refresh_token) {
    console.error('✗ Google did not return a refresh token:', token.error, token.error_description || '')
    return done('Something went wrong, see the terminal.', false)
  }
  const email = JSON.parse(Buffer.from(token.id_token.split('.')[1], 'base64url').toString()).email
  let out = text.endsWith('\n') ? text : text + '\n'
  for (const [k, v] of [['OPSPILOT_GMAIL_REFRESH_TOKEN', token.refresh_token], ['OPSPILOT_MAIL_FROM', email]]) {
    out = new RegExp(`^${k}=`, 'm').test(out) ? out.replace(new RegExp(`^${k}=.*$`, 'm'), `${k}=${v}`) : out + `${k}=${v}\n`
  }
  writeFileSync(file, out)
  console.log(`✓ Saved OPSPILOT_GMAIL_REFRESH_TOKEN and OPSPILOT_MAIL_FROM=${email} in ${file}`)
  done('Done! OpsPilot can now send email from ' + email + '. You can close this tab.', true)
})

let redirectUri
server.listen(0, '127.0.0.1', () => {
  redirectUri = `http://127.0.0.1:${server.address().port}/callback`
  const auth = 'https://accounts.google.com/o/oauth2/v2/auth?' + new URLSearchParams({
    client_id: clientId, redirect_uri: redirectUri, response_type: 'code', access_type: 'offline', prompt: 'consent',
    scope: 'openid email https://www.googleapis.com/auth/gmail.send', state,
    code_challenge: challenge, code_challenge_method: 'S256',
  })
  console.log('\nOpening Google in your browser. Choose the Gmail account that should send OpsPilot emails, then Allow.')
  console.log('If nothing opens, paste this into the browser:\n\n' + auth + '\n')
  const opener = process.platform === 'win32' ? `start "" "${auth}"` : process.platform === 'darwin' ? `open "${auth}"` : `xdg-open "${auth}"`
  exec(opener)
})
