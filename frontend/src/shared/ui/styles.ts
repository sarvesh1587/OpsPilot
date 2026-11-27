// Class strings shared by components and by plain elements (a <Link> styled as a button, a raw <select>).
/** Shared look of text inputs, selects and textareas: 34px+ tall, soft border, petrol focus ring. */
export const inputClass = 'field'

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
const buttonStyles: Record<ButtonVariant, string> = {
  primary: 'bg-primary text-on-primary hover:bg-primary-hover',
  secondary: 'border border-line-strong bg-surface text-fg hover:bg-surface-2',
  ghost: 'text-fg-2 hover:bg-surface-2 hover:text-fg',
  danger: 'bg-danger-soft text-danger-fg hover:bg-danger hover:text-on-primary',
}

/** One look for every button. "primary" = the one main action of the screen (UI_DESIGN.md principle 4). */
export function buttonClass(variant: ButtonVariant = 'primary', extra = '') {
  return `inline-flex items-center justify-center gap-2 rounded-md px-4 py-2 text-sm font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${buttonStyles[variant]} ${extra}`
}

