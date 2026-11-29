import type { GroupBalances, GroupSummary } from '@web/api/types'
import { groupStatus, type GroupStatus } from '@web/lib/overview'
import { api } from './api'

export interface GroupEntry {
  group: GroupSummary
  balances: GroupBalances
  status: GroupStatus
}

/** Your groups with their balances, the same way the web app loads them (one balances call per group). */
export async function loadOverview(meId: string): Promise<GroupEntry[]> {
  const groups = await api.groups()
  const balances = await Promise.all(groups.map((g) => api.balances(g.id)))
  return groups.map((group, i) => ({ group, balances: balances[i], status: groupStatus(balances[i], meId) }))
}
