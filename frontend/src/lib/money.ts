// Money helpers. Amounts arrive from the API as JSON numbers with at most 2 decimals;
// all arithmetic here is done in whole cents to avoid floating-point drift.

export function toCents(amount: number): number {
  return Math.round(amount * 100)
}

export function fromCents(cents: number): number {
  return cents / 100
}

const formatters = new Map<string, Intl.NumberFormat>()

/** "€56.66", "$12.40". Uses the absolute value; callers decide wording for owe/owed. */
export function formatMoney(amount: number, currency: string): string {
  let formatter = formatters.get(currency)
  if (!formatter) {
    // The API always works in 2 decimal places, whatever the currency's usual precision.
    formatter = new Intl.NumberFormat('en-GB', {
      style: 'currency',
      currency,
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    })
    formatters.set(currency, formatter)
  }
  return formatter.format(Math.abs(amount))
}

/**
 * Parses what someone typed into an amount field. Accepts "12", "12.5", "12.50" and
 * a comma as the decimal separator. Returns null for anything else, including more than
 * 2 decimals (the API rejects those rather than rounding).
 */
export function parseAmount(input: string): number | null {
  const normalized = input.trim().replace(',', '.')
  if (!/^\d+(\.\d{1,2})?$/.test(normalized)) return null
  return fromCents(Math.round(Number(normalized) * 100))
}

/** Totals per currency, e.g. "€56.66" or "€56.66 + $10.00" for groups in different currencies. */
export function formatTotals(totals: Map<string, number>, fallbackCurrency: string): string {
  const parts = [...totals.entries()]
    .filter(([, cents]) => cents !== 0)
    .map(([currency, cents]) => formatMoney(fromCents(cents), currency))
  return parts.length ? parts.join(' + ') : formatMoney(0, fallbackCurrency)
}
