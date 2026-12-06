import { screen } from '@testing-library/react'
import ProjectDetail from './ProjectDetail'
import { renderPage } from './testUtils'

const go = (slug: string) => renderPage(<ProjectDetail />, `/projects/${slug}`, '/projects/:slug')

it('ProjectDetail shows the description and external link when url is set', () => {
  go('bridgespeak')
  expect(screen.getByText('Speech tool')).toBeInTheDocument()
  const link = screen.getByRole('link', { name: /visit/i })
  expect(link).toHaveAttribute('href', 'https://bridgespeak.ai')
  expect(link).toHaveAttribute('target', '_blank')
  expect(link).toHaveAttribute('rel', 'noopener noreferrer')
  expect(screen.queryByText(/not public yet/i)).toBeNull()
})

it('ProjectDetail shows a "not public yet" note and no link when url is null', () => {
  go('dinkylink')
  expect(screen.getByText('Link tool')).toBeInTheDocument()
  expect(screen.getByText(/not public yet/i)).toBeInTheDocument()
  expect(screen.queryByRole('link')).toBeNull()
})

it('ProjectDetail renders NotFound for an unknown slug', () => {
  go('nope')
  expect(screen.getByRole('heading', { name: /not found/i })).toBeInTheDocument()
})
