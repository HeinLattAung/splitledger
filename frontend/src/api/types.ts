// Shapes returned by the SplitLedger API (see the backend's dto packages).

export interface User {
  id: string
  email: string
  fullName: string
  defaultCurrency: string
}

export interface AuthResponse {
  token: string
  tokenType: string
  expiresIn: number
  user: User
}

export type GroupRole = 'OWNER' | 'MEMBER'

export type GroupIcon = 'trip' | 'home' | 'food' | 'sport' | 'friends' | 'event' | 'work' | 'other'

export interface GroupSummary {
  id: string
  name: string
  description: string | null
  currency: string
  icon: GroupIcon | null
  role: GroupRole
  createdAt: string
}

export interface Member {
  userId: string
  email: string
  fullName: string
  role: GroupRole
  joinedAt: string
}

export interface GroupDetail {
  id: string
  name: string
  description: string | null
  currency: string
  icon: GroupIcon | null
  createdBy: string
  createdAt: string
  version: number
  members: Member[]
}

export interface Party {
  userId: string
  fullName: string
}

export interface Share {
  userId: string
  fullName: string
  amount: number
}

export interface Expense {
  id: string
  groupId: string
  description: string
  totalAmount: number
  currency: string
  expenseDate: string
  paidBy: Party
  createdBy: string
  createdAt: string
  version: number
  splits: Share[]
}

export type SplitType = 'EQUAL' | 'EXACT'

export interface ExpenseInput {
  description: string
  totalAmount: number
  expenseDate: string
  paidByUserId: string
  splitType: SplitType
  participantUserIds?: string[]
  splits?: { userId: string; amount: number }[]
}

export interface MemberBalance {
  userId: string
  fullName: string
  netBalance: number
}

export interface SuggestedTransfer {
  fromUserId: string
  fromName: string
  toUserId: string
  toName: string
  amount: number
}

export interface GroupBalances {
  groupId: string
  currency: string
  balances: MemberBalance[]
  suggestedTransfers: SuggestedTransfer[]
}

export interface Settlement {
  id: string
  groupId: string
  payer: Party
  payee: Party
  amount: number
  currency: string
  settlementDate: string
  note: string | null
  createdBy: string
  createdAt: string
}

export type ActivityType =
  | 'EXPENSE_CREATED'
  | 'EXPENSE_UPDATED'
  | 'EXPENSE_DELETED'
  | 'SETTLEMENT_RECORDED'
  | 'SETTLEMENT_DELETED'
  | 'MEMBER_JOINED'

export interface ActivityItem {
  id: string
  type: ActivityType
  actor: Party | null
  occurredAt: string
  // The event payload: an Expense, {before, after}, a Settlement or {groupId, member, via}.
  data: Record<string, unknown>
}

export interface ActivityPage {
  items: ActivityItem[]
  nextBefore: string | null
}

export interface InviteCreated {
  id: string
  groupId: string
  code: string
  joinPath: string
  expiresAt: string
}

export interface InvitePreview {
  groupId: string
  groupName: string
  memberCount: number
  invitedBy: string
  expiresAt: string
  alreadyMember: boolean
}

export interface InviteAccepted {
  groupId: string
  groupName: string
  alreadyMember: boolean
}

/** RFC 7807 problem document, as returned for every API error. */
export interface Problem {
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
}
