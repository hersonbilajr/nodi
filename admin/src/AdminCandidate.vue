<script setup lang="ts">
import {onMounted,ref} from 'vue'
import {useSession} from './session'
const session=useSession()
const status=ref(''), reason=ref(''), error=ref(''), busy=ref(false)
const categories=ref<{code:string,name:string}[]>([])
const types={BI:'Bilhete de identidade',LICENCE:'Carta de condução',REGISTRATION:'Documento do veículo',PHOTO:'Fotografia'}
async function load(){
  try{
    const result=(await session.admin('application')).items[0]
    categories.value=(await session.admin('categories')).items
    status.value=result?.state||'NEW'
    reason.value=result?.reason||''
  }catch{error.value='Não foi possível consultar a candidatura.'}
}
onMounted(load)
async function submit(e:Event){
  busy.value=true
  error.value=''
  try {
    const form=new FormData(e.target as HTMLFormElement)
    for(const name in types)if((form.get(name) as File).size>1048576)throw Error()
    await session.admin('application',form)
    await load()
  }catch{error.value='Verifica a matrícula, as quatro imagens e o estado da candidatura.'}
  finally{busy.value=false}
}
</script>
<template>
  <main class="mx-auto max-w-xl p-5">
    <h1 class="text-2xl font-bold my-6">NODI / Candidatura de motorista</h1>
    <p role="alert">{{error}}</p>
    <p v-if="status==='PENDING'">A candidatura aguarda análise.</p>
    <p v-if="status==='APPROVED'">Aprovada. Volta a entrar na app do motorista.</p>
    <p v-if="status==='REJECTED'">Recusada · {{reason}}</p>
    <form v-if="['NEW','REJECTED'].includes(status)" class="panel" @submit.prevent="submit">
      <strong>Ambiente de teste. Usa apenas documentos fictícios.</strong>
      <p class="my-4">JPEG até 1 MB e 8 megapíxeis por imagem.</p>
      <label>Matrícula<input name="plate" required pattern="[A-Z0-9\-]{4,16}" placeholder="ABC-123-MP"></label>
      <label>Categoria<select name="category" required><option v-for="c in categories" :key="c.code" :value="c.code">{{c.name}}</option></select></label>
      <label v-for="(label,key) in types" :key="key">{{label}}<input :name="key" type="file" accept="image/jpeg" required></label>
      <button :disabled="busy">Enviar candidatura</button>
    </form>
    <button class="mt-4" @click="session.logout()">Terminar sessão</button>
  </main>
</template>
