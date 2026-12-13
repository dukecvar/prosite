import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, expect, it, vi } from 'vitest'
import { ApiError, type Message } from '../api/client'
import { loggedOutSession } from '../pages/testUtils'
import { SessionContext } from '../session/SessionContext'
import MessagesPage from './MessagesPage'

const api = vi.hoisted(() => ({ fetchMessages: vi.fn() }))
vi.mock('../api/client', async (orig) => ({ ...(await orig<typeof import('../api/client')>()), ...api }))

const msg = (id: number, over: Partial<Message> = {}): Message => ({
  id,
  fromName: `Sender ${id}`,
  fromEmail: `s${id}@example.com`,
  subject: `Subject ${id}`,
  body: 'Body',
  createdAt: '2026-12-01T10:00:00Z',
  read: true,
  ...over,
})

function setup(session = loggedOutSession) {
  render(
    <SessionContext.Provider value={session}>
      <MemoryRouter>
        <MessagesPage />
      </MemoryRouter>
    </SessionContext.Provider>,
  )
}

beforeEach(() => api.fetchMessages.mockReset())

it('lists messages in the order given with links, unread rows marked', async () => {
  api.fetchMessages.mockResolvedValue({ messages: [msg(3, { read: false }), msg(2), msg(1)], unread: 1 })
  setup()
  const rows = await screen.findAllByRole('listitem')
  expect(rows.map((r) => within(r).getByRole('link').getAttribute('href'))).toEqual([
    '/admin/messages/3',
    '/admin/messages/2',
    '/admin/messages/1',
  ])
  expect(rows[0]).toHaveClass('unread')
  expect(within(rows[0]).getByText('Unread')).toBeInTheDocument()
  expect(rows[1]).not.toHaveClass('unread')
  expect(within(rows[1]).queryByText('Unread')).toBeNull()
  expect(within(rows[0]).getByText('Sender 3')).toBeInTheDocument()
  expect(within(rows[0]).getByText('Subject 3')).toBeInTheDocument()
})

it('renders sender and subject as literal text', async () => {
  api.fetchMessages.mockResolvedValue({ messages: [msg(1, { fromName: '<b>x</b>', subject: '<img src=x onerror=alert(1)>' })], unread: 0 })
  setup()
  expect(await screen.findByText('<b>x</b>')).toBeInTheDocument()
  expect(screen.getByText('<img src=x onerror=alert(1)>')).toBeInTheDocument()
  expect(document.querySelector('img, b')).toBeNull()
})

it('shows the empty state', async () => {
  api.fetchMessages.mockResolvedValue({ messages: [], unread: 0 })
  setup()
  expect(await screen.findByText('No messages yet.')).toBeInTheDocument()
})

it('shows an error and retries', async () => {
  const user = userEvent.setup()
  api.fetchMessages.mockRejectedValueOnce(new Error('boom')).mockResolvedValue({ messages: [], unread: 0 })
  setup()
  expect(await screen.findByRole('alert')).toHaveTextContent('boom')
  await user.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('No messages yet.')).toBeInTheDocument()
})

it('on 401 shows the session-expired message and refreshes the session', async () => {
  const refreshMe = vi.fn().mockResolvedValue(undefined)
  api.fetchMessages.mockRejectedValueOnce(new ApiError(401, 'unauthorized', 'no'))
  setup({ ...loggedOutSession, refreshMe })
  expect(await screen.findByText('Your session has expired. Please log in again.')).toBeInTheDocument()
  expect(refreshMe).toHaveBeenCalled()
  expect(api.fetchMessages).toHaveBeenCalledTimes(1)
})
