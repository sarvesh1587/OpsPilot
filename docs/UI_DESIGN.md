# OpsPilot UI Design System (v1.0)

Status: adopted 27 Nov 2026 (Milestone 28, D-065). Visual reference with mockups: https://claude.ai/artifact/JGEp7VXBTadyauhX3JkCRV

**How it is built (differs from the draft in section 8):** Tailwind v4 has no `tailwind.config`; tokens live in
`frontend/src/styles/tokens.css` and `@theme inline` in `src/index.css` turns them into classes (`bg-surface`,
`text-fg-2`, `border-line`, `bg-success-soft text-success-fg` ...). No shadcn/ui: the few shared components
(`src/shared/ui`) are small enough to own. Each status colour has three tokens: plain (dots, stripes), `-soft`
(badge background) and `-fg` (text on the soft background, AA contrast checked in both themes). `--line` is the
draft's `--border`, `--fg*` the draft's `--text*`. Theme: device / light / dark switch in the top bar.

## 1. Principles

1. **Dense at the desk, roomy in the field.** Office screens show many rows at once. The technician app uses large touch targets and one main action per screen.
2. **Color means status.** The brand color is for actions. Status colors are reserved for job state and are always paired with a text label.
3. **Summary before detail.** Every page starts with the numbers or the queue that needs attention, then the full table.
4. **One primary button per screen.** The next step should always be obvious.
5. **Quiet chrome.** Soft 1px borders, neutral greys, few icons. Shadows only on floating things (menus, dialogs, toasts).

## 2. Research summary

| Product | What we observed | What we take |
|---|---|---|
| ServiceTitan | Primary blue #0265DC, near-black neutrals; red/yellow/green for emphasis only. Sofia Pro + Nunito Sans, sizes on an 8px rhythm. | Status colors separate from brand; fixed type rhythm. |
| Jobber (Atlantis design system) | Token packages (foundation + semantic CSS), separate light and dark theme files. | Two token layers so dark mode is one swap. |
| Housecall Pro | May 2026 move from top nav to a collapsible left sidebar; "+ Create" at top; grouped Money / Team / Reporting. | Sidebar nav, slim top bar, one Create button. |
| Linear | Inter Display + Inter; neutral, low-saturation greys; dimmed sidebar; soft borders; compact tabs. | Quiet neutrals, density, minimal color. |

Sources: brand.servicetitan.com (overview, colors, typography); npmjs.com/package/@jobber/design; help.housecallpro.com article 14742078; linear.app/now/how-we-redesigned-the-linear-ui and /behind-the-latest-design-refresh.

OpsPilot deliberately avoids the bright blue or green used by the field service leaders and uses a deep **petrol** with a **hi-vis amber** accent taken from safety gear.

## 3. Color tokens

Two layers: raw palette values, then semantic tokens the components use. Components never use a hex value directly.

| Token | Light | Dark | Use |
|---|---|---|---|
| `--bg` | #F4F7F7 | #0A1315 | App background |
| `--surface` | #FFFFFF | #101C1F | Cards, tables, inputs |
| `--surface-2` | #EDF2F2 | #162629 | Hover, table header, tabs |
| `--border` | #DAE2E2 | #23363A | 1px lines |
| `--text` | #0F1E22 | #E4EDEE | Primary text |
| `--text-2` | #475A5F | #A2B4B7 | Secondary text |
| `--text-3` | #7A8B8F | #6F8488 | Labels, hints |
| `--primary` | #0B6E6E | #36B3AA | Primary buttons, links, focus |
| `--primary-soft` | #DDF0EE | #11302F | Selected rows, focus ring |
| `--amber` | #E39A0E | #F2B13A | Attention only: active nav marker, "now" line, due alerts |
| `--ink` | #0D2226 | #071012 | Sidebar background (dark in both themes) |

### Status colors (work orders)

