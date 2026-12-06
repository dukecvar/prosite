import { Link } from 'react-router-dom'

export default function NotFound() {
  return (
    <main>
      <h1>Page not found</h1>
      <p>
        That page does not exist. <Link to="/about">Back to About</Link>
      </p>
    </main>
  )
}
