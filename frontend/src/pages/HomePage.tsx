import {
  ArrowRight, BadgeIndianRupee, Bell, Boxes, CalendarDays, Check, ChevronDown, ClipboardList, Download, FileText, History,
  KeyRound, LayoutDashboard, MapPin, Package, Phone, Search, ShieldCheck, ShoppingCart, Truck, Users, Wrench,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useAuth } from '@/shared/auth/AuthProvider'
import { homePathFor } from '@/shared/auth/guards'
import { enhanceHome } from './homeEffects'
import './home.css'

/** The "/" route: anyone can see it; a signed-in user gets "Open OpsPilot" instead of Log in / Start free. */
export function HomeRoute() {
  const { state } = useAuth()
  return <HomePage appHome={state.status === 'authenticated' ? homePathFor(state.user.role) : undefined} />
}

/**
 * Public homepage (D-075). A calm, professional product page in the app's own design tokens, so it follows the same
 * light/dark theme as the app and the product pictures look exactly like the real screens. Straight product shots,
 * one load animation in the hero, no glow, grain or scroll-triggered effects. Links are plain <a> so the same markup
 * also works as a static preview page.
 */
export function HomePage({ appHome }: { appHome?: string }) {
  const root = useRef<HTMLDivElement>(null)
  useEffect(() => (root.current ? enhanceHome(root.current) : undefined), [])
  return (
    <div ref={root} className="hp min-h-dvh bg-bg font-sans text-fg antialiased">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[70] focus:rounded-md focus:bg-surface focus:px-3 focus:py-2">Skip to content</a>
      <Nav appHome={appHome} />
      <main id="main">
        <Hero appHome={appHome} />
        <Trades />
        <Office />
        <Field />
        <Billing />
        <Everything />
        <Flow />
        <Security />
        <Pricing appHome={appHome} />
        <Faq />
        <FinalCta appHome={appHome} />
      </main>
      <Footer appHome={appHome} />
    </div>
  )
}

const shell = 'mx-auto w-full max-w-[1200px] px-4 sm:px-6 lg:px-8'

