import { useState } from 'react'
import { useNavigate } from 'react-router'
import { useMarkAllRead, useMarkRead, useNotifications, type AppNotification } from '@/features/notifications/api/notifications'
import { toProblem } from '@/shared/api/problem'
import { Alert, Button } from '@/shared/ui/forms'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { t } from '@/shared/i18n/i18n'

const time = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })

export function NotificationsPage() {
  const [unreadOnly, setUnreadOnly] = useState(false)
  const [page, setPage] = useState(0)
  const { data, isPending, isError, error } = useNotifications(unreadOnly, page)
  const markRead = useMarkRead()
  const markAll = useMarkAllRead()
  const navigate = useNavigate()

  const open = (n: AppNotification) => {
    if (!n.readAt) markRead.mutate(n.id)
    // the backend sends area-relative routes like "/inventory/stock"; only follow internal paths (never "//host")
    if (n.link?.startsWith('/') && !n.link.startsWith('//')) navigate(`/app${n.link}`)
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">{t('Notifications')}</h1>
        <div className="flex items-center gap-3">
          <label className="flex items-center gap-2 text-sm text-fg">
            <input
              type="checkbox"
              checked={unreadOnly}
              onChange={(e) => {
                setUnreadOnly(e.target.checked)
                setPage(0)
              }}
            />
            {t('Unread only')}
          </label>
          <Button variant="ghost" onClick={() => markAll.mutate()} loading={markAll.isPending}>
            {t('Mark all as read')}
          </Button>
        </div>
      </div>

      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}

      {data && data.content.length === 0 && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">
          {unreadOnly ? t('No unread notifications.') : t('No notifications yet.')}
        </p>
      )}

      {data && data.content.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {data.content.map((n) => (
            <li key={n.id}>
              <button onClick={() => open(n)} className="flex w-full gap-3 px-4 py-3 text-left hover:bg-surface-2">
                <span
                  className={`mt-2 h-2 w-2 shrink-0 rounded-full ${n.readAt ? 'bg-transparent' : 'bg-primary'}`}
                  aria-label={n.readAt ? undefined : 'unread'}
                />
                <span className="min-w-0 flex-1">
                  <span className={`block ${n.readAt ? 'text-fg' : 'font-semibold'}`}>{n.title}</span>
                  <span className="block text-sm text-fg-2">{n.body}</span>
                  <span className="block text-xs text-fg-3">{time.format(new Date(n.createdAt))}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}

      {data && data.page.totalPages > 1 && (
        <div className="flex items-center justify-between text-sm">
          <Button variant="ghost" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            {t('Previous')}
          </Button>
          <span className="text-fg-2">
            Page {data.page.number + 1} of {data.page.totalPages}
          </span>
          <Button variant="ghost" disabled={page + 1 >= data.page.totalPages} onClick={() => setPage((p) => p + 1)}>
            {t('Next')}
          </Button>
        </div>
      )}
    </div>
  )
}
