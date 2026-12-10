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
          Email:{' '}
          {info.contact ? <a href={`mailto:${info.contact.email}`}>{info.contact.email}</a> : <span className="muted">Verify to view</span>}
        </li>
        <li>
          Phone:{' '}
          {info.contact ? <a href={`tel:${info.contact.phone}`}>{info.contact.phone}</a> : <span className="muted">Verify to view</span>}
        </li>
      </ul>
    </main>
  )
}
