import Shared from './SharedTrip.vue'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import './style.css'
createApp(location.hash.startsWith('#viagem/') ? Shared : App).use(createPinia()).mount('#app')
