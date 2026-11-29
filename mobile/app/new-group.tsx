import type { GroupIcon } from '@web/api/types'
import { CURRENCIES } from '@web/lib/currencies'
import { GROUP_ICONS, guessIcon } from '@web/lib/groupIcons'
import { router } from 'expo-router'
import { useState } from 'react'
import { KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { Field } from '@/components/Field'
import { Icon } from '@/components/Icon'
import { ModalHeader } from '@/components/ModalHeader'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

/** Create a group. The icon follows the name ("Lisbon trip" picks Trip) until you choose one yourself. */
export default function NewGroupScreen() {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const me = useAuth().user!
  const [name, setName] = useState('')
  const [chosenIcon, setChosenIcon] = useState<GroupIcon | null>(null)
  const [currency, setCurrency] = useState(me.defaultCurrency)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const icon: GroupIcon = chosenIcon ?? guessIcon(name) ?? 'friends'

  async function create() {
    setBusy(true)
    setError('')
    try {
      const group = await api.createGroup({ name: name.trim(), currency, icon })
      router.replace({ pathname: '/groups/[id]', params: { id: group.id } })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not create the group. Try again.')
      setBusy(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ModalHeader title="New group" subtitle="For a trip, a shared flat, a team…" />
      <ScrollView
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingHorizontal: 20, paddingBottom: 24, gap: 16 }}
      >
        <Field label="Group name" value={name} onChangeText={setName} placeholder="Lisbon trip" maxLength={100} />

        <View style={{ gap: 6 }}>
          <Text weight="medium" style={{ fontSize: 14 }}>
            Icon
          </Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
            {GROUP_ICONS.map((i) => (
              <Choice
                key={i.id}
                selected={icon === i.id}
                onPress={() => setChosenIcon(i.id)}
                accessibilityLabel={i.label}
                style={{ width: '23%', paddingVertical: 10, paddingHorizontal: 4, gap: 4 }}
              >
                <Icon path={i.path} size={24} strokeWidth={1.8} color={theme.text} />
                <Text weight={icon === i.id ? 'semibold' : 'medium'} style={{ fontSize: 13 }}>
                  {i.label}
                </Text>
              </Choice>
            ))}
          </View>
        </View>

        <View style={{ gap: 6 }}>
          <Text weight="medium" style={{ fontSize: 14 }}>
            Currency
          </Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
            {CURRENCIES.map((c) => (
              <Choice
                key={c.code}
                label={c.code}
                accessibilityLabel={c.name}
                selected={currency === c.code}
                onPress={() => setCurrency(c.code)}
              />
            ))}
          </View>
        </View>

        {error ? <Notice tone="warn">{error}</Notice> : null}
      </ScrollView>
      <View
        style={{
          paddingHorizontal: 20,
          paddingTop: 10,
          paddingBottom: insets.bottom + 12,
          borderTopWidth: 1,
          borderTopColor: theme.line,
        }}
      >
        <Button block title="Create group" onPress={create} busy={busy} disabled={!name.trim()} />
      </View>
    </KeyboardAvoidingView>
  )
}
