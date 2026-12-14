<script setup lang="ts">
import {ref,onMounted,onUnmounted} from 'vue'
const token=location.hash.slice('#viagem/'.length)
const labels:Record<string,string>={ACCEPTED:'Viagem aceite',DRIVER_ARRIVING:'Motorista a caminho',ARRIVED:'Motorista no ponto de partida',IN_PROGRESS:'Viagem em curso'}
const status=ref('A consultar a viagem…')
const position=ref<{lat:number,lon:number,etaSeconds:number|null,observedAt:string}|null>(null)
let timer:number|undefined
let stopped=false
async function refresh(){
  try{
    const res=await fetch('/api/v1/shared',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({token}),cache:'no-store'})
    if(res.status===404){status.value='Partilha indisponível ou terminada.';position.value=null;return}
    if(!res.ok)throw Error()
    const data=await res.json()
    status.value=labels[data.status]||'Viagem activa'
    position.value=data.location
  }catch{position.value=null;status.value='Sem ligação. A tentar novamente…'}
  if(!stopped)timer=window.setTimeout(refresh,5000)
}
onMounted(refresh)
onUnmounted(()=>{stopped=true;window.clearTimeout(timer)})
</script>
<template>
  <main class="max-w-lg mx-auto px-6 pt-16">
    <header class="mb-8 text-3xl font-black">NODI <span class="text-sm">/ Viagem partilhada</span></header>
    <section class="rounded-2xl bg-white p-6">
      <h1 class="text-xl font-bold mb-4" aria-live="polite">{{status}}</h1>
      <template v-if="position">
        <p v-if="position.etaSeconds!=null">Chegada estimada em {{Math.ceil(position.etaSeconds/60)}} min</p>
        <p>Posição às {{new Date(position.observedAt).toLocaleTimeString('pt-PT')}}</p>
        <a class="block underline mt-4" rel="noreferrer" target="_blank" :href="'https://www.openstreetmap.org/?mlat='+position.lat+'&mlon='+position.lon+'#map=16/'+position.lat+'/'+position.lon">Ver posição no OpenStreetMap</a>
      </template>
    </section>
  </main>
</template>
