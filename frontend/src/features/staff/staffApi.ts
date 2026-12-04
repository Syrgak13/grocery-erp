import { queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type { StaffList, StaffView } from '@/shared/api/types'

export const staffKeys = {
  all: ['users'] as const,
  detail: (id: number) => ['users', id] as const,
}

export const staffListQuery = queryOptions({
  queryKey: staffKeys.all,
  queryFn: () => call<StaffList>(api.GET('/api/v1/users')),
})

export function staffQuery(id: number) {
  return queryOptions({
    queryKey: staffKeys.detail(id),
    queryFn: () => call<StaffView>(api.GET('/api/v1/users/{id}', { params: { path: { id } } })),
  })
}

// Без 0/O, 1/l/I: временный пароль диктуют вслух или переписывают с экрана
const ALPHABET = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'

/** Случайный временный пароль из 12 символов (crypto.getRandomValues, без смещения по модулю). */
export function generateTemporaryPassword(length = 12): string {
  const limit = 256 - (256 % ALPHABET.length)
  const result: string[] = []
  const bytes = new Uint8Array(1)
  while (result.length < length) {
    crypto.getRandomValues(bytes)
    const byte = bytes[0] ?? 255
    if (byte < limit) {
      result.push(ALPHABET.charAt(byte % ALPHABET.length))
    }
  }
  return result.join('')
}
