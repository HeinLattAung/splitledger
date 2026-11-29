import { todayIso } from '@web/lib/dates'
import { formatMoney } from '@web/lib/money'
import { ApiError, api, newIdempotencyKey } from './api'
import type { useToast } from './toast'

/** One payment to record: who paid whom, how much, in which group. */
export interface PaymentToRecord {
  groupId: string
  currency: string
  payerId: string
  payeeId: string
  amount: number
}

/**
 * Records each payment in its own group, then shows a toast whose Undo removes all of them.
 * `refresh` reloads the screen's data after recording and after undoing. Same behaviour as the web app.
 */
export async function recordPayments(
  payments: PaymentToRecord[],
  refresh: () => Promise<void>,
  showToast: ReturnType<typeof useToast>,
): Promise<void> {
  const recorded: { groupId: string; id: string }[] = []
  try {
    for (const p of payments) {
      const settlement = await api.recordSettlement(
        p.groupId,
        { payerId: p.payerId, payeeId: p.payeeId, amount: p.amount, settlementDate: todayIso() },
        newIdempotencyKey(),
      )
      recorded.push({ groupId: p.groupId, id: settlement.id })
    }
  } catch (e) {
    if (recorded.length) await refresh()
    showToast({ message: e instanceof ApiError ? e.message : 'Could not record the payment.' })
    return
  }

  await refresh()
  const single = payments.length === 1
  showToast({
    message: single
      ? `Payment recorded: ${formatMoney(payments[0].amount, payments[0].currency)}.`
      : `${payments.length} payments recorded.`,
    actionLabel: 'Undo',
    action: async () => {
      for (const r of recorded) await api.deleteSettlement(r.groupId, r.id)
      await refresh()
      showToast({ message: single ? 'Payment undone.' : 'Payments undone.' })
    },
  })
}
