// The same splitting rules the backend applies (SplitCalculator), so the form can show
// exactly what will be saved before it is sent.

/**
 * Splits totalCents into equal shares. Each share is rounded down to the cent; leftover
 * cents go one each to participants in order, starting with the payer if they take part.
 * Returns userId -> cents, and always sums to exactly totalCents.
 */
export function equalSplit(totalCents: number, participantIds: string[], payerId: string): Map<string, number> {
  const ordered = participantIds.includes(payerId)
    ? [payerId, ...participantIds.filter((id) => id !== payerId)]
    : [...participantIds]
  const shares = new Map<string, number>()
  if (ordered.length === 0) return shares
  const base = Math.floor(totalCents / ordered.length)
  const leftover = totalCents - base * ordered.length
  ordered.forEach((id, index) => shares.set(id, base + (index < leftover ? 1 : 0)))
  return shares
}

/**
 * Guesses how a stored expense was split, since the API stores only the resulting amounts:
 * EQUAL if the shares are exactly what equalSplit would produce for those people, else EXACT.
 */
export function inferSplitType(totalCents: number, shares: Map<string, number>, payerId: string): 'EQUAL' | 'EXACT' {
  const ids = [...shares.keys()]
  const expected = equalSplit(totalCents, ids, payerId)
  for (const [id, cents] of shares) {
    if (expected.get(id) !== cents) return 'EXACT'
  }
  return 'EQUAL'
}
