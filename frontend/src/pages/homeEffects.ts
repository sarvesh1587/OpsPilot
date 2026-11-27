/**
 * Plain-DOM effect for the homepage (D-075), kept free of React so the static preview can run the same code:
 * the sticky nav gets data-scrolled once the page has moved, so its bar and edge show. Returns a cleanup function.
 */
export function enhanceHome(root: HTMLElement): () => void {
  const nav = root.querySelector<HTMLElement>('[data-nav]')
  if (!nav) return () => {}
  const onScroll = () => nav.toggleAttribute('data-scrolled', window.scrollY > 8)
  onScroll()
  window.addEventListener('scroll', onScroll, { passive: true })
  return () => window.removeEventListener('scroll', onScroll)
}
