import DateTimePicker from '@react-native-community/datetimepicker'
import { useState } from 'react'
import { Platform, View } from 'react-native'
import { Choice } from './Choice'
import { Field } from './Field'
import { Text } from './Text'

/** A time of day as "HH:MM", from the phone's time picker. */
export function TimeField({
  label,
  value,
  onChange,
}: {
  label: string
  value: string
  onChange: (hhmm: string) => void
}) {
  const [picking, setPicking] = useState(false)

  // Browsers (the web preview) have no native picker here, so they get a typed time.
  if (Platform.OS === 'web') {
    return <Field label={label} value={value} onChangeText={onChange} placeholder="HH:MM" />
  }

  const [hours, minutes] = value.split(':').map(Number)
  const asDate = new Date()
  asDate.setHours(hours || 0, minutes || 0, 0, 0)

  return (
    <View style={{ gap: 6 }}>
      <Text weight="medium" style={{ fontSize: 14 }}>
        {label}
      </Text>
      <Choice
        label={value}
        accessibilityLabel={`${label}: ${value}. Change`}
        selected={false}
        onPress={() => setPicking(true)}
      />
      {picking && (
        <DateTimePicker
          value={asDate}
          mode="time"
          is24Hour
          onChange={(event, date) => {
            setPicking(Platform.OS === 'ios')
            if (event.type === 'set' && date) {
              const pad = (n: number) => String(n).padStart(2, '0')
              onChange(`${pad(date.getHours())}:${pad(date.getMinutes())}`)
            }
          }}
        />
      )}
    </View>
  )
}
