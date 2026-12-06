import { Navigate, Route, Routes, useParams } from 'react-router-dom'
import Shell from './layout/Shell'

// Placeholder route elements; Task 8 replaces them with the real pages.
function Placeholder({ name }: { name: string }) {
  return <main>{name}</main>
}

function ProjectPlaceholder() {
  const { slug } = useParams()
  return <Placeholder name={`Project: ${slug}`} />
}

export default function App() {
  return (
    <Routes>
      <Route element={<Shell />}>
        <Route index element={<Navigate to="/about" replace />} />
        <Route path="about" element={<Placeholder name="About" />} />
        <Route path="resume/brief" element={<Placeholder name="Brief resume" />} />
        <Route path="resume/full" element={<Placeholder name="Full resume" />} />
        <Route path="projects" element={<Placeholder name="Projects" />} />
        <Route path="projects/:slug" element={<ProjectPlaceholder />} />
        <Route path="contact" element={<Placeholder name="Contact" />} />
        <Route path="*" element={<Placeholder name="Not found" />} />
      </Route>
    </Routes>
  )
}
