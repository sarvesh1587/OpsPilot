import { Monitor, Moon, Sun } from 'lucide-react'
import { useTheme, type ThemeChoice } from '@/shared/theme'

const next: Record<ThemeChoice, ThemeChoice> = { system: 'light', light: 'dark', dark: 'system' }
const label: Record<ThemeChoice, string> = { system: 'Theme: same as device', light: 'Theme: light', dark: 'Theme: dark' }

/** One button that cycles device → light → dark. The label says the current choice for screen readers and on hover. */
export function ThemeSwitch({ className = '' }: { className?: string }) {
  const { choice, setChoice } = useTheme()
  const Icon = choice === 'dark' ? Moon : choice === 'light' ? Sun : Monitor
  return (
    <button
      type="button"
      onClick={() => setChoice(next[choice])}
      className={`rounded-md p-2 text-fg-2 hover:bg-surface-2 hover:text-fg ${className}`}
      aria-label={`${label[choice]}. Change theme`}
      title={label[choice]}
    >
      <Icon className="h-5 w-5" aria-hidden />
    </button>
  )
}
