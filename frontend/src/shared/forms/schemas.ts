import { z } from 'zod'
import { msg } from './messages'

/** Те же ограничения, что на сервере (API.md §5, BR-123, SECURITY §2.2); сервер проверяет снова. */
export const LOGIN_PATTERN = /^[A-Za-z0-9._-]{3,40}$/
export const PASSWORD_MIN = 8
export const PASSWORD_MAX = 128

/** Длина в символах Unicode (кодовых точках), как в PasswordPolicy на сервере. */
export function codePointLength(value: string): number {
  return Array.from(value).length
}

export const loginSchema = z.string().trim().min(1, msg.required).regex(LOGIN_PATTERN, msg.login)

export const passwordSchema = z
  .string()
  .min(1, msg.required)
  .refine((value) => codePointLength(value) >= PASSWORD_MIN && codePointLength(value) <= PASSWORD_MAX, msg.passwordLength)

export const fullNameSchema = z.string().trim().min(1, msg.required).max(100, msg.fullNameLength)
