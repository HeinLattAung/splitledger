import { describe, expect, it } from 'vitest'
import { equalSplit, inferSplitType } from './split'
import { formatMoney, parseAmount } from './money'
import { startOfWeek, toIso } from './dates'

describe('equalSplit (mirrors the backend SplitCalculator)', () => {
  it('gives the leftover cent to the payer first', () => {
    const shares = equalSplit(10000, ['alice', 'bob', 'carol'], 'bob')
    expect(Object.fromEntries(shares)).toEqual({ bob: 3334, alice: 3333, carol: 3333 })
  })

  it('hands several leftover cents out in order', () => {
    expect([...equalSplit(5, ['a', 'b', 'c'], 'z').values()]).toEqual([2, 2, 1])
  })

  it('always sums to exactly the total', () => {
    for (const total of [1, 99, 10000, 123457, 99999999]) {
      for (let n = 1; n <= 9; n++) {
        const ids = Array.from({ length: n }, (_, i) => `u${i}`)
        const sum = [...equalSplit(total, ids, 'u0').values()].reduce((a, b) => a + b, 0)
        expect(sum).toBe(total)
      }
    }
  })

  it('returns nothing for no participants', () => {
    expect(equalSplit(100, [], 'a').size).toBe(0)
  })
})

describe('inferSplitType', () => {
  it('recognises an equal split, including the payer-first cent', () => {
    expect(
      inferSplitType(
        10000,
        new Map([
          ['h', 3334],
          ['m', 3333],
          ['t', 3333],
        ]),
        'h',
      ),
    ).toBe('EQUAL')
  })

  it('recognises exact amounts', () => {
    expect(
      inferSplitType(
        6000,
        new Map([
          ['h', 1000],
          ['m', 2000],
          ['t', 3000],
        ]),
        'm',
      ),
    ).toBe('EXACT')
  })
})

describe('parseAmount', () => {
  it.each([
    ['12', 12],
    ['12.5', 12.5],
    ['12.50', 12.5],
    ['0.01', 0.01],
    [' 7,25 ', 7.25],
  ])('accepts %s', (input, expected) => {
    expect(parseAmount(input)).toBe(expected)
  })

  it.each(['', 'abc', '10.005', '-5', '1.2.3', '1e3'])('rejects %s', (input) => {
    expect(parseAmount(input)).toBeNull()
  })
})

describe('formatMoney', () => {
  it('formats with the currency symbol and two decimals', () => {
    expect(formatMoney(56.66, 'EUR')).toBe('€56.66')
    expect(formatMoney(-12.4, 'EUR')).toBe('€12.40')
    expect(formatMoney(5, 'USD')).toBe('US$5.00')
  })
})

describe('startOfWeek', () => {
  it('returns the Monday of the week', () => {
    expect(toIso(startOfWeek(new Date(2026, 10, 29)))).toBe('2026-11-23') // Sunday 29 Nov
    expect(toIso(startOfWeek(new Date(2026, 10, 23)))).toBe('2026-11-23') // Monday itself
  })
})
