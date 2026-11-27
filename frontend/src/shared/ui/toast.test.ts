import { afterEach, describe, expect, it, vi } from 'vitest'
import { renderHook, act } from '@testing-library/react'
import { dismissToast, showToast, useToasts } from './toast'

describe('toasts', () => {
  afterEach(() => vi.useRealTimers())

  it('keeps at most three and removes each after its time', () => {
    vi.useFakeTimers()
    const { result } = renderHook(() => useToasts())
    act(() => ['a', 'b', 'c', 'd'].forEach((t) => showToast(t)))
    expect(result.current.map((t) => t.text)).toEqual(['b', 'c', 'd'])
    act(() => vi.advanceTimersByTime(4000))
    expect(result.current).toEqual([])
  })

  it('can be dismissed by hand', () => {
    const { result } = renderHook(() => useToasts())
    act(() => showToast('Saved'))
    act(() => dismissToast(result.current[0].id))
    expect(result.current).toEqual([])
  })
})
