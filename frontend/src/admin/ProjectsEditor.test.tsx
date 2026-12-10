import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import { ApiError, type Project } from '../api/client'
import { SessionContext } from '../session/SessionContext'
import { loggedOutSession } from '../pages/testUtils'
import ProjectsEditor from './ProjectsEditor'

const initial: Project[] = [
  { slug: 'one', name: 'One', url: 'https://one.example', description: 'First' },
  { slug: 'two', name: 'Two', url: null, description: 'Second' },
]

function setup(onSave: (p: Project[]) => Promise<void>, list = initial, session = loggedOutSession) {
  render(
    <SessionContext.Provider value={session}>
      <ProjectsEditor initial={list} onSave={onSave} />
    </SessionContext.Provider>,
  )
}
const save = (user: ReturnType<typeof userEvent.setup>) => user.click(screen.getByRole('button', { name: 'Save' }))

it('renders projects in order and saves them unchanged with null url preserved', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  const refreshInfo = vi.fn().mockResolvedValue(undefined)
  setup(onSave, initial, { ...loggedOutSession, refreshInfo })
  const slugs = screen.getAllByLabelText('Slug')
  expect(slugs.map((s) => (s as HTMLInputElement).value)).toEqual(['one', 'two'])
  await save(user)
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(onSave).toHaveBeenCalledWith(initial)
  expect(refreshInfo).toHaveBeenCalledTimes(1)
})

it('Move down swaps the first two in the saved payload; Move up swaps back', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave)
  await user.click(screen.getAllByRole('button', { name: 'Move down' })[0])
  await save(user)
  expect(onSave.mock.calls[0][0].map((p: Project) => p.slug)).toEqual(['two', 'one'])
  await user.click(screen.getAllByRole('button', { name: 'Move up' })[1])
  await save(user)
  expect(onSave.mock.calls[1][0].map((p: Project) => p.slug)).toEqual(['one', 'two'])
})

it('disables Move up on the first and Move down on the last', () => {
  setup(async () => {})
  expect(screen.getAllByRole('button', { name: 'Move up' })[0]).toBeDisabled()
  expect(screen.getAllByRole('button', { name: 'Move down' })[1]).toBeDisabled()
})

it('Remove drops one project', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave)
  await user.click(screen.getAllByRole('button', { name: 'Remove' })[0])
  await save(user)
  expect(onSave.mock.calls[0][0].map((p: Project) => p.slug)).toEqual(['two'])
})

it('saves an empty list', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave, [])
  await save(user)
  expect(onSave).toHaveBeenCalledWith([])
})

it('Add project appends an empty block; blank url is sent as null', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave)
  await user.click(screen.getByRole('button', { name: 'Add project' }))
  const slugs = screen.getAllByLabelText('Slug')
  expect(slugs).toHaveLength(3)
  expect(slugs[2]).toHaveValue('')
  await user.type(slugs[2], 'new-one')
  await user.type(screen.getAllByLabelText('Name')[2], 'New')
  await user.type(screen.getAllByLabelText('URL (optional)')[2], '   ')
  await save(user)
  expect(onSave.mock.calls[0][0][2]).toEqual({ slug: 'new-one', name: 'New', url: null, description: '' })
})

it('clearing an existing url sends null, not an empty string', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave)
  await user.clear(screen.getAllByLabelText('URL (optional)')[0])
  await save(user)
  expect(onSave.mock.calls[0][0][0].url).toBeNull()
})

it('blocks saving on invalid slug, duplicate slug, bad url and empty name', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  setup(onSave)
  const slugs = screen.getAllByLabelText('Slug')
  await user.clear(slugs[0])
  await user.type(slugs[0], 'Bad Slug')
  await user.clear(slugs[1])
  await user.type(slugs[1], 'x')
  await user.clear(screen.getAllByLabelText('Name')[1])
  await user.clear(screen.getAllByLabelText('URL (optional)')[1])
  await user.type(screen.getAllByLabelText('URL (optional)')[1], 'ftp://nope')
  await save(user)
  expect(onSave).not.toHaveBeenCalled()
  expect(screen.getByText(/slug must be lowercase/i)).toBeInTheDocument()
  expect(screen.getByText(/name is required/i)).toBeInTheDocument()
  expect(screen.getByText(/url must start with http/i)).toBeInTheDocument()
  await user.clear(slugs[0])
  await user.type(slugs[0], 'x')
  await save(user)
  expect(screen.getAllByText(/slug must be unique/i)).toHaveLength(2)
  expect(onSave).not.toHaveBeenCalled()
})

it('rejects more than 50 projects on the client', async () => {
  const user = userEvent.setup()
  const onSave = vi.fn().mockResolvedValue(undefined)
  const many = Array.from({ length: 50 }, (_, i) => ({ slug: `p${i}`, name: 'N', url: null, description: '' }))
  setup(onSave, many)
  expect(screen.getByRole('button', { name: 'Add project' })).toBeDisabled()
  await save(user)
  expect(onSave).toHaveBeenCalledTimes(1)
})

it('shows a server fields.projects error and retains all entries and edits', async () => {
  const user = userEvent.setup()
  const onSave = vi
    .fn()
    .mockRejectedValue(new ApiError(422, 'validation', 'bad', { projects: 'must not contain contact details' }))
  setup(onSave)
  await user.type(screen.getAllByLabelText('Description')[0], ' edited')
  await save(user)
  expect(await screen.findByRole('alert')).toHaveTextContent('must not contain contact details')
  expect(screen.queryByText('Saved')).not.toBeInTheDocument()
  expect(screen.getAllByLabelText('Slug')).toHaveLength(2)
  expect(screen.getAllByLabelText('Description')[0]).toHaveValue('First edited')
})

it('shows a generic alert and keeps edits on a failed save', async () => {
  const user = userEvent.setup()
  setup(vi.fn().mockRejectedValue(new Error('boom')))
  await user.type(screen.getAllByLabelText('Name')[0], '!')
  await save(user)
  expect(await screen.findByRole('alert')).toHaveTextContent(/could not be saved/i)
  expect(screen.getAllByLabelText('Name')[0]).toHaveValue('One!')
})

it('shows slug-keyed server errors next to the project', async () => {
  const user = userEvent.setup()
  setup(vi.fn().mockRejectedValue(new ApiError(422, 'validation', 'bad', { 'projects[1].slug': 'taken' })))
  await save(user)
  expect(await screen.findByRole('alert')).toHaveTextContent('taken')
  expect(within(screen.getByRole('alert')).getByText(/taken/)).toBeInTheDocument()
})
