import { http } from '@/lib/axios'
import { normalizeUserPage, type CompanyUser } from '@/modules/users/model/user'
import {
  normalizeGroupPage,
  normalizeMemberPage,
  type Group,
  type GroupFilter,
  type GroupMember,
  type GroupMemberFilter,
  type GroupMemberPage,
  type GroupPage,
  type GroupSaveInput,
  type GroupUpdateInput,
} from '@/modules/groups/model/group'

export class GroupApiError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, message: string, code?: string) {
    super(message)
    this.name = 'GroupApiError'
    this.status = status
    this.code = code
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; code?: string }
}

function toError(error: unknown): GroupApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new GroupApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed', response?.data?.code)
}

function cleanParams<T extends object>(params: T): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

export class GroupService {
  private readonly endpoint = '/internal/groups'

  async filter(params: GroupFilter): Promise<GroupPage> {
    try {
      const { data } = await http.get<GroupPage>(`${this.endpoint}/filter`, { params: cleanParams(params) })
      return normalizeGroupPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async findById(id: string): Promise<Group> {
    try {
      const { data } = await http.get<Group>(`${this.endpoint}/${id}`)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async create(input: GroupSaveInput): Promise<Group> {
    try {
      const { data } = await http.post<Group>(this.endpoint, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async update(id: string, input: GroupUpdateInput): Promise<Group> {
    try {
      const { data } = await http.put<Group>(`${this.endpoint}/${id}`, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async patchStatus(id: string, status: 'ACTIVE' | 'BLOCKED'): Promise<Group> {
    try {
      const { data } = await http.patch<Group>(`${this.endpoint}/${id}/status`, { status })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async block(id: string): Promise<Group> {
    return this.patchStatus(id, 'BLOCKED')
  }

  async unblock(id: string): Promise<Group> {
    return this.patchStatus(id, 'ACTIVE')
  }

  async remove(id: string, force = false): Promise<void> {
    try {
      await http.delete(`${this.endpoint}/${id}`, { params: { force } })
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async listMembers(id: string, params: GroupMemberFilter = {}): Promise<GroupMemberPage> {
    try {
      const { data } = await http.get<GroupMemberPage>(`${this.endpoint}/${id}/members`, {
        params: cleanParams({ page: params.page ?? 0, size: params.size ?? 20 }),
      })
      return normalizeMemberPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async addMember(id: string, companyUserId: string): Promise<GroupMember> {
    try {
      const { data } = await http.post<GroupMember>(`${this.endpoint}/${id}/members`, { companyUserId })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async removeMember(id: string, companyUserId: string): Promise<void> {
    try {
      await http.delete(`${this.endpoint}/${id}/members/${companyUserId}`)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async searchCandidates(query: string): Promise<CompanyUser[]> {
    try {
      const { data } = await http.get(`/internal/company-users/filter`, {
        params: { search: query, status: 'ACTIVE', page: 0, size: 20 },
      })
      return normalizeUserPage(data).content
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async groupsByUser(companyUserId: string, params: GroupFilter = {}): Promise<GroupPage> {
    try {
      const { data } = await http.get<GroupPage>(`/internal/company-users/${companyUserId}/groups`, {
        params: cleanParams({ page: params.page ?? 0, size: params.size ?? 20 }),
      })
      return normalizeGroupPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }
}
