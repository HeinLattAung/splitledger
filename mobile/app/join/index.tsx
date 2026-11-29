import { router } from 'expo-router'
import { useState } from 'react'
import { KeyboardAvoidingView, Platform, View } from 'react-native'
import { Button } from '@/components/Button'
import { Field } from '@/components/Field'
import { ModalHeader } from '@/components/ModalHeader'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

/** The code from an invite link ("https://…/join/abc123", or just "abc123"). */
export function inviteCode(text: string): string | null {
  const code = text.trim().replace(/\/+$/, '').split('/').pop() ?? ''
  return /^[A-Za-z0-9_-]{8,}$/.test(code) ? code : null
}

/** Paste an invite link someone sent you to join their group. */
export default function JoinWithLinkScreen() {
  const theme = useTheme()
  const [text, setText] = useState('')
  const code = inviteCode(text)

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ModalHeader title="Join a group" subtitle="With an invite link someone sent you" />
      <View style={{ paddingHorizontal: 20, gap: 14 }}>
        <Field
          label="Invite link"
          value={text}
          onChangeText={setText}
          placeholder="https://…/join/…"
          autoCapitalize="none"
          autoCorrect={false}
        />
        {text.trim() !== '' && !code ? (
          <Text style={{ fontSize: 14, color: theme.owe }}>That doesn't look like an invite link.</Text>
        ) : null}
        <Button
          title="Continue"
          disabled={!code}
          onPress={() => router.replace({ pathname: '/join/[code]', params: { code: code! } })}
        />
      </View>
    </KeyboardAvoidingView>
  )
}
