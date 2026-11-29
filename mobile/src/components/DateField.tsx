import DateTimePicker from '@react-native-community/datetimepicker'
import { addDays, formatDayMonth, parseIso, toIso, todayIso } from '@web/lib/dates'
import { useState } from 'react'
import { Platform, View } from 'react-native'
import { Choice } from './Choice'
import { Field } from './Field'
import { Text } from './Text'

/** A day (YYYY-MM-DD): Today, Yesterday, or any other day from the phone's date picker. */
export function DateField({
  label,
  value,
  onChange,
}: {
  label: string
  value: string
  onChange: (iso: string) => void
}) {
  const [picking, setPicking] = useState(false)
  const today = todayIso()
  const yesterday = toIso(addDays(new Date(), -1))
  const other = value !== today && value !== yesterday

  // Browsers (the web preview) have no native picker here, so they get a typed date.
  if (Platform.OS === 'web') {
    return <Field label={label} value={value} onChangeText={onChange} placeholder="YYYY-MM-DD" />
  }

  return (
    <View style={{ gap: 6 }}>
      <Text weight="medium" style={{ fontSize: 14 }}>
        {label}
      </Text>
      <View style={{ flexDirection: 'row', gap: 8 }} accessibilityRole="radiogroup">
        <Choice label="Today" selected={value === today} onPress={() => onChange(today)} style={{ flex: 1 }} />
        <Choice
          label="Yesterday"
          selected={value === yesterday}
          onPress={() => onChange(yesterday)}
          style={{ flex: 1 }}
        />
        <Choice
          label={other ? formatDayMonth(value) : 'Other day'}
          selected={other}
          onPress={() => setPicking(true)}
          style={{ flex: 1 }}
        />
      </View>
      {picking && (
        <DateTimePicker
          value={parseIso(value)}
          mode="date"
          maximumDate={new Date()}
          onChange={(event, date) => {
            setPicking(Platform.OS === 'ios')
            if (event.type === 'set' && date) onChange(toIso(date))
          }}
        />
      )}
    </View>
  )
}
