import { CURRENCIES } from '@web/lib/currencies'
import { useState } from 'react'
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Field } from '@/components/Field'
import { Text } from '@/components/Text'
import { radius, useTheme } from '@/theme'

export default function SignInScreen() {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const { signIn } = useAuth()

  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [currency, setCurrency] = useState('EUR')
  const [showPassword, setShowPassword] = useState(false)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [busy, setBusy] = useState(false)
  const isRegister = mode === 'register'

  function switchMode() {
    setMode(isRegister ? 'login' : 'register')
    setErrors({})
    setFormError('')
  }

  async function submit() {
    setBusy(true)
    setErrors({})
    setFormError('')
    try {
      const response = isRegister
        ? await api.register({ fullName: fullName.trim(), email: email.trim(), password, defaultCurrency: currency })
        : await api.login({ email: email.trim(), password })
      await signIn(response)
    } catch (e) {
      if (e instanceof ApiError) {
        setErrors(e.fieldErrors)
        setFormError(Object.keys(e.fieldErrors).length ? '' : e.message)
      } else {
        setFormError('Something went wrong. Try again.')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.hero }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ScrollView contentContainerStyle={{ flexGrow: 1 }} keyboardShouldPersistTaps="handled">
        <View style={{ paddingTop: insets.top + 36, paddingHorizontal: 24, paddingBottom: 28, gap: 14 }}>
          <Text weight="bold" style={{ fontSize: 19, color: theme.onHero }}>
            SplitLedger
          </Text>
          <Text weight="bold" style={{ fontSize: 32, lineHeight: 36, color: theme.onHero }}>
            Share costs with friends without the awkward maths.
          </Text>
          <Text style={{ fontSize: 17, lineHeight: 24, color: theme.onHero }}>
            Add what everyone paid. SplitLedger works out who owes whom, in the fewest payments.
          </Text>
        </View>

        <View
          style={{
            flexGrow: 1,
            backgroundColor: theme.surface,
            borderTopLeftRadius: radius.sheet,
            borderTopRightRadius: radius.sheet,
            paddingHorizontal: 24,
            paddingTop: 26,
            paddingBottom: insets.bottom + 32,
            gap: 14,
          }}
        >
          <Text weight="bold" style={{ fontSize: 22 }} accessibilityRole="header">
            {isRegister ? 'Create your account' : 'Welcome back'}
          </Text>

          {isRegister && (
            <Field
              label="Your name"
              value={fullName}
              onChangeText={setFullName}
              autoComplete="name"
              maxLength={100}
              error={errors.fullName && `Name ${errors.fullName}`}
            />
          )}
          <Field
            label="Email"
            value={email}
            onChangeText={setEmail}
            autoComplete="email"
            keyboardType="email-address"
            autoCapitalize="none"
            autoCorrect={false}
            error={errors.email && `Email ${errors.email}`}
          />
          <Field
            label="Password"
            value={password}
            onChangeText={setPassword}
            secureTextEntry={!showPassword}
            autoComplete={isRegister ? 'new-password' : 'current-password'}
            autoCapitalize="none"
            autoCorrect={false}
            error={errors.password ? `Password ${errors.password}` : undefined}
            onSubmitEditing={submit}
            right={
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={showPassword ? 'Hide password' : 'Show password'}
                onPress={() => setShowPassword(!showPassword)}
                style={{ paddingHorizontal: 12, paddingVertical: 10 }}
              >
                <Text weight="semibold" style={{ color: theme.accent, fontSize: 15 }}>
                  {showPassword ? 'Hide' : 'Show'}
                </Text>
              </Pressable>
            }
          />
          {isRegister && !errors.password && (
            <Text style={{ fontSize: 14, color: theme.textMuted, marginTop: -8 }}>At least 8 characters</Text>
          )}

          {isRegister && (
            <View style={{ gap: 6 }}>
              <Text weight="medium" style={{ fontSize: 14 }}>
                Your usual currency
              </Text>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
                {CURRENCIES.map((c) => {
                  const selected = c.code === currency
                  return (
                    <Pressable
                      key={c.code}
                      accessibilityRole="radio"
                      accessibilityState={{ selected }}
                      accessibilityLabel={c.name}
                      onPress={() => setCurrency(c.code)}
                      style={{
                        paddingHorizontal: 14,
                        paddingVertical: 9,
                        borderRadius: 18,
                        borderWidth: 2,
                        borderColor: selected ? theme.text : theme.fieldLine,
                        backgroundColor: selected ? theme.sunSoft : theme.surface,
                      }}
                    >
                      <Text weight={selected ? 'semibold' : 'medium'} style={{ fontSize: 15 }}>
                        {c.code}
                      </Text>
                    </Pressable>
                  )
                })}
              </View>
            </View>
          )}

          {formError ? (
            <View accessibilityRole="alert" style={{ backgroundColor: theme.oweSoft, borderRadius: 14, padding: 12 }}>
              <Text style={{ fontSize: 14 }}>{formError}</Text>
            </View>
          ) : null}

          <Button block title={isRegister ? 'Create account' : 'Log in'} busy={busy} onPress={submit} />
          <View style={{ flexDirection: 'row', justifyContent: 'center', alignItems: 'center', gap: 6 }}>
            <Text style={{ color: theme.textMuted, fontSize: 15 }}>
              {isRegister ? 'Already have an account?' : 'New to SplitLedger?'}
            </Text>
            <Button
              variant="link"
              title={isRegister ? 'Log in' : 'Create an account'}
              onPress={switchMode}
              style={{ minHeight: 0 }}
            />
          </View>
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  )
}
