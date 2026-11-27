import { Bell } from 'lucide-react'
import { Link } from 'react-router'
import { useUnreadCount } from '@/features/notifications/api/notifications'

export function NotificationBell({ to }: { to: string }) {
  const { data: unread = 0 } = useUnreadCount()
  return (
    <Link
      to={to}
      className="relative rounded-full p-2 text-fg-2 hover:bg-surface-2"
      aria-label={unread > 0 ? `Notifications, ${unread} unread` : 'Notifications'}
    >
      <Bell className="h-5 w-5" aria-hidden />
      {unread > 0 && (
        <span className="absolute -right-0.5 -top-0.5 min-w-5 rounded-full bg-danger px-1 text-center text-xs font-semibold text-on-primary">
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}
