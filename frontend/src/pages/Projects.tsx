import { Link } from 'react-router-dom'
import { useUserInfo } from '../layout/useUserInfo'

export default function Projects() {
  const info = useUserInfo()
  return (
    <main>
      <h1>Projects</h1>
      <ul className="project-list">
        {info.projects.map((p) => (
          <li key={p.slug} className="project-card">
            <h2>
              <Link to={`/projects/${p.slug}`}>{p.name}</Link>
            </h2>
            <p>{p.description}</p>
          </li>
        ))}
      </ul>
    </main>
  )
}
