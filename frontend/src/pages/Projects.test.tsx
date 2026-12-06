import { screen } from '@testing-library/react'
import Projects from './Projects'
import { renderPage } from './testUtils'

it('Projects lists both project cards linking to /projects/:slug', () => {
  renderPage(<Projects />, '/projects')
  expect(screen.getByRole('link', { name: /BridgeSpeak\.ai/ })).toHaveAttribute('href', '/projects/bridgespeak')
  expect(screen.getByRole('link', { name: /DinkyLink/ })).toHaveAttribute('href', '/projects/dinkylink')
})
