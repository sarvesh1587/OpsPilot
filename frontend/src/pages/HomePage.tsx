import { ArrowRight, Boxes, CalendarClock, CheckCircle2, ClipboardList, FileText, MapPin, Package, Smartphone, Users } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useAuth } from '@/shared/auth/AuthProvider'
import { homePathFor } from '@/shared/auth/guards'

/**
 * Public homepage at "/" (D-075). Built from the app's own tokens, so it follows light and dark mode.
 * Signature move: the hero shows a dispatch board for today, with the amber "now" line the real schedule uses.
 * Links are plain <a> (not router Links) so the page can also be rendered on its own as a static preview.
 */
/** The "/" route: anyone can see it; a signed-in user gets "Open OpsPilot" instead of Log in / Start free. */
export function HomeRoute() {
  const { state } = useAuth()
  return <HomePage appHome={state.status === 'authenticated' ? homePathFor(state.user.role) : undefined} />
}

export function HomePage({ appHome }: { appHome?: string }) {
  return (
    <div className="min-h-dvh bg-bg text-fg">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-md focus:bg-surface focus:px-3 focus:py-2">Skip to content</a>
      <Hero appHome={appHome} />
      <main id="main">
        <JobStory />
        <Roles />
        <Pricing appHome={appHome} />
      </main>
      <Footer appHome={appHome} />
    </div>
  )
}

const shell = 'mx-auto w-full max-w-6xl px-4 sm:px-6'

function Wordmark({ className = '' }: { className?: string }) {
  return (
    <span className={`inline-flex items-center gap-2 font-display text-lg font-extrabold tracking-tight ${className}`}>
      <svg viewBox="0 0 24 24" className="h-6 w-6" aria-hidden>
        <rect x="1.5" y="1.5" width="21" height="21" rx="6" fill="var(--primary)" />
        <path d="M7 12.5 10.4 16 17 8.5" fill="none" stroke="var(--amber)" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
      </svg>
      OpsPilot
    </span>
  )
}

