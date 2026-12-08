import { screen } from '@testing-library/react'
import About from './About'
import { renderPage } from './testUtils'

it('About renders summary and bio markdown', () => {
  renderPage(<About />, '/about')
  expect(screen.getByRole('heading', { level: 1 })).toBeInTheDocument()
  expect(screen.getByText('Summary text')).toBeInTheDocument()
  expect(screen.getByText('bold').tagName).toBe('STRONG')
})
