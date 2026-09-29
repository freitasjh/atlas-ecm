import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import { GroupService, GroupApiError } from '@/modules/groups/service/groupService'

const group = {
  id: 'g1',
  name: 'Financeiro',
  description: 'Time financeiro',
  code: 'FINANCEIRO',
  status: 'ACTIVE',
  type: 'CUSTOM',
  memberCount: 2,
  createdBy: 'u1',
  createdAt: '2026-09-09T10:00:00',
  updatedAt: '2026-09-09T10:00:00',
}

describe('GroupService', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  it('filters groups via /internal/groups/filter with cleaned params', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [group], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const page = await new GroupService().filter({ q: 'fin', status: 'ACTIVE', type: 'CUSTOM', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/groups/filter', {
      params: { q: 'fin', status: 'ACTIVE', type: 'CUSTOM', page: 0, size: 20 },
    })
    expect(page.content).toHaveLength(1)
    expect(page.content[0]?.code).toBe('FINANCEIRO')
  })

  it('drops empty filter values before sending', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 },
    } as never)
    await new GroupService().filter({ q: '', status: '', type: '', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/groups/filter', { params: { page: 0, size: 20 } })
  })

  it('normalizes partial page payloads without NaN', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [group] } } as never)
    const page = await new GroupService().filter({ page: 0, size: 20 })
    expect(Number.isFinite(page.number)).toBe(true)
    expect(Number.isFinite(page.totalPages)).toBe(true)
    expect(page.totalElements).toBe(1)
  })

  it('creates and updates groups via group endpoints', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: group } as never)
    const created = await new GroupService().create({ name: 'Financeiro', description: 'Time', code: 'FINANCEIRO' })
    expect(post).toHaveBeenCalledWith('/internal/groups', { name: 'Financeiro', description: 'Time', code: 'FINANCEIRO' })
    expect(created.id).toBe('g1')
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...group, name: 'Financeiro Q1' } } as never)
    const updated = await new GroupService().update('g1', { name: 'Financeiro Q1' })
    expect(put).toHaveBeenCalledWith('/internal/groups/g1', { name: 'Financeiro Q1' })
    expect(updated.name).toBe('Financeiro Q1')
  })

  it('blocks and unblocks via PATCH status', async () => {
    const patch = vi.spyOn(http, 'patch')
      .mockResolvedValueOnce({ data: { ...group, status: 'BLOCKED' } } as never)
      .mockResolvedValueOnce({ data: { ...group, status: 'ACTIVE' } } as never)
    const blocked = await new GroupService().block('g1')
    expect(patch).toHaveBeenCalledWith('/internal/groups/g1/status', { status: 'BLOCKED' })
    expect(blocked.status).toBe('BLOCKED')
    const unblocked = await new GroupService().unblock('g1')
    expect(patch).toHaveBeenCalledWith('/internal/groups/g1/status', { status: 'ACTIVE' })
    expect(unblocked.status).toBe('ACTIVE')
  })

  it('removes with force flag as query param', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    await new GroupService().remove('g1', true)
    expect(del).toHaveBeenCalledWith('/internal/groups/g1', { params: { force: true } })
    await new GroupService().remove('g1')
    expect(del).toHaveBeenCalledWith('/internal/groups/g1', { params: { force: false } })
  })

  it('manages members: list, add, remove', async () => {
    const member = { companyUserId: 'cu1', userName: 'Ana', userEmail: 'ana@example.com', membershipStatus: 'ACTIVE', addedBy: 'u1', addedAt: '2026-09-09T10:00:00' }
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [member], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const members = await new GroupService().listMembers('g1', { page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/groups/g1/members', { params: { page: 0, size: 20 } })
    expect(members.content).toHaveLength(1)
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: member } as never)
    await new GroupService().addMember('g1', 'cu1')
    expect(post).toHaveBeenCalledWith('/internal/groups/g1/members', { companyUserId: 'cu1' })
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    await new GroupService().removeMember('g1', 'cu1')
    expect(del).toHaveBeenCalledWith('/internal/groups/g1/members/cu1')
  })

  it('lists groups by user via company-users endpoint', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [group], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const page = await new GroupService().groupsByUser('cu1', { page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/company-users/cu1/groups', { params: { page: 0, size: 20 } })
    expect(page.content).toHaveLength(1)
  })

  it('searches member candidates via company-users filter with ACTIVE status', async () => {
    const candidate = { id: 'cu1', companyId: 'c1', userId: 'u1', status: 'ACTIVE', mustChangePassword: false, name: 'Ana', email: 'ana@example.com' }
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [candidate], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const result = await new GroupService().searchCandidates('ana')
    expect(get).toHaveBeenCalledWith('/internal/company-users/filter', {
      params: { search: 'ana', status: 'ACTIVE', page: 0, size: 20 },
    })
    expect(result).toHaveLength(1)
    expect(result[0]?.id).toBe('cu1')
  })

  it('maps error payloads to GroupApiError with code', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'Exists', code: 'GROUP_CODE_EXISTS' } } })
    const err = await new GroupService().create({ name: 'Xy', code: 'X' }).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(GroupApiError)
    expect((err as GroupApiError).status).toBe(409)
    expect((err as GroupApiError).code).toBe('GROUP_CODE_EXISTS')
  })
})