function Hero({ appHome }: { appHome?: string }) {
  return (
    <header className="relative overflow-hidden bg-ink text-ink-fg">
      <div aria-hidden className="pointer-events-none absolute inset-0 opacity-[0.07] [background-image:linear-gradient(var(--ink-fg)_1px,transparent_1px),linear-gradient(90deg,var(--ink-fg)_1px,transparent_1px)] [background-size:56px_56px]" />
      <nav aria-label="Main" className={`${shell} relative flex h-16 items-center justify-between gap-4`}>
        <a href="/" className="text-ink-fg-active"><Wordmark /></a>
        <div className="flex items-center gap-1 text-sm">
          <a href="#how" className="hidden rounded-md px-3 py-2 hover:bg-ink-hover hover:text-ink-fg-active sm:inline">How it works</a>
          <a href="#pricing" className="hidden rounded-md px-3 py-2 hover:bg-ink-hover hover:text-ink-fg-active sm:inline">Pricing</a>
          {appHome ? (
            <a href={appHome} className="home-press ml-2 rounded-md bg-primary px-3.5 py-2 font-semibold text-on-primary hover:bg-primary-hover">Open OpsPilot</a>
          ) : (
            <>
              <a href="/login" className="rounded-md px-3 py-2 font-medium text-ink-fg-active hover:bg-ink-hover">Log in</a>
              <a href="/signup" className="home-press ml-1 rounded-md bg-amber px-3.5 py-2 font-semibold text-ink hover:brightness-105">Start free</a>
            </>
          )}
        </div>
      </nav>

      <div className={`${shell} relative grid gap-10 pt-10 pb-16 lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1.25fr)] lg:items-center lg:pt-16 lg:pb-24`}>
        <div className="min-w-0 space-y-6">
          <h1 className="font-display text-4xl leading-[1.05] font-extrabold tracking-[-0.03em] text-balance text-ink-fg-active sm:text-5xl lg:text-6xl">
            Every service job, from the first call to the paid invoice.
          </h1>
          <p className="max-w-[34rem] text-lg leading-relaxed text-pretty">
            OpsPilot runs field service for AC, lift and appliance companies: requests, scheduling, technicians on their
            phones, parts in every van and invoices your customers can see.
          </p>
          {appHome ? (
            <a href={appHome} className="home-press inline-flex items-center gap-2 rounded-lg bg-amber px-5 py-3 font-semibold text-ink">
              Go to your dashboard <ArrowRight className="h-4 w-4" aria-hidden />
            </a>
          ) : (
            <CodeClaim />
          )}
          <p className="flex flex-wrap gap-x-5 gap-y-1 text-sm">
            {['Free during the pilot', 'No card needed', 'Your data stays in your organization'].map((t) => (
              <span key={t} className="inline-flex items-center gap-1.5"><CheckCircle2 className="h-4 w-4 text-amber" aria-hidden />{t}</span>
            ))}
          </p>
        </div>
        <DispatchBoard />
      </div>
    </header>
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
    <form onSubmit={submit} className="max-w-[30rem] space-y-2">
      <label htmlFor="home-code" className="block text-sm font-medium text-ink-fg-active">Choose your organization code</label>
      <div className="flex flex-col gap-2 rounded-xl bg-white/[0.06] p-1.5 ring-1 ring-white/15 focus-within:ring-amber/70 sm:flex-row">
        <div className="flex min-w-0 flex-1 items-center rounded-lg px-3">
          <span className="font-mono text-sm text-ink-fg" aria-hidden>opspilot /</span>
          <input id="home-code" name="code" autoComplete="off" spellCheck={false} placeholder="your-company" value={code}
            onChange={(e) => setCode(e.target.value)} aria-describedby="home-code-hint"
            className="h-11 min-w-0 flex-1 bg-transparent pl-2 font-mono text-[15px] text-ink-fg-active outline-none placeholder:text-ink-fg/60" />
        </div>
        <button type="submit" className="home-press inline-flex h-11 items-center justify-center gap-2 rounded-lg bg-amber px-5 font-semibold text-ink hover:brightness-105">
          Create your workspace <ArrowRight className="h-4 w-4" aria-hidden />
        </button>
      </div>
      <p id="home-code-hint" className="text-xs">Your team types this code to sign in. Letters, digits and hyphens.</p>
    </form>
  )
}

