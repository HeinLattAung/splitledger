import * as SecureStore from 'expo-secure-store'
import { Platform } from 'react-native'

/** Small secrets (the session) in the phone's secure storage; localStorage when running in a browser. */
export const storage = {
  async get(key: string): Promise<string | null> {
    return Platform.OS === 'web' ? localStorage.getItem(key) : SecureStore.getItemAsync(key)
  },
  async set(key: string, value: string): Promise<void> {
    if (Platform.OS === 'web') localStorage.setItem(key, value)
    else await SecureStore.setItemAsync(key, value)
  },
  async remove(key: string): Promise<void> {
    if (Platform.OS === 'web') localStorage.removeItem(key)
    else await SecureStore.deleteItemAsync(key)
  },
}
