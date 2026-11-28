import type { GroupBalances, GroupIcon, GroupSummary, SuggestedTransfer } from '../api/types'
import { iconPath } from './groupIcons'
import { formatMoney, toCents } from './money'

/** What one group means for the signed-in user. */
export interface GroupStatus {
  netCents: number
  /** e.g. "Thura owes you €56.66", "You owe Sam €12.40", "Everyone is settled up". */
  sentence: string
  tone: 'owed' | 'owe' | 'even'
}

export function groupStatus(balances: GroupBalances, meId: string): GroupStatus {
  const me = balances.balances.find((b) => b.userId === meId)
  const netCents = me ? toCents(me.netBalance) : 0
  const currency = balances.currency
  const toMe = balances.suggestedTransfers.filter((t) => t.toUserId === meId)
  const fromMe = balances.suggestedTransfers.filter((t) => t.fromUserId === meId)

  if (netCents > 0) {
    const who = toMe.length === 1 ? toMe[0].fromName : `${toMe.length} people`
    const verb = toMe.length === 1 ? 'owes' : 'owe'
    return { netCents, tone: 'owed', sentence: `${who} ${verb} you ${formatMoney(netCents / 100, currency)}` }
  }
  if (netCents < 0) {
    const whom = fromMe.length === 1 ? fromMe[0].toName : `${fromMe.length} people`
    return { netCents, tone: 'owe', sentence: `You owe ${whom} ${formatMoney(-netCents / 100, currency)}` }
  }
  const allEven = balances.balances.every((b) => toCents(b.netBalance) === 0)
  return { netCents: 0, tone: 'even', sentence: allEven ? 'Everyone is settled up' : "You're settled up" }
}

/** Sums of what you're owed and what you owe, per currency (in cents). */
export function totals(statuses: { currency: string; status: GroupStatus }[]) {
  const owed = new Map<string, number>()
  const owe = new Map<string, number>()
  for (const { currency, status } of statuses) {
    if (status.netCents > 0) owed.set(currency, (owed.get(currency) ?? 0) + status.netCents)
    if (status.netCents < 0) owe.set(currency, (owe.get(currency) ?? 0) - status.netCents)
  }
  return { owed, owe }
}

/** A payment the signed-in user is part of, with the group it belongs to. */
export interface MyTransfer extends SuggestedTransfer {
  group: GroupSummary
  direction: 'incoming' | 'outgoing'
}

export function myTransfers(group: GroupSummary, balances: GroupBalances, meId: string): MyTransfer[] {
  return balances.suggestedTransfers
    .filter((t) => t.toUserId === meId || t.fromUserId === meId)
    .map((t) => ({ ...t, group, direction: t.toUserId === meId ? 'incoming' : 'outgoing' }))
}

/** Everything between the signed-in user and one other person in one currency, across all groups. */
export interface PersonBalance {
  key: string
  userId: string
  name: string
  currency: string
  /** Positive: they owe you. Negative: you owe them. */
  netCents: number
  transfers: MyTransfer[]
}

/** Combines payments per person (and currency), biggest first, so someone in two groups shows once. */
export function byPerson(transfers: MyTransfer[]): PersonBalance[] {
  const people = new Map<string, PersonBalance>()
  for (const t of transfers) {
    const incoming = t.direction === 'incoming'
    const userId = incoming ? t.fromUserId : t.toUserId
    const currency = t.group.currency
    const key = `${userId}:${currency}`
    const person = people.get(key) ?? {
      key,
      userId,
      name: incoming ? t.fromName : t.toName,
      currency,
      netCents: 0,
      transfers: [],
    }
    person.netCents += incoming ? toCents(t.amount) : -toCents(t.amount)
    person.transfers.push(t)
    people.set(key, person)
  }
  return [...people.values()].sort((a, b) => Math.abs(b.netCents) - Math.abs(a.netCents))
}

/** Stable tile color for anything with an id (a group, an expense). */
const TILES = ['var(--tile-pink)', 'var(--tile-mint)', 'var(--tile-blue)', 'var(--tile-sun)', 'var(--tile-violet)']

function hash(text: string): number {
  let h = 0
  for (let i = 0; i < text.length; i++) h = (h * 31 + text.charCodeAt(i)) | 0
  return Math.abs(h)
}

export function tileColor(id: string): string {
  return TILES[hash(id) % TILES.length]
}

/** A group's tile color and icon. The icon is the group's own choice, or a guess from its name. */
export function groupLook(group: { id: string; name: string; icon?: GroupIcon | null }) {
  return { tile: tileColor(group.id), icon: iconPath(group.name, group.icon) }
}

const AVATARS = ['var(--tile-pink)', 'var(--tile-blue)', 'var(--tile-mint)', 'var(--tile-violet)', 'var(--tile-sun)']

export function avatarColor(userId: string): string {
  return AVATARS[hash(userId) % AVATARS.length]
}

export function initial(name: string): string {
  return (name.trim()[0] ?? '?').toUpperCase()
}
