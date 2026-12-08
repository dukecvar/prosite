import Markdown from '../components/Markdown'
import { useUserInfo } from '../layout/useUserInfo'

export default function About() {
  const info = useUserInfo()
  return (
    <main>
      <h1>About</h1>
      <Markdown source={info.summaryMd} />
      <Markdown source={info.bioMd} />
    </main>
  )
}
