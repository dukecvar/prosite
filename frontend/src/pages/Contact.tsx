import { useUserInfo } from '../layout/useUserInfo'

export default function Contact() {
  const info = useUserInfo()
  return (
    <main>
      <h1>Contact</h1>
      <ul className="contact-list">
        {info.links.map((l) => (
          <li key={l.label}>
            <a href={l.url} target="_blank" rel="noopener noreferrer">
              {l.label}
            </a>
          </li>
        ))}
        <li>
          Email: <span className="muted">Verify to view</span>
        </li>
        <li>
          Phone: <span className="muted">Verify to view</span>
        </li>
      </ul>
    </main>
  )
}
