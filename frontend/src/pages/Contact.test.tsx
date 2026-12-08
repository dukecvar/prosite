import { screen } from '@testing-library/react'
import Contact from './Contact'
import { renderPage } from './testUtils'

it('Contact shows LinkedIn and GitHub links and the Verify to view placeholder with no email or phone', () => {
  const { container } = renderPage(<Contact />, '/contact')
  expect(screen.getByRole('link', { name: 'LinkedIn' })).toHaveAttribute('href', 'https://www.linkedin.com/in/dukecvar/')
  expect(screen.getByRole('link', { name: 'GitHub' })).toHaveAttribute('href', 'https://github.com/dukecvar')
  expect(screen.getAllByText('Verify to view').length).toBeGreaterThanOrEqual(1)
  expect(container.innerHTML).not.toMatch(/@|mailto:|tel:|\d{3}[-. )]\d{3}[-. ]\d{4}/)
})
