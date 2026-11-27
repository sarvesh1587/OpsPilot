import { useSearchParams } from 'react-router'

/**
 * "Is the create dialog open?" kept in the URL (?new=1) instead of component state, so the header's Create menu and
 * the search palette can open it from anywhere, and Back closes nothing unexpectedly (replace, no new history entry).
 */
export function useCreateParam(): [boolean, (open: boolean) => void] {
  const [params, setParams] = useSearchParams()
  const set = (open: boolean) =>
    setParams(
      (p) => {
        const n = new URLSearchParams(p)
        if (open) n.set('new', '1')
        else n.delete('new')
        return n
      },
      { replace: true },
    )
  return [params.get('new') === '1', set]
}