| Status | Token | Light | Dark |
|---|---|---|---|
| Draft / On hold | `--muted` | #6B7B80 | #92A3A7 |
| Scheduled | `--info` | #2C6BD3 | #6E9CF0 |
| En route | `--violet` | #7353D1 | #A68BF0 |
| In progress | `--warning` | #C77E06 | #EBAA3A |
| Completed | `--success` | #1E9160 | #4CC48D |
| Overdue / Failed | `--danger` | #CF3F3F | #F07373 |

Each has a `-soft` background variant for badges. Priority uses a 3px colored stripe: Urgent = danger, High = warning, Normal = info, Low = muted.

## 4. Typography

| Role | Font | Size / weight | Use |
|---|---|---|---|
| Display | Manrope | 24/700, 20/700 | Page titles, KPI numbers |
| Title | Inter | 16/600 | Card and section titles |
| Body | Inter | 14/400 | Default text |
| Small | Inter | 13/400 | Table cells, meta |
| Label | Inter | 12/500 | Form labels, column headers |
| Data | JetBrains Mono | 12/500 | Work-order IDs, serial numbers, org codes |

Load via `@fontsource-variable/inter`, `@fontsource-variable/manrope`, `@fontsource/jetbrains-mono` (self-hosted, no Google request at runtime). Always use `tabular-nums` for money, counts and times.

## 5. Spacing, radius, elevation

- 4px grid, matching Tailwind's default scale (`p-1` = 4px, `p-4` = 16px, `gap-3` = 12px).
- Radius: 6px controls (`rounded-md`), 10px cards (`rounded-[10px]`), 14px mobile cards, full for badges.
- Control height: 32px desktop buttons, 34px inputs, 44px table rows, **48px minimum** in the technician app.
- Elevation: cards use a 1px border, no shadow. Shadow only for popovers, dialogs, toasts.

## 6. Layouts

| Layout | Roles | Navigation | Home screen |
|---|---|---|---|
| Platform Admin | SUPER_ADMIN | Dark sidebar with amber "PLATFORM" label | Tenant KPIs, MRR chart, system health, tenants table |
| Employee Dashboard | ADMIN, MANAGER | Dark sidebar with tenant switcher card; groups Money, Team | Dispatch board (technicians x hours), unassigned queue |
| Technician Mobile | TECHNICIAN | Bottom tab bar: Today, Schedule, Parts, Me | Today's jobs; job screen with checklist and one sticky action |
| Customer Portal | CUSTOMER | Top nav, tenant's logo and brand color | Open request timeline, equipment list, invoice alert |

Shared shell rules: top bar holds search (Ctrl/Cmd+K), Create, notifications and user menu. The customer portal is white-labelled: tenant logo and one brand color override `--primary` there.

## 7. Components (shadcn/ui mapping)

| OpsPilot component | shadcn/ui base | Notes |
|---|---|---|
| Button (primary, secondary, ghost, danger) | `Button` variants | Map `default` to petrol; add `danger` soft variant |
| StatusBadge | `Badge` | Dot + label, color from status map, never color alone |
| PriorityStripe | custom | 3px bar + label |
| KpiCard | `Card` | Label, value (Manrope), delta, optional sparkline (Recharts) |
| DataTable | `Table` + TanStack Table | 44px rows, sticky header, status filter tabs |
| DispatchBoard | custom | CSS grid; job blocks positioned by start/end time |
| Command palette | `Command` | Ctrl/Cmd+K global search |
| Forms | `Form`, `Input`, `Select` | 34px inputs, focus ring in `--primary-soft` |

Icons: Lucide, 16px in desktop nav, 20px on mobile, stroke width 1.75.
Charts: Recharts, area for trends, bars for counts; grid lines use `--border`, labels `--text-3`.
Motion: Framer Motion only for page transitions, drawers and toasts (150–200ms). Respect `prefers-reduced-motion`.

## 8. Implementation notes

- Define tokens as CSS variables in `src/styles/tokens.css` under `:root` and `.dark`, then reference them in `tailwind.config` (`colors.primary = 'var(--primary)'`), which is also how shadcn/ui themes work.
- Dark mode via the `class` strategy on `<html>`, with a system / light / dark setting.
- Accessibility target: WCAG 2.2 AA contrast, visible focus ring on every control, status always shown as text too.
