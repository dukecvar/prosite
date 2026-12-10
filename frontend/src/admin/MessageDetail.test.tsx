import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, expect, it, vi } from 'vitest'
import { ApiError, type Message } from '../api/client'
import { loggedOutSession } from '../pages/testUtils'
import { SessionContext, type Session } from '../session/SessionContext'
import MessageDetail from './MessageDetail'

const api = vi.hoisted(() => ({ fetchMessage: vi.fn(), setMessageRead: vi.fn(), deleteMessage: vi.fn() }))
vi.mock('../api/client', async (orig) => ({ ...(await orig<typeof import('../api/client')>()), ...api }))

const base: Message = {
  id: 7,
  fromName: 'Ann',
  fromEmail: 'ann@example.com',
  subject: 'Hello',
  body: 'Line one\nLine two',
  createdAt: '2026-12-01T10:00:00Z',
  read: true,
}

function setup(session: Session = loggedOutSession) {
  return render(
    <SessionContext.Provider value={session}>
      <MemoryRouter initialEntries={['/admin/messages/7']}>
        <Routes>
          <Route path="/admin/messages/:id" element={<MessageDetail />} />
          <Route path="/admin/messages" element={<p>LIST PAGE</p>} />
        </Routes>
      </MemoryRouter>
    </SessionContext.Provider>,
  )
}

beforeEach(() => {
  api.fetchMessage.mockReset()
  api.setMessageRead.mockReset()
  api.deleteMessage.mockReset()
})

it('renders hostile content as literal text, with pre-wrap body', async () => {
  const body = '<script>alert(1)</script> **bold**'
  api.fetchMessage.mockResolvedValue({ ...base, fromName: '<b>x</b>', subject: '<img src=x onerror=alert(1)>', body })
  setup()
  const bodyEl = await screen.findByText(body)
  expect(bodyEl).toHaveStyle({ whiteSpace: 'pre-wrap' })
  expect(screen.getByText('<b>x</b>')).toBeInTheDocument()
  expect(screen.getByText('<img src=x onerror=alert(1)>')).toBeInTheDocument()
  expect(document.querySelector('script, strong, b, img')).toBeNull()
})

it('shows sender email as a mailto link and preserves line breaks in the text', async () => {
  api.fetchMessage.mockResolvedValue(base)
  setup()
  const link = await screen.findByRole('link', { name: 'ann@example.com' })
  expect(link).toHaveAttribute('href', 'mailto:ann%40example.com')
  expect(screen.getByText(/Line one/).textContent).toBe('Line one\nLine two')
})

it('does not make a mailto link out of an email containing odd characters', async () => {
  api.fetchMessage.mockResolvedValue({ ...base, fromEmail: 'a@b.c?bcc=evil@x.y' })
  setup()
  const link = await screen.findByRole('link', { name: 'a@b.c?bcc=evil@x.y' })
  expect(link.getAttribute('href')).toBe('mailto:a%40b.c%3Fbcc%3Devil%40x.y')
})

it('marks an unread message read on open and refreshes unread', async () => {
  const refreshUnread = vi.fn().mockResolvedValue(undefined)
  api.fetchMessage.mockResolvedValue({ ...base, read: false })
  api.setMessageRead.mockResolvedValue({ ...base, read: true })
  setup({ ...loggedOutSession, refreshUnread })
  expect(await screen.findByRole('button', { name: 'Mark as unread' })).toBeInTheDocument()
  expect(api.setMessageRead).toHaveBeenCalledWith(7, true)
  expect(refreshUnread).toHaveBeenCalledTimes(1)
})

it('refreshes unread even if the view unmounts while the auto mark-read is in flight', async () => {
  const refreshUnread = vi.fn().mockResolvedValue(undefined)
  let resolve!: (m: Message) => void
  api.fetchMessage.mockResolvedValue({ ...base, read: false })
  api.setMessageRead.mockReturnValue(new Promise<Message>((r) => (resolve = r)))
  const { unmount } = setup({ ...loggedOutSession, refreshUnread })
  await waitFor(() => expect(api.setMessageRead).toHaveBeenCalledWith(7, true))
  unmount()
  resolve({ ...base, read: true })
  await waitFor(() => expect(refreshUnread).toHaveBeenCalledTimes(1))
})

