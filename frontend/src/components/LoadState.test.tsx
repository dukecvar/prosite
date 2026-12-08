import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { vi } from 'vitest'
import LoadState from './LoadState'
import Markdown from './Markdown'

it('LoadState shows loading, error with retry, or children', async () => {
  const retry = vi.fn()
  const { rerender } = render(<LoadState loading error={null} onRetry={retry}>kids</LoadState>)
  expect(screen.getByRole('status')).toBeInTheDocument()
  rerender(<LoadState loading={false} error="boom" onRetry={retry}>kids</LoadState>)
  await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
  expect(retry).toHaveBeenCalled()
  rerender(<LoadState loading={false} error={null} onRetry={retry}>kids</LoadState>)
  expect(screen.getByText('kids')).toBeInTheDocument()
})

it('Markdown does not render raw HTML and opens external links safely', () => {
  const { container } = render(<Markdown source={'<script>x</script>\n\n<b>raw</b>\n\n[a](https://e.com) [b](/x)'} />)
  expect(container.querySelector('script')).toBeNull()
  expect(container.querySelector('b')).toBeNull()
  const ext = screen.getByRole('link', { name: 'a' })
  expect(ext).toHaveAttribute('rel', 'noopener noreferrer')
  expect(ext).toHaveAttribute('target', '_blank')
  expect(screen.getByRole('link', { name: 'b' })).not.toHaveAttribute('target')
})
