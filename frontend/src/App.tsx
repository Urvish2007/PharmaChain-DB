import { lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider } from './contexts/AuthContext';
import AuthLayout from './layouts/AuthLayout';
import MainLayout from './layouts/MainLayout';
import Login from './pages/Login';

// Pages (and the 3D background, which pulls in three.js) are code-split, so the first page
// load downloads only what it shows instead of one 500 kB+ bundle.
const InventoryDashboard = lazy(() => import('./pages/InventoryDashboard'));
const ExpiryDashboard = lazy(() => import('./pages/ExpiryDashboard'));
const TraceabilityDashboard = lazy(() => import('./pages/TraceabilityDashboard'));
const TransactionsDashboard = lazy(() => import('./pages/TransactionsDashboard'));
const FinancialDashboard = lazy(() => import('./pages/FinancialDashboard'));
const BatchesManagement = lazy(() => import('./pages/BatchesManagement'));
const Copilot = lazy(() => import('./pages/Copilot'));
const StaffDirectory = lazy(() => import('./pages/StaffDirectory'));
const AuditLedger = lazy(() => import('./pages/AuditLedger'));
const IotDashboard = lazy(() => import('./pages/IotDashboard'));
const PublicTracking = lazy(() => import('./pages/PublicTracking'));
const Landing = lazy(() => import('./pages/Landing'));
const AmbientBackground = lazy(() => import('./components/3d/AmbientBackground'));

function PageFallback() {
  return <div className="p-8 text-sm text-white/40">Loading...</div>;
}

function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Suspense fallback={null}>
          <AmbientBackground />
        </Suspense>
        {/* Isolation wrapper ensures content always renders above the WebGL canvas */}
        <div style={{ position: 'relative', zIndex: 1, isolation: 'isolate' }}>
          <Suspense fallback={<PageFallback />}>
          <Routes>
            {/* Public Routes */}
            <Route path="/" element={<Landing />} />
            <Route path="/tracking" element={<PublicTracking />} />

            {/* Auth Routes */}
            <Route element={<AuthLayout />}>
              <Route path="/login" element={<Login />} />
            </Route>

            {/* Protected Main Routes */}
            <Route element={<MainLayout />}>
            <Route path="/dashboard" element={<Navigate to="/dashboard/inventory" replace />} />
            <Route path="/dashboard/inventory" element={<InventoryDashboard />} />
            <Route path="/dashboard/expiry" element={<ExpiryDashboard />} />
            <Route path="/dashboard/traceability" element={<TraceabilityDashboard />} />
            <Route path="/dashboard/transactions" element={<TransactionsDashboard />} />
            <Route path="/dashboard/batches" element={<BatchesManagement />} />
            <Route path="/dashboard/financials" element={<FinancialDashboard />} />
            <Route path="/dashboard/staff" element={<StaffDirectory />} />
            <Route path="/dashboard/audit-ledger" element={<AuditLedger />} />
            <Route path="/dashboard/iot" element={<IotDashboard />} />
            <Route path="/copilot" element={<Copilot />} />
            </Route>

            {/* Catch all */}
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
          </Suspense>
        </div>
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;

