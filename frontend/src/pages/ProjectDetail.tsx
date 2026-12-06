import { useParams } from 'react-router-dom'
import { useUserInfo } from '../layout/useUserInfo'
import NotFound from './NotFound'

export default function ProjectDetail() {
  const { slug } = useParams()
  const project = useUserInfo().projects.find((p) => p.slug === slug)
  if (!project) return <NotFound />
  return (
    <main>
      <h1>{project.name}</h1>
      <p>{project.description}</p>
      {project.url ? (
        <p>
          <a href={project.url} target="_blank" rel="noopener noreferrer">
            Visit {project.name}
          </a>
        </p>
      ) : (
        <p className="project-note">This project is not public yet.</p>
      )}
    </main>
  )
}
