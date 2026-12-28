import { ref } from 'vue'
import { describe, expect, it, vi } from 'vitest'

import { useAdminAccess } from './useAdminAccess'

function createAccess(request = vi.fn()) {
  const errorMessage = ref('')
  const successMessage = ref('')
  const access = useAdminAccess({
    activeTab: ref('roles'),
    request,
    clearMessages: () => {
      errorMessage.value = ''
      successMessage.value = ''
    },
    errorMessage,
    successMessage,
  })
  return { ...access, errorMessage, successMessage }
}

describe('useAdminAccess', () => {
  it('requires an explicit choice and preserves the selected assignment and permissions', async () => {
    const user = { id: 3, userId: 3, email: 'rep@example.test', roles: ['TEAM_REP'] }
    const keep = { teamId: 2, teamName: 'Заря', canEditApplication: false }
    let teamScopes = [{ teamId: 1, teamName: 'Волга' }, keep]
    const request = vi.fn(async (path, options) => {
      if (path.includes('/users?')) return { content: [user] }
      if (options.method === 'DELETE') teamScopes = [keep]
      return { ...user, teamScopes }
    })
    const access = createAccess(request)
    await access.loadRepresentativeUsers()
    access.repSelectedEmail.value = user.email
    access.findRepresentative()
    await vi.waitFor(() => expect(access.repHasMultipleTeamScopes.value).toBe(true))
    expect(access.repSelectedTeamId.value).toBe('')
    access.repSelectedTeamId.value = '2'
    await access.saveRepresentativeTeam()
    expect(access.repCurrentTeamScope.value).toEqual(keep)
    expect(request.mock.calls.filter(([, options]) => options.method !== 'GET'))
      .toEqual([['/api/admin/access/users/3/team-scopes/1', { method: 'DELETE' }]])
  })

  it('requires a user query before role search', () => {
    const request = vi.fn()
    const { errorMessage, findUserForRoles } = createAccess(request)

    findUserForRoles()

    expect(request).not.toHaveBeenCalled()
    expect(errorMessage.value).toBe('Введите email или выберите пользователя.')
  })

  it('opening selected users preserves the list for another selection', async () => {
    const users = [{ id: 1, userId: 1, email: 'one@test.ru', roles: ['TEAM_REP'] }, { id: 2, userId: 2, email: 'two@test.ru', roles: ['TEAM_REP'] }]
    const request = vi.fn(async path => path.includes('/users?') ? { content: users } : { ...users.find(user => path.endsWith('/' + user.id)), teamScopes: [] })
    const access = createAccess(request)
    await access.loadRoleUsers()
    access.rolesSelectedEmail.value = 'one@test.ru'
    access.findUserForRoles()
    access.rolesSelectedEmail.value = 'two@test.ru'
    access.findUserForRoles()
    expect(access.filteredUsersForSelect.value).toHaveLength(2)
    expect(access.rolesFoundUser.value.email).toBe('two@test.ru')
    expect(request.mock.calls.filter(([path]) => path.includes('/users?'))).toHaveLength(1)
    await access.loadRepresentativeUsers()
    access.repSelectedEmail.value = 'one@test.ru'
    access.findRepresentative()
    await vi.waitFor(() => expect(access.repFoundUser.value?.email).toBe('one@test.ru'))
    access.repSelectedEmail.value = 'two@test.ru'
    access.findRepresentative()
    await vi.waitFor(() => expect(access.repFoundUser.value?.email).toBe('two@test.ru'))
    expect(access.filteredRepresentativeUsersForSelect.value).toHaveLength(2)
    expect(request.mock.calls.filter(([path]) => path.includes('/users?'))).toHaveLength(2)
  })

  it('rejects assigning an existing role', async () => {
    const request = vi.fn().mockResolvedValue({
      content: [{ id: 1, email: 'admin@test.ru', roles: ['USER'] }],
    })
    const {
      assignRoleCode,
      assignRoleToFound,
      errorMessage,
      findUserForRoles,
      rolesFoundUser,
      rolesSearch,
    } = createAccess(request)
    rolesSearch.value = 'admin@test.ru'
    findUserForRoles()
    await vi.waitFor(() => expect(rolesFoundUser.value?.email).toBe('admin@test.ru'))
    assignRoleCode.value = 'USER'

    await assignRoleToFound()

    expect(request).toHaveBeenCalledTimes(1)
    expect(errorMessage.value).toBe('Такая роль уже назначена.')
  })

  it('keeps the reset delivery confirmation without a raw link', async () => {
    const result = { email: 'user@test.ru', expiresAt: '2026-12-28T12:00:00Z' }
    const access = createAccess(vi.fn().mockResolvedValueOnce({ content: [{ id: 7, email: result.email }] })
      .mockResolvedValueOnce(result).mockResolvedValueOnce({ userId: 7, email: result.email }))
    access.rolesSearch.value = result.email
    await access.findUserForRoles()
    await vi.waitFor(() => expect(access.rolesFoundUser.value?.id).toBe(7))
    await access.resetPasswordForFoundUser()
    expect(access.passwordResetResult.value).toEqual(result)
  })
})
