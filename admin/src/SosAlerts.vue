<script setup lang="ts">
import {ref,onMounted,onUnmounted} from 'vue'
import {useSession} from './session'
const session=useSession()
type AlertRow={id:number,trip:string,reported:string,name:string,phone:string,lat:number|null,lon:number|null,observed:string|null}
const items=ref<AlertRow[]>([])
const error=ref('')
let timer:number|undefined
let stopped=false
let generation=0
async function update(id?:number){
  const key=++generation
  window.clearTimeout(timer)
  try{
    if(id) await session.admin('sos/'+id+'/ack',{})
    const result=await session.admin('sos')
    if(key===generation){items.value=result.items;error.value=''}
  }catch{
    if(key===generation)error.value='Não foi possível actualizar os alertas. Verifica a ligação e a sessão.'
  }finally{
    if(!stopped && key===generation)timer=window.setTimeout(()=>update(),4000)
  }
}
onMounted(()=>update())
onUnmounted(()=>{stopped=true;window.clearTimeout(timer)})
</script>
<template>
  <section class="mt-5 rounded-2xl bg-white p-6">
    <h2 class="text-xl font-bold" aria-live="polite">SOS pendentes · {{items.length}}</h2>
    <p class="text-sm my-2">Simulação local. Não acciona os serviços de emergência.</p>
    <p role="alert" class="text-red-800">{{error}}</p>
    <article v-for="item in items" :key="item.id" class="border-t py-4 break-words">
      <h3 class="font-bold text-red-800">{{item.name}} · {{item.phone}}</h3>
      <p>{{new Date(item.reported).toLocaleString('pt-PT')}}</p>
      <p class="text-xs my-2">Viagem {{item.trip}}</p>
      <p v-if="item.observed">Última posição do motorista · {{item.lat}}, {{item.lon}} · {{new Date(item.observed).toLocaleTimeString('pt-PT')}}</p>
      <p v-else>Sem posição registada.</p>
      <button class="mt-3" @click="update(item.id)">Confirmar recepção</button>
    </article>
  </section>
</template>
