import { createApp } from 'vue'
import '@fontsource/rubik/latin-400.css'
import '@fontsource/rubik/latin-500.css'
import '@fontsource/rubik/latin-600.css'
import '@fontsource/rubik/latin-700.css'
import './styles/index.css'
import App from './App.vue'
import { initTheme } from './lib/theme'
import { router } from './router'

initTheme()
createApp(App).use(router).mount('#app')
