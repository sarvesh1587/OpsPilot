import { createBrowserRouter, Navigate } from 'react-router'
import { CustomerDetailPage } from '@/features/customers/components/CustomerDetailPage'
import { CustomersPage } from '@/features/customers/components/CustomersPage'
import { EmployeesPage } from '@/features/employees/components/EmployeesPage'
import { ServiceRequestDetailPage } from '@/features/service-requests/components/ServiceRequestDetailPage'
import { ServiceRequestsPage } from '@/features/service-requests/components/ServiceRequestsPage'
import { SchedulePage } from '@/features/work-orders/components/SchedulePage'
import { WorkOrderDetailPage } from '@/features/work-orders/components/WorkOrderDetailPage'
import { WorkOrdersPage } from '@/features/work-orders/components/WorkOrdersPage'
import { MyJobPage } from '@/features/technician/components/MyJobPage'
import { MyJobsPage } from '@/features/technician/components/MyJobsPage'
import { MySchedulePage } from '@/features/technician/components/MySchedulePage'
import { NotificationsPage } from '@/features/notifications/components/NotificationsPage'
import { AppLayout } from '@/layouts/AppLayout'
import { AcceptInvitationPage } from '@/pages/AcceptInvitationPage'
import { DashboardPage, PlatformOverviewPage } from '@/pages/DashboardPage'
import { LoginPage } from '@/pages/LoginPage'
import { ComingSoonPage, NotFoundPage } from '@/pages/NotFoundPage'
import { AnonymousOnly, RequireRole } from '@/shared/auth/guards'

const TENANT_ROLES = ['ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER'] as const
const OFFICE = ['ADMIN', 'MANAGER'] as const
const TECH = ['TECHNICIAN'] as const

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
      { path: 'customers', element: <RequireRole roles={OFFICE}><CustomersPage /></RequireRole> },
      { path: 'customers/:id', element: <RequireRole roles={OFFICE}><CustomerDetailPage /></RequireRole> },
      { path: 'employees', element: <RequireRole roles={OFFICE}><EmployeesPage /></RequireRole> },
      { path: 'service-requests', element: <RequireRole roles={OFFICE}><ServiceRequestsPage /></RequireRole> },
      { path: 'service-requests/:id', element: <RequireRole roles={OFFICE}><ServiceRequestDetailPage /></RequireRole> },
      { path: 'work-orders', element: <RequireRole roles={OFFICE}><WorkOrdersPage /></RequireRole> },
      { path: 'work-orders/:id', element: <RequireRole roles={OFFICE}><WorkOrderDetailPage /></RequireRole> },
      { path: 'schedule', element: <RequireRole roles={OFFICE}><SchedulePage /></RequireRole> },
      { path: 'technician/jobs', element: <RequireRole roles={TECH}><MyJobsPage /></RequireRole> },
      { path: 'technician/jobs/:id', element: <RequireRole roles={TECH}><MyJobPage /></RequireRole> },
      { path: 'technician/schedule', element: <RequireRole roles={TECH}><MySchedulePage /></RequireRole> },
      // screens that don't exist yet (e.g. a notification link to /app/inventory/stock) stay inside the layout
      { path: '*', element: <ComingSoonPage /> },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])
