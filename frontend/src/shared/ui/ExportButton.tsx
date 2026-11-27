import { Download } from 'lucide-react'
import { useState } from 'react'
import { httpClient } from '@/shared/api/httpClient'
import { toProblem } from '@/shared/api/problem'
import { buttonClass } from './styles'
import { showToast } from './toast'

/**
 * Downloads a CSV export (D-077). A plain link can't send the access token, so the file comes through the API
 * client as a blob and is saved under the name the server chose.
 */
export function ExportButton({ name, label = 'Export CSV' }: { name: 'customers' | 'work-orders' | 'invoices' | 'stock'; label?: string }) {
  const [busy, setBusy] = useState(false)
  const download = async () => {
    setBusy(true)
    try {
      const res = await httpClient.get(`/v1/exports/${name}.csv`, { responseType: 'blob' })
      const file = /filename="([^"]+)"/.exec(String(res.headers['content-disposition'] ?? ''))?.[1] ?? `${name}.csv`
      const url = URL.createObjectURL(res.data as Blob)
      const a = document.createElement('a')
      a.href = url
      a.download = file
      a.click()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      showToast(toProblem(error).detail, 'error')
    } finally {
      setBusy(false)
    }
  }
  return (
    <button type="button" onClick={download} disabled={busy} aria-busy={busy || undefined} className={buttonClass('secondary')}>
      <Download className="h-4 w-4" aria-hidden /> {busy ? 'Preparing…' : label}
    </button>
  )
}
