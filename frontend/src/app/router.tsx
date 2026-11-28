import { Suspense } from 'react'
import { createBrowserRouter, Navigate } from 'react-router'
import { AppLayout } from '@/layouts/AppLayout'
import { HomeRoute } from '@/pages/HomePage'
import { AcceptInvitationPage } from '@/pages/AcceptInvitationPage'
import { LoginPage } from '@/pages/LoginPage'
import { ForgotPasswordPage, ResetPasswordPage } from '@/pages/PasswordPages'
import { SignupPage } from '@/pages/SignupPage'
import { ComingSoonPage, NotFoundPage } from '@/pages/NotFoundPage'
import { AnonymousOnly, RequireRole } from '@/shared/auth/guards'
import { lazyPage } from './lazyPage'

// Every screen behind login is its own chunk (D-070); the public pages (home, login, sign-up, passwords) and the layout stay in the first download.
const CustomerDetailPage = lazyPage(() => import('@/features/customers/components/CustomerDetailPage'), 'CustomerDetailPage')
const CustomersPage = lazyPage(() => import('@/features/customers/components/CustomersPage'), 'CustomersPage')
const EmployeesPage = lazyPage(() => import('@/features/employees/components/EmployeesPage'), 'EmployeesPage')
const ServiceRequestDetailPage = lazyPage(() => import('@/features/service-requests/components/ServiceRequestDetailPage'), 'ServiceRequestDetailPage')
const ServiceRequestsPage = lazyPage(() => import('@/features/service-requests/components/ServiceRequestsPage'), 'ServiceRequestsPage')
const SchedulePage = lazyPage(() => import('@/features/work-orders/components/SchedulePage'), 'SchedulePage')
const WorkOrderDetailPage = lazyPage(() => import('@/features/work-orders/components/WorkOrderDetailPage'), 'WorkOrderDetailPage')
const WorkOrdersPage = lazyPage(() => import('@/features/work-orders/components/WorkOrdersPage'), 'WorkOrdersPage')
const MyJobPage = lazyPage(() => import('@/features/technician/components/MyJobPage'), 'MyJobPage')
const MyJobsPage = lazyPage(() => import('@/features/technician/components/MyJobsPage'), 'MyJobsPage')
const MySchedulePage = lazyPage(() => import('@/features/technician/components/MySchedulePage'), 'MySchedulePage')
const OfficeMapPage = lazyPage(() => import('@/features/map/OfficeMapPage'), 'OfficeMapPage')
const MyRoutePage = lazyPage(() => import('@/features/map/MyRoutePage'), 'MyRoutePage')
const PortalEquipmentPage = lazyPage(() => import('@/features/portal/components/PortalEquipmentPage'), 'PortalEquipmentPage')
const PortalInvoicePage = lazyPage(() => import('@/features/portal/components/PortalInvoicesPage'), 'PortalInvoicePage')
const PortalInvoicesPage = lazyPage(() => import('@/features/portal/components/PortalInvoicesPage'), 'PortalInvoicesPage')
const NewPortalRequestPage = lazyPage(() => import('@/features/portal/components/PortalRequestsPage'), 'NewPortalRequestPage')
const PortalRequestPage = lazyPage(() => import('@/features/portal/components/PortalRequestsPage'), 'PortalRequestPage')
const PortalRequestsPage = lazyPage(() => import('@/features/portal/components/PortalRequestsPage'), 'PortalRequestsPage')
const QuotesPage = lazyPage(() => import('@/features/quotes/QuotesPage'), 'QuotesPage')
const NewQuotePage = lazyPage(() => import('@/features/quotes/QuotesPage'), 'NewQuotePage')
const QuoteDetailPage = lazyPage(() => import('@/features/quotes/QuotesPage'), 'QuoteDetailPage')
const PortalQuotesPage = lazyPage(() => import('@/features/quotes/PortalQuotesPage'), 'PortalQuotesPage')
const PortalQuotePage = lazyPage(() => import('@/features/quotes/PortalQuotesPage'), 'PortalQuotePage')
const ContractsPage = lazyPage(() => import('@/features/contracts/ContractsPage'), 'ContractsPage')
const ContractDetailPage = lazyPage(() => import('@/features/contracts/ContractsPage'), 'ContractDetailPage')
const PortalContractsPage = lazyPage(() => import('@/features/contracts/PortalContractsPage'), 'PortalContractsPage')
const PortalContractPage = lazyPage(() => import('@/features/contracts/PortalContractsPage'), 'PortalContractPage')
const PortalVisitPage = lazyPage(() => import('@/features/portal/components/PortalVisitsPage'), 'PortalVisitPage')
const PortalVisitsPage = lazyPage(() => import('@/features/portal/components/PortalVisitsPage'), 'PortalVisitsPage')
const AssetDetailPage = lazyPage(() => import('@/features/assets/components/AssetsPage'), 'AssetDetailPage')
const AssetsPage = lazyPage(() => import('@/features/assets/components/AssetsPage'), 'AssetsPage')
const InventoryLayout = lazyPage(() => import('@/features/inventory/components/InventoryPages'), 'InventoryLayout')
const ItemsPage = lazyPage(() => import('@/features/inventory/components/InventoryPages'), 'ItemsPage')
const MovementsPage = lazyPage(() => import('@/features/inventory/components/InventoryPages'), 'MovementsPage')
const StockPage = lazyPage(() => import('@/features/inventory/components/InventoryPages'), 'StockPage')
const WarehousesPage = lazyPage(() => import('@/features/inventory/components/InventoryPages'), 'WarehousesPage')
const ReorderPage = lazyPage(() => import('@/features/inventory/components/PurchasingPages'), 'ReorderPage')
const PurchaseOrdersPage = lazyPage(() => import('@/features/inventory/components/PurchasingPages'), 'PurchaseOrdersPage')
const PurchaseOrderDetailPage = lazyPage(() => import('@/features/inventory/components/PurchasingPages'), 'PurchaseOrderDetailPage')
const SuppliersPage = lazyPage(() => import('@/features/inventory/components/PurchasingPages'), 'SuppliersPage')
const InvoiceDetailPage = lazyPage(() => import('@/features/billing/components/InvoiceDetailPage'), 'InvoiceDetailPage')
const InvoicesPage = lazyPage(() => import('@/features/billing/components/InvoicesPage'), 'InvoicesPage')
const ReportsPage = lazyPage(() => import('@/features/reports/components/ReportsPage'), 'ReportsPage')
const TenantDetailPage = lazyPage(() => import('@/features/platform/components/TenantsPage'), 'TenantDetailPage')
const TenantsPage = lazyPage(() => import('@/features/platform/components/TenantsPage'), 'TenantsPage')
const NotificationsPage = lazyPage(() => import('@/features/notifications/components/NotificationsPage'), 'NotificationsPage')
const InvoicePrintPage = lazyPage(() => import('@/features/billing/components/InvoicePrintPage'), 'InvoicePrintPage')
const PortalInvoicePrintPage = lazyPage(() => import('@/features/billing/components/InvoicePrintPage'), 'PortalInvoicePrintPage')
const OrganizationPage = lazyPage(() => import('@/features/organization/OrganizationPage'), 'OrganizationPage')
const DashboardPage = lazyPage(() => import('@/pages/DashboardPage'), 'DashboardPage')

