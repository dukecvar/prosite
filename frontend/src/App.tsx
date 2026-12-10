import { Navigate, Route, Routes } from 'react-router-dom'
import Shell from './layout/Shell'
import About from './pages/About'
import Contact from './pages/Contact'
import MessageMe from './pages/MessageMe'
import NotFound from './pages/NotFound'
import ProjectDetail from './pages/ProjectDetail'
import Projects from './pages/Projects'
import Resume from './pages/Resume'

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
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  )
}