it('does not mark an already-read message on open', async () => {
  api.fetchMessage.mockResolvedValue(base)
  setup()
  await screen.findByRole('button', { name: 'Mark as unread' })
  expect(api.setMessageRead).not.toHaveBeenCalled()
})

it('Mark as unread calls setMessageRead(false), toggles the button and refreshes', async () => {
  const user = userEvent.setup()
  const refreshUnread = vi.fn().mockResolvedValue(undefined)
  api.fetchMessage.mockResolvedValue(base)
  api.setMessageRead.mockResolvedValue({ ...base, read: false })
  setup({ ...loggedOutSession, refreshUnread })
  await user.click(await screen.findByRole('button', { name: 'Mark as unread' }))
  expect(api.setMessageRead).toHaveBeenCalledWith(7, false)
  expect(await screen.findByRole('button', { name: 'Mark as read' })).toBeInTheDocument()
  expect(refreshUnread).toHaveBeenCalledTimes(1)
})

it('Delete asks for confirmation; Cancel does not delete', async () => {
  const user = userEvent.setup()
  api.fetchMessage.mockResolvedValue(base)
  setup()
  await user.click(await screen.findByRole('button', { name: 'Delete' }))
  expect(screen.getByText('Delete this message?')).toBeInTheDocument()
  expect(api.deleteMessage).not.toHaveBeenCalled()
  await user.click(screen.getByRole('button', { name: 'Cancel' }))
  expect(api.deleteMessage).not.toHaveBeenCalled()
  expect(screen.queryByText('Delete this message?')).toBeNull()
  expect(screen.getByRole('button', { name: 'Delete' })).toBeInTheDocument()
})

it('Confirm deletes, refreshes unread and returns to the list', async () => {
  const user = userEvent.setup()
  const refreshUnread = vi.fn().mockResolvedValue(undefined)
  api.fetchMessage.mockResolvedValue(base)
  api.deleteMessage.mockResolvedValue(undefined)
  setup({ ...loggedOutSession, refreshUnread })
  await user.click(await screen.findByRole('button', { name: 'Delete' }))
  await user.click(screen.getByRole('button', { name: 'Confirm' }))
  expect(await screen.findByText('LIST PAGE')).toBeInTheDocument()
  expect(api.deleteMessage).toHaveBeenCalledWith(7)
  expect(refreshUnread).toHaveBeenCalled()
})

it('a failed delete stays on the page with an error', async () => {
  const user = userEvent.setup()
  api.fetchMessage.mockResolvedValue(base)
  api.deleteMessage.mockRejectedValue(new Error('nope'))
  setup()
  await user.click(await screen.findByRole('button', { name: 'Delete' }))
  await user.click(screen.getByRole('button', { name: 'Confirm' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('nope')
  expect(screen.queryByText('LIST PAGE')).toBeNull()
})

it('404 shows Message not found.', async () => {
  api.fetchMessage.mockRejectedValue(new ApiError(404, 'not_found', 'gone'))
  setup()
  expect(await screen.findByText('Message not found.')).toBeInTheDocument()
})

it('non-numeric id shows Message not found. without fetching', async () => {
  render(
    <SessionContext.Provider value={loggedOutSession}>
      <MemoryRouter initialEntries={['/admin/messages/abc']}>
        <Routes>
          <Route path="/admin/messages/:id" element={<MessageDetail />} />
        </Routes>
      </MemoryRouter>
    </SessionContext.Provider>,
  )
  expect(await screen.findByText('Message not found.')).toBeInTheDocument()
  expect(api.fetchMessage).not.toHaveBeenCalled()
})

it('401 shows the session-expired message', async () => {
  api.fetchMessage.mockRejectedValue(new ApiError(401, 'unauthorized', 'no'))
  setup()
  expect(await screen.findByText('Your session has expired. Please log in again.')).toBeInTheDocument()
})

it('other errors show a retry', async () => {
  api.fetchMessage.mockRejectedValue(new Error('boom'))
  setup()
  expect(await screen.findByRole('alert')).toHaveTextContent('boom')
  expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
})
