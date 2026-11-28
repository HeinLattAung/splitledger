import { api } from '../api/client'
import type { GroupBalances, GroupSummary } from '../api/types'
import { groupStatus, type GroupStatus } from './overview'

export interface GroupEntry {
  group: GroupSummary
  balances: GroupBalances
  status: GroupStatus
}

/**
 * Your groups with their balances. The API has no cross-group summary endpoint yet,
 * so this fetches each group's balances in parallel.
 */
export async function loadOverview(meId: string): Promise<GroupEntry[]> {
  const groups = await api.groups()
  const balances = await Promise.all(groups.map((g) => api.balances(g.id)))
  return groups.map((group, i) => ({ group, balances: balances[i], status: groupStatus(balances[i], meId) }))
}
