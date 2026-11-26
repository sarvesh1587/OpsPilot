import { useEffect, useState } from 'react'

/** Waits until the user stops typing for a moment, so search doesn't fire a request per key press. */
export function useDebounced<T>(value: T, ms = 300): T {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}
