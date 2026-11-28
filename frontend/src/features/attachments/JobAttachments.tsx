import { Camera, Download, FileText, Paperclip, PenLine, Trash2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { formatDateTime } from '@/shared/time'
import { Alert, Button } from '@/shared/ui/forms'
import { Dialog } from '@/shared/ui/overlay'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { showToast } from '@/shared/ui/toast'
import { fetchAttachment, useAttachmentBlob, useAttachments, useDeleteAttachment, useUploadAttachment, type Attachment } from './api'
import { formatSize, shrinkPhoto } from './image'
import { SignaturePad } from './SignaturePad'
import { t } from '@/shared/i18n/i18n'

const MAX_BYTES = 10 * 1024 * 1024
const PHOTO_TYPES = 'image/jpeg,image/png,image/webp'
const FILE_TYPES = 'application/pdf,.pdf,image/jpeg,image/png,image/webp'

/**
 * Photos, documents and the customer's signature on one job (D-078). Used by the office job page, the technician's
 * job screen and the customer's visit page; what each may do comes from the props here and, finally, the server.
 */
export function JobAttachments({ workOrderId, canAddPhotos, canAddFiles, canSign, customerView = false }: {
  workOrderId: string
  canAddPhotos: boolean
  canAddFiles: boolean
  canSign: boolean
  customerView?: boolean
}) {
  const { data, isPending, isError, error } = useAttachments(workOrderId)
  const upload = useUploadAttachment(workOrderId)
  const [viewing, setViewing] = useState<Attachment | null>(null)
  const [signing, setSigning] = useState(false)
  const [busy, setBusy] = useState(0)
  const photoInput = useRef<HTMLInputElement>(null)
  const fileInput = useRef<HTMLInputElement>(null)

  const photos = data?.filter((a) => a.kind === 'PHOTO') ?? []
  const files = data?.filter((a) => a.kind === 'FILE') ?? []
  const signature = data?.find((a) => a.kind === 'SIGNATURE')

  const send = async (list: FileList | null, kind: 'PHOTO' | 'FILE') => {
    const chosen = Array.from(list ?? [])
    if (photoInput.current) photoInput.current.value = ''
    if (fileInput.current) fileInput.current.value = ''
    setBusy(chosen.length)
    // one after another: a phone on a weak network does better with one upload at a time
    for (const f of chosen) {
      try {
        const { blob, name } = kind === 'PHOTO' ? await shrinkPhoto(f) : { blob: f as Blob, name: f.name }
        if (blob.size > MAX_BYTES) {
          showToast(`${f.name} is larger than 10 MB.`, 'error')
        } else {
          await upload.mutateAsync({ kind, file: blob, fileName: name })
        }
      } catch {
        // the error is shown under the heading (upload.error)
      }
      setBusy((n) => n - 1)
    }
  }

  const heading = customerView ? t('Photos and signature') : t('Photos and files')
  const nothing = data && data.length === 0

  return (
    <section className="space-y-3" aria-labelledby={`att-${workOrderId}`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id={`att-${workOrderId}`} className="text-lg font-semibold">
          {heading}
        </h2>
        <div className="flex flex-wrap gap-1">
          {canAddFiles && (
            <Button variant="ghost" onClick={() => fileInput.current?.click()} disabled={busy > 0}>
              <Paperclip className="h-4 w-4" aria-hidden /> {t('Attach file')}
            </Button>
          )}
          {canAddPhotos && (
            <Button variant="ghost" onClick={() => photoInput.current?.click()} disabled={busy > 0}>
              <Camera className="h-4 w-4" aria-hidden /> {t('Add photo')}
            </Button>
          )}
        </div>
        <input ref={photoInput} type="file" accept={PHOTO_TYPES} multiple hidden aria-hidden tabIndex={-1} data-testid="photo-input" onChange={(e) => void send(e.target.files, 'PHOTO')} />
        <input ref={fileInput} type="file" accept={FILE_TYPES} multiple hidden aria-hidden tabIndex={-1} data-testid="file-input" onChange={(e) => void send(e.target.files, 'FILE')} />
      </div>

      {upload.isError && <Alert tone="error">{uploadError(upload.error)}</Alert>}
      {busy > 0 && <p role="status" className="text-sm text-fg-2">Uploading {busy === 1 ? '1 file' : `${busy} files`}…</p>}
      {isPending && <LoadingRows rows={2} />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {nothing && !canSign && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">
          {customerView ? t('No photos yet.') : canAddPhotos ? t('No photos yet. Before and after photos help the office and the customer.') : t('Nothing attached.')}
        </p>
      )}

      {photos.length > 0 && (
        <ul className="grid grid-cols-3 gap-2 sm:grid-cols-4 lg:grid-cols-6">
          {photos.map((p) => (
            <li key={p.id}>
              <button type="button" onClick={() => setViewing(p)} className="block aspect-square w-full overflow-hidden rounded-lg border border-line bg-surface-2 focus-visible:outline-2" aria-label={`Open photo ${p.fileName}`}>
                <Picture workOrderId={workOrderId} a={p} alt="" className="h-full w-full object-cover" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {files.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface text-sm">
          {files.map((f) => (
            <FileRow key={f.id} workOrderId={workOrderId} a={f} />
          ))}
        </ul>
      )}

      {(signature || canSign) && <SignatureBlock workOrderId={workOrderId} signature={signature} canSign={canSign} onSign={() => setSigning(true)} />}

      {viewing && <PhotoViewer workOrderId={workOrderId} a={viewing} onClose={() => setViewing(null)} />}
      {signing && (
        <Dialog open onClose={() => setSigning(false)} title={t('Customer signature')}>
          <p className="text-sm text-fg-2">{t('Hand the phone to the customer. They sign to confirm the visit.')}</p>
          {upload.isError && <Alert tone="error">{uploadError(upload.error)}</Alert>}
          <SignaturePad
            pending={upload.isPending}
            onSave={(png, name) =>
              upload.mutate({ kind: 'SIGNATURE', file: png, fileName: 'signature.png', signedByName: name }, { onSuccess: () => setSigning(false) })
            }
          />
        </Dialog>
      )}
    </section>
  )
}

function uploadError(error: unknown) {
  return toProblem(error).status === 413 ? t('The file is larger than 10 MB.') : actionErrorMessage(error)
}

/** Shows a stored picture. The address is made from the downloaded bytes and released when the picture goes away. */
function Picture({ workOrderId, a, alt, className }: { workOrderId: string; a: Attachment; alt: string; className?: string }) {
  const { data, isError } = useAttachmentBlob(workOrderId, a)
  const img = useRef<HTMLImageElement>(null)
  useEffect(() => {
    const el = img.current
    if (!el || !data || typeof URL.createObjectURL !== 'function') return
    const url = URL.createObjectURL(data)
    el.src = url
    return () => URL.revokeObjectURL(url)
  }, [data])
  if (isError) return <span className="flex h-full w-full items-center justify-center p-2 text-center text-xs text-fg-2">{t('Could not load')}</span>
  return <img ref={img} alt={alt} className={`${className ?? ''} ${data ? '' : 'animate-pulse bg-surface-2'}`} />
}

async function save(workOrderId: string, a: Attachment) {
  try {
    const blob = await fetchAttachment(workOrderId, a.id)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = a.fileName
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (error) {
    showToast(toProblem(error).detail, 'error')
  }
}

function Meta({ a }: { a: Attachment }) {
  const tz = useTimeZone()
  return (
    <span className="text-fg-2">
      {formatDateTime(a.createdAt, tz)}
      {a.uploadedByName && ` · ${a.uploadedByName}`} · {formatSize(a.sizeBytes)}
    </span>
  )
}

function DeleteButton({ workOrderId, a, onDone }: { workOrderId: string; a: Attachment; onDone?: () => void }) {
  const remove = useDeleteAttachment(workOrderId)
  const [sure, setSure] = useState(false)
  if (!a.canDelete) return null
  if (!sure)
    return (
      <Button variant="ghost" className="text-danger-fg" onClick={() => setSure(true)}>
        <Trash2 className="h-4 w-4" aria-hidden /> {t('Remove')}
      </Button>
    )
  return (
    <span className="inline-flex items-center gap-1">
      <Button variant="ghost" onClick={() => setSure(false)}>
        {t('Keep')}
      </Button>
      <Button variant="danger" loading={remove.isPending} onClick={() => remove.mutate(a.id, { onSuccess: onDone, onError: (e) => showToast(actionErrorMessage(e), 'error') })}>
        {t('Yes, remove')}
      </Button>
    </span>
  )
}

function FileRow({ workOrderId, a }: { workOrderId: string; a: Attachment }) {
  return (
    <li className="flex flex-wrap items-center gap-3 px-4 py-2">
      <FileText className="h-5 w-5 shrink-0 text-fg-2" aria-hidden />
      <span className="min-w-0 flex-1">
        <span className="block truncate font-medium">{a.fileName}</span>
        <Meta a={a} />
      </span>
      <Button variant="ghost" onClick={() => void save(workOrderId, a)} aria-label={`Download ${a.fileName}`}>
        <Download className="h-4 w-4" aria-hidden />
      </Button>
      <DeleteButton workOrderId={workOrderId} a={a} />
    </li>
  )
}

function PhotoViewer({ workOrderId, a, onClose }: { workOrderId: string; a: Attachment; onClose: () => void }) {
  return (
    <Dialog open onClose={onClose} title={a.fileName}>
      <Picture workOrderId={workOrderId} a={a} alt={`Photo ${a.fileName}`} className="max-h-[65vh] w-full rounded-lg object-contain" />
      <p className="text-sm">
        <Meta a={a} />
      </p>
      <div className="flex flex-wrap justify-end gap-2">
        <DeleteButton workOrderId={workOrderId} a={a} onDone={onClose} />
        <Button variant="secondary" onClick={() => void save(workOrderId, a)}>
          <Download className="h-4 w-4" aria-hidden /> {t('Download')}
        </Button>
      </div>
    </Dialog>
  )
}

function SignatureBlock({ workOrderId, signature, canSign, onSign }: { workOrderId: string; signature?: Attachment; canSign: boolean; onSign: () => void }) {
  const tz = useTimeZone()
  return (
    <div className="flex flex-wrap items-center gap-4 rounded-lg border border-line bg-surface p-4">
      {signature ? (
        <>
          <div className="h-20 w-48 overflow-hidden rounded-md border border-line bg-white">
            <Picture workOrderId={workOrderId} a={signature} alt={`Signature of ${signature.signedByName ?? 'the customer'}`} className="h-full w-full object-contain" />
          </div>
          <p className="min-w-0 flex-1 text-sm">
            <span className="block font-medium">Signed by {signature.signedByName}</span>
            <span className="text-fg-2">{formatDateTime(signature.createdAt, tz)}</span>
          </p>
        </>
      ) : (
        <p className="min-w-0 flex-1 text-sm text-fg-2">{t('No customer signature yet.')}</p>
      )}
      {canSign && (
        <Button variant={signature ? 'ghost' : 'secondary'} onClick={onSign}>
          <PenLine className="h-4 w-4" aria-hidden /> {signature ? t('Sign again') : t('Take signature')}
        </Button>
      )}
    </div>
  )
}
