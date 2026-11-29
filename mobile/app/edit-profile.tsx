import { CURRENCIES } from '@web/lib/currencies'
import { router } from 'expo-router'
import { useState } from 'react'
import { KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { Field } from '@/components/Field'
import { ModalHeader } from '@/components/ModalHeader'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'
import { useToast } from '@/toast'
import { closeScreen } from '@/navigation'

/** Change your name, email and usual currency, or your password. */
export default function EditProfileScreen() {
  const theme = useTheme()
  const showToast = useToast()
  const { user, signIn } = useAuth()
  const me = user!

  const [fullName, setFullName] = useState(me.fullName)
  const [email, setEmail] = useState(me.email)
  const [currency, setCurrency] = useState(me.defaultCurrency)
  const [confirmPassword, setConfirmPassword] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)
  const emailChanged = email.trim().toLowerCase() !== me.email
  const changed = fullName.trim() !== me.fullName || emailChanged || currency !== me.defaultCurrency

  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [passwordErrors, setPasswordErrors] = useState<Record<string, string>>({})
  const [passwordError, setPasswordError] = useState('')
  const [changingPassword, setChangingPassword] = useState(false)

  async function save() {
    setSaving(true)
    setErrors({})
    setFormError('')
    try {
      const response = await api.updateProfile({
        fullName: fullName.trim(),
        email: email.trim(),
        defaultCurrency: currency,
        currentPassword: emailChanged ? confirmPassword : undefined,
      })
      await signIn(response)
      showToast({ message: 'Profile saved.' })
      closeScreen()
    } catch (e) {
      if (e instanceof ApiError) {
        setErrors(e.fieldErrors)
        setFormError(Object.keys(e.fieldErrors).length ? '' : e.message)
      } else {
        setFormError('Could not save. Check your connection and try again.')
      }
      setSaving(false)
    }
  }

  async function changePassword() {
    setChangingPassword(true)
    setPasswordErrors({})
    setPasswordError('')
    try {
      await api.changePassword({ currentPassword, newPassword })
      setCurrentPassword('')
      setNewPassword('')
      showToast({ message: 'Password changed.' })
    } catch (e) {
      if (e instanceof ApiError) {
        setPasswordErrors(e.fieldErrors)
        setPasswordError(Object.keys(e.fieldErrors).length ? '' : e.message)
      } else {
        setPasswordError('Could not change it. Check your connection and try again.')
      }
    } finally {
      setChangingPassword(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ModalHeader title="Edit profile" />
      <ScrollView
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingHorizontal: 20, paddingBottom: 32, gap: 14 }}
      >
        <Field
          label="Your name"
          value={fullName}
          onChangeText={setFullName}
          maxLength={100}
          autoComplete="name"
          error={errors.fullName && `Name ${errors.fullName}`}
        />
        <Field
          label="Email"
          value={email}
          onChangeText={setEmail}
          keyboardType="email-address"
          autoCapitalize="none"
          autoCorrect={false}
          autoComplete="email"
          error={errors.email && `Email ${errors.email}`}
        />
        {emailChanged && (
          <View style={{ gap: 4 }}>
            <Field
              label="Current password"
              value={confirmPassword}
              onChangeText={setConfirmPassword}
              secureTextEntry
              autoCapitalize="none"
              error={errors.currentPassword && `Current password ${errors.currentPassword}`}
            />
            {!errors.currentPassword && (
              <Text style={{ fontSize: 13, color: theme.textMuted }}>
                You sign in with your email, so confirm it's you.
              </Text>
            )}
          </View>
        )}
        <View style={{ gap: 6 }}>
          <Text weight="medium" style={{ fontSize: 14 }}>
            Your usual currency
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
          {currency !== me.defaultCurrency && (
            <Text style={{ fontSize: 13, color: theme.textMuted }}>
              New entries in My money use {currency}; its totals count entries in that currency. Groups keep their own
              currency.
            </Text>
          )}
        </View>
        {formError ? <Notice tone="warn">{formError}</Notice> : null}
        <Button block title="Save changes" busy={saving} disabled={!changed} onPress={save} />

        <View style={{ marginTop: 12, paddingTop: 18, borderTopWidth: 1, borderTopColor: theme.line, gap: 14 }}>
          <Text weight="bold" style={{ fontSize: 18 }} accessibilityRole="header">
            Change password
          </Text>
          <Field
            label="Current password"
            value={currentPassword}
            onChangeText={setCurrentPassword}
            secureTextEntry
            autoCapitalize="none"
            autoComplete="current-password"
            error={passwordErrors.currentPassword && `Current password ${passwordErrors.currentPassword}`}
          />
          <Field
            label="New password"
            value={newPassword}
            onChangeText={setNewPassword}
            secureTextEntry
            autoCapitalize="none"
            autoComplete="new-password"
            error={passwordErrors.newPassword && `New password ${passwordErrors.newPassword}`}
          />
          {!passwordErrors.newPassword && (
            <Text style={{ fontSize: 13, color: theme.textMuted, marginTop: -8 }}>At least 8 characters</Text>
          )}
          {passwordError ? <Notice tone="warn">{passwordError}</Notice> : null}
          <Button
            variant="outline"
            title="Change password"
            busy={changingPassword}
            disabled={!currentPassword || newPassword.length < 8}
            onPress={changePassword}
          />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  )
}