/** A believable "today" board: three technicians, jobs as blocks on an 8 AM - 6 PM track, and the amber now line. */
function DispatchBoard() {
  const start = 8
  const hours = 10
  const at = (h: number) => `${((h - start) / hours) * 100}%`
  const rows: { name: string; van: string; jobs: { from: number; to: number; label: string; place: string; tone: string }[] }[] = [
    { name: 'Tara', van: 'VAN-1', jobs: [
      { from: 9, to: 11, label: 'AC repair', place: 'WO-0142', tone: 'success' },
      { from: 12, to: 14.5, label: 'Chiller service', place: 'WO-0147', tone: 'warning' },
    ] },
    { name: 'Arjun', van: 'VAN-2', jobs: [
      { from: 8.5, to: 10, label: 'Lift check', place: 'WO-0139', tone: 'success' },
      { from: 13, to: 15, label: 'Door sensor', place: 'WO-0150', tone: 'info' },
    ] },
    { name: 'Meera K.', van: 'VAN-3', jobs: [
      { from: 10.5, to: 12, label: 'Gas refill', place: 'WO-0144', tone: 'warning' },
      { from: 15, to: 17, label: 'Install AC', place: 'WO-0152', tone: 'info' },
    ] },
  ]
  const tone: Record<string, string> = {
    success: 'bg-success-soft text-success-fg ring-success/40',
    warning: 'bg-warning-soft text-warning-fg ring-warning/40',
    info: 'bg-info-soft text-info-fg ring-info/40',
  }
  const now = 12.75
  return (
    <figure className="home-rise min-w-0 rounded-2xl bg-surface p-2 text-fg shadow-[0_1px_2px_rgb(0_0_0/0.2),0_24px_60px_-20px_rgb(0_0_0/0.55)] ring-1 ring-white/10">
      <div className="rounded-[0.6rem] border border-line">
        <div className="flex items-center justify-between gap-3 border-b border-line px-4 py-3">
          <div>
            <p className="font-display text-sm font-bold">Today · Thursday</p>
            <p className="text-xs text-fg-2">6 jobs · 3 technicians · 1 needs parts</p>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-warning-soft px-2 py-0.5 text-xs font-semibold text-warning-fg">
            <span className="h-1.5 w-1.5 rounded-full bg-warning" aria-hidden />2 in progress
          </span>
        </div>
        <div className="overflow-x-auto">
          <div className="min-w-[34rem] px-4 pt-2 pb-4">
            <div className="ml-24 flex justify-between pb-1 font-mono text-[10px] text-fg-3 tabular-nums">
              {[8, 10, 12, 14, 16, 18].map((h) => <span key={h}>{h > 12 ? h - 12 : h}{h >= 12 ? 'pm' : 'am'}</span>)}
            </div>
            <div className="relative space-y-2">
              <div aria-hidden className="home-now absolute top-[-6px] bottom-0 z-10 w-0.5 rounded bg-amber" style={{ left: `calc(6rem + (100% - 6rem) * ${(now - start) / hours})` }}>
                <span className="absolute -top-1 -left-[3px] h-2 w-2 rounded-full bg-amber" />
              </div>
              {rows.map((r, i) => (
                <div key={r.name} className="flex items-center gap-0">
                  <div className="w-24 shrink-0 pr-2">
                    <p className="text-sm font-semibold">{r.name}</p>
                    <p className="font-mono text-[10px] text-fg-3">{r.van}</p>
                  </div>
                  <div className="relative h-14 flex-1 rounded-md bg-surface-2">
                    {r.jobs.map((j, n) => (
                      <div key={j.label} className={`home-block absolute top-1 bottom-1 overflow-hidden rounded-[5px] px-2 py-1 ring-1 ring-inset ${tone[j.tone]}`}
                        style={{ left: at(j.from), width: `calc(${at(j.to)} - ${at(j.from)} - 3px)`, animationDelay: `${120 + (i * 2 + n) * 55}ms` }}>
                        <p className="truncate text-[11px] font-semibold">{j.label}</p>
                        <p className="truncate font-mono text-[10px]">{j.place}</p>
                      </div>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
      <figcaption className="sr-only">Example schedule for one day: three technicians with two jobs each and a line marking the current time.</figcaption>
    </figure>
  )
}

/** A real sequence (the order matters), so the steps are numbered. */
function JobStory() {
  const steps: { icon: ReactNode; title: string; text: string }[] = [
    { icon: <ClipboardList className="h-5 w-5" />, title: 'Request comes in', text: 'The customer books it in their portal, or your office logs the phone call.' },
    { icon: <CalendarClock className="h-5 w-5" />, title: 'Office schedules it', text: 'Approve, pick a free technician and a time. Double bookings are refused.' },
    { icon: <Smartphone className="h-5 w-5" />, title: 'Technician does the work', text: 'Accept, start and complete from the phone, with the parts used from the van.' },
    { icon: <FileText className="h-5 w-5" />, title: 'Invoice and payment', text: 'One click turns the job into an invoice. The customer sees what is still to pay.' },
  ]
  return (
    <section id="how" aria-labelledby="how-title" className={`${shell} py-20`}>
      <div className="max-w-2xl space-y-3">
        <h2 id="how-title" className="font-display text-3xl font-extrabold tracking-[-0.02em] text-balance sm:text-4xl">One job, start to finish, in one place</h2>
        <p className="text-lg text-fg-2 text-pretty">No more chasing WhatsApp messages and paper job cards. Everyone works on the same job record.</p>
      </div>
      <ol className="mt-10 grid gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-4">
        {steps.map((s, i) => (
          <li key={s.title} className="relative space-y-3 border-t-2 border-line pt-5">
            <span className="absolute -top-[2px] left-0 h-[2px] w-10 bg-primary" aria-hidden />
            <div className="flex items-center gap-3">
              <span className="grid h-9 w-9 place-items-center rounded-lg bg-primary-soft text-primary" aria-hidden>{s.icon}</span>
              <span className="font-mono text-xs text-fg-3 tabular-nums">Step {i + 1}</span>
            </div>
            <h3 className="font-display text-lg font-bold">{s.title}</h3>
            <p className="text-fg-2">{s.text}</p>
          </li>
        ))}
      </ol>
    </section>
  )
}

function Roles() {
  return (
    <section aria-labelledby="roles-title" className="border-y border-line bg-surface">
      <div className={`${shell} py-20`}>
        <h2 id="roles-title" className="max-w-2xl font-display text-3xl font-extrabold tracking-[-0.02em] text-balance sm:text-4xl">A screen for everyone who touches the job</h2>
        <div className="mt-12 grid gap-12 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)] lg:items-center">
          <div className="space-y-8">
            <Role icon={<Users className="h-5 w-5" />} title="Office" text="Dashboard, week schedule, approvals, customers and equipment, invoices with partial payments, and reports on revenue and who owes what. Ctrl+K finds any customer or job." />
            <Role icon={<Smartphone className="h-5 w-5" />} title="Technicians" text="A phone app with today's jobs, big buttons and the parts in their own van. Nothing they don't need." />
            <Role icon={<MapPin className="h-5 w-5" />} title="Customers" text="Their own portal: book a visit, follow the job, see their equipment and open invoices. Only their company's data, never anyone else's." />
            <Role icon={<Boxes className="h-5 w-5" />} title="Stores and purchasing" text="Stock in every store and van, a ledger of every change, low-stock alerts and purchase orders that put received goods straight into stock." />
          </div>
          <PhoneJob />
        </div>
      </div>
    </section>
  )
}

function Role({ icon, title, text }: { icon: ReactNode; title: string; text: string }) {
  return (
    <div className="flex gap-4">
      <span className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-primary-soft text-primary" aria-hidden>{icon}</span>
      <div className="min-w-0 space-y-1">
        <h3 className="font-display text-lg font-bold">{title}</h3>
        <p className="max-w-[36rem] text-fg-2">{text}</p>
      </div>
    </div>
  )
}

/** The technician's view of one job, drawn in the app's own components' style. */
function PhoneJob() {
  return (
    <figure className="mx-auto w-full max-w-[19rem] rounded-[2.4rem] bg-ink p-2.5 shadow-[0_1px_2px_rgb(0_0_0/0.15),0_30px_60px_-24px_rgb(13_34_38/0.6)]">
      <div className="overflow-hidden rounded-[1.9rem] bg-bg">
        <div className="flex items-center justify-between px-5 pt-3 pb-2 font-mono text-[10px] text-fg-3 tabular-nums"><span>12:45</span><span>OpsPilot</span></div>
        <div className="space-y-3 px-4 pb-5">
          <div className="space-y-1">
            <p className="font-mono text-xs text-fg-3">WO-0147</p>
            <p className="font-display text-xl font-extrabold leading-tight">Chiller service</p>
            <p className="text-sm text-fg-2">Café Mocha · Display chiller DC-300</p>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-warning-soft px-2 py-0.5 text-xs font-semibold text-warning-fg"><span className="h-1.5 w-1.5 rounded-full bg-warning" aria-hidden />In progress</span>
          <div className="rounded-xl border border-line bg-surface p-3">
            <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold text-fg-2"><Package className="h-3.5 w-3.5" aria-hidden />Parts used</p>
            <ul className="space-y-1.5 text-sm tabular-nums">
              <li className="flex justify-between"><span>Air filter 20in</span><span className="text-fg-2">1 pcs</span></li>
              <li className="flex justify-between"><span>R32 refrigerant</span><span className="text-fg-2">0.5 kg</span></li>
            </ul>
          </div>
          <div className="rounded-xl border border-line bg-surface p-3 text-sm text-fg-2">Notes: condenser coil cleaned, gas topped up, cooling back to 4°C.</div>
          <div className="home-press grid h-12 place-items-center rounded-xl bg-primary font-semibold text-on-primary">Complete job</div>
        </div>
      </div>
      <figcaption className="sr-only">Example of the technician phone screen for a job in progress.</figcaption>
    </figure>
  )
}

function Pricing({ appHome }: { appHome?: string }) {
  const included = ['Unlimited jobs, customers and invoices', 'Technician phone app and customer portal', 'Inventory, vans and purchase orders', 'Reports and email notifications']
  return (
    <section id="pricing" aria-labelledby="pricing-title" className={`${shell} py-20`}>
      <div className="grid gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)] lg:items-start">
        <div className="space-y-3">
          <h2 id="pricing-title" className="font-display text-3xl font-extrabold tracking-[-0.02em] text-balance sm:text-4xl">Simple pricing</h2>
          <p className="max-w-md text-lg text-fg-2 text-pretty">OpsPilot is in its pilot. Every feature is free while we work with the first service companies.</p>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="flex flex-col rounded-2xl border-2 border-primary bg-surface p-6">
            <p className="font-display text-lg font-bold">Pilot</p>
            <p className="mt-2 font-display text-4xl font-extrabold tracking-tight">Free</p>
            <p className="text-sm text-fg-2">for the pilot period</p>
            <ul className="mt-5 flex-1 space-y-2.5 text-sm">
              {included.map((t) => <li key={t} className="flex gap-2"><CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-primary" aria-hidden />{t}</li>)}
            </ul>
            <a href={appHome ?? '/signup'} className="home-press mt-6 inline-flex h-11 items-center justify-center rounded-lg bg-primary font-semibold text-on-primary hover:bg-primary-hover">
              {appHome ? 'Open OpsPilot' : 'Create your workspace'}
            </a>
          </div>
          <div className="flex flex-col rounded-2xl border border-line bg-surface-2 p-6">
            <p className="font-display text-lg font-bold">After the pilot</p>
            <p className="mt-2 font-display text-2xl leading-[2.5rem] font-extrabold tracking-tight">Per technician</p>
            <p className="text-sm text-fg-2">price announced before the pilot ends</p>
            <p className="mt-5 flex-1 text-sm text-fg-2">Office and customer logins stay free. You pay only for technicians in the field. Pilot companies hear the price first and can leave with all their data.</p>
          </div>
        </div>
      </div>
    </section>
  )
}

function Footer({ appHome }: { appHome?: string }) {
  return (
    <footer className="bg-ink text-ink-fg">
      <div className={`${shell} flex flex-col gap-6 py-10 sm:flex-row sm:items-center sm:justify-between`}>
        <div className="space-y-1">
          <Wordmark className="text-ink-fg-active" />
          <p className="text-sm">Field service software for service companies.</p>
        </div>
        <div className="flex flex-wrap gap-x-5 gap-y-2 text-sm">
          <a href={appHome ?? '/login'} className="hover:text-ink-fg-active">{appHome ? 'Open OpsPilot' : 'Log in'}</a>
          <a href="#how" className="hover:text-ink-fg-active">How it works</a>
          <a href="#pricing" className="hover:text-ink-fg-active">Pricing</a>
        </div>
      </div>
    </footer>
  )
}
