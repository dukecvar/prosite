import { Link, useNavigate } from 'react-router-dom'
import Captcha from '../components/Captcha'
import { logout, type UserInfo } from '../api/client'
import { useSession } from '../session/SessionContext'
import { useTheme } from '../theme/ThemeProvider'
import NavMenu from './NavMenu'
import { buildNavItems } from './navItems'

export default function SidePanel({ info, open }: { info: UserInfo; open: boolean }) {
  const { theme, toggle } = useTheme()
  const { me, unread, refreshMe, refreshInfo } = useSession()
  const navigate = useNavigate()
  const edit = (what: string) =>
    me.loggedIn ? (
      <Link to={`/admin/edit/${what}`} className="nav-edit" aria-label={`Edit ${what}`}>
        (edit)
      </Link>
    ) : null
  const onLogout = async () => {
    try {
      await logout()
    } catch {
      // the refresh below shows whether the session actually ended
    } finally {
      await Promise.all([refreshMe(), refreshInfo()])
      navigate('/about')
    }
  }
  return (
    <aside id="side-panel" className={open ? 'side-panel open' : 'side-panel'}>
      <div className="panel-banner">
        <img className="panel-banner-img" src="/img/banner.jpg" alt="" />
        <img className="panel-profile" src="/img/profile.jpg" alt={info.name} width={96} height={96} />
      </div>
      <div className="panel-id">
        <h2 className="panel-name">{info.name}</h2>
        {edit('name')}
        <ul className="panel-titles">
          {info.titles.map((t) => (
            <li key={t}>{t}</li>
          ))}
        </ul>
        {edit('titles')}
        <p className="panel-location">{info.location}</p>
        {edit('location')}
      </div>
      <NavMenu items={buildNavItems(info, { loggedIn: me.loggedIn, loginEnabled: me.loginEnabled, unread, onLogout: () => void onLogout() })} />
      <div className="panel-foot">
        <div data-testid="captcha-slot" className="captcha-slot">
          <Captcha siteKey={info.captchaSiteKey ?? null} verified={info.contact != null} onVerified={() => void refreshInfo()} />
        </div>
        <button type="button" className="theme-toggle" onClick={toggle}>
          Switch to {theme === 'dark' ? 'light' : 'dark'} theme
        </button>
      </div>
    </aside>
  )
}
