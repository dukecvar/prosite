import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { SessionContext } from '../session/SessionContext'
import { loggedOutSession } from '../pages/testUtils'
import FieldsEditor from './FieldsEditor'

const fields = [
  { key: 'email', label: 'Email', kind: 'text' as const },
  { key: 'titles', label: 'Titles', kind: 'lines' as const },
]
const initial = { email: 'me@example.com', titles: 'A\nB' }

function setup(onSave: (v: Record<string, string>) => Promise<void>, session = loggedOutSession) {
  render(
    <SessionContext.Provider value={session}>
      <FieldsEditor title="Contact" fields={fields} initial={initial} onSave={onSave} />
    </SessionContext.Provider>,
  )
}

it('shows initial values, a textarea for lines', () => {
  setup(async () => {})
  expect(screen.getByLabelText('Email')).toHaveValue('me@example.com')
  const titles = screen.getByLabelText('Titles')
  expect(titles.tagName).toBe('TEXTAREA')
  expect(titles).toHaveValue('A\nB')
})

it('saves edited values once per click, shows Saved and refreshes info', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  const refreshInfo = vi.fn().mockResolvedValue(undefined)
  setup(onSave, { ...loggedOutSession, refreshInfo })
  await user.clear(screen.getByLabelText('Email'))
  await user.type(screen.getByLabelText('Email'), 'new@example.com')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(onSave).toHaveBeenCalledTimes(1)
  expect(onSave).toHaveBeenCalledWith({ email: 'new@example.com', titles: 'A\nB' })
  expect(refreshInfo).toHaveBeenCalledTimes(1)
})

it('shows field errors beside the field and keeps the typed value', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockRejectedValue(new ApiError(422, 'validation', 'bad', { email: 'Contains a placeholder', _: 'Something general' }))
  const refreshInfo = vi.fn()
  setup(onSave, { ...loggedOutSession, refreshInfo })
  await user.type(screen.getByLabelText('Email'), 'x')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Contains a placeholder')).toBeInTheDocument()
  expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Contains a placeholder')
  expect(screen.getByRole('alert')).toHaveTextContent('Something general')
  expect(screen.getByLabelText('Email')).toHaveValue('me@example.comx')
  expect(screen.queryByText('Saved')).not.toBeInTheDocument()
  expect(refreshInfo).not.toHaveBeenCalled()
})

it('shows an alert on a network error without an unhandled rejection', async () => {
  const user = userEvent.setup()
  setup(vi.fn().mockRejectedValue(new TypeError('network')))
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByRole('alert')).toHaveTextContent(/could not be saved/i)
})

it('on 401 shows a session-expired message and refreshes the session', async () => {
  const user = userEvent.setup()
  const refreshMe = vi.fn().mockResolvedValue(undefined)
  setup(vi.fn().mockRejectedValue(new ApiError(401, 'unauthorized', 'raw')), { ...loggedOutSession, refreshMe })
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByRole('alert')).toHaveTextContent(/session has expired/i)
  expect(screen.getByRole('alert')).not.toHaveTextContent('raw')
  expect(refreshMe).toHaveBeenCalled()
})

it('disables Save while saving', async () => {
  const user = userEvent.setup()
  let resolve!: () => void
  const onSave = vi.fn().mockReturnValue(new Promise<void>((r) => (resolve = r)))
  setup(onSave)
  const button = screen.getByRole('button', { name: 'Save' })
  await user.click(button)
  await waitFor(() => expect(screen.getByRole('button', { name: /Saving/ })).toBeDisabled())
  await user.click(screen.getByRole('button', { name: /Saving/ }))
  expect(onSave).toHaveBeenCalledTimes(1)
  resolve()
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled()
})
