import { screen } from '@testing-library/react'
import Contact from './Contact'
import { renderPage, info } from './testUtils'

it('Contact shows LinkedIn and GitHub links and the Verify to view placeholder with no email or phone', () => {
  const { container } = renderPage(<Contact />, '/contact')
  expect(screen.getByRole('link', { name: 'LinkedIn' })).toHaveAttribute('href', 'https://www.linkedin.com/in/dukecvar/')
  expect(screen.getByRole('link', { name: 'GitHub' })).toHaveAttribute('href', 'https://github.com/dukecvar')
  expect(screen.getAllByText('Verify to view')).toHaveLength(2)
  expect(container.innerHTML).not.toMatch(/@|mailto:|tel:|\d{3}[-. )]\d{3}[-. ]\d{4}/)
})

it('Contact shows mailto and tel links when contact details are present', () => {
  renderPage(<Contact />, '/contact', '/contact', undefined, { ...info, contact: { email: 'a@example.com', phone: '+1 555 0100' } })
  expect(screen.getByRole('link', { name: 'a@example.com' })).toHaveAttribute('href', 'mailto:a@example.com')
  expect(screen.getByRole('link', { name: '+1 555 0100' })).toHaveAttribute('href', 'tel:+1 555 0100')
  expect(screen.queryByText('Verify to view')).not.toBeInTheDocument()
})
