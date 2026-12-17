import { NavLink, Route, Routes } from 'react-router-dom'
import FindingsPage from './pages/FindingsPage'
import RepositoriesPage from './pages/RepositoriesPage'
import ReviewDetailPage from './pages/ReviewDetailPage'
import ReviewsPage from './pages/ReviewsPage'
import StatusPage from './pages/StatusPage'

const LINKS = [
  { to: '/', label: 'Reviews', end: true },
  { to: '/findings', label: 'Findings', end: false },
  { to: '/repositories', label: 'Dépôts', end: false },
  { to: '/status', label: 'État', end: false },
]

export default function App() {
  return (
      <div className="min-h-screen">
        <header className="border-b border-slate-200 bg-white">
          <div className="mx-auto flex max-w-6xl items-center gap-6 px-4 py-3">
            <span className="text-lg font-bold">ReviewBot</span>
            <nav className="flex gap-4 text-sm">
              {LINKS.map((l) => (
                  <NavLink
                      key={l.to}
                      to={l.to}
                      end={l.end}
                      className={({ isActive }) => (isActive ? 'font-semibold text-indigo-700' : 'text-slate-600 hover:text-slate-900')}
                  >
                    {l.label}
                  </NavLink>
              ))}
            </nav>
            <a className="ml-auto text-xs text-slate-500 hover:underline" href="/swagger-ui.html">API (Swagger)</a>
          </div>
        </header>
        <main className="mx-auto max-w-6xl space-y-4 px-4 py-6">
          <Routes>
            <Route path="/" element={<ReviewsPage />} />
            <Route path="/reviews/:id" element={<ReviewDetailPage />} />
            <Route path="/findings" element={<FindingsPage />} />
            <Route path="/repositories" element={<RepositoriesPage />} />
            <Route path="/status" element={<StatusPage />} />
            <Route path="*" element={<p>Page introuvable.</p>} />
          </Routes>
        </main>
      </div>
  )
}
