import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useAuth } from './auth'
import { requestJson } from '../api/http'

vi.mock('../api/http', () => ({ requestJson: vi.fn(), requestRaw: vi.fn() }))
const auth = useAuth()
beforeEach(() => {
  vi.stubGlobal('localStorage', { setItem: vi.fn(), removeItem: vi.fn(), getItem: () => '1' })
  auth.token.value = 'current'
  auth.user.value = { id: 1 }
})
afterEach(() => { vi.unstubAllGlobals(); vi.clearAllMocks() })

it.each([429, 500, 503, undefined])('keeps the session after a transient refresh failure %s', async status => {
  requestJson.mockRejectedValueOnce(Object.assign(new Error('offline'), { status }))
  await expect(auth.refreshSession()).rejects.toThrow('offline')
  expect(auth.token.value).toBe('current')
  expect(auth.user.value.id).toBe(1)
  expect(localStorage.removeItem).not.toHaveBeenCalled()
})
it('clears an expired session on 401 without a second logout request', async () => {
  requestJson.mockRejectedValueOnce(Object.assign(new Error('expired'), { status: 401 }))
  await expect(auth.refreshSession()).rejects.toThrow('expired')
  expect(auth.user.value).toBeNull()
  expect(localStorage.removeItem).toHaveBeenCalled()
  expect(requestJson).toHaveBeenCalledTimes(1)
})
it('queues cookie rotation across two independent tabs', async () => {
  let queue = Promise.resolve()
  const request = vi.fn((key, fn) => { queue = queue.then(fn); return queue })
  vi.stubGlobal('navigator', { locks: { request } })
  vi.resetModules()
  const other = (await import('./auth')).useAuth()
  let active = 0
  let peak = 0
  requestJson.mockImplementation(async () => {
    peak = Math.max(peak, ++active)
    await Promise.resolve()
    active--
    return { token: 'renewed', userId: 1 }
  })
  await Promise.all([auth.refreshSession(), other.refreshSession(), auth.refreshSession()])
  expect(request).toHaveBeenCalledTimes(2)
  expect(request.mock.calls[0][0]).toEqual(request.mock.calls[1][0])
  expect(peak).toBe(1)
  expect(other.token.value).toBe('renewed')
})
