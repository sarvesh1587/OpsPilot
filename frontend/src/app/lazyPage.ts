import { lazy, type ComponentType } from 'react'

/**
 * A page that is downloaded the first time someone opens it (its own JS chunk), so a technician on a phone never
 * downloads the invoice editor or the charts. `pick` names the export, because our pages are named exports.
 */
export function lazyPage<M extends Record<string, unknown>>(load: () => Promise<M>, pick: keyof M & string) {
  return lazy(async () => ({ default: (await load())[pick] as ComponentType }))
}