const TENANT_ROLES = ['ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER'] as const
const OFFICE = ['ADMIN', 'MANAGER'] as const
const TECH = ['TECHNICIAN'] as const
const CUST = ['CUSTOMER'] as const

// Two areas: /platform (SUPER_ADMIN) and /app (organization users). Each later screen is a child route here.
export const router = createBrowserRouter([
  { path: '/', element: <HomeRoute /> },
  { path: '/login', element: <AnonymousOnly><LoginPage /></AnonymousOnly> },
  { path: '/accept-invitation', element: <AcceptInvitationPage /> },
  { path: '/forgot-password', element: <AnonymousOnly><ForgotPasswordPage /></AnonymousOnly> },
  { path: '/reset-password', element: <ResetPasswordPage /> },
  { path: '/signup', element: <AnonymousOnly><SignupPage /></AnonymousOnly> },
  // print pages: no app chrome, only the sheet (D-076). Lazy, so a Suspense of their own.
  { path: '/print/invoices/:id', element: <RequireRole roles={OFFICE}><Suspense fallback={null}><InvoicePrintPage /></Suspense></RequireRole> },
  { path: '/print/portal/invoices/:id', element: <RequireRole roles={CUST}><Suspense fallback={null}><PortalInvoicePrintPage /></Suspense></RequireRole> },
  {
    path: '/platform',
    element: <RequireRole roles={['SUPER_ADMIN']}><AppLayout /></RequireRole>,
    children: [
      { index: true, element: <TenantsPage /> },
      { path: 'tenants/:id', element: <TenantDetailPage /> },
      { path: '*', element: <ComingSoonPage /> },
    ],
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
      { path: 'settings/organization', element: <RequireRole roles={OFFICE}><OrganizationPage /></RequireRole> },
      { path: 'assets', element: <RequireRole roles={OFFICE}><AssetsPage /></RequireRole> },
      { path: 'assets/:id', element: <RequireRole roles={OFFICE}><AssetDetailPage /></RequireRole> },
      {
        path: 'inventory',
        element: <RequireRole roles={OFFICE}><InventoryLayout /></RequireRole>,
        children: [
          { index: true, element: <Navigate to="stock" replace /> },
          { path: 'stock', element: <StockPage /> },
          { path: 'items', element: <ItemsPage /> },
          { path: 'warehouses', element: <WarehousesPage /> },
          { path: 'movements', element: <MovementsPage /> },
          { path: 'reorder', element: <ReorderPage /> },
          { path: 'purchase-orders', element: <PurchaseOrdersPage /> },
          { path: 'purchase-orders/:id', element: <PurchaseOrderDetailPage /> },
          { path: 'suppliers', element: <SuppliersPage /> },
        ],
      },
      { path: 'quotes', element: <RequireRole roles={OFFICE}><QuotesPage /></RequireRole> },
      { path: 'quotes/new', element: <RequireRole roles={OFFICE}><NewQuotePage /></RequireRole> },
      { path: 'quotes/:id', element: <RequireRole roles={OFFICE}><QuoteDetailPage /></RequireRole> },
      { path: 'contracts', element: <RequireRole roles={OFFICE}><ContractsPage /></RequireRole> },
      { path: 'contracts/:id', element: <RequireRole roles={OFFICE}><ContractDetailPage /></RequireRole> },
      { path: 'invoices', element: <RequireRole roles={OFFICE}><InvoicesPage /></RequireRole> },
      { path: 'invoices/:id', element: <RequireRole roles={OFFICE}><InvoiceDetailPage /></RequireRole> },
      { path: 'reports', element: <RequireRole roles={OFFICE}><ReportsPage /></RequireRole> },
      { path: 'service-requests', element: <RequireRole roles={OFFICE}><ServiceRequestsPage /></RequireRole> },
      { path: 'service-requests/:id', element: <RequireRole roles={OFFICE}><ServiceRequestDetailPage /></RequireRole> },
      { path: 'work-orders', element: <RequireRole roles={OFFICE}><WorkOrdersPage /></RequireRole> },
      { path: 'work-orders/:id', element: <RequireRole roles={OFFICE}><WorkOrderDetailPage /></RequireRole> },
      { path: 'schedule', element: <RequireRole roles={OFFICE}><SchedulePage /></RequireRole> },
      { path: 'map', element: <RequireRole roles={OFFICE}><OfficeMapPage /></RequireRole> },
      { path: 'technician/jobs', element: <RequireRole roles={TECH}><MyJobsPage /></RequireRole> },
      { path: 'technician/jobs/:id', element: <RequireRole roles={TECH}><MyJobPage /></RequireRole> },
      { path: 'portal/requests', element: <RequireRole roles={CUST}><PortalRequestsPage /></RequireRole> },
      { path: 'portal/requests/new', element: <RequireRole roles={CUST}><NewPortalRequestPage /></RequireRole> },
      { path: 'portal/requests/:id', element: <RequireRole roles={CUST}><PortalRequestPage /></RequireRole> },
      { path: 'portal/work-orders', element: <RequireRole roles={CUST}><PortalVisitsPage /></RequireRole> },
      { path: 'portal/work-orders/:id', element: <RequireRole roles={CUST}><PortalVisitPage /></RequireRole> },
      { path: 'portal/quotes', element: <RequireRole roles={CUST}><PortalQuotesPage /></RequireRole> },
      { path: 'portal/quotes/:id', element: <RequireRole roles={CUST}><PortalQuotePage /></RequireRole> },
      { path: 'portal/contracts', element: <RequireRole roles={CUST}><PortalContractsPage /></RequireRole> },
      { path: 'portal/contracts/:id', element: <RequireRole roles={CUST}><PortalContractPage /></RequireRole> },
      { path: 'portal/invoices', element: <RequireRole roles={CUST}><PortalInvoicesPage /></RequireRole> },
      { path: 'portal/invoices/:id', element: <RequireRole roles={CUST}><PortalInvoicePage /></RequireRole> },
      { path: 'portal/equipment', element: <RequireRole roles={CUST}><PortalEquipmentPage /></RequireRole> },
      { path: 'technician/schedule', element: <RequireRole roles={TECH}><MySchedulePage /></RequireRole> },
      { path: 'technician/route', element: <RequireRole roles={TECH}><MyRoutePage /></RequireRole> },
      // screens that don't exist yet (e.g. a notification link to /app/inventory/stock) stay inside the layout
      { path: '*', element: <ComingSoonPage /> },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
])
