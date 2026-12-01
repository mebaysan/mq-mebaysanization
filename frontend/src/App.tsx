import { lazy, Suspense } from 'react'
import { NavLink, Navigate, Outlet, Route, Routes } from 'react-router'

import { useHealth } from './api/health'
import { CommandPalette } from './components/CommandPalette'
import { SearchIcon } from './components/icons'
import { ToastProvider } from './components/ToastProvider'
import { Skeleton } from './components/Primitives'

const ConnectionFormPage = lazy(() => import('./pages/ConnectionFormPage'))
const ConnectionsPage = lazy(() => import('./pages/ConnectionsPage'))
const LogsPage = lazy(() => import('./pages/LogsPage'))
const ManualPage = lazy(() => import('./pages/ManualPage'))
const QueueExplorerPage = lazy(() => import('./pages/QueueExplorerPage'))

const navLinkClass = ({ isActive }: { isActive: boolean }) =>
  `rounded-lg px-3 py-1.5 text-sm font-medium transition-colors duration-150 ${
    isActive
      ? 'bg-brand-50 text-brand-700'
      : 'text-fg-muted hover:bg-hover hover:text-fg'
  }`

function VersionBanner({ label, available }: { label: string; available: boolean }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full border border-brand-200 bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-700 dark:border-brand-800 dark:bg-brand-900/40 dark:text-brand-200">
      <span
        className={`h-1.5 w-1.5 rounded-full ${available ? 'bg-emerald-500' : 'bg-fg-subtle'}`}
        aria-hidden="true"
      />
      <span className="font-mono">{label}</span>
    </span>
  )
}

function Layout() {
  const health = useHealth()
  const versionLabel = health.data?.ok
    ? `Version v${health.data.version}`
    : health.isPending
      ? 'Version loading…'
      : 'Version unavailable'

  return (
    <div className="flex min-h-full flex-col bg-bg text-fg">
      <header className="sticky top-0 z-30 border-b border-line/80 bg-surface/80 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-2 px-6 py-3">
          <div className="flex items-center gap-2.5">
            {/* The app icon (same image the .exe uses), so the product mark matches everywhere. */}
            <img
              src="/app-icon.png"
              alt="MQ mebaysanization"
              className="h-8 w-8 rounded-lg object-cover shadow-xs ring-1 ring-inset ring-line"
            />
            <span className="text-[15px] font-semibold tracking-tight text-fg">
              mebaysanization
            </span>
          </div>
          <nav className="flex items-center gap-1">
            {/* Connections is matched with `end` so it does not stay highlighted while a nested
                queue or edit route is open. */}
            <NavLink to="/connections" end className={navLinkClass}>
              Connections
            </NavLink>
            <NavLink to="/logs" className={navLinkClass}>
              Logs
            </NavLink>
            <NavLink to="/manual" className={navLinkClass}>
              Manual
            </NavLink>
          </nav>
          <div className="ml-auto flex items-center gap-3">
            <button
              type="button"
              onClick={() => window.dispatchEvent(new Event('command-palette:open'))}
              className="inline-flex items-center gap-2 rounded-lg border border-line bg-surface py-1.5 pl-2.5 pr-2 text-xs text-fg-subtle shadow-xs transition-colors hover:bg-hover hover:text-fg-muted"
              aria-label="Open command palette"
            >
              <SearchIcon size={14} />
              <span className="hidden sm:inline">Search…</span>
              <kbd className="rounded border border-line bg-surface-2 px-1 font-mono text-[10px] text-fg-subtle">
                ⌘K
              </kbd>
            </button>
            <span
              className="inline-flex items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700 ring-1 ring-inset ring-amber-200"
              title="This build has no login. Anyone who can reach this port can operate every configured broker."
            >
              <span className="h-1.5 w-1.5 rounded-full bg-amber-500" aria-hidden="true" />
              No authentication
            </span>
            <VersionBanner label={versionLabel} available={Boolean(health.data?.ok)} />
          </div>
        </div>
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-6 py-8">
        <Suspense
          fallback={
            <div role="status" aria-label="Loading page">
              <span className="sr-only">Loading page…</span>
              <Skeleton rows={4} />
            </div>
          }
        >
          <Outlet />
        </Suspense>
      </main>
      <footer className="border-t border-line/70 bg-surface/70">
        <div className="mx-auto flex w-full max-w-6xl flex-wrap items-center justify-between gap-x-4 gap-y-2 px-6 py-3">
          <span className="text-xs text-fg-subtle">MQ mebaysanization</span>
          <VersionBanner label={versionLabel} available={Boolean(health.data?.ok)} />
        </div>
      </footer>
    </div>
  )
}

export default function App() {
  return (
    <ToastProvider>
      <CommandPalette />
      <Routes>
        <Route element={<Layout />}>
          <Route path="/" element={<Navigate to="/connections" replace />} />
          <Route path="/connections" element={<ConnectionsPage />} />
          <Route path="/connections/new" element={<ConnectionFormPage />} />
          <Route path="/connections/:id/edit" element={<ConnectionFormPage />} />
          <Route path="/connections/:id/queue" element={<QueueExplorerPage />} />
          <Route path="/logs" element={<LogsPage />} />
          <Route path="/manual" element={<ManualPage />} />
          <Route
            path="*"
            element={
              <div className="text-sm text-fg-muted">
                That page does not exist.{' '}
                <a href="/connections" className="text-brand-700 hover:underline">
                  Back to connections
                </a>
              </div>
            }
          />
        </Route>
      </Routes>
    </ToastProvider>
  )
}
