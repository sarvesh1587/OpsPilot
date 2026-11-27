import { CornerDownLeft, Plus, Search } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { useDebounced } from '@/shared/useDebounced'
import { useSearch, type SearchHit } from './searchApi'

export interface PaletteItem {
  group: string
  label: string
  detail?: string
  to: string
}

/** Things to create from anywhere: each opens the page's own create dialog through ?new=1 (useCreateParam). */
// eslint-disable-next-line react-refresh/only-export-components
export const createActions: PaletteItem[] = [
  { group: 'Create', label: 'New job', to: '/app/work-orders?new=1' },
  { group: 'Create', label: 'Log a phone request', to: '/app/service-requests?new=1' },
  { group: 'Create', label: 'New invoice', to: '/app/invoices?new=1' },
  { group: 'Create', label: 'New customer', to: '/app/customers?new=1' },
]

/**
 * Ctrl/Cmd+K search for the office. Empty box: create actions and pages. Two or more letters: matching pages plus
 * customers, jobs, requests, equipment and invoices from the server. Arrow keys + Enter, Esc closes.
 * ARIA combobox pattern: the input owns a listbox and points at the highlighted option.
 */
export function CommandPalette({ pages }: { pages: PaletteItem[] }) {
  const [open, setOpen] = useState(false)
  const [text, setText] = useState('')
  const [active, setActive] = useState(0)
  const ref = useRef<HTMLDialogElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const navigate = useNavigate()
  const q = useDebounced(text.trim(), 250)
  const { data: hits = [], isFetching } = useSearch(q)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        setOpen(true)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    if (!open && d.open) d.close()
    if (open) inputRef.current?.focus()
  }, [open])

  const items: (PaletteItem | SearchHit)[] = useMemo(() => {
    const t = text.trim().toLowerCase()
    if (!t) return [...createActions, ...pages]
    const local = [...createActions, ...pages].filter((p) => p.label.toLowerCase().includes(t))
    return [...local, ...(q.length >= 2 ? hits : [])]
  }, [text, q, hits, pages])

  const close = () => {
    setOpen(false)
    setText('')
    setActive(0)
  }
  const go = (item: PaletteItem) => {
    close()
    navigate(item.to)
  }

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      setActive((a) => Math.min(a + 1, items.length - 1))
    } else if (e.key === 'ArrowUp') {
      e.preventDefault()
      setActive((a) => Math.max(a - 1, 0))
    } else if (e.key === 'Enter' && items[active]) {
      e.preventDefault()
      go(items[active])
    }
  }

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-label="Search (Ctrl K)"
        className="flex h-9 items-center gap-2 rounded-md p-2 text-sm text-fg-2 hover:bg-surface-2 sm:w-full sm:max-w-xs sm:border sm:border-line sm:bg-surface-2 sm:px-3 sm:text-fg-3 sm:hover:border-line-strong"
      >
        <Search className="h-5 w-5 sm:h-4 sm:w-4" aria-hidden />
        <span className="hidden flex-1 text-left sm:block">Search…</span>
        <kbd className="hidden rounded border border-line bg-surface px-1.5 font-mono text-[11px] text-fg-2 sm:inline">Ctrl K</kbd>
      </button>

      <dialog
        ref={ref}
        onClose={close}
        aria-label="Search"
        className="mx-auto mt-[12vh] w-[calc(100%-2rem)] max-w-xl rounded-[10px] border border-line bg-surface p-0 text-fg shadow-2xl backdrop:bg-backdrop"
      >
        {open && (
          <div>
            <div className="flex items-center gap-2 border-b border-line px-4">
              <Search className="h-4 w-4 shrink-0 text-fg-3" aria-hidden />
              <input
                ref={inputRef}
                role="combobox"
                aria-expanded
                aria-controls="palette-list"
                aria-activedescendant={items[active] ? `palette-${active}` : undefined}
                aria-label="Search customers, jobs, requests, equipment, invoices or pages"
                placeholder="Search customers, jobs, invoices…"
                value={text}
                onChange={(e) => {
                  setText(e.target.value)
                  setActive(0)
                }}
                onKeyDown={onKeyDown}
                className="h-12 flex-1 bg-transparent text-base outline-none placeholder:text-fg-3"
              />
              {isFetching && <span className="text-xs text-fg-3">Searching…</span>}
            </div>
            <ul id="palette-list" role="listbox" aria-label="Results" className="max-h-[50vh] overflow-y-auto p-2">
              {items.length === 0 && (
                <li className="px-3 py-6 text-center text-sm text-fg-2">
                  {q.length >= 2 && !isFetching ? `Nothing found for "${q}".` : 'Type at least two letters.'}
                </li>
              )}
              {items.map((it, i) => (
                <PaletteRow
                  key={`${it.group}-${it.to}`}
                  item={it}
                  index={i}
                  active={i === active}
                  showGroup={i === 0 || items[i - 1].group !== it.group}
                  onHover={() => setActive(i)}
                  onPick={() => go(it)}
                />
              ))}
            </ul>
          </div>
        )}
      </dialog>
    </>
  )
}

function PaletteRow({ item, index, active, showGroup, onHover, onPick }: {
  item: PaletteItem
  index: number
  active: boolean
  showGroup: boolean
  onHover: () => void
  onPick: () => void
}) {
  return (
    <>
      {showGroup && (
        <li role="presentation" className="px-3 pt-2 pb-1 text-[11px] font-semibold tracking-wider text-fg-3 uppercase">
          {item.group}
        </li>
      )}
      <li
        id={`palette-${index}`}
        role="option"
        aria-selected={active}
        onMouseMove={onHover}
        onClick={onPick}
        className={`flex cursor-pointer items-center gap-3 rounded-md px-3 py-2 text-sm ${active ? 'bg-primary-soft text-fg' : 'text-fg'}`}
      >
        {item.group === 'Create' && <Plus className="h-4 w-4 text-primary" aria-hidden />}
        <span className="min-w-0 flex-1 truncate">{item.label}</span>
        {item.detail && <span className="truncate text-xs text-fg-2">{item.detail}</span>}
        {active && <CornerDownLeft className="h-3.5 w-3.5 text-fg-3" aria-hidden />}
      </li>
    </>
  )
}
