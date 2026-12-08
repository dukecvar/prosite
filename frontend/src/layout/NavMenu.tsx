import { useRef, useState } from 'react'
import { NavLink } from 'react-router-dom'
import type { NavItem } from './navItems'

function Leaf({ item }: { item: NavItem }) {
  if (item.disabled) {
    return (
      <span className="nav-disabled" aria-disabled="true">
        {item.label} <span className="nav-note">{item.note}</span>
      </span>
    )
  }
  if (item.href) {
    return (
      <a href={item.href} target="_blank" rel="noopener noreferrer">
        {item.label}
      </a>
    )
  }
  return <NavLink to={item.to ?? '/'}>{item.label}</NavLink>
}

export default function NavMenu({ items }: { items: NavItem[] }) {
  // `pinned` = opened by click/keyboard; hover-opened menus close on mouse leave.
  const [open, setOpen] = useState<string | null>(null)
  const [pinned, setPinned] = useState(false)
  const pointer = useRef(false)

  return (
    <nav aria-label="Primary" className="nav-menu">
      <ul>
        {items.map((item) => {
          if (!item.children) {
            return (
              <li key={item.label}>
                <Leaf item={item} />
              </li>
            )
          }
          const isOpen = open === item.label
          const panelId = `nav-${item.label.toLowerCase()}`
          return (
            <li
              key={item.label}
              onMouseEnter={() => {
                if (!pinned) setOpen(item.label)
              }}
              onMouseLeave={() => {
                if (!pinned && isOpen) setOpen(null)
              }}
              onBlur={(e) => {
                if (isOpen && !e.currentTarget.contains(e.relatedTarget as Node | null)) {
                  setOpen(null)
                  setPinned(false)
                }
              }}
            >
              <button
                type="button"
                aria-expanded={isOpen}
                aria-controls={panelId}
                onMouseDown={() => {
                  pointer.current = true
                }}
                onFocus={() => {
                  if (pointer.current) return // a click handles its own toggle
                  setOpen(item.label)
                  setPinned(true)
                }}
                onClick={() => {
                  pointer.current = false
                  if (isOpen && pinned) {
                    setOpen(null)
                    setPinned(false)
                  } else {
                    setOpen(item.label)
                    setPinned(true)
                  }
                }}
              >
                {item.label}
              </button>
              {isOpen && (
                <ul id={panelId} className="nav-children">
                  {item.children.map((child) => (
                    <li key={child.label}>
                      <Leaf item={child} />
                    </li>
                  ))}
                </ul>
              )}
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
