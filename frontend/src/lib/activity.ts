import type { ActivityItem, Expense, Party, Settlement } from '../api/types'
import { formatMoney } from './money'

export interface ActivityLine {
  title: string
  detail: string
  amount: string
  /** Undone payments and deleted expenses no longer count; show them crossed out. */
  struck: boolean
}

interface MemberJoined {
  member: { userId: string; fullName: string }
  via: 'ADDED_BY_OWNER' | 'INVITE_LINK'
}

/** Turns an activity event into a plain sentence, using "You" for the signed-in user. */
export function describeActivity(item: ActivityItem, meId: string, groupName: string): ActivityLine {
  const name = (party: Party | null | undefined) =>
    !party ? 'Someone' : party.userId === meId ? 'You' : party.fullName
  const actor = name(item.actor)

  switch (item.type) {
    case 'EXPENSE_CREATED': {
      const e = item.data as unknown as Expense
      return {
        title: `${actor} added ${e.description}`,
        detail: `${groupName}, ${name(e.paidBy) === 'You' ? 'you' : name(e.paidBy)} paid`,
        amount: formatMoney(e.totalAmount, e.currency),
        struck: false,
      }
    }
    case 'EXPENSE_UPDATED': {
      const { before, after } = item.data as unknown as { before: Expense; after: Expense }
      const changedTotal = before.totalAmount !== after.totalAmount
      return {
        title: `${actor} changed ${after.description}`,
        detail: changedTotal ? `${groupName}, was ${formatMoney(before.totalAmount, before.currency)}` : groupName,
        amount: formatMoney(after.totalAmount, after.currency),
        struck: false,
      }
    }
    case 'EXPENSE_DELETED': {
      const e = item.data as unknown as Expense
      return {
        title: `${actor} deleted ${e.description}`,
        detail: `${groupName}, no longer counts`,
        amount: formatMoney(e.totalAmount, e.currency),
        struck: true,
      }
    }
    case 'SETTLEMENT_RECORDED': {
      const s = item.data as unknown as Settlement
      const payer = name(s.payer)
      return {
        title: `${payer} paid ${name(s.payee) === 'You' ? 'you' : name(s.payee)}`,
        detail: actor === payer ? groupName : `${groupName}, recorded by ${actor === 'You' ? 'you' : actor}`,
        amount: formatMoney(s.amount, s.currency),
        struck: false,
      }
    }
    case 'SETTLEMENT_DELETED': {
      const s = item.data as unknown as Settlement
      return {
        title: `${actor} undid a payment`,
        detail: `${groupName}, ${name(s.payer)} to ${name(s.payee) === 'You' ? 'you' : name(s.payee)}`,
        amount: formatMoney(s.amount, s.currency),
        struck: true,
      }
    }
    case 'MEMBER_JOINED': {
      const j = item.data as unknown as MemberJoined
      const member = j.member.userId === meId ? 'You' : j.member.fullName
      return j.via === 'INVITE_LINK'
        ? { title: `${member} joined ${groupName}`, detail: 'With an invite link', amount: '', struck: false }
        : { title: `${actor} added ${member === 'You' ? 'you' : member}`, detail: groupName, amount: '', struck: false }
    }
    default:
      return { title: `${actor} made a change`, detail: groupName, amount: '', struck: false }
  }
}
