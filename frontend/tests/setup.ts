import '@testing-library/jest-dom/vitest'
import '@/shared/i18n'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => {
  cleanup()
})

// jsdom не реализует ResizeObserver, а Radix (RadioGroup, Switch) измеряет элементы через него
if (!('ResizeObserver' in globalThis)) {
  globalThis.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  }
}
