import type { GroupDetail } from '@web/api/types'
import { avatarColor, initial } from '@web/lib/overview'
import { useLocalSearchParams } from 'expo-router'
import { useCallback, useEffect, useState } from 'react'
import { KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Field } from '@/components/Field'
import { InviteLink } from '@/components/InviteLink'
import { ModalHeader } from '@/components/ModalHeader'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { tileColor, useTheme } from '@/theme'
import { useToast } from '@/toast'

/** Invite people: an invite link anyone can use, or add someone who already has an account by email. */
export default function AddPersonScreen() {
  const { id } = useLocalSearchParams<{ id: string }>()
  const theme = useTheme()
  const me = useAuth().user!
  const showToast = useToast()
  const [group, setGroup] = useState<GroupDetail | null>(null)
  const [email, setEmail] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const load = useCallback(
    () =>
      api
        .group(id)
        .then(setGroup)
        .catch(() => {}),
    [id],
  )
  useEffect(() => {
    load()
  }, [load])

  async function add() {
    setBusy(true)
    setError('')
    try {
      const member = await api.addMember(id, email.trim())
      setEmail('')
      showToast({ message: `Added ${member.fullName}.` })
      await load()
    } catch (e) {
      setError(
        e instanceof ApiError
          ? e.fieldErrors.email
            ? `Email ${e.fieldErrors.email}`
            : e.message
          : 'Could not add them. Try again.',
      )
    } finally {
      setBusy(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ModalHeader title="Invite people" subtitle={group?.name} />
      <ScrollView
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingHorizontal: 20, paddingBottom: 24, gap: 14 }}
      >
        {group && <InviteLink groupId={group.id} groupName={group.name} />}

        <Text weight="bold" style={{ fontSize: 18, marginTop: 6 }} accessibilityRole="header">
          Or add someone by email
        </Text>
        <Field
          label="Their email"
          value={email}
          onChangeText={setEmail}
          placeholder="their@email.com"
          keyboardType="email-address"
          autoCapitalize="none"
          autoCorrect={false}
          onSubmitEditing={add}
        />
        <Text style={{ color: theme.textMuted, fontSize: 14, marginTop: -6 }}>
          They need a SplitLedger account already; for everyone else, share the link above.
        </Text>
        {error ? <Notice tone="warn">{error}</Notice> : null}
        <Button title="Add to group" onPress={add} busy={busy} disabled={!email.trim()} />

        {group && (
          <View style={{ marginTop: 8 }}>
            <Text weight="bold" style={{ fontSize: 18, marginBottom: 4 }} accessibilityRole="header">
              In this group
            </Text>
            {group.members.map((m) => (
              <View key={m.userId} style={{ flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 9 }}>
                <View
                  style={{
                    width: 36,
                    height: 36,
                    borderRadius: 18,
                    backgroundColor: tileColor(theme, avatarColor(m.userId)),
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <Text weight="bold" style={{ fontSize: 14 }}>
                    {initial(m.fullName)}
                  </Text>
                </View>
                <View style={{ flex: 1 }}>
                  <Text weight="medium">{m.userId === me.id ? `${m.fullName} (you)` : m.fullName}</Text>
                  <Text style={{ fontSize: 13, color: theme.textMuted }}>{m.email}</Text>
                </View>
                {m.role === 'OWNER' && <Text style={{ fontSize: 13, color: theme.textMuted }}>Owner</Text>}
              </View>
            ))}
          </View>
        )}
      </ScrollView>
    </KeyboardAvoidingView>
  )
}
