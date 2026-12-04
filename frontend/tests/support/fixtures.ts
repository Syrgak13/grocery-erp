import type { LoginResponse, Me, StaffList, StaffView } from '@/shared/api/types'

export const API = `${window.location.origin}/api/v1`

export function me(overrides: Partial<Me> = {}): Me {
  return {
    id: 1,
    login: 'owner',
    fullName: 'Айгуль Токтосунова',
    role: 'OWNER',
    permissions: [],
    mustChangePassword: false,
    store: { id: 10, name: 'Магазин «Береке»', currency: 'KGS', timeZone: 'Asia/Bishkek' },
    businessDate: '2026-12-02',
    ...overrides,
  }
}

export function session(user: Me = me(), token = 'access-1'): LoginResponse {
  return { accessToken: token, expiresIn: 900, user }
}

export function staffMember(overrides: Partial<StaffView> = {}): StaffView {
  return {
    id: 2,
    fullName: 'Бакыт Асанов',
    login: 'bakyt',
    role: 'STAFF',
    active: true,
    permissions: [],
    lastLoginAt: '2026-11-26T02:15:00Z',
    mustChangePassword: false,
    createdAt: '2026-11-20T04:00:00Z',
    ...overrides,
  }
}

export function staffList(items: StaffView[], activeLimit = 10): StaffList {
  return { items, activeCount: items.filter((item) => item.active).length, activeLimit }
}

export function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return { type: `/problems/${code.toLowerCase()}`, title: code, status, code, requestId: 'req-1', ...extra }
}
