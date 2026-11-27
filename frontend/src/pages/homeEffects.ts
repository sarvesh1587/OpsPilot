/**
 * Plain-DOM effects for the homepage (D-075), kept free of React so the static preview can run the same code.
 *  - [data-reveal]: fades and rises in once, when it scrolls into view (stagger with style="--d: 80ms").
 *  - [data-nav]: gets data-scrolled once the page has moved, so the glass bar shows its edge.
 *  - [data-spot]: a soft light follows the pointer inside the card (sets --mx / --my).
 * Returns a cleanup function.
 */
export function enhanceHome(root: HTMLElement): () => void {
  const cleanups: (() => void)[] = []
  const reveal = Array.from(root.querySelectorAll<HTMLElement>('[data-reveal]'))
  const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  if (reduced || typeof IntersectionObserver === 'undefined') {
    reveal.forEach((el) => el.setAttribute('data-shown', ''))
  } else {
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          if (e.isIntersecting) {
            e.target.setAttribute('data-shown', '')
            io.unobserve(e.target)
          }
        }
      },
      { rootMargin: '0px 0px -8% 0px', threshold: 0.12 },
    )
    reveal.forEach((el) => io.observe(el))
    cleanups.push(() => io.disconnect())
  }

  const nav = root.querySelector<HTMLElement>('[data-nav]')
  if (nav) {
    const onScroll = () => nav.toggleAttribute('data-scrolled', window.scrollY > 8)
    onScroll()
    window.addEventListener('scroll', onScroll, { passive: true })
    cleanups.push(() => window.removeEventListener('scroll', onScroll))
  }

  root.querySelectorAll<HTMLElement>('[data-spot]').forEach((card) => {
    const move = (e: PointerEvent) => {
      const r = card.getBoundingClientRect()
      card.style.setProperty('--mx', `${e.clientX - r.left}px`)
      card.style.setProperty('--my', `${e.clientY - r.top}px`)
    }
    card.addEventListener('pointermove', move)
    cleanups.push(() => card.removeEventListener('pointermove', move))
  })

  return () => cleanups.forEach((c) => c())
}
