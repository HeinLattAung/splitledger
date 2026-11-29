import { Tabs } from 'expo-router'
import { Platform, View } from 'react-native'
import { Icon, icons } from '@/components/Icon'
import { StatusBarCover } from '@/components/StatusBarCover'
import { fonts, useTheme } from '@/theme'

export default function TabsLayout() {
  const theme = useTheme()
  return (
    <View style={{ flex: 1 }}>
      <Tabs
        screenOptions={{
          headerShown: false,
          tabBarActiveTintColor: theme.text,
          tabBarInactiveTintColor: theme.textFaint,
          tabBarLabelStyle: { fontFamily: fonts.semibold, fontSize: 12 },
          tabBarStyle: {
            backgroundColor: theme.surface,
            borderTopColor: theme.line,
            // Phones size the bar around the home indicator; the browser preview needs room for the labels.
            ...(Platform.OS === 'web' ? { height: 64, paddingBottom: 8 } : {}),
          },
          sceneStyle: { backgroundColor: theme.surface },
        }}
      >
        <Tabs.Screen
          name="index"
          options={{ title: 'Groups', tabBarIcon: ({ color }) => <Icon path={icons.groups} color={color} /> }}
        />
        <Tabs.Screen
          name="activity"
          options={{ title: 'Activity', tabBarIcon: ({ color }) => <Icon path={icons.activity} color={color} /> }}
        />
        <Tabs.Screen
          name="payments"
          options={{ title: 'Payments', tabBarIcon: ({ color }) => <Icon path={icons.payments} color={color} /> }}
        />
        <Tabs.Screen
          name="profile"
          options={{ title: 'Profile', tabBarIcon: ({ color }) => <Icon path={icons.profile} color={color} /> }}
        />
      </Tabs>
      <StatusBarCover />
    </View>
  )
}
