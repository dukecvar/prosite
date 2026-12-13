import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import { ApiError, type UserInfoUpdate } from '../api/client'
import { SessionContext } from '../session/SessionContext'
import { loggedOutSession } from '../pages/testUtils'
import ResumeEditor from './ResumeEditor'

function setup(type: 'master' | 'brief' | 'full', onSave: (u: UserInfoUpdate) => Promise<void>, initial = '# Hi') {
  render(
    <SessionContext.Provider value={loggedOutSession}>
      <ResumeEditor type={type} initial={initial} onSave={onSave} />
    </SessionContext.Provider>,
  )
}

it('shows the placeholder reminder and renders the initial preview', () => {
  setup('master', async () => {})
  expect(screen.getByText(/Use \{\{email\}\} and \{\{phone\}\} for contact details/)).toBeInTheDocument()
  expect(screen.getByRole('heading', { level: 1, name: 'Hi' })).toBeInTheDocument()
})

it('updates the preview as you type and shows placeholders literally', async () => {
  const user = userEvent.setup()
  setup('master', async () => {}, '')
  const box = screen.getByLabelText(/master resume/i)
  await user.type(box, 'Mail {{{{email}} **bold**')
  expect(box).toHaveValue('Mail {{email}} **bold**')
  const preview = screen.getByTestId('resume-preview')
  expect(preview).toHaveTextContent('Mail {{email}} bold')
  expect(preview.querySelector('strong')).toHaveTextContent('bold')
})

it('does not render raw html or run scripts in the preview', async () => {
  const user = userEvent.setup()
  setup('full', async () => {}, '')
  await user.type(screen.getByLabelText(/full resume/i), '<script>alert(1)</script><b>x</b>')
  const preview = screen.getByTestId('resume-preview')
  expect(preview.querySelector('script')).toBeNull()
  expect(preview.querySelector('b')).toBeNull()
})

it('saves only the matching field and shows Saved', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup('brief', onSave, 'old')
  const box = screen.getByLabelText(/brief resume/i)
  await user.clear(box)
  await user.type(box, 'new text')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(onSave).toHaveBeenCalledWith({ briefResumeMd: 'new text' })
})

it('shows the server field error beside the textarea and keeps the text', async () => {
  const user = userEvent.setup()
  const onSave = vi
    .fn()
    .mockRejectedValue(new ApiError(422, 'validation', 'bad', { briefResumeMd: 'must not contain your literal email' }))
  setup('brief', onSave, 'x')
  const box = screen.getByLabelText(/brief resume/i)
  await user.type(box, ' me@real.com')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('must not contain your literal email')).toBeInTheDocument()
  expect(box).toHaveAttribute('aria-invalid', 'true')
  expect(box).toHaveAccessibleDescription(/must not contain your literal email/)
  expect(box).toHaveValue('x me@real.com')
  expect(screen.queryByText('Saved')).not.toBeInTheDocument()
})

it('shows a generic error on a non-validation failure and keeps the text', async () => {
  const user = userEvent.setup()
  setup('master', vi.fn().mockRejectedValue(new Error('boom')), 'a')
  await user.type(screen.getByLabelText(/master resume/i), 'b')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByRole('alert')).toHaveTextContent(/could not be saved/i)
  expect(screen.getByLabelText(/master resume/i)).toHaveValue('ab')
})
