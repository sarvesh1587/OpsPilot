import { Eraser } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Button, TextField } from '@/shared/ui/forms'
import { t } from '@/shared/i18n/i18n'

/**
 * The customer signs with a finger (or mouse) on a white pad. Saved as a PNG with the signer's printed name.
 * The pad stays white in dark mode too, because the saved picture is a document.
 */
export function SignaturePad({ pending, onSave }: { pending: boolean; onSave: (png: Blob, name: string) => void }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const drawing = useRef(false)
  const [hasInk, setHasInk] = useState(false)
  const [name, setName] = useState('')

  // Match the canvas pixels to its size on screen (and the screen's pixel density), so lines are crisp.
  // The pad usually opens inside a dialog that is still being laid out on the first render (size 0), so the size is
  // taken again whenever the element really gets one. clientWidth/Height ignore the dialog's open animation (scale).
  useEffect(() => {
    const c = canvas.current
    if (!c) return
    const fit = () => {
      const width = c.clientWidth
      const height = c.clientHeight
      if (width < 2 || height < 2) return
      const ratio = Math.min(window.devicePixelRatio || 1, 3)
      const w = Math.round(width * ratio)
      const h = Math.round(height * ratio)
      if (c.width === w && c.height === h) return
      const ctx = c.getContext('2d')
      if (!ctx) return
      c.width = w // resizing wipes the canvas, so this only happens before signing or on a rotate
      c.height = h
      ctx.setTransform(ratio, 0, 0, ratio, 0, 0)
      paper(ctx, width, height)
      setHasInk(false)
    }
    fit()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(fit)
    observer.observe(c)
    return () => observer.disconnect()
  }, [])

  const point = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const r = e.currentTarget.getBoundingClientRect()
    return { x: e.clientX - r.left, y: e.clientY - r.top }
  }
  const down = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const ctx = e.currentTarget.getContext('2d')
    if (!ctx) return
    e.currentTarget.setPointerCapture(e.pointerId)
    drawing.current = true
    const p = point(e)
    ctx.beginPath()
    ctx.moveTo(p.x, p.y)
    ctx.lineTo(p.x + 0.1, p.y + 0.1) // a tap leaves a dot
    ctx.stroke()
    setHasInk(true)
  }
  const move = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!drawing.current) return
    const ctx = e.currentTarget.getContext('2d')
    if (!ctx) return
    const p = point(e)
    ctx.lineTo(p.x, p.y)
    ctx.stroke()
  }
  const up = () => {
    drawing.current = false
  }
  const clear = () => {
    const c = canvas.current
    const ctx = c?.getContext('2d')
    if (!c || !ctx) return
    paper(ctx, c.clientWidth, c.clientHeight)
    setHasInk(false)
  }
  const save = () => {
    canvas.current?.toBlob((blob) => blob && onSave(blob, name.trim()), 'image/png')
  }

  return (
    <div className="space-y-3">
      <div className="relative">
        <canvas
          ref={canvas}
          aria-label={t('Signature pad. Sign here with your finger or mouse.')}
          role="img"
          className="h-44 w-full cursor-crosshair touch-none rounded-[10px] border border-line-strong bg-white"
          onPointerDown={down}
          onPointerMove={move}
          onPointerUp={up}
          onPointerCancel={up}
          onPointerLeave={up}
        />
        {!hasInk && <span className="pointer-events-none absolute inset-x-0 bottom-3 text-center text-sm text-neutral-600">{t('Sign here')}</span>}
        <button
          type="button"
          onClick={clear}
          className="absolute right-2 top-2 inline-flex items-center gap-1 rounded-md bg-white/90 px-2 py-1 text-xs font-medium text-neutral-700 shadow-sm hover:bg-neutral-100"
        >
          <Eraser className="h-3.5 w-3.5" aria-hidden /> {t('Clear')}
        </button>
      </div>
      <TextField label="Name of the person signing" name="signedByName" maxLength={150} autoComplete="off" value={name} onChange={(e) => setName(e.target.value)} />
      <Button className="w-full" disabled={!hasInk || !name.trim()} loading={pending} onClick={save}>
        {t('Save signature')}
      </Button>
    </div>
  )
}

function paper(ctx: CanvasRenderingContext2D, width: number, height: number) {
  ctx.fillStyle = '#ffffff'
  ctx.fillRect(0, 0, width, height)
  ctx.strokeStyle = '#111827'
  ctx.lineWidth = 2.5
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
}
