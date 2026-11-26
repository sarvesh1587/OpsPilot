import { Search } from 'lucide-react'

export function SearchBox({ value, onChange, placeholder }: { value: string; onChange: (v: string) => void; placeholder: string }) {
  return (
    <label className="flex min-w-56 flex-1 flex-col gap-1 text-sm font-medium text-slate-700">
      Search
      <span className="relative">
        <Search className="absolute left-2 top-2.5 h-4 w-4 text-slate-400" aria-hidden />
        <input
          type="search"
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder}
          className="w-full rounded-md border border-slate-300 py-2 pl-8 pr-3 font-normal"
        />
      </span>
    </label>
  )
}
