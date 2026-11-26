import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useReviewServiceRequest, useServiceRequest, type ServiceRequest } from '@/features/service-requests/api/serviceRequests'
import { useConvertServiceRequest } from '@/features/work-orders/api/workOrders'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { priorityOptions, type Priority } from '@/shared/pickers/data'
import { TechnicianChecklist } from '@/shared/pickers/pickers'
import { formatDateTime } from '@/shared/time'
import { Alert, Button } from '@/shared/ui/forms'
import { Dialog, SelectField, StatusBadge } from '@/shared/ui/overlay'

export function ServiceRequestDetailPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: sr, isPending, isError, error } = useServiceRequest(id)
  const review = useReviewServiceRequest()
  const [dialog, setDialog] = useState<null | 'approve' | 'reject' | 'convert'>(null)

  if (isPending) return <p className="text-slate-500">Loading…</p>
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This request does not exist.' : toProblem(error).detail}</Alert>

  return (
    <div className="space-y-6">
      <Link to="/app/service-requests" className="inline-flex items-center gap-1 text-sm text-blue-600 hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Service requests
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-sm text-slate-500">{sr.reference}</p>
          <h1 className="text-2xl font-bold">{sr.title}</h1>
          <p className="mt-1 flex gap-2">
            <StatusBadge status={sr.status} /> <StatusBadge status={sr.priority} />
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {sr.status === 'SUBMITTED' && (
            <>
              <Button onClick={() => setDialog('approve')}>Approve</Button>
              <Button variant="ghost" className="text-red-700" onClick={() => setDialog('reject')}>
                Reject
              </Button>
              <Button variant="ghost" loading={review.isPending} onClick={() => review.mutate({ sr, action: 'cancel' })}>
                Cancel request
              </Button>
            </>
          )}
          {sr.status === 'APPROVED' && <Button onClick={() => setDialog('convert')}>Create work order</Button>}
        </div>
      </div>
      {review.isError && <Alert tone="error">{actionErrorMessage(review.error)}</Alert>}
      {sr.status === 'REJECTED' && <Alert tone="info">Rejected: {sr.rejectionReason}</Alert>}

      <section className="grid gap-4 rounded-lg border border-slate-200 bg-white p-5 text-sm sm:grid-cols-2">
        <Info label="Customer">
          <Link to={`/app/customers/${sr.customer.id}`} className="text-blue-600 hover:underline">
            {sr.customer.name}
          </Link>
        </Info>
        <Info label="Equipment">{sr.asset?.name ?? 'Not specified'}</Info>
        <Info label="Preferred date">{sr.preferredDate ?? 'Any'}</Info>
        <Info label="Received">{formatDateTime(sr.createdAt, tz)}</Info>
        <div className="sm:col-span-2">
          <Info label="Details">
            <span className="whitespace-pre-line">{sr.description}</span>
          </Info>
        </div>
      </section>

      {dialog === 'approve' && <ApproveDialog sr={sr} onClose={() => setDialog(null)} />}
      {dialog === 'reject' && <RejectDialog sr={sr} onClose={() => setDialog(null)} />}
      {dialog === 'convert' && <ConvertDialog sr={sr} onClose={() => setDialog(null)} />}
    </div>
  )
}

function Info({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <div className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</div>
      <div>{children}</div>
    </div>
  )
}

function ApproveDialog({ sr, onClose }: { sr: ServiceRequest; onClose: () => void }) {
  const review = useReviewServiceRequest()
  const [priority, setPriority] = useState<Priority>(sr.priority)
  return (
    <Dialog open onClose={onClose} title={`Approve ${sr.reference}`}>
      {review.isError && <Alert tone="error">{actionErrorMessage(review.error)}</Alert>}
      <SelectField label="Priority" value={priority} onChange={(p) => setPriority(p as Priority)} options={priorityOptions} />
      <p className="text-sm text-slate-600">The customer is told it was approved. You can create the work order next.</p>
      <Button className="w-full" loading={review.isPending} onClick={() => review.mutate({ sr, action: 'approve', priority }, { onSuccess: onClose })}>
        Approve
      </Button>
    </Dialog>
  )
}

function RejectDialog({ sr, onClose }: { sr: ServiceRequest; onClose: () => void }) {
  const review = useReviewServiceRequest()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onClose={onClose} title={`Reject ${sr.reference}`}>
      {review.isError && <Alert tone="error">{actionErrorMessage(review.error)}</Alert>}
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-slate-700">Reason (the customer will see this)</span>
        <textarea rows={3} value={reason} onChange={(e) => setReason(e.target.value)} className="block w-full rounded-md border border-slate-300 px-3 py-2" />
      </label>
      <Button className="w-full" disabled={!reason.trim()} loading={review.isPending} onClick={() => review.mutate({ sr, action: 'reject', reason: reason.trim() }, { onSuccess: onClose })}>
        Reject request
      </Button>
    </Dialog>
  )
}

function ConvertDialog({ sr, onClose }: { sr: ServiceRequest; onClose: () => void }) {
  const convert = useConvertServiceRequest()
  const navigate = useNavigate()
  const [techs, setTechs] = useState<string[]>([])
  return (
    <Dialog open onClose={onClose} title={`Work order for ${sr.reference}`}>
      {convert.isError && (
        <Alert tone="error">
          {toProblem(convert.error).status === 409 ? 'A work order already exists for this request. Find it under Work orders.' : actionErrorMessage(convert.error)}
        </Alert>
      )}
      <p className="text-sm text-slate-600">Customer, equipment, title, details and priority are copied from the request.</p>
      <TechnicianChecklist selected={techs} onChange={setTechs} />
      <Button className="w-full" loading={convert.isPending} onClick={() => convert.mutate({ serviceRequestId: sr.id, technicianIds: techs }, { onSuccess: (wo) => navigate(`/app/work-orders/${wo.id}`) })}>
        Create work order{techs.length ? ` with ${techs.length} technician${techs.length > 1 ? 's' : ''}` : ''}
      </Button>
    </Dialog>
  )
}
