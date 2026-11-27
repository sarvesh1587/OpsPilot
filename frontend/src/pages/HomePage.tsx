import {
  ArrowRight, BadgeIndianRupee, Bell, Boxes, CalendarDays, Check, CheckCircle2, ClipboardList, FileText, LayoutDashboard,
  Lock, Package, Search, ShieldCheck, Smartphone, Users, Wrench, type LucideIcon,
} from 'lucide-react'
import { useEffect, useRef, useState, type CSSProperties, type FormEvent, type ReactNode } from 'react'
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
 * Public homepage (D-075). Always dark, launch-page style: glow + grain hero, a tilted product shot with floating
 * cards, a bento grid of features, the job flow, pilot pricing. Effects (reveal, glass nav, card spotlight) are plain
 * DOM in homeEffects.ts. Links are plain <a> so the same markup also works as a static preview page.
 */
export function HomePage({ appHome }: { appHome?: string }) {
  const root = useRef<HTMLDivElement>(null)
  useEffect(() => (root.current ? enhanceHome(root.current) : undefined), [])
  return (
    <div ref={root} className="hp hp-grain min-h-dvh font-sans antialiased">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[70] focus:rounded-md focus:bg-white focus:px-3 focus:py-2 focus:text-black">Skip to content</a>
      <Nav appHome={appHome} />
      <Hero appHome={appHome} />
      <main id="main">
        <Bento />
        <Flow />
        <Pricing appHome={appHome} />
        <FinalCta appHome={appHome} />
      </main>
      <Footer appHome={appHome} />
    </div>
  )
}

const shell = 'mx-auto w-full max-w-[1200px] px-4 sm:px-6'
const d = (ms: number) => ({ '--d': `${ms}ms` }) as CSSProperties

