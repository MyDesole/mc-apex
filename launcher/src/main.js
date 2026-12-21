import { createApp } from 'vue'
import App from './App.vue'
import './style.css'
import './controls.css'
import {setLanguage} from './i18n.js'
window.apex.settings().then(settings=>setLanguage(settings?.appearance?.language)).catch(()=>setLanguage('ru')).finally(()=>createApp(App).mount('#app'))
