import type { UserInfo } from '../api/client'
import { useTheme } from '../theme/ThemeProvider'
import NavMenu from './NavMenu'
import { buildNavItems } from './navItems'

export default function SidePanel({ info, open }: { info: UserInfo; open: boolean }) {
  const { theme, toggle } = useTheme()
  return (
    <aside id="side-panel" className={open ? 'side-panel open' : 'side-panel'}>
      <div className="panel-banner">
        <img className="panel-banner-img" src="/img/banner.jpg" alt="" />
        <img className="panel-profile" src="/img/profile.jpg" alt={info.name} width={96} height={96} />
      </div>
      <div className="panel-id">
        <h2 className="panel-name">{info.name}</h2>
        <ul className="panel-titles">
          {info.titles.map((t) => (
            <li key={t}>{t}</li>
          ))}
        </ul>
        <p className="panel-location">{info.location}</p>
      </div>
      <NavMenu items={buildNavItems(info)} />
      <div className="panel-foot">
        <div data-testid="captcha-slot" className="captcha-slot" />
        <button type="button" className="theme-toggle" onClick={toggle}>
          Switch to {theme === 'dark' ? 'light' : 'dark'} theme
        </button>
      </div>
    </aside>
  )
}
