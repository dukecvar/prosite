import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import RequireAdmin from './admin/RequireAdmin'
import Shell from './layout/Shell'
import About from './pages/About'
import Contact from './pages/Contact'
import MessageMe from './pages/MessageMe'
import NotFound from './pages/NotFound'
import ProjectDetail from './pages/ProjectDetail'
import Projects from './pages/Projects'
import Resume from './pages/Resume'

// Admin screens are lazy so they stay out of the public bundle.
const EditPage = lazy(() => import('./admin/EditPage'))
const MessagesPage = lazy(() => import('./admin/MessagesPage'))
const MessageDetail = lazy(() => import('./admin/MessageDetail'))

function admin(element: React.ReactElement) {
  return (
    <RequireAdmin>
      <Suspense fallback={<p role="status" className="load-state">Loading…</p>}>{element}</Suspense>
    </RequireAdmin>
  )
}

export default function App() {
  return (
    <Routes>
      <Route element={<Shell />}>
        <Route index element={<Navigate to="/about" replace />} />
        <Route path="about" element={<About />} />
        <Route path="resume/brief" element={<Resume type="brief" />} />
        <Route path="resume/full" element={<Resume type="full" />} />
        <Route path="projects" element={<Projects />} />
        <Route path="projects/:slug" element={<ProjectDetail />} />
        <Route path="contact" element={<Contact />} />
        <Route path="contact/message" element={<MessageMe />} />
        <Route path="admin/edit/:field" element={admin(<EditPage />)} />
        <Route path="admin/messages" element={admin(<MessagesPage />)} />
        <Route path="admin/messages/:id" element={admin(<MessageDetail />)} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  )
}
