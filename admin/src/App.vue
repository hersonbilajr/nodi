<script setup lang="ts">
import Desk from './AdminDesk.vue'
import Candidate from './AdminCandidate.vue'
import {applicant} from './session'
import {ref} from 'vue'
import {useSession} from './session'
function switchMode(){location.hash=applicant?"":"candidatura";location.reload()}
const session=useSession()
const phone=ref('+258')
const code=ref('')
const error=ref('')
const busy=ref(false)
async function submit(){
  busy.value=true
  error.value=''
  try {
    if(session.name) await session.logout()
    else if(session.challenge) await session.verify(code.value)
    else await session.request(phone.value)
    code.value=''
  } catch(e){error.value=e instanceof Error?e.message:'Ligação indisponível.'}
  finally {busy.value=false}
}
</script>
<template>
  <Desk v-if="session.name && !applicant" />
  <Candidate v-else-if="session.name" />
  <main v-else class="max-w-lg mx-auto px-6 pt-16 sm:pt-24">
    <header class="mb-10 text-3xl font-black tracking-tight">NODI <span class="text-sm font-medium">/ {{applicant ? "Candidatura" : "Administração"}}</span></header>
    <section class="rounded-2xl bg-white p-8 shadow-sm">
      <h1 class="mb-6 text-2xl font-bold">{{ session.name ? 'Conta' : 'Entrar' }}</h1>
      <form @submit.prevent="submit">
        <p v-if="session.name" class="mb-5">{{ session.name }}</p>
        <template v-else-if="session.challenge">
          <label for="code">Código de verificação</label>
          <input id="code" v-model="code" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" required>
          <p v-if="session.hint" class="mb-4 text-sm">Código local de desenvolvimento: {{ session.hint }}</p>
          <p v-else class="mb-4 text-sm">Introduz o código enviado por SMS.</p>
        </template>
        <template v-else>
          <label for="phone">Número de telefone</label>
          <input id="phone" v-model="phone" type="tel" autocomplete="tel" required>
        </template>
        <p v-if="error" class="mb-4 text-red-800" role="alert">{{ error }}</p>
        <button :disabled="busy">{{ session.name?'Terminar sessão':session.challenge?'Verificar código':'Pedir código' }}</button>
      </form>
    </section>
    <a class="block mt-6 underline" :href="applicant ? '/' : '/#candidatura'" @click.prevent="switchMode">{{applicant?"Voltar à administração":"Candidatura de motorista"}}</a>
  </main>
</template>
