import type { GroupIcon } from '../api/types'

/** The icons a group can have, in the order the picker shows them. Path data is on a 24x24 grid. */
export const GROUP_ICONS: { id: GroupIcon; label: string; path: string }[] = [
  { id: 'trip', label: 'Trip', path: 'M2 16l20-8-6 12-3-5-5-1zM13 15l-2 4' },
  { id: 'home', label: 'Home', path: 'M3 11l9-7 9 7M5 9.5V20h14V9.5M10 20v-6h4v6' },
  { id: 'food', label: 'Food', path: 'M6 3v6a3 3 0 006 0V3M9 3v18M18 21V3c-2.5 1-4 4-4 9h4' },
  {
    id: 'sport',
    label: 'Sport',
    path: 'M12 3a9 9 0 100 18 9 9 0 000-18zM12 7l4 3-1.5 4.5h-5L8 10zM12 3v4M16 10l4.5-1.5M14.5 14.5L17 19M9.5 14.5L7 19M8 10L3.5 8.5',
  },
  {
    id: 'friends',
    label: 'Friends',
    path: 'M17 20v-1a4 4 0 00-4-4H7a4 4 0 00-4 4v1M10 11a4 4 0 100-8 4 4 0 000 8zM21 20v-1a4 4 0 00-3-3.9M16 3.1a4 4 0 010 7.8',
  },
  {
    id: 'event',
    label: 'Event',
    path: 'M4 11h16v10H4zM3 7h18v4H3zM12 7v14M12 7C10.5 4 7 4 7 5.5S9.5 7 12 7zm0 0c1.5-3 5-3 5-1.5S14.5 7 12 7z',
  },
  { id: 'work', label: 'Work', path: 'M3 7h18v13H3zM8 7V5a2 2 0 012-2h4a2 2 0 012 2v2M3 13h18' },
  { id: 'other', label: 'Other', path: 'M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6' },
]

const KEYWORDS: [GroupIcon, RegExp][] = [
  ['trip', /\b(trip|travel|holiday|vacation|flight|tour|weekend away|camping|beach|road ?trip|getaway)/i],
  ['home', /\b(flat|house|home|rent|apartment|roommates?|housemates?|bills|dorm)/i],
  ['food', /\b(dinner|lunch|breakfast|brunch|food|restaurant|groceries|grocery|cafe|coffee|bbq|pizza)/i],
  ['sport', /\b(football|soccer|futsal|gym|tennis|badminton|basketball|running|sports?|match|golf|cycling|climbing)/i],
  ['event', /\b(birthday|wedding|party|gift|christmas|festival|concert|celebration|anniversary)/i],
  ['work', /\b(work|office|team|project|colleagues?|company)/i],
  ['friends', /\b(friends|family|crew|gang|squad|besties)/i],
]

/** Best guess at an icon from a group's name, or null when nothing in it fits. */
export function guessIcon(name: string): GroupIcon | null {
  return KEYWORDS.find(([, re]) => re.test(name))?.[0] ?? null
}

/** The icon to draw: the one the group chose, else a guess from its name, else a neutral one. */
export function iconPath(name: string, icon?: GroupIcon | null): string {
  const id = icon ?? guessIcon(name) ?? 'friends'
  return (GROUP_ICONS.find((i) => i.id === id) ?? GROUP_ICONS[4]).path
}