function Logo({ className = 'h-7 w-7' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden>
      <rect x="1.5" y="1.5" width="21" height="21" rx="6.5" fill="#0b6e6e" />
      <rect x="1.5" y="1.5" width="21" height="10.5" rx="6.5" fill="#36b3aa" opacity="0.35" />
      <path d="M7 12.5 10.4 16 17 8.5" fill="none" stroke="#f2b13a" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

function Nav({ appHome }: { appHome?: string }) {
  return (
    <header data-nav className="hp-nav fixed inset-x-0 top-0 z-50">
      <nav aria-label="Main" className={`${shell} flex h-16 items-center justify-between gap-4`}>
        <a href="/" className="flex items-center gap-2.5 font-display text-[17px] font-extrabold tracking-tight">
          <Logo /> OpsPilot
        </a>
        <div className="hidden items-center gap-1 text-sm text-[var(--hp-fg-2)] md:flex">
          <a href="#features" className="rounded-full px-3.5 py-2 transition-colors hover:text-[var(--hp-fg)]">Features</a>
          <a href="#how" className="rounded-full px-3.5 py-2 transition-colors hover:text-[var(--hp-fg)]">How it works</a>
          <a href="#pricing" className="rounded-full px-3.5 py-2 transition-colors hover:text-[var(--hp-fg)]">Pricing</a>
        </div>
        <div className="flex items-center gap-2 text-sm">
          {appHome ? (
            <a href={appHome} className="hp-btn hp-btn-amber h-9 px-4">Open OpsPilot</a>
          ) : (
            <>
              <a href="/login" className="rounded-full px-3 py-2 font-medium text-[var(--hp-fg-2)] transition-colors hover:text-[var(--hp-fg)]">Log in</a>
              <a href="/signup" className="hp-btn hp-btn-amber h-9 px-4">Start free</a>
            </>
          )}
        </div>
      </nav>
    </header>
  )
}

function Hero({ appHome }: { appHome?: string }) {
  return (
    <section className="relative overflow-hidden pt-32 sm:pt-40">
      <div aria-hidden className="hp-aurora" />
      <div aria-hidden className="hp-grid" />
      <div className={`${shell} relative text-center`}>
        <h1 data-reveal className="mx-auto max-w-[15ch] font-display text-[clamp(2.6rem,7.2vw,5.6rem)] leading-[0.98] font-extrabold tracking-[-0.045em] text-balance">
          Field service that runs <span className="text-[var(--hp-amber)]">like clockwork.</span>
        </h1>
        <p data-reveal style={d(80)} className="mx-auto mt-6 max-w-[40rem] text-[clamp(1.05rem,1.6vw,1.25rem)] leading-relaxed text-pretty text-[var(--hp-fg-2)]">
          Requests, scheduling, technicians on their phones, parts in every van and invoices your customers can see.
          One calm place for AC, lift and appliance service teams.
        </p>
        <div data-reveal style={d(160)} className="mt-9 flex justify-center">
          {appHome ? (
            <a href={appHome} className="hp-btn hp-btn-amber h-12 px-6 text-[15px]">
              Go to your dashboard <ArrowRight className="hp-arrow h-4 w-4" aria-hidden />
            </a>
          ) : (
            <CodeClaim />
          )}
        </div>
        <p data-reveal style={d(240)} className="mt-5 flex flex-wrap justify-center gap-x-6 gap-y-2 text-[13px] text-[var(--hp-fg-2)]">
          {['Free during the pilot', 'No card needed', 'Each company’s data sealed off'].map((t) => (
            <span key={t} className="inline-flex items-center gap-1.5"><Check className="h-3.5 w-3.5 text-[var(--hp-petrol)]" aria-hidden />{t}</span>
          ))}
        </p>
      </div>
      <ProductShot />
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
    <form onSubmit={submit} className="w-full max-w-[32rem]">
      <label htmlFor="home-code" className="sr-only">Choose your organization code</label>
      <div className="flex flex-col gap-2 rounded-[22px] bg-white/[0.05] p-1.5 shadow-[0_0_0_1px_rgb(255_255_255/0.12)_inset,0_20px_60px_-20px_rgb(0_0_0/0.8)] backdrop-blur-md transition-shadow focus-within:shadow-[0_0_0_1px_rgb(242_177_58/0.7)_inset,0_20px_60px_-20px_rgb(0_0_0/0.8)] sm:flex-row sm:rounded-full">
        <div className="flex min-w-0 flex-1 items-center rounded-full pl-4 text-left">
          <span className="font-mono text-sm text-[var(--hp-fg-3)]" aria-hidden>opspilot/</span>
          <input id="home-code" name="code" autoComplete="off" spellCheck={false} placeholder="your-company" value={code}
            onChange={(e) => setCode(e.target.value)} aria-describedby="home-code-hint"
            className="h-11 min-w-0 flex-1 bg-transparent pl-1 font-mono text-[15px] text-[var(--hp-fg)] outline-none placeholder:text-[var(--hp-fg-3)]" />
        </div>
        <button type="submit" className="hp-btn hp-btn-amber h-11 px-5 text-[15px]">
          Create your workspace <ArrowRight className="hp-arrow h-4 w-4" aria-hidden />
        </button>
      </div>
      <p id="home-code-hint" className="mt-2.5 text-xs text-[var(--hp-fg-3)]">Choose your organization code. Your team types it to sign in.</p>
    </form>
  )
}

// ---------------- product shot ----------------

const tones = {
  done: 'bg-[#123a2c] text-[#8be3b5] ring-[#2f8f63]/50',
  live: 'bg-[#3a2c10] text-[#f6cd7a] ring-[#b9861f]/50',
  next: 'bg-[#10293d] text-[#9ccdf5] ring-[#3478ad]/50',
}

function ProductShot() {
  return (
    <div data-reveal style={d(320)} className={`${shell} relative mt-16 sm:mt-20`}>
      <div aria-hidden className="pointer-events-none absolute inset-x-[10%] top-[18%] h-[60%] rounded-full bg-[radial-gradient(closest-side,rgb(54_179_170/0.35),transparent)] blur-3xl" />
      <div className="hp-stage relative">
        <div className="hp-tilt" aria-hidden>
          <AppWindow />
        </div>
        <FloatingCards />
      </div>
      <p className="sr-only">
        Picture of the OpsPilot office screen: today’s schedule with three technicians, open jobs and revenue, plus a
        technician’s phone and two notifications.
      </p>
      <div aria-hidden className="pointer-events-none absolute inset-x-0 bottom-0 h-40 bg-gradient-to-t from-[var(--hp-bg)] to-transparent" />
    </div>
  )
}

const sideNav: [LucideIcon, string][] = [
  [LayoutDashboard, 'Dashboard'], [ClipboardList, 'Requests'], [Wrench, 'Work orders'], [CalendarDays, 'Schedule'],
  [Users, 'Customers'], [Package, 'Inventory'], [FileText, 'Invoices'],
]

function AppWindow() {
  return (
    <div className="hp-window overflow-hidden rounded-[18px] text-left sm:rounded-[22px]">
      <div className="flex h-10 items-center gap-2 border-b border-[var(--hp-line)] px-4">
        <span className="h-2.5 w-2.5 rounded-full bg-[#ff5f57]/80" /><span className="h-2.5 w-2.5 rounded-full bg-[#febc2e]/80" /><span className="h-2.5 w-2.5 rounded-full bg-[#28c840]/80" />
        <div className="mx-auto hidden h-6 w-72 items-center justify-center gap-1.5 rounded-md bg-white/[0.04] font-mono text-[11px] text-[var(--hp-fg-3)] sm:flex">
          <Lock className="h-3 w-3" /> app.opspilot / cool-air
        </div>
      </div>
      <div className="flex">
        <aside className="hidden w-52 shrink-0 border-r border-[var(--hp-line)] p-3 md:block">
          <div className="mb-4 flex items-center gap-2 px-2 pt-1 font-display text-sm font-bold"><Logo className="h-5 w-5" /> Cool Air</div>
          {sideNav.map(([Icon, label], i) => (
            <div key={label} className={`flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] ${i === 0 ? 'bg-white/[0.07] text-[var(--hp-fg)]' : 'text-[var(--hp-fg-3)]'}`}>
              <Icon className="h-4 w-4" /> {label}
            </div>
          ))}
        </aside>
        <div className="min-w-0 flex-1 p-4 sm:p-6">
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="font-display text-lg font-bold sm:text-xl">Good morning, Priya</p>
              <p className="text-xs text-[var(--hp-fg-3)]">Thursday · 6 jobs today</p>
            </div>
            <div className="hidden items-center gap-2 sm:flex">
              <div className="flex h-8 w-52 items-center gap-2 rounded-lg bg-white/[0.04] px-2.5 text-xs text-[var(--hp-fg-3)] ring-1 ring-[var(--hp-line)]"><Search className="h-3.5 w-3.5" /> Search <span className="ml-auto font-mono">Ctrl K</span></div>
              <div className="grid h-8 w-8 place-items-center rounded-lg bg-white/[0.04] ring-1 ring-[var(--hp-line)]"><Bell className="h-4 w-4 text-[var(--hp-fg-2)]" /></div>
            </div>
          </div>
          <div className="mt-5 grid grid-cols-2 gap-3 lg:grid-cols-4">
            {[['Open jobs', '14', '3 new today'], ['To schedule', '4', '2 urgent'], ['Billed this month', '₹2.84L', 'INR'], ['Unpaid', '₹61,200', '5 invoices']].map(([k, v, s], i) => (
              <div key={k} className={`rounded-xl bg-white/[0.035] p-3 ring-1 ring-[var(--hp-line)] ${i > 1 ? 'hidden lg:block' : ''}`}>
                <p className="text-[11px] text-[var(--hp-fg-3)]">{k}</p>
                <p className="mt-1 font-display text-xl font-extrabold tabular-nums sm:text-2xl">{v}</p>
                <p className="text-[11px] text-[var(--hp-fg-3)]">{s}</p>
              </div>
            ))}
          </div>
          <Board />
        </div>
      </div>
    </div>
  )
}

function Board() {
  const start = 8, hours = 10, now = 12.75
  const at = (h: number) => `${((h - start) / hours) * 100}%`
  const rows: { name: string; van: string; jobs: [number, number, string, string, keyof typeof tones][] }[] = [
    { name: 'Tara', van: 'VAN-1', jobs: [[9, 11, 'AC repair', 'WO-0142', 'done'], [12, 14.5, 'Chiller service', 'WO-0147', 'live'], [15.5, 17.5, 'Gas refill', 'WO-0153', 'next']] },
    { name: 'Arjun', van: 'VAN-2', jobs: [[8.5, 10.5, 'Lift check', 'WO-0139', 'done'], [13, 15, 'Door sensor', 'WO-0150', 'next']] },
    { name: 'Meera', van: 'VAN-3', jobs: [[10.5, 13.5, 'Install split AC', 'WO-0144', 'live'], [15, 17, 'AMC visit', 'WO-0152', 'next']] },
  ]
  return (
    <div className="mt-4 rounded-xl bg-white/[0.025] p-3 ring-1 ring-[var(--hp-line)] sm:p-4">
      <div className="mb-2 flex items-center justify-between">
        <p className="text-[13px] font-semibold">Today’s schedule</p>
        <p className="font-mono text-[10px] text-[var(--hp-fg-3)]">8am - 6pm</p>
      </div>
      <div className="relative space-y-2">
        <div className="hp-now absolute top-0 bottom-0 z-10 w-px bg-[var(--hp-amber)] shadow-[0_0_12px_rgb(242_177_58/0.9)]" style={{ left: `calc(4.5rem + (100% - 4.5rem) * ${(now - start) / hours})` }}>
          <span className="absolute -top-1 -left-[3px] h-[7px] w-[7px] rounded-full bg-[var(--hp-amber)]" />
        </div>
        {rows.map((r) => (
          <div key={r.name} className="flex items-center">
            <div className="w-[4.5rem] shrink-0">
              <p className="text-[13px] font-semibold">{r.name}</p>
              <p className="font-mono text-[10px] text-[var(--hp-fg-3)]">{r.van}</p>
            </div>
            <div className="relative h-12 flex-1 rounded-lg bg-white/[0.03]">
              {r.jobs.map(([from, to, label, no, tone]) => (
                <div key={no} className={`absolute top-1 bottom-1 overflow-hidden rounded-md px-2 py-1 ring-1 ring-inset ${tones[tone]}`}
                  style={{ left: at(from), width: `calc(${at(to)} - ${at(from)} - 4px)` }}>
                  <p className="truncate text-[11px] font-semibold">{label}</p>
                  <p className="truncate font-mono text-[10px]">{no}</p>
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}

function FloatingCards() {
  return (
    <div aria-hidden className="pointer-events-none absolute inset-0 hidden sm:block">
      <div className="hp-float absolute -top-6 -left-2 lg:-left-10">
        <div className="hp-glass flex w-64 items-center gap-3 rounded-2xl p-3.5 text-left">
          <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl bg-[#123a2c] text-[#8be3b5]"><BadgeIndianRupee className="h-5 w-5" /></span>
          <div className="min-w-0">
            <p className="text-[13px] font-semibold">INV-000042 paid</p>
            <p className="text-xs text-[var(--hp-fg-2)]">Hotel Lakeview · ₹5,900</p>
          </div>
        </div>
      </div>
      <div className="hp-float-2 absolute bottom-[22%] -left-2 hidden lg:-left-14 lg:block">
        <div className="hp-glass w-60 rounded-2xl p-3.5 text-left">
          <p className="flex items-center gap-2 text-[13px] font-semibold"><span className="h-2 w-2 rounded-full bg-[var(--hp-amber)]" />Low stock in VAN-1</p>
          <p className="mt-1 text-xs text-[var(--hp-fg-2)]">R32 refrigerant · 2 kg left</p>
          <div className="mt-2.5 h-1.5 rounded-full bg-white/10"><div className="h-full w-1/5 rounded-full bg-[var(--hp-amber)]" /></div>
        </div>
      </div>
      <div className="hp-float-2 absolute -right-2 bottom-[6%] lg:-right-8">
        <Phone />
      </div>
    </div>
  )
}

function Phone() {
  return (
    <div className="w-[200px] rounded-[34px] bg-[#020607] p-2 text-left shadow-[0_0_0_1px_rgb(255_255_255/0.14),0_40px_80px_-20px_rgb(0_0_0/0.9)] lg:w-[230px]">
      <div className="overflow-hidden rounded-[27px] bg-[#0b1719]">
        <div className="flex justify-between px-4 pt-2.5 font-mono text-[9px] text-[var(--hp-fg-3)]"><span>12:45</span><span>OpsPilot</span></div>
        <div className="space-y-2.5 p-3.5">
          <p className="font-mono text-[10px] text-[var(--hp-fg-3)]">WO-0147 · In progress</p>
          <p className="font-display text-base leading-tight font-extrabold">Chiller service</p>
          <p className="text-[11px] text-[var(--hp-fg-2)]">Café Mocha · DC-300</p>
          <div className="rounded-xl bg-white/[0.05] p-2.5 text-[11px] ring-1 ring-[var(--hp-line)]">
            <p className="mb-1.5 font-semibold text-[var(--hp-fg-2)]">Parts used</p>
            <p className="flex justify-between"><span>Air filter 20in</span><span className="text-[var(--hp-fg-3)]">1</span></p>
            <p className="flex justify-between"><span>R32 refrigerant</span><span className="text-[var(--hp-fg-3)]">0.5 kg</span></p>
          </div>
          <div className="grid h-10 place-items-center rounded-xl bg-[var(--hp-petrol-deep)] text-[13px] font-semibold text-white shadow-[0_8px_24px_-8px_rgb(54_179_170/0.7)]">Complete job</div>
        </div>
      </div>
    </div>
  )
}

// ---------------- bento ----------------

function SectionHead({ id, title, text }: { id: string; title: ReactNode; text: string }) {
  return (
    <div className="mx-auto max-w-3xl text-center">
      <h2 id={id} data-reveal className="font-display text-[clamp(2rem,4.6vw,3.4rem)] leading-[1.04] font-extrabold tracking-[-0.035em] text-balance">{title}</h2>
      <p data-reveal style={d(80)} className="mx-auto mt-4 max-w-xl text-lg text-pretty text-[var(--hp-fg-2)]">{text}</p>
    </div>
  )
}

function Card({ className = '', delay = 0, icon, title, text, children }: { className?: string; delay?: number; icon: ReactNode; title: string; text: string; children?: ReactNode }) {
  return (
    <div data-reveal data-spot style={d(delay)} className={`hp-card flex flex-col p-6 sm:p-7 ${className}`}>
      <span className="grid h-10 w-10 place-items-center rounded-xl bg-white/[0.06] text-[var(--hp-petrol)] ring-1 ring-[var(--hp-line)]" aria-hidden>{icon}</span>
      <h3 className="mt-5 font-display text-xl font-bold tracking-tight">{title}</h3>
      <p className="mt-2 text-[15px] leading-relaxed text-[var(--hp-fg-2)]">{text}</p>
      {children && <div aria-hidden className="mt-6 flex flex-1 flex-col justify-end">{children}</div>}
    </div>
  )
}

function Bento() {
  return (
    <section id="features" aria-labelledby="features-title" className="relative py-24 sm:py-32">
      <div className={shell}>
        <SectionHead id="features-title" title={<>Everything the job needs. <span className="text-[var(--hp-fg-3)]">Nothing it doesn’t.</span></>}
          text="The office, the technicians and the customers all work on the same job record, so nobody asks “what’s the status?” again." />
        <div className="mt-14 grid gap-4 md:grid-cols-6">
          <Card className="md:col-span-4" icon={<CalendarDays className="h-5 w-5" />} title="A schedule that says no to double bookings"
            text="See the week per technician, give a job to whoever is free, and the database refuses an overlapping visit, even when two people click at once.">
            <div className="grid grid-cols-5 gap-1.5">
              {['Mon', 'Tue', 'Wed', 'Thu', 'Fri'].map((day, i) => (
                <div key={day} className="space-y-1.5">
                  <p className="text-center font-mono text-[10px] text-[var(--hp-fg-3)]">{day}</p>
                  {[0, 1, 2].map((n) => {
                    const t = (i + n) % 3 === 0 ? tones.done : (i + n) % 3 === 1 ? tones.next : tones.live
                    return <div key={n} className={`h-7 rounded-md ring-1 ring-inset ${t} ${(i * 3 + n) % 4 === 3 ? 'opacity-30' : ''}`} />
                  })}
                </div>
              ))}
            </div>
          </Card>
          <Card className="md:col-span-2" delay={80} icon={<Smartphone className="h-5 w-5" />} title="A phone app for technicians"
            text="Today’s jobs, big buttons, parts from their own van.">
            <div className="space-y-2">
              {[['Accepted', '9:02'], ['Started', '9:20'], ['Completed', '10:48']].map(([s, t], i) => (
                <div key={s} className="flex items-center gap-2.5 text-[13px]">
                  <span className={`grid h-5 w-5 place-items-center rounded-full ${i < 2 ? 'bg-[var(--hp-petrol-deep)] text-white' : 'bg-[var(--hp-amber)] text-black'}`}><Check className="h-3 w-3" /></span>
                  <span className="flex-1">{s}</span><span className="font-mono text-[11px] text-[var(--hp-fg-3)]">{t}</span>
                </div>
              ))}
            </div>
          </Card>
          <Card className="md:col-span-2" icon={<Users className="h-5 w-5" />} title="A portal for your customers"
            text="They book visits, follow the job and see what they still owe. Only their own data.">
            <div className="rounded-xl bg-white/[0.04] p-3 ring-1 ring-[var(--hp-line)]">
              <p className="text-[13px]">AC not cooling, Room 204</p>
              <div className="mt-2.5 flex items-center gap-1.5 text-[11px]">
                {['Requested', 'Approved', 'Scheduled'].map((s, i) => (
                  <span key={s} className={`rounded-full px-2 py-0.5 ring-1 ${i < 2 ? 'text-[var(--hp-fg-2)] ring-[var(--hp-line)]' : 'bg-[#10293d] text-[#9ccdf5] ring-[#3478ad]/50'}`}>{s}</span>
                ))}
              </div>
            </div>
          </Card>
          <Card className="md:col-span-2" delay={80} icon={<FileText className="h-5 w-5" />} title="Invoices from the finished job"
            text="One click from job to invoice, tax per line, partial payments.">
            <div className="rounded-xl bg-white/[0.04] p-3 ring-1 ring-[var(--hp-line)]">
              <div className="flex justify-between text-[13px]"><span className="font-mono">INV-000042</span><span className="tabular-nums">₹5,900</span></div>
              <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-white/10"><div className="h-full w-[60%] rounded-full bg-[var(--hp-petrol)]" /></div>
              <p className="mt-1.5 text-[11px] text-[var(--hp-fg-3)]">₹3,540 paid · ₹2,360 due</p>
            </div>
          </Card>
          <Card className="md:col-span-2" delay={160} icon={<Boxes className="h-5 w-5" />} title="Stock in every store and van"
            text="Every change is a ledger line. Low stock warns you; purchase orders bring it back.">
            <div className="space-y-2.5 rounded-xl bg-white/[0.04] p-3 ring-1 ring-[var(--hp-line)] text-[12px]">
              {([['Capacitor 45uF', 80, 'var(--hp-petrol)'], ['Air filter 20in', 55, 'var(--hp-petrol)'], ['R32 refrigerant', 18, 'var(--hp-amber)']] as const).map(([n, w, c]) => (
                <div key={n}>
                  <div className="flex justify-between"><span>{n}</span><span className="font-mono text-[var(--hp-fg-3)]">{w}%</span></div>
                  <div className="mt-1 h-1 rounded-full bg-white/10"><div className="h-full rounded-full" style={{ width: `${w}%`, background: c }} /></div>
                </div>
              ))}
            </div>
          </Card>
          <div data-reveal data-spot className="hp-card flex flex-col gap-6 p-6 sm:p-8 md:col-span-6 md:flex-row md:items-center">
            <span className="grid h-12 w-12 shrink-0 place-items-center rounded-2xl bg-[var(--hp-petrol-deep)]/40 text-[var(--hp-petrol)] ring-1 ring-[var(--hp-petrol)]/40" aria-hidden><ShieldCheck className="h-6 w-6" /></span>
            <div className="flex-1">
              <h3 className="font-display text-xl font-bold tracking-tight">Every company’s data, sealed off</h3>
              <p className="mt-2 max-w-2xl text-[15px] leading-relaxed text-[var(--hp-fg-2)]">
                Your organization comes from your sign-in, never from what a browser sends. Every table is filtered by it,
                and automated tests try to read another company’s data on every build.
              </p>
            </div>
            <div aria-hidden className="flex flex-wrap gap-2 font-mono text-xs">
              {['cool-air', 'lift-co', 'fresh-appliances'].map((c, i) => (
                <span key={c} className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1.5 ring-1 ${i === 0 ? 'bg-[var(--hp-petrol-deep)]/30 text-[var(--hp-fg)] ring-[var(--hp-petrol)]/50' : 'text-[var(--hp-fg-3)] ring-[var(--hp-line)]'}`}>
                  <Lock className="h-3 w-3" />{c}
                </span>
              ))}
            </div>
          </div>
        </div>
      </div>
    </section>
  )
}

// ---------------- flow ----------------

function Flow() {
  const steps = [
    { icon: <ClipboardList className="h-5 w-5" />, title: 'Request', text: 'Booked in the portal or logged from a call.' },
    { icon: <CalendarDays className="h-5 w-5" />, title: 'Schedule', text: 'Approved and given to a free technician.' },
    { icon: <Wrench className="h-5 w-5" />, title: 'Work', text: 'Done on the phone, parts taken from the van.' },
    { icon: <CheckCircle2 className="h-5 w-5" />, title: 'Get paid', text: 'Invoiced in a click, paid in parts or in full.' },
  ]
  return (
    <section id="how" aria-labelledby="how-title" className="relative py-24 sm:py-32">
      <div aria-hidden className="pointer-events-none absolute inset-x-0 top-1/2 h-80 -translate-y-1/2 bg-[radial-gradient(50%_50%_at_50%_50%,rgb(11_110_110/0.22),transparent)]" />
      <div className={`${shell} relative`}>
        <SectionHead id="how-title" title="From the first call to the paid invoice" text="One job record moves through four steps. Everyone sees where it is, nobody chases WhatsApp messages." />
        <div data-reveal className="relative mt-16">
          <div aria-hidden className="absolute top-6 right-[12.5%] left-[12.5%] hidden h-px bg-[var(--hp-line)] md:block">
            <div className="hp-flow-line h-full bg-gradient-to-r from-[var(--hp-petrol)] via-[var(--hp-petrol)] to-[var(--hp-amber)]" />
          </div>
          <ol className="grid gap-10 md:grid-cols-4 md:gap-6">
            {steps.map((s, i) => (
              <li key={s.title} className="relative text-center">
                <span className={`relative mx-auto grid h-12 w-12 place-items-center rounded-2xl ring-1 ${i === 3 ? 'bg-[#3a2c10] text-[var(--hp-amber)] ring-[var(--hp-amber)]/50' : 'bg-[var(--hp-bg-2)] text-[var(--hp-petrol)] ring-[var(--hp-line-2)]'}`} aria-hidden>{s.icon}</span>
                <p className="mt-4 font-mono text-xs text-[var(--hp-fg-3)]">Step {i + 1}</p>
                <h3 className="mt-1 font-display text-lg font-bold">{s.title}</h3>
                <p className="mx-auto mt-1.5 max-w-[16rem] text-[15px] text-[var(--hp-fg-2)]">{s.text}</p>
              </li>
            ))}
          </ol>
        </div>
      </div>
    </section>
  )
}

// ---------------- pricing, final call, footer ----------------

function Pricing({ appHome }: { appHome?: string }) {
  const included = ['Unlimited jobs, customers and invoices', 'Technician app and customer portal', 'Inventory, vans and purchase orders', 'Reports and email notifications']
  return (
    <section id="pricing" aria-labelledby="pricing-title" className="py-24 sm:py-32">
      <div className={shell}>
        <SectionHead id="pricing-title" title="Simple pricing" text="OpsPilot is in its pilot. Every feature is free while we build it with the first service companies." />
        <div className="mx-auto mt-14 grid max-w-4xl gap-4 md:grid-cols-[1.15fr_1fr]">
          <div data-reveal className="hp-pilot flex flex-col rounded-[28px] p-8">
            <div className="flex items-center justify-between">
              <p className="font-display text-lg font-bold">Pilot</p>
              <span className="rounded-full bg-[var(--hp-amber)]/15 px-2.5 py-1 text-xs font-semibold text-[var(--hp-amber)] ring-1 ring-[var(--hp-amber)]/30">Open now</span>
            </div>
            <p className="mt-4 font-display text-6xl font-extrabold tracking-[-0.04em]">₹0</p>
            <p className="mt-1 text-sm text-[var(--hp-fg-2)]">for the whole pilot period</p>
            <ul className="mt-7 flex-1 space-y-3 text-[15px]">
              {included.map((t) => <li key={t} className="flex gap-2.5"><Check className="mt-1 h-4 w-4 shrink-0 text-[var(--hp-petrol)]" aria-hidden />{t}</li>)}
            </ul>
            <a href={appHome ?? '/signup'} className="hp-btn hp-btn-amber mt-8 h-12 text-[15px]">
              {appHome ? 'Open OpsPilot' : 'Create your workspace'} <ArrowRight className="hp-arrow h-4 w-4" aria-hidden />
            </a>
          </div>
          <div data-reveal style={d(80)} className="hp-card flex flex-col p-8">
            <p className="font-display text-lg font-bold">After the pilot</p>
            <p className="mt-4 font-display text-3xl leading-tight font-extrabold tracking-tight">Per technician,<br />per month</p>
            <p className="mt-1 text-sm text-[var(--hp-fg-2)]">price announced before the pilot ends</p>
            <p className="mt-7 flex-1 text-[15px] leading-relaxed text-[var(--hp-fg-2)]">
              Office and customer logins stay free. You pay only for technicians in the field. Pilot companies hear the
              price first and can leave with all their data.
            </p>
          </div>
        </div>
      </div>
    </section>
  )
}

function FinalCta({ appHome }: { appHome?: string }) {
  return (
    <section aria-labelledby="cta-title" className="px-4 pb-24 sm:px-6 sm:pb-32">
      <div data-reveal className="relative mx-auto max-w-[1200px] overflow-hidden rounded-[32px] border border-[var(--hp-line-2)] bg-[var(--hp-bg-2)] px-6 py-20 text-center sm:py-24">
        <div aria-hidden className="pointer-events-none absolute inset-0 bg-[radial-gradient(60%_80%_at_50%_0%,rgb(54_179_170/0.28),transparent_70%),radial-gradient(40%_60%_at_80%_100%,rgb(242_177_58/0.16),transparent_70%)]" />
        <div aria-hidden className="hp-grid" />
        <div className="relative">
          <h2 id="cta-title" className="mx-auto max-w-[18ch] font-display text-[clamp(2rem,5vw,3.8rem)] leading-[1.02] font-extrabold tracking-[-0.04em] text-balance">
            Put tomorrow’s jobs on the board today.
          </h2>
          <p className="mx-auto mt-5 max-w-lg text-lg text-[var(--hp-fg-2)]">Create your organization in two minutes, then invite your team.</p>
          <div className="mt-9 flex flex-col justify-center gap-3 sm:flex-row">
            <a href={appHome ?? '/signup'} className="hp-btn hp-btn-amber h-12 px-6 text-[15px]">
              {appHome ? 'Open OpsPilot' : 'Start free'} <ArrowRight className="hp-arrow h-4 w-4" aria-hidden />
            </a>
            {!appHome && <a href="/login" className="hp-btn hp-btn-ghost h-12 px-6 text-[15px]">Log in to your organization</a>}
          </div>
        </div>
      </div>
    </section>
  )
}

function Footer({ appHome }: { appHome?: string }) {
  return (
    <footer className="border-t border-[var(--hp-line)]">
      <div className={`${shell} flex flex-col gap-6 py-10 text-sm text-[var(--hp-fg-2)] sm:flex-row sm:items-center sm:justify-between`}>
        <div className="flex items-center gap-2.5">
          <Logo className="h-6 w-6" />
          <span className="font-display font-bold text-[var(--hp-fg)]">OpsPilot</span>
          <span className="hidden sm:inline">· Field service software for service companies</span>
        </div>
        <div className="flex flex-wrap gap-x-6 gap-y-2">
          <a href="#features" className="hover:text-[var(--hp-fg)]">Features</a>
          <a href="#pricing" className="hover:text-[var(--hp-fg)]">Pricing</a>
          <a href={appHome ?? '/login'} className="hover:text-[var(--hp-fg)]">{appHome ? 'Open OpsPilot' : 'Log in'}</a>
        </div>
      </div>
    </footer>
  )
}
