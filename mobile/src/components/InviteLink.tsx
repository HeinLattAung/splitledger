import type { InviteCreated } from '@web/api/types'
import { formatDayMonth } from '@web/lib/dates'
import * as Clipboard from 'expo-clipboard'
import { useState } from 'react'
import { Share, View } from 'react-native'
import { ApiError, WEB_URL, api } from '@/api'
import { useTheme } from '@/theme'
import { useToast } from '@/toast'
import { Button } from './Button'
import { Choice } from './Choice'
import { Icon, icons } from './Icon'
import { Notice } from './Notice'
import { Text } from './Text'

const DAYS = [1, 7, 30] as const

/**
 * Make an invite link for a group, then share it, copy it or stop it. The link opens the website,
 * so it works for anyone, with or without the app; signing up there leads straight into the group.
 */
export function InviteLink({ groupId, groupName }: { groupId: string; groupName: string }) {
  const theme = useTheme()
  const showToast = useToast()
  const [days, setDays] = useState<(typeof DAYS)[number]>(7)
  const [invite, setInvite] = useState<InviteCreated | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const link = invite ? WEB_URL + invite.joinPath : ''

  async function create() {
    setBusy(true)
    setError('')
    try {
      setInvite(await api.createInvite(groupId, days))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not make a link. Try again.')
    } finally {
      setBusy(false)
    }
  }

  async function stop() {
    if (!invite) return
    setBusy(true)
    try {
      await api.revokeInvite(groupId, invite.id)
      setInvite(null)
      showToast({ message: 'That link no longer works.' })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not stop the link. Try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <View style={{ backgroundColor: theme.sunSoft, borderRadius: 20, padding: 16, gap: 12 }}>
      <View style={{ flexDirection: 'row', gap: 12, alignItems: 'center' }}>
        <View
          style={{
            width: 44,
            height: 44,
            borderRadius: 15,
            backgroundColor: theme.tiles.pink,
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Icon path={icons.link} size={22} strokeWidth={1.9} color={theme.text} />
        </View>
        <Text style={{ flex: 1, fontSize: 14, lineHeight: 20 }}>
          Anyone with the link and a SplitLedger account can join {groupName} and see its expenses.
        </Text>
      </View>

      {!invite ? (
        <>
          <View style={{ gap: 6 }}>
            <Text weight="medium" style={{ fontSize: 14 }}>
              Link works for
            </Text>
            <View style={{ flexDirection: 'row', gap: 8 }} accessibilityRole="radiogroup">
              {DAYS.map((d) => (
                <Choice
                  key={d}
                  label={`${d} ${d === 1 ? 'day' : 'days'}`}
                  selected={days === d}
                  onPress={() => setDays(d)}
                  style={{ flex: 1 }}
                />
              ))}
            </View>
          </View>
          <Button title="Make an invite link" busy={busy} onPress={create} />
        </>
      ) : (
        <>
          <View style={{ backgroundColor: theme.surface, borderRadius: 14, padding: 12 }}>
            <Text selectable style={{ fontSize: 14 }}>
              {link}
            </Text>
          </View>
          <Text style={{ fontSize: 13, color: theme.textMuted }}>
            Works until {formatDayMonth(invite.expiresAt.slice(0, 10))}.
          </Text>
          <View style={{ flexDirection: 'row', gap: 10 }}>
            <Button
              title="Share"
              style={{ flex: 1 }}
              onPress={() => Share.share({ message: `Join ${groupName} on SplitLedger: ${link}` }).catch(() => {})}
            />
            <Button
              variant="outline"
              title="Copy"
              style={{ flex: 1 }}
              onPress={async () => {
                await Clipboard.setStringAsync(link)
                showToast({ message: 'Link copied.' })
              }}
            />
          </View>
          <Button
            variant="link"
            title="Stop this link"
            busy={busy}
            onPress={stop}
            style={{ alignSelf: 'center', minHeight: 32 }}
          />
        </>
      )}
      {error ? <Notice tone="warn">{error}</Notice> : null}
    </View>
  )
}
