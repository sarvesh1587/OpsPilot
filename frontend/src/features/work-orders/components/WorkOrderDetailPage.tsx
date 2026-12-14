import { ArrowLeft, X } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, useParams } from 'react-router'
import {
  useAssign,
  useAvailableTechnicians,
  useCancelWorkOrder,
  useSchedule,
  useUnassign,
  useUnschedule,
  useUpdateWorkOrder,
  useWorkOrder,
  type WorkOrder,
} from '@/features/work-orders/api/workOrders'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { useTimeZone } from '@/shared/auth/useTimeZone'
import { priorityOptions, type Priority } from '@/shared/pickers/data'
import { TechnicianChecklist } from '@/shared/pickers/pickers'
import { formatDateTime, utcToZonedLocal, zonedToUtcIso } from '@/shared/time'
import { JobAttachments } from '@/features/attachments/JobAttachments'
import { useCustomer } from '@/features/customers/api/customers'
import { MapView } from '@/features/map/MapView'
import { addressLine, directionsUrl } from '@/features/map/mapUtils'
import { Alert, Button, TextField } from '@/shared/ui/forms'
import { Dialog, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { LoadingPage } from '@/shared/ui/Skeleton'

export function WorkOrderDetailPage() {
  const { id = '' } = useParams()
  const tz = useTimeZone()
  const { data: wo, isPending, isError, error } = useWorkOrder(id)
  const unassign = useUnassign()
  const unschedule = useUnschedule()
  const [dialog, setDialog] = useState<null | 'edit' | 'assign' | 'schedule' | 'cancel'>(null)

  if (isPending) return <LoadingPage />
  if (isError) return <Alert tone="error">{toProblem(error).status === 404 ? 'This work order does not exist.' : toProblem(error).detail}</Alert>

  const live = wo.status === 'OPEN' || wo.status === 'IN_PROGRESS'
  const failure = unassign.error ?? unschedule.error

  return (
    <div className="space-y-6">
      <Link to="/app/work-orders" className="inline-flex items-center gap-1 text-sm text-primary hover:underline">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Work orders
      </Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-sm text-fg-2">
            {wo.reference}
            {wo.serviceRequest && (
              <>
                {' · from '}
                <Link className="text-primary hover:underline" to={`/app/service-requests/${wo.serviceRequest.id}`}>
                  {wo.serviceRequest.name}
                </Link>
              </>
            )}
          </p>
          <h1 className="text-2xl font-bold">{wo.title}</h1>
          <p className="mt-1 flex gap-2">
            <StatusBadge status={wo.status} /> <StatusBadge status={wo.priority} />
          </p>
        </div>
        {live && (
          <div className="flex flex-wrap gap-2">
            <Button variant="ghost" onClick={() => setDialog('edit')}>
              Edit
            </Button>
            <Button variant="ghost" className="text-danger-fg" onClick={() => setDialog('cancel')}>
              Cancel job
            </Button>
          </div>
        )}
      </div>
      {failure && <Alert tone="error">{actionErrorMessage(failure)}</Alert>}
      {wo.status === 'CANCELLED' && <Alert tone="info">Cancelled: {wo.cancellationReason}</Alert>}
      {wo.status === 'COMPLETED' && (
        <Alert tone="success">
          Completed {wo.completedAt && formatDateTime(wo.completedAt, tz)}. {wo.completionNotes}
        </Alert>
      )}

      <section className="grid gap-4 rounded-lg border border-line bg-surface p-5 text-sm sm:grid-cols-2">
        <Info label="Customer">
          <Link to={`/app/customers/${wo.customer.id}`} className="text-primary hover:underline">
            {wo.customer.name}
          </Link>
        </Info>
        <Info label="Equipment">{wo.asset ? [wo.asset.name, wo.asset.model, wo.asset.location].filter(Boolean).join(' · ') : 'Not specified'}</Info>
        <div className="sm:col-span-2">
          <Info label="What needs to be done">
            <span className="whitespace-pre-line">{wo.description}</span>
          </Info>
        </div>
      </section>

      <SiteCard customerId={wo.customer.id} />

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-semibold">Visit</h2>
          {live && (
            <div className="flex gap-2">
              {wo.scheduledStart && (
                <Button variant="ghost" loading={unschedule.isPending} onClick={() => unschedule.mutate({ wo })}>
                  Remove time
                </Button>
              )}
              <Button variant="ghost" onClick={() => setDialog('schedule')}>
                {wo.scheduledStart ? 'Reschedule' : 'Schedule'}
              </Button>
            </div>
          )}
        </div>
        <p className="rounded-lg border border-line bg-surface px-4 py-3 text-sm">
          {wo.scheduledStart && wo.scheduledEnd
            ? `${formatDateTime(wo.scheduledStart, tz)} – ${formatDateTime(wo.scheduledEnd, tz)} (${tz})`
            : 'Not scheduled yet.'}
        </p>
      </section>

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-semibold">Technicians</h2>
          {live && (
            <Button variant="ghost" onClick={() => setDialog('assign')}>
              Add technicians
            </Button>
          )}
        </div>
        {wo.assignments.length === 0 ? (
          <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-4 py-6 text-center text-sm text-fg-2">Nobody assigned yet.</p>
        ) : (
          <ul className="divide-y divide-line rounded-lg border border-line bg-surface text-sm">
            {wo.assignments.map((a) => (
              <li key={a.technician.id + a.assignedAt} className="flex flex-wrap items-center gap-3 px-4 py-2">
                <span className="flex-1 font-medium">{a.technician.name}</span>
                {a.declineReason && <span className="text-fg-2">“{a.declineReason}”</span>}
                <StatusBadge status={a.status} />
                {live && (a.status === 'PENDING' || a.status === 'ACCEPTED') && (
                  <button
                    className="rounded p-1 text-fg-2 hover:bg-surface-2"
                    aria-label={`Remove ${a.technician.name}`}
                    onClick={() => unassign.mutate({ wo, technicianId: a.technician.id })}
                  >
                    <X className="h-4 w-4" aria-hidden />
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <JobAttachments
        workOrderId={wo.id}
        canAddPhotos={wo.status !== 'CANCELLED'}
        canAddFiles={wo.status !== 'CANCELLED'}
        canSign={wo.status === 'IN_PROGRESS' || wo.status === 'COMPLETED'}
      />

      {dialog === 'edit' && <EditDialog wo={wo} onClose={() => setDialog(null)} />}
      {dialog === 'assign' && <AssignDialog wo={wo} onClose={() => setDialog(null)} />}
      {dialog === 'schedule' && <ScheduleDialog wo={wo} onClose={() => setDialog(null)} />}
      {dialog === 'cancel' && <CancelDialog wo={wo} onClose={() => setDialog(null)} />}
    </div>
  )
}

function Info({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <div className="text-xs font-semibold uppercase tracking-wide text-fg-2">{label}</div>
      <div>{children}</div>
    </div>
  )
}

const activeTechIds = (wo: WorkOrder) => wo.assignments.filter((a) => a.status === 'PENDING' || a.status === 'ACCEPTED').map((a) => a.technician.id)

function EditDialog({ wo, onClose }: { wo: WorkOrder; onClose: () => void }) {
  const update = useUpdateWorkOrder()
  const [f, setF] = useState({ title: wo.title, description: wo.description ?? '', priority: wo.priority as Priority })
  return (
    <Dialog open onClose={onClose} title={`Edit ${wo.reference}`}>
      {update.isError && <Alert tone="error">{actionErrorMessage(update.error)}</Alert>}
      <TextField label="Title" name="title" maxLength={150} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} />
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">What needs to be done</span>
        <textarea rows={4} value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} className="field" />
      </label>
      <SelectField label="Priority" value={f.priority} onChange={(p) => setF({ ...f, priority: p as Priority })} options={priorityOptions} />
      <Button className="w-full" loading={update.isPending} disabled={!f.title.trim() || !f.description.trim()} onClick={() => update.mutate({ wo, ...f }, { onSuccess: onClose })}>
        Save changes
      </Button>
    </Dialog>
  )
}

function AssignDialog({ wo, onClose }: { wo: WorkOrder; onClose: () => void }) {
  const assign = useAssign()
  const [techs, setTechs] = useState<string[]>([])
  const { data: free } = useAvailableTechnicians(wo.scheduledStart ?? null, wo.scheduledEnd ?? null)
  return (
    <Dialog open onClose={onClose} title="Add technicians">
      {assign.isError && <Alert tone="error">{actionErrorMessage(assign.error)}</Alert>}
      {wo.scheduledStart && <p className="text-sm text-fg-2">“free” / “busy” is for this job's visit time.</p>}
      <TechnicianChecklist selected={techs} onChange={setTechs} exclude={activeTechIds(wo)} available={free} />
      <Button className="w-full" disabled={techs.length === 0} loading={assign.isPending} onClick={() => assign.mutate({ wo, technicianIds: techs }, { onSuccess: onClose })}>
        Assign
      </Button>
    </Dialog>
  )
}

/** Times are entered in the organization's time zone and sent with their UTC meaning (API section 11). */
function ScheduleDialog({ wo, onClose }: { wo: WorkOrder; onClose: () => void }) {
  const tz = useTimeZone()
  const schedule = useSchedule()
  const [start, setStart] = useState(wo.scheduledStart ? utcToZonedLocal(wo.scheduledStart, tz) : '')
  const [end, setEnd] = useState(wo.scheduledEnd ? utcToZonedLocal(wo.scheduledEnd, tz) : '')
  const startIso = start ? zonedToUtcIso(start, tz) : null
  const endIso = end ? zonedToUtcIso(end, tz) : null
  const valid = startIso && endIso && startIso < endIso
  return (
    <Dialog open onClose={onClose} title={`Schedule ${wo.reference}`}>
      {schedule.isError && <Alert tone="error">{actionErrorMessage(schedule.error)}</Alert>}
      <p className="text-sm text-fg-2">Times are in the organization's time zone ({tz}).</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Start" name="start" type="datetime-local" value={start} onChange={(e) => setStart(e.target.value)} />
        <TextField label="End" name="end" type="datetime-local" value={end} min={start} onChange={(e) => setEnd(e.target.value)} />
      </div>
      {start && end && !valid && <p className="text-sm text-danger-fg">The end must be after the start.</p>}
      <Button className="w-full" disabled={!valid} loading={schedule.isPending} onClick={() => schedule.mutate({ wo, start: startIso!, end: endIso! }, { onSuccess: onClose })}>
        Save visit time
      </Button>
    </Dialog>
  )
}

function CancelDialog({ wo, onClose }: { wo: WorkOrder; onClose: () => void }) {
  const cancel = useCancelWorkOrder()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onClose={onClose} title={`Cancel ${wo.reference}`}>
      {cancel.isError && <Alert tone="error">{actionErrorMessage(cancel.error)}</Alert>}
      <label className="block space-y-1 text-sm">
        <span className="font-medium text-fg">Reason</span>
        <textarea rows={3} value={reason} onChange={(e) => setReason(e.target.value)} className="field" />
      </label>
      <Button className="w-full" disabled={!reason.trim()} loading={cancel.isPending} onClick={() => cancel.mutate({ wo, reason: reason.trim() }, { onSuccess: onClose })}>
        Cancel job
      </Button>
    </Dialog>
  )
}

/** Where the job is: the customer's address and pin, with directions. The pin itself is set on the customer page. */
function SiteCard({ customerId }: { customerId: string }) {
  const { data: c } = useCustomer(customerId)
  if (!c) return null
  const address = addressLine(c)
  const pin = c.latitude != null && c.longitude != null ? { lat: c.latitude, lng: c.longitude } : null
  return (
    <section className="space-y-3 rounded-lg border border-line bg-surface p-5 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">Site</h2>
        {(pin || address) && (
          <a href={directionsUrl({ lat: pin?.lat, lng: pin?.lng, address })} target="_blank" rel="noreferrer" className="text-primary hover:underline">
            Directions in Google Maps
          </a>
        )}
      </div>
      <p className="text-fg-2">{address || 'No address saved for this customer.'}</p>
      {pin ? (
        <MapView label={`Map of ${c.name}'s site`} markers={[{ id: 'site', lat: pin.lat, lng: pin.lng, title: c.name, kind: 'job' }]} focus={pin} className="h-64" />
      ) : (
        <p className="text-fg-2">
          Not on the map yet.{' '}
          <Link to={`/app/customers/${c.id}`} className="text-primary hover:underline">Pin the site on the customer page</Link>{' '}
          (Find address on map, or tap the map).
        </p>
      )}
    </section>
  )
}
