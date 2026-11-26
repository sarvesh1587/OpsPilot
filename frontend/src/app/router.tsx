import { createBrowserRouter, Navigate } from 'react-router'
import { NotificationsPage } from '@/features/notifications/components/NotificationsPage'
import { AppLayout } from '@/layouts/AppLayout'
import { AcceptInvitationPage } from '@/pages/AcceptInvitationPage'
import { DashboardPage, PlatformOverviewPage } from '@/pages/DashboardPage'
import { LoginPage } from '@/pages/LoginPage'
import { ComingSoonPage, NotFoundPage } from '@/pages/NotFoundPage'
import { AnonymousOnly, RequireRole } from '@/shared/auth/guards'

const TENANT_ROLES = ['ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER'] as const

// Two areas: /platform (SUPER_ADMIN) and /app (organization users). Each later screen is a child route here.
export const router = createBrowserRouter([
  { path: '/', element: <Navigate to="/app" replace /> },
  { path: '/login', element: <AnonymousOnly><LoginPage /></AnonymousOnly> },
  { path: '/accept-invitation', element: <AcceptInvitationPage /> },
  {
    path: '/platform',
    element: <RequireRole roles={['SUPER_ADMIN']}><AppLayout /></RequireRole>,
    children: [{ index: true, element: <PlatformOverviewPage /> }],
  },
  {
    path: '/app',
    element: <RequireRole roles={TENANT_ROLES}><AppLayout /></RequireRole>,
    children: [
      { index: true, element: <DashboardPage /> },
      { path: 'notifications', element: <NotificationsPage /> },
      // screens that don't exist yet (e.g. a notification link to /app/inventory/stock) stay inside the layout
      { path: '*', element: <ComingSoonPage /> },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])
