#!/usr/bin/env node
// Fills a LOCAL OpsPilot with a small, clearly fake demo organization, through the public API only
// (the same checks a real user goes through: roles, tenant isolation, business rules).
//
//   node scripts/seed-demo.mjs            # organization code "demo"
//   node scripts/seed-demo.mjs acme       # another code, e.g. to try a second organization
//
// Reads from the environment or from the repo-root .env (environment wins):
//   OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL / _PASSWORD   the platform admin that registers the organization
//   OPSPILOT_DEMO_PASSWORD                             password given to every demo login (min 12 chars)
//   OPSPILOT_API_URL                                   default http://localhost:8080 (only localhost is allowed)
//   OPSPILOT_SEED_REMOTE=yes                           also allow a non-local API: only for the public demo deployment
// Nothing here is a real person, company or payment: all emails end in .example.
import { readFileSync, existsSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const fileEnv = {}
if (existsSync(join(root, '.env'))) {
  for (const line of readFileSync(join(root, '.env'), 'utf8').split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*?)\s*$/)
    if (m) fileEnv[m[1]] = m[2].replace(/^(['"])(.*)\1$/, '$2')
  }
}
const env = (k, d) => process.env[k] || fileEnv[k] || d

const API = env('OPSPILOT_API_URL', 'http://localhost:8080').replace(/\/$/, '')
const ROOT_EMAIL = env('OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL')
const ROOT_PASSWORD = env('OPSPILOT_BOOTSTRAP_SUPER_ADMIN_PASSWORD')
const PW = env('OPSPILOT_DEMO_PASSWORD')
const ORG = (process.argv[2] || 'demo').toLowerCase()
const TZ = 'Asia/Kolkata'

function fail(msg) { console.error('\n✗ ' + msg + '\n'); process.exit(1) }
if (!['localhost', '127.0.0.1'].includes(new URL(API).hostname) && env('OPSPILOT_SEED_REMOTE') !== 'yes') fail(`Refusing to seed ${API}: demo data is for a local backend only.`)
if (!ROOT_EMAIL || !ROOT_PASSWORD) fail('Set OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL and _PASSWORD in .env (and restart the backend once so the platform admin exists).')
if (!PW || PW.length < 12) fail('Set OPSPILOT_DEMO_PASSWORD in .env (at least 12 characters). Every demo login gets this password.')

async function call(method, path, body, token) {
  let res
  try {
    res = await fetch(API + '/api/v1' + path, {
      method,
      headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    fail(`Cannot reach ${API}. Is the backend running? (cd backend && ./mvnw spring-boot:run)`)
  }
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  if (!res.ok) {
    const err = new Error(`${method} ${path} -> ${res.status} ${data?.detail ?? data?.title ?? text}`)
    err.status = res.status
    throw err
  }
  return data
}
const step = (msg) => console.log('  • ' + msg)
const accept = (inv) => call('POST', '/invitations/accept', { token: inv.setupUrl.split('#token=')[1], password: PW })
const login = async (email) => (await call('POST', '/auth/login', { organizationCode: ORG, email, password: PW })).accessToken
const email = (name) => `${name}@${ORG}.example`

// Dates in the organization's time zone, as offsets the API accepts (e.g. 2026-11-27T10:00:00+05:30)
const dayIn = (offsetDays) => new Date(Date.now() + offsetDays * 86400e3).toLocaleDateString('en-CA', { timeZone: TZ })
const at = (offsetDays, hhmm) => `${dayIn(offsetDays)}T${hhmm}:00+05:30`

async function main() {
  console.log(`Seeding demo organization "${ORG}" on ${API}`)
  let rootToken
  try {
    rootToken = (await call('POST', '/platform/auth/login', { email: ROOT_EMAIL, password: ROOT_PASSWORD })).accessToken
  } catch (e) {
    fail(`Platform admin login failed (${e.message}). Check the OPSPILOT_BOOTSTRAP_SUPER_ADMIN_* values; the backend creates that admin on startup.`)
  }

  let org
  try {
    org = await call('POST', '/platform/tenants', {
      code: ORG, name: 'Demo Cooling Services', timeZone: TZ, contactEmail: email('office'),
      admin: { fullName: 'Priya Sharma', email: email('priya') },
    }, rootToken)
  } catch (e) {
    if (e.status === 409) fail(`Organization "${ORG}" already exists. Log in with it, or seed another code: node scripts/seed-demo.mjs demo2`)
    throw e
  }
  await accept(org.adminInvitation)
  step(`organization "${ORG}" with admin ${email('priya')}`)

  const admin = await login(email('priya'))
  const staff = {}
  for (const [key, fullName, role] of [['ravi', 'Ravi Kumar', 'MANAGER'], ['tara', 'Tara Singh', 'TECHNICIAN'], ['arjun', 'Arjun Das', 'TECHNICIAN']]) {
    const r = await call('POST', '/users', { fullName, email: email(key), role }, admin)
    await accept(r.invitation)
    staff[key] = r.employee.id
  }
  step('employees: Ravi (manager), Tara and Arjun (technicians)')

  const hotel = await call('POST', '/customers', {
    type: 'BUSINESS', name: 'Hotel Lakeview', email: email('lakeview'), phone: '+91-9800000001',
    addressLine1: '12 Lake Road', city: 'Pune', state: 'MH', postalCode: '411001', countryCode: 'IN',
  }, admin)
  const cafe = await call('POST', '/customers', {
    type: 'BUSINESS', name: 'Green Leaf Cafe', phone: '+91-9800000002', addressLine1: '5 FC Road', city: 'Pune', countryCode: 'IN',
  }, admin)
  await accept((await call('POST', `/customers/${hotel.id}/logins`, { fullName: 'Meera Rao', email: email('meera') }, admin)).invitation)
  // demo pin in central Pune for the map (D-081); the cafe stays unpinned so the map shows that case too
  await call('PUT', `/customers/${hotel.id}/location`, { latitude: 18.5196, longitude: 73.8553, version: hotel.version }, admin)
  step('customers: Hotel Lakeview (portal login Meera, pinned on the map), Green Leaf Cafe')

  const asset = (customerId, a) => call('POST', '/assets', { customerId, category: 'HVAC', ...a }, admin)
  const lobbyAc = await asset(hotel.id, { name: 'Lobby AC 1', manufacturer: 'Daikin', model: 'FTKF50', serialNumber: 'DEMO-AC-0001', installedOn: '2025-01-10', warrantyExpiresOn: '2027-01-09', location: 'Ground floor lobby' })
  const iceMachine = await asset(hotel.id, { name: 'Kitchen ice machine', category: 'Refrigeration', manufacturer: 'Hoshizaki', model: 'IM-45', installedOn: '2022-06-01', warrantyExpiresOn: '2024-05-31', location: 'Main kitchen' })
  const chiller = await asset(cafe.id, { name: 'Display chiller', category: 'Refrigeration', model: 'DC-300', location: 'Counter' })
  step('equipment: 3 assets')

  const item = (sku, name, unit, unitPrice, reorderLevel) => call('POST', '/inventory/items', { sku, name, unit, unitPrice, reorderLevel }, admin)
  const filter = await item('FLT-200', 'Air filter 20in', 'pcs', 350.5, 4)
  const gas = await item('R32-1KG', 'R32 refrigerant', 'kg', 900, 2)
  const cap = await item('CAP-35', 'Run capacitor 35uF', 'pcs', 420, 3)
  const store = await call('POST', '/inventory/warehouses', { code: 'MAIN', name: 'Main store', type: 'WAREHOUSE' }, admin)
  const van = await call('POST', '/inventory/warehouses', { code: 'VAN1', name: "Tara's van", type: 'VAN' }, admin)
  for (const [it, q] of [[filter, 10], [gas, 6], [cap, 2]]) await call('POST', '/inventory/receipts', { warehouseId: store.id, itemId: it.id, quantity: q, note: 'Opening stock (demo)' }, admin)
  for (const [it, q] of [[filter, 4], [gas, 2]]) await call('POST', '/inventory/transfers', { fromWarehouseId: store.id, toWarehouseId: van.id, itemId: it.id, quantity: q, note: 'Load van' }, admin)
  step('inventory: 3 items, main store + Tara\'s van (capacitor below its reorder level)')
  const supplier = await call('POST', '/purchasing/suppliers', { name: 'Demo AC Spares', contactName: 'Sales desk', phone: '+91 00000 00000' }, admin)
  const po = await call('POST', '/purchasing/orders', { supplierId: supplier.id, warehouseId: store.id, currency: 'INR', lines: [{ itemId: cap.id, quantity: 6, unitCost: 300 }] }, admin)
  await call('POST', `/purchasing/orders/${po.id}/order`, { version: po.version }, admin)
  step(`purchasing: supplier + ${po.number} for capacitors, ordered and waiting to be received`)

  // A finished job, start to end: portal request -> approve -> work order -> schedule -> technician -> invoice -> part payment
  const meera = await login(email('meera'))
  const ravi = await login(email('ravi'))
  const tara = await login(email('tara'))
  let sr = await call('POST', '/portal/service-requests', { assetId: lobbyAc.id, title: 'Lobby AC not cooling', description: 'Blowing warm air since this morning.', priority: 'HIGH', preferredDate: dayIn(-1) }, meera)
  sr = await call('POST', `/service-requests/${sr.id}/approve`, { version: sr.version }, ravi)
  let wo = await call('POST', '/work-orders/from-service-request', { serviceRequestId: sr.id, technicianIds: [staff.tara] }, ravi)
  wo = await call('PUT', `/work-orders/${wo.id}/schedule`, { start: at(0, '09:00'), end: at(0, '10:30'), version: wo.version }, ravi)
  await call('POST', `/technician/work-orders/${wo.id}/accept`, undefined, tara)
  await call('POST', `/technician/work-orders/${wo.id}/start`, undefined, tara)
  await call('POST', `/technician/work-orders/${wo.id}/parts`, { warehouseId: van.id, itemId: filter.id, quantity: 1 }, tara)
  await call('POST', `/technician/work-orders/${wo.id}/parts`, { warehouseId: van.id, itemId: gas.id, quantity: 1 }, tara)
  await call('POST', `/technician/work-orders/${wo.id}/complete`, { notes: 'Replaced clogged filter, topped up 1 kg R32. Cooling normal.' }, tara)
  let inv = await call('POST', '/invoices/from-work-order', {
    workOrderId: wo.id, currency: 'INR', partsTaxRate: 18,
    lines: [{ kind: 'LABOUR', description: 'Service visit', quantity: 1.5, unitPrice: 750, taxRate: 18 }],
  }, ravi)
  inv = await call('POST', `/invoices/${inv.id}/issue`, { issueDate: dayIn(0), dueDate: dayIn(15), version: inv.version }, ravi)
  await call('POST', `/invoices/${inv.id}/payments`, { amount: 1000, method: 'UPI', reference: 'DEMO-UTR-0001', receivedOn: dayIn(0) }, ravi)
  step(`finished job ${wo.reference}: approved request, visit, parts used, invoice ${inv.number} part-paid`)

  // Things waiting for someone, so every role has something to do after login
  const sr2 = await call('POST', '/portal/service-requests', { assetId: iceMachine.id, title: 'Ice machine not making ice', description: 'Runs but no ice comes out.', priority: 'MEDIUM' }, meera)
  let planned = await call('POST', '/work-orders', { customerId: cafe.id, assetId: chiller.id, title: 'Quarterly chiller maintenance', description: 'Clean coils, check pressures, test controls.', priority: 'LOW', technicianIds: [staff.tara] }, ravi)
  planned = await call('PUT', `/work-orders/${planned.id}/schedule`, { start: at(1, '14:00'), end: at(1, '15:30'), version: planned.version }, ravi)
  step(`waiting: request ${sr2.reference} for the office to approve, job ${planned.reference} for Tara to accept (tomorrow 2 PM)`)

  // Milestone 38: a quote waiting for Meera, and a quarterly AMC contract whose first visit is 10 days away
  let quote = await call('POST', '/quotes', {
    customerId: hotel.id, assetId: iceMachine.id, title: 'Ice machine compressor replacement', currency: 'INR', validUntil: dayIn(14),
    notes: 'Price includes removing the old compressor. 6 months warranty on the new part. (Demo data)',
    lines: [{ description: 'Compressor, 1/2 HP (demo price)', quantity: 1, unitPrice: 8500, taxRate: 18 }, { description: 'Labour', quantity: 3, unitPrice: 600, taxRate: 18 }],
  }, ravi)
  quote = await call('POST', `/quotes/${quote.id}/send`, { version: quote.version }, ravi)
  const amc = await call('POST', '/contracts', {
    customerId: hotel.id, title: 'Quarterly AC maintenance', notes: 'Clean filters and coils, check gas pressure, test thermostat.',
    startDate: dayIn(0), endDate: dayIn(364), intervalMonths: 3, firstVisitDate: dayIn(10), technicianId: staff.tara,
    contractValue: 24000, currency: 'INR', assetIds: [lobbyAc.id],
  }, ravi)
  step(`quote ${quote.reference} waiting for Meera; AMC contract ${amc.reference}, first visit in 10 days`)

  console.log(`\n✓ Done. Open http://localhost:5173/login, organization code "${ORG}", password = OPSPILOT_DEMO_PASSWORD:`)
  for (const [who, key] of [['Admin', 'priya'], ['Manager', 'ravi'], ['Technician', 'tara'], ['Technician', 'arjun'], ['Customer', 'meera']]) console.log(`    ${who.padEnd(11)} ${email(key)}`)
}

main().catch((e) => fail(e.message))
