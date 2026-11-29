import type { InvitePreview } from '@web/api/types'
import { formatDayMonth } from '@web/lib/dates'
import { router, useLocalSearchParams } from 'expo-router'
import { useEffect, useState } from 'react'
import { View } from 'react-native'
import { ApiError, api } from '@/api'
import { Button } from '@/components/Button'
import { ModalHeader } from '@/components/ModalHeader'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

/** Who invited you to which group, and a button to join it. Also opened by splitledger://join/<code>. */
export default function JoinScreen() {
  const { code } = useLocalSearchParams<{ code: string }>()
  const theme = useTheme()
  const [preview, setPreview] = useState<InvitePreview | null>(null)
  const [error, setError] = useState('')
  const [joining, setJoining] = useState(false)

  useEffect(() => {
    api
      .previewInvite(code)
      .then((p) => {
        if (p.alreadyMember) router.replace({ pathname: '/groups/[id]', params: { id: p.groupId } })
        else setPreview(p)
      })
      .catch((e) =>
        setError(
          e instanceof ApiError && e.status === 404
            ? "That link doesn't work. It may have expired or been stopped; ask whoever sent it for a new one."
            : e instanceof ApiError
              ? e.message
              : 'Could not open the invite.',
        ),
      )
  }, [code])

  async function join() {
    setJoining(true)
    try {
      const accepted = await api.acceptInvite(code)
      router.replace({ pathname: '/groups/[id]', params: { id: accepted.groupId } })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not join. Try again.')
      setJoining(false)
    }
  }

  return (
    <View style={{ flex: 1, backgroundColor: theme.surface }}>
      <ModalHeader title="Invite" />
      <View style={{ paddingHorizontal: 20, gap: 14 }}>
        {error ? (
          <Notice tone="warn">{error}</Notice>
        ) : !preview ? (
          <View style={{ height: 120, borderRadius: 20, backgroundColor: theme.surfaceSunken }} />
        ) : (
          <>
            <View style={{ backgroundColor: theme.hero, borderRadius: 24, padding: 20, gap: 6 }}>
              <Text style={{ fontSize: 17, color: theme.onHero }}>{preview.invitedBy} invited you to</Text>
              <Text weight="bold" style={{ fontSize: 28, color: theme.onHero }} accessibilityRole="header">
                {preview.groupName}
              </Text>
              <Text style={{ fontSize: 15, color: theme.onHero }}>
                {preview.memberCount} {preview.memberCount === 1 ? 'person' : 'people'} · link works until{' '}
                {formatDayMonth(preview.expiresAt.slice(0, 10))}
              </Text>
            </View>
            <Text style={{ color: theme.textMuted, fontSize: 15, lineHeight: 21 }}>
              Joining lets you see the group's expenses and balances, and add your own.
            </Text>
            <Button block title={`Join ${preview.groupName}`} busy={joining} onPress={join} />
          </>
        )}
      </View>
    </View>
  )
}