function Logo({ className = 'h-7 w-7' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden>
      <rect x="1.5" y="1.5" width="21" height="21" rx="6.5" fill="#0b6e6e" />
      <rect x="1.5" y="1.5" width="21" height="10.5" rx="6.5" fill="#36b3aa" opacity="0.35" />
      <path d="M7 12.5 10.4 16 17 8.5" fill="none" stroke="#f2b13a" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

function Btn({ href, children, kind = 'primary', size = 'md' }: { href: string; children: ReactNode; kind?: 'primary' | 'quiet'; size?: 'sm' | 'md' }) {
  return <a href={href} className={`hp-btn hp-btn-${kind} ${size === 'sm' ? 'h-9 px-3.5 text-sm' : 'h-11 px-5 text-[15px]'}`}>{children}</a>
}

// ---------------- nav ----------------

function Nav({ appHome }: { appHome?: string }) {
  return (
    <header data-nav className="hp-nav sticky top-0 z-50">
      <nav aria-label="Main" className={`${shell} flex h-16 items-center justify-between gap-4`}>
        <a href="/" className="flex items-center gap-2.5 font-display text-[17px] font-extrabold tracking-tight">
          <Logo /> OpsPilot
        </a>
        <div className="hidden items-center gap-1 text-sm text-fg-2 md:flex">
          {[['#product', 'Product'], ['#how', 'How it works'], ['#security', 'Security'], ['#pricing', 'Pricing'], ['#faq', 'FAQ']].map(([href, label]) => (
            <a key={href} href={href} className="rounded-md px-3 py-2 transition-colors hover:text-fg">{label}</a>
          ))}
        </div>
        <div className="flex items-center gap-1.5">
          {appHome ? (
            <Btn href={appHome} size="sm">Open OpsPilot</Btn>
          ) : (
            <>
              <a href="/login" className="rounded-md px-3 py-2 text-sm font-medium text-fg-2 transition-colors hover:text-fg">Log in</a>
              <Btn href="/signup" size="sm">Start free</Btn>
            </>
          )}
        </div>
      </nav>
    </header>
  )
}

// ---------------- hero ----------------

function Hero({ appHome }: { appHome?: string }) {
  return (
    <section aria-labelledby="hero-title" className="hp-hero relative overflow-hidden border-b border-line pt-14 sm:pt-20">
      <div className={shell}>
        <div className="grid items-end gap-x-12 gap-y-8 lg:grid-cols-[minmax(0,1.25fr)_minmax(0,1fr)]">
          <h1 id="hero-title" className="hp-in max-w-[16ch] font-display text-[clamp(2.5rem,6vw,4.5rem)] leading-[1.02] font-extrabold tracking-[-0.035em] text-balance">
            Every service job, from first call to paid invoice.
          </h1>
          <div className="hp-in max-w-xl" style={{ animationDelay: '80ms' }}>
            <p className="text-[clamp(1.05rem,1.4vw,1.2rem)] leading-relaxed text-pretty text-fg-2">
              OpsPilot is one system for AC, lift and appliance service companies: customer requests, the week’s
              schedule, technicians on their phones, parts in every van and GST invoices your customers can see.
            </p>
            <div className="mt-7">
              {appHome ? (
                <Btn href={appHome}>Go to your dashboard <ArrowRight className="hp-arrow h-4 w-4" aria-hidden /></Btn>
              ) : (
                <CodeClaim />
              )}
            </div>
          </div>
        </div>
        <ul className="hp-in mt-8 flex flex-wrap gap-x-6 gap-y-2 text-sm text-fg-2" style={{ animationDelay: '140ms' }}>
          {['Free during the pilot', 'No card needed', 'Each company’s data kept separate'].map((t) => (
            <li key={t} className="inline-flex items-center gap-1.5"><Check className="h-4 w-4 text-primary" aria-hidden />{t}</li>
          ))}
        </ul>
        <div className="hp-in-shot relative mt-12 sm:mt-16">
          <AppWindow />
          <p className="sr-only">
            Picture of the OpsPilot office dashboard: open jobs, jobs to schedule, money billed and unpaid, today’s
            schedule for three technicians and the newest service requests. Sample data.
          </p>
        </div>
      </div>
    </section>
  )
}

/** The hero's working action: pick your organization code, which is what your team types to sign in. */
function CodeClaim() {
  const [code, setCode] = useState('')
  const clean = code.trim().toLowerCase()
  const valid = /^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$/.test(clean)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    window.location.assign(`/signup${valid ? `?code=${encodeURIComponent(clean)}` : ''}`)
  }
  return (
    <form onSubmit={submit} className="w-full max-w-[30rem]">
      <label htmlFor="home-code" className="mb-2 block text-sm font-medium">Choose your organization code</label>
      <div className="flex flex-col gap-2 sm:flex-row">
        <div className="hp-field flex h-11 min-w-0 shrink-0 items-center sm:flex-1 rounded-lg border border-line-strong bg-surface pl-3 transition-colors">
          <span className="font-mono text-sm text-fg-3" aria-hidden>opspilot/</span>
          <input id="home-code" name="code" autoComplete="off" spellCheck={false} placeholder="your-company" value={code}
            onChange={(e) => setCode(e.target.value)} aria-describedby="home-code-hint"
            className="h-full min-w-0 flex-1 bg-transparent pr-3 pl-0.5 font-mono text-[15px] text-fg outline-none placeholder:text-fg-3" />
        </div>
        <button type="submit" className="hp-btn hp-btn-primary h-11 px-5 text-[15px]">
          Create your workspace <ArrowRight className="hp-arrow h-4 w-4" aria-hidden />
        </button>
      </div>
      <p id="home-code-hint" className="mt-2 text-[13px] text-fg-3">Your team types this code to sign in. You can set everything else up after.</p>
    </form>
  )
}

// ---------------- product pictures (sample data, drawn with the app's own tokens) ----------------

const sideNav: [LucideIcon, string][] = [
  [LayoutDashboard, 'Dashboard'], [ClipboardList, 'Requests'], [Wrench, 'Work orders'], [CalendarDays, 'Schedule'],
  [Users, 'Customers'], [Boxes, 'Equipment'], [Package, 'Inventory'], [FileText, 'Invoices'],
]

function Frame({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <div aria-hidden className={`hp-frame overflow-hidden rounded-xl border border-line bg-surface text-left ${className}`}>{children}</div>
}

function AppWindow() {
  return (
    <Frame className="rounded-b-none border-b-0 sm:rounded-t-2xl">
      <div className="flex h-9 items-center gap-1.5 border-b border-line bg-surface-2 px-3.5">
        <span className="h-2.5 w-2.5 rounded-full bg-line-strong" /><span className="h-2.5 w-2.5 rounded-full bg-line-strong" /><span className="h-2.5 w-2.5 rounded-full bg-line-strong" />
      </div>
      <div className="flex">
        <aside className="hidden w-52 shrink-0 bg-ink p-3 text-ink-fg md:block">
          <div className="mb-4 flex items-center gap-2 px-2 pt-1 font-display text-sm font-bold text-ink-fg-active"><Logo className="h-5 w-5" /> Cool Air Services</div>
          {sideNav.map(([Icon, label], i) => (
            <div key={label} className={`flex items-center gap-2.5 rounded-md px-2.5 py-2 text-[13px] ${i === 0 ? 'bg-ink-hover text-ink-fg-active' : ''}`}>
              <Icon className="h-4 w-4" /> {label}
            </div>
          ))}
        </aside>
        <div className="min-w-0 flex-1 bg-bg p-4 sm:p-6">
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="font-display text-lg font-bold">Dashboard</p>
              <p className="text-xs text-fg-3">Thursday, 27 November</p>
            </div>
            <div className="hidden items-center gap-2 sm:flex">
              <div className="flex h-8 w-56 items-center gap-2 rounded-md border border-line bg-surface px-2.5 text-xs text-fg-3"><Search className="h-3.5 w-3.5" /> Search <span className="ml-auto font-mono text-[10px]">Ctrl K</span></div>
              <div className="grid h-8 w-8 place-items-center rounded-md border border-line bg-surface"><Bell className="h-4 w-4 text-fg-2" /></div>
            </div>
          </div>
          <div className="mt-5 grid grid-cols-2 gap-3 lg:grid-cols-4">
            {[['Open jobs', '14', '3 new today'], ['To schedule', '4', '2 urgent'], ['Billed this month', '₹2,84,500', '31 invoices'], ['Unpaid', '₹61,200', '5 invoices']].map(([k, v, s], i) => (
              <div key={k} className={`rounded-lg border border-line bg-surface p-3 ${i > 1 ? 'hidden lg:block' : ''}`}>
                <p className="text-[11px] font-medium text-fg-3">{k}</p>
                <p className="mt-1 font-display text-xl font-extrabold tabular-nums">{v}</p>
                <p className="text-[11px] text-fg-3">{s}</p>
              </div>
            ))}
          </div>
          <div className="mt-3 grid gap-3 lg:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)]">
            <Board />
            <div className="hidden rounded-lg border border-line bg-surface p-3 lg:block">
              <p className="mb-2 text-[13px] font-semibold">New requests</p>
              {[['AC not cooling, Room 204', 'Hotel Lakeview', 'Urgent', 'danger'], ['Lift door sensor fault', 'Greenwood Society', 'High', 'warning'], ['Yearly AMC visit', 'Dr Mehta Clinic', 'Normal', 'muted']].map(([t, c, p, tone]) => (
                <div key={t} className="flex items-center justify-between gap-2 border-t border-line py-2 first-of-type:border-t-0">
                  <div className="min-w-0"><p className="truncate text-xs font-medium">{t}</p><p className="truncate text-[11px] text-fg-3">{c}</p></div>
                  <Pill tone={tone as Tone}>{p}</Pill>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    </Frame>
  )
}

type Tone = 'success' | 'warning' | 'info' | 'danger' | 'muted' | 'violet'
const pill: Record<Tone, string> = {
  success: 'bg-success-soft text-success-fg', warning: 'bg-warning-soft text-warning-fg', info: 'bg-info-soft text-info-fg',
  danger: 'bg-danger-soft text-danger-fg', muted: 'bg-muted-soft text-muted-fg', violet: 'bg-violet-soft text-violet-fg',
}
function Pill({ tone, children }: { tone: Tone; children: ReactNode }) {
  return <span className={`inline-flex shrink-0 items-center rounded-full px-2 py-0.5 text-[11px] font-semibold ${pill[tone]}`}>{children}</span>
}

function Board() {
  const start = 8, hours = 10, now = 12.75
  const at = (h: number) => `${((h - start) / hours) * 100}%`
  const rows: { name: string; van: string; jobs: [number, number, string, string, Tone][] }[] = [
    { name: 'Tara', van: 'VAN-1', jobs: [[9, 11, 'AC repair', 'WO-0142', 'success'], [12, 14.5, 'Chiller service', 'WO-0147', 'warning'], [15.5, 17.5, 'Gas refill', 'WO-0153', 'info']] },
    { name: 'Arjun', van: 'VAN-2', jobs: [[8.5, 10.5, 'Lift check', 'WO-0139', 'success'], [13, 15, 'Door sensor', 'WO-0150', 'info']] },
    { name: 'Meera', van: 'VAN-3', jobs: [[10.5, 13.5, 'Install split AC', 'WO-0144', 'warning'], [15, 17, 'AMC visit', 'WO-0152', 'info']] },
  ]
  return (
    <div className="rounded-lg border border-line bg-surface p-3">
      <div className="mb-2 flex items-center justify-between">
        <p className="text-[13px] font-semibold">Today’s schedule</p>
        <div className="flex gap-1.5"><Pill tone="success">Done</Pill><Pill tone="warning">In progress</Pill><Pill tone="info">Next</Pill></div>
      </div>
      <div className="relative space-y-1.5">
        {rows.map((r) => (
          <div key={r.name} className="flex items-center">
            <div className="w-16 shrink-0">
              <p className="text-xs font-semibold">{r.name}</p>
              <p className="font-mono text-[10px] text-fg-3">{r.van}</p>
            </div>
            <div className="relative h-11 flex-1 rounded-md bg-surface-2">
              <div className="absolute -top-1 -bottom-1 w-0.5 bg-amber" style={{ left: at(now) }} />
              {r.jobs.map(([from, to, label, no, tone]) => (
                <div key={no} className={`absolute top-1 bottom-1 overflow-hidden rounded px-1.5 py-0.5 ${pill[tone]}`}
                  style={{ left: at(from), width: `calc(${at(to)} - ${at(from)} - 3px)` }}>
                  <p className="truncate text-[11px] font-semibold">{label}</p>
                  <p className="truncate font-mono text-[10px] opacity-80">{no}</p>
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}

// ---------------- sections ----------------

function Trades() {
  return (
    <section aria-label="Who it is for" className="border-b border-line bg-surface">
      <div className={`${shell} flex flex-col gap-4 py-7 sm:flex-row sm:items-center sm:justify-between`}>
        <p className="text-sm text-fg-2">Made for companies that install, repair and maintain equipment on site</p>
        <ul className="flex flex-wrap gap-x-7 gap-y-2 font-display text-[15px] font-bold text-fg">
          {['AC and HVAC', 'Lifts', 'Appliances', 'Water purifiers', 'Annual maintenance contracts'].map((t) => <li key={t}>{t}</li>)}
        </ul>
      </div>
    </section>
  )
}

function Feature({ id, title, text, points, picture, flip = false }: { id: string; title: string; text: string; points: string[]; picture: ReactNode; flip?: boolean }) {
  return (
    <div className="grid items-center gap-10 lg:grid-cols-2 lg:gap-16">
      <div className={flip ? 'lg:order-2' : ''}>
        <h2 id={id} className="max-w-[18ch] font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em] text-balance">{title}</h2>
        <p className="mt-4 max-w-[34rem] text-[17px] leading-relaxed text-pretty text-fg-2">{text}</p>
        <ul className="mt-6 space-y-3">
          {points.map((p) => (
            <li key={p} className="flex gap-3 text-[15px] leading-relaxed">
              <span className="mt-0.5 grid h-5 w-5 shrink-0 place-items-center rounded-full bg-primary-soft text-primary"><Check className="h-3.5 w-3.5" aria-hidden /></span>
              {p}
            </li>
          ))}
        </ul>
      </div>
      <div className={`hp-stage rounded-2xl border border-line bg-surface-2 p-5 sm:p-8 ${flip ? 'lg:order-1' : ''}`}>{picture}</div>
    </div>
  )
}

function Office() {
  return (
    <section id="product" aria-labelledby="office-title" className="py-20 sm:py-28">
      <div className={shell}>
        <Feature
          id="office-title"
          title="Plan the whole week from one screen."
          text="Requests from phone calls and from the customer portal land in one queue. Approve them, turn them into work orders and put each one on a technician’s day."
          points={[
            'A week view of every technician, with jobs placed by time',
            'Priority and status on every request, so urgent work is seen first',
            'The customer’s equipment and its service history on the job',
          ]}
          picture={
            <Frame>
              <div className="flex items-center justify-between border-b border-line px-4 py-3">
                <p className="text-sm font-semibold">Service requests</p>
                <span className="rounded-md bg-primary px-2.5 py-1 text-xs font-semibold text-on-primary">New request</span>
              </div>
              {[
                ['SR-0231', 'AC not cooling, Room 204', 'Hotel Lakeview', 'Urgent', 'danger', 'New', 'info'],
                ['SR-0230', 'Lift door sensor fault', 'Greenwood Society', 'High', 'warning', 'Approved', 'violet'],
                ['SR-0229', 'Water purifier leaking', 'Sharma Residence', 'Normal', 'muted', 'Scheduled', 'success'],
                ['SR-0228', 'Yearly AMC visit, 6 units', 'Dr Mehta Clinic', 'Normal', 'muted', 'Scheduled', 'success'],
              ].map(([no, t, c, p, pt, s, st]) => (
                <div key={no} className="grid grid-cols-[4.5rem_minmax(0,1fr)_auto] items-center gap-3 border-b border-line px-4 py-3 last:border-b-0 sm:grid-cols-[4.5rem_minmax(0,1fr)_auto_auto]">
                  <span className="font-mono text-[11px] text-fg-3">{no}</span>
                  <div className="min-w-0"><p className="truncate text-[13px] font-medium">{t}</p><p className="truncate text-xs text-fg-3">{c}</p></div>
                  <span className="hidden sm:inline-flex"><Pill tone={pt as Tone}>{p}</Pill></span>
                  <Pill tone={st as Tone}>{s}</Pill>
                </div>
              ))}
            </Frame>
          }
        />
      </div>
    </section>
  )
}

function Field() {
  return (
    <section aria-labelledby="field-title" className="border-y border-line bg-surface py-20 sm:py-28">
      <div className={shell}>
        <Feature
          flip
          id="field-title"
          title="The job card is on the technician’s phone."
          text="Technicians see their day, accept or decline a job, call the customer and open the address in maps with one tap. Parts used come off the van’s stock when the job is completed."
          points={[
            'Works in the phone’s browser, nothing to install',
            'Parts used and returned are recorded against the van',
            'Completion notes go straight to the customer',
          ]}
          picture={
            <div className="mx-auto w-full max-w-[290px]">
              <div className="rounded-[2.2rem] border border-line-strong bg-ink p-2 shadow-[0_24px_48px_-24px_rgb(13_34_38/0.45)]">
                <div aria-hidden className="overflow-hidden rounded-[1.8rem] bg-bg text-left">
                  <div className="flex justify-between px-5 pt-3 font-mono text-[10px] text-fg-3"><span>12:45</span><span>OpsPilot</span></div>
                  <div className="space-y-3 p-4">
                    <div>
                      <p className="font-mono text-[11px] text-fg-3">WO-0147</p>
                      <p className="font-display text-lg leading-tight font-extrabold">Chiller service</p>
                      <div className="mt-1.5"><Pill tone="warning">In progress</Pill></div>
                    </div>
                    <div className="space-y-2 rounded-lg border border-line bg-surface p-3 text-[13px]">
                      <p className="font-semibold">Café Mocha</p>
                      <p className="flex items-center gap-2 text-primary"><MapPin className="h-3.5 w-3.5" /> Link Road, Andheri West</p>
                      <p className="flex items-center gap-2 text-primary"><Phone className="h-3.5 w-3.5" /> Call customer</p>
                    </div>
                    <div className="rounded-lg border border-line bg-surface p-3 text-[13px]">
                      <p className="mb-1.5 text-xs font-semibold text-fg-2">Parts used · VAN-1</p>
                      <p className="flex justify-between"><span>Air filter 20 in</span><span className="tabular-nums text-fg-3">1</span></p>
                      <p className="flex justify-between"><span>R32 refrigerant</span><span className="tabular-nums text-fg-3">0.5 kg</span></p>
                    </div>
                    <div className="grid h-11 place-items-center rounded-lg bg-primary text-sm font-semibold text-on-primary">Complete job</div>
                  </div>
                </div>
              </div>
            </div>
          }
        />
      </div>
    </section>
  )
}

function Billing() {
  return (
    <section aria-labelledby="billing-title" className="py-20 sm:py-28">
      <div className={shell}>
        <Feature
          id="billing-title"
          title="Bill from the finished job, and get paid sooner."
          text="Turn a completed work order into a GST invoice with your GSTIN, address and bank details. Customers see it in their own portal, with what is paid and what is still due."
          points={[
            'Printable tax invoice, saved as PDF from the browser',
            'Part payments recorded against each invoice',
            'A customer portal for requests, visits, equipment and invoices',
          ]}
          picture={
            <Frame>
              <div className="flex items-start justify-between gap-4 border-b border-line p-5">
                <div>
                  <p className="font-display text-base font-extrabold">Tax invoice</p>
                  <p className="mt-0.5 font-mono text-xs text-fg-3">INV-000042 · 27 Nov 2026</p>
                </div>
                <Pill tone="warning">Part paid</Pill>
              </div>
              <div className="grid grid-cols-2 gap-4 border-b border-line p-5 text-xs">
                <div><p className="font-semibold text-fg-3">From</p><p className="mt-1 font-medium">Cool Air Services</p><p className="font-mono text-[11px] text-fg-3">GSTIN 27ABCDE1234F1Z5</p></div>
                <div><p className="font-semibold text-fg-3">Bill to</p><p className="mt-1 font-medium">Hotel Lakeview</p><p className="text-fg-3">Powai, Mumbai</p></div>
              </div>
              <div className="space-y-2 p-5 text-[13px]">
                {[['Chiller service, DC-300', '3,500.00'], ['Air filter 20 in × 1', '450.00'], ['R32 refrigerant 0.5 kg', '1,050.00']].map(([l, v]) => (
                  <p key={l} className="flex justify-between gap-4"><span className="text-fg-2">{l}</span><span className="tabular-nums">₹{v}</span></p>
                ))}
                <p className="flex justify-between gap-4 border-t border-line pt-2"><span className="text-fg-2">GST 18%</span><span className="tabular-nums">₹900.00</span></p>
                <p className="flex justify-between gap-4 font-display text-base font-extrabold"><span>Total</span><span className="tabular-nums">₹5,900.00</span></p>
                <div className="mt-3 flex justify-between gap-4 rounded-lg bg-surface-2 px-3 py-2.5 text-xs">
                  <span><span className="text-fg-3">Paid</span> <span className="font-semibold tabular-nums">₹3,540</span></span>
                  <span><span className="text-fg-3">Due</span> <span className="font-semibold tabular-nums text-warning-fg">₹2,360</span></span>
                </div>
              </div>
            </Frame>
          }
        />
      </div>
    </section>
  )
}

const more: [LucideIcon, string, string][] = [
  [History, 'Equipment history', 'Every unit at every site, with its full service record.'],
  [Truck, 'Van and warehouse stock', 'Know what each van carries and what is running low.'],
  [ShoppingCart, 'Purchase orders', 'Reorder suggestions, supplier orders and stock receiving.'],
  [BadgeIndianRupee, 'Reports', 'Revenue, money owed to you, technician work and stock.'],
  [Download, 'CSV exports', 'Customers, work orders, invoices and stock, ready for Excel.'],
  [KeyRound, 'Roles and access', 'Separate logins for admins, managers, technicians and customers.'],
  [Bell, 'Notifications', 'Jobs assigned, requests approved, invoices issued, stock running low.'],
  [Search, 'Search everything', 'Press Ctrl K to find any customer, job or invoice.'],
]

function Everything() {
  return (
    <section aria-labelledby="more-title" className="border-t border-line bg-surface py-20 sm:py-24">
      <div className={shell}>
        <h2 id="more-title" className="max-w-[22ch] font-display text-[clamp(1.75rem,3vw,2.25rem)] leading-[1.1] font-extrabold tracking-[-0.025em] text-balance">
          And everything else a service business runs on.
        </h2>
        <ul className="mt-12 grid gap-x-10 gap-y-9 sm:grid-cols-2 lg:grid-cols-4">
          {more.map(([Icon, title, text]) => (
            <li key={title}>
              <Icon className="h-5 w-5 text-primary" aria-hidden />
              <h3 className="mt-3 text-[15px] font-semibold">{title}</h3>
              <p className="mt-1 text-sm leading-relaxed text-fg-2">{text}</p>
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}

const steps = [
  ['Request', 'A customer asks for a visit, in the portal or by phone.'],
  ['Work order', 'The office approves it and sets the work.'],
  ['Scheduled', 'It goes on a technician’s day.'],
  ['Completed', 'The technician records parts and notes.'],
  ['Invoiced', 'A GST invoice is made from the job.'],
  ['Paid', 'Payments are recorded until nothing is due.'],
]

function Flow() {
  return (
    <section id="how" aria-labelledby="how-title" className="border-t border-line py-20 sm:py-28">
      <div className={shell}>
        <div className="grid gap-6 lg:grid-cols-2 lg:items-end">
          <h2 id="how-title" className="max-w-[18ch] font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em] text-balance">
            One job, one record, from start to finish.
          </h2>
          <p className="max-w-[32rem] text-[17px] leading-relaxed text-fg-2 lg:justify-self-end">
            Each step follows from the one before, so nothing is typed twice and anyone in the office can see where a job stands.
          </p>
        </div>
        <ol className="hp-steps mt-14 grid gap-8 sm:grid-cols-3 lg:grid-cols-6 lg:gap-4">
          {steps.map(([title, text], i) => (
            <li key={title} className="relative">
              <div className="flex items-center gap-3">
                <span className={`relative z-10 grid h-8 w-8 shrink-0 place-items-center rounded-full border text-sm font-semibold tabular-nums ${i === steps.length - 1 ? 'border-primary bg-primary text-on-primary' : 'border-line-strong bg-surface text-fg'}`}>{i + 1}</span>
                {i < steps.length - 1 && <span aria-hidden className="hidden h-px flex-1 bg-line-strong lg:block" />}
              </div>
              <h3 className="mt-4 text-[15px] font-semibold">{title}</h3>
              <p className="mt-1 text-sm leading-relaxed text-fg-2">{text}</p>
            </li>
          ))}
        </ol>
      </div>
    </section>
  )
}

function Security() {
  const items: [LucideIcon, string, string][] = [
    [ShieldCheck, 'Your data stays yours', 'Your organization comes from your sign-in, never from what a browser sends, and every table is filtered by it.'],
    [Check, 'Tested on every build', 'Automated tests try to read another company’s data each time the code changes.'],
    [KeyRound, 'Safe sign-in', 'Passwords are stored hashed with BCrypt, and repeated wrong logins are slowed down.'],
    [Download, 'Leave with everything', 'Export customers, jobs, invoices and stock to CSV whenever you want.'],
  ]
  return (
    <section id="security" aria-labelledby="security-title" className="bg-ink py-20 text-ink-fg sm:py-28">
      <div className={`${shell} grid gap-12 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.3fr)]`}>
        <div>
          <h2 id="security-title" className="max-w-[16ch] font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em] text-balance text-ink-fg-active">
            Each company’s data, kept apart.
          </h2>
          <p className="mt-4 max-w-[28rem] text-[17px] leading-relaxed">
            Many companies use OpsPilot at the same time. None of them can see another’s customers, jobs or invoices.
          </p>
        </div>
        <ul className="grid gap-x-10 gap-y-8 sm:grid-cols-2">
          {items.map(([Icon, title, text]) => (
            <li key={title}>
              <Icon className="h-5 w-5 text-amber" aria-hidden />
              <h3 className="mt-3 text-[15px] font-semibold text-ink-fg-active">{title}</h3>
              <p className="mt-1 text-sm leading-relaxed">{text}</p>
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}

function Pricing({ appHome }: { appHome?: string }) {
  const included = ['Every feature on this page', 'Unlimited office and customer logins', 'Unlimited jobs, customers and invoices', 'Technician app, customer portal and inventory']
  return (
    <section id="pricing" aria-labelledby="pricing-title" className="py-20 sm:py-28">
      <div className={shell}>
        <div className="max-w-2xl">
          <h2 id="pricing-title" className="font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em] text-balance">Simple pricing, starting at zero.</h2>
          <p className="mt-4 text-[17px] leading-relaxed text-fg-2">Use all of OpsPilot free while the pilot runs. After it, you pay only for technicians in the field.</p>
        </div>
        <div className="mt-12 grid gap-5 lg:grid-cols-2">
          <div className="flex flex-col rounded-2xl border-2 border-primary bg-surface p-7 sm:p-8">
            <div className="flex items-center justify-between gap-3">
              <h3 className="font-display text-lg font-bold">Pilot</h3>
              <Pill tone="success">Open now</Pill>
            </div>
            <p className="mt-5 font-display text-5xl font-extrabold tracking-[-0.03em]">₹0</p>
            <p className="mt-1 text-sm text-fg-2">for the whole pilot period</p>
            <ul className="mt-7 flex-1 space-y-3 text-[15px]">
              {included.map((t) => <li key={t} className="flex gap-2.5"><Check className="mt-1 h-4 w-4 shrink-0 text-primary" aria-hidden />{t}</li>)}
            </ul>
            <div className="mt-8">
              <Btn href={appHome ?? '/signup'}>{appHome ? 'Open OpsPilot' : 'Start the free pilot'} <ArrowRight className="hp-arrow h-4 w-4" aria-hidden /></Btn>
            </div>
          </div>
          <div className="flex flex-col rounded-2xl border border-line bg-surface p-7 sm:p-8">
            <h3 className="font-display text-lg font-bold">After the pilot</h3>
            <p className="mt-5 font-display text-3xl leading-tight font-extrabold tracking-[-0.02em]">Per technician, per month</p>
            <p className="mt-1 text-sm text-fg-2">price announced before the pilot ends</p>
            <p className="mt-7 flex-1 text-[15px] leading-relaxed text-fg-2">
              Office and customer logins stay free. Pilot companies hear the price first, and anyone can leave with all
              of their data.
            </p>
          </div>
        </div>
      </div>
    </section>
  )
}

const faqs: [string, string][] = [
  ['Do my technicians need to install an app?', 'No. OpsPilot opens in the phone’s browser. Technicians sign in with your organization code and their own email.'],
  ['Can I make GST invoices?', 'Yes. Add your GSTIN, address and bank details once, and every invoice shows them. The customer’s GSTIN is printed too when you have it.'],
  ['Can my customers see their jobs and invoices?', 'Yes, if you invite them. Customers get their own login to raise requests and see visits, their equipment and invoices.'],
  ['What happens after the pilot?', 'We announce the per-technician price before the pilot ends. If you decide not to continue, you can export all of your data to CSV.'],
  ['Is my data safe from other companies on OpsPilot?', 'Yes. Your organization is taken from your sign-in and every query is filtered by it. Automated tests check this on every change.'],
]

function Faq() {
  return (
    <section id="faq" aria-labelledby="faq-title" className="border-t border-line bg-surface py-20 sm:py-28">
      <div className={`${shell} grid gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.6fr)]`}>
        <h2 id="faq-title" className="font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em]">Questions</h2>
        <div className="border-t border-line">
          {faqs.map(([q, a]) => (
            <details key={q} className="hp-faq group border-b border-line">
              <summary className="flex cursor-pointer list-none items-center justify-between gap-4 py-5 text-[16px] font-semibold">
                {q}
                <ChevronDown className="h-5 w-5 shrink-0 text-fg-3 transition-transform duration-200 group-open:rotate-180" aria-hidden />
              </summary>
              <p className="-mt-1 pb-5 max-w-[60ch] text-[15px] leading-relaxed text-fg-2">{a}</p>
            </details>
          ))}
        </div>
      </div>
    </section>
  )
}

function FinalCta({ appHome }: { appHome?: string }) {
  return (
    <section aria-labelledby="cta-title" className="border-t border-line py-20 sm:py-24">
      <div className={`${shell} flex flex-col gap-8 lg:flex-row lg:items-center lg:justify-between`}>
        <div>
          <h2 id="cta-title" className="max-w-[20ch] font-display text-[clamp(1.9rem,3.6vw,2.75rem)] leading-[1.08] font-extrabold tracking-[-0.03em] text-balance">
            Put tomorrow’s jobs on the schedule today.
          </h2>
          <p className="mt-3 text-[17px] text-fg-2">Create your organization in two minutes, then invite your team.</p>
        </div>
        <div className="flex flex-col gap-3 sm:flex-row">
          {appHome ? (
            <Btn href={appHome}>Open OpsPilot <ArrowRight className="hp-arrow h-4 w-4" aria-hidden /></Btn>
          ) : (
            <>
              <Btn href="/signup">Start the free pilot <ArrowRight className="hp-arrow h-4 w-4" aria-hidden /></Btn>
              <Btn href="/login" kind="quiet">Log in</Btn>
            </>
          )}
        </div>
      </div>
    </section>
  )
}

function Footer({ appHome }: { appHome?: string }) {
  return (
    <footer className="border-t border-line bg-surface">
      <div className={`${shell} flex flex-col gap-4 py-8 text-sm text-fg-3 sm:flex-row sm:items-center sm:justify-between`}>
        <p className="flex items-center gap-2"><Logo className="h-5 w-5" /> <span className="font-semibold text-fg-2">OpsPilot</span> · Field service software for service companies</p>
        <div className="flex gap-5">
          <a href="#pricing" className="hover:text-fg">Pricing</a>
          <a href="#faq" className="hover:text-fg">FAQ</a>
          {appHome ? <a href={appHome} className="hover:text-fg">Open OpsPilot</a> : <a href="/login" className="hover:text-fg">Log in</a>}
        </div>
      </div>
    </footer>
  )
}
