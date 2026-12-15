<script setup lang="ts">
import {computed,ref,onMounted,onUnmounted} from 'vue'
import {useSession} from './session'
import {minor,major,coast} from './roads'
const api=useSession()
type Trip={id:string,status:string,driver:string,category:string,x:number,y:number,dx:number,dy:number,lon:number|null,lat:number|null,observed_at:string}
const labels:Record<string,string>={REQUESTED:'Pedida',SEARCHING:'À procura',ACCEPTED:'Aceite',DRIVER_ARRIVING:'A caminho',ARRIVED:'Chegou',IN_PROGRESS:'Em curso'}
const trips=ref<Trip[]>([]), selected=ref(''), error=ref(false), updated=ref('')
let timer:number, stopped=false
async function refresh(){
  try{
    trips.value=(await api.admin('live')).items
    updated.value=new Date().toLocaleTimeString('pt-PT')
    error.value=false
  }catch{error.value=true}finally{if(!stopped)timer=window.setTimeout(refresh,4000)}
}
onMounted(refresh)
onUnmounted(()=>{stopped=true;clearTimeout(timer)})
const x=(lon:number)=>(lon-32.32)*2000
const y=(lat:number)=>(-25.72-lat)*2222
const focus=computed(()=>trips.value.find(t=>t.id===selected.value))
const box=computed(()=>{
 const t=focus.value
 if(!t)return trips.value.length?'0 0 900 800':'120 305 545 335'
 const cx=x(t.lon??t.x),cy=y(t.lat??t.y)
 return [cx-155,cy-115,310,230].join(' ')
})
</script>
<template>
  <section class="panel fleet">
    <div class="row"><h2>Viagens ao vivo · {{trips.length}}</h2><small>{{error?'Sem ligação · dados desactualizados':updated}}</small></div>
    <div class="map">
      <svg :viewBox="box" aria-label="Mapa de Maputo e Matola" role="img">
        <g fill="none" stroke-linecap="round" stroke-linejoin="round">
          <path :d="minor" stroke="#fff" stroke-width="2"/>
          <path :d="major" stroke="#c3cfc9" stroke-width="4"/>
          <path :d="major" stroke="#fff" stroke-width="2.8"/>
          <path :d="coast" stroke="#76bbcd" stroke-width="2.5"/>
        </g>
        <g fill="#58756e" font-size="12" font-weight="650"><text x="248" y="508">Matola</text><text x="475" y="546">Maputo</text><text x="458" y="407">Magoanine</text><text x="525" y="623">Catembe</text></g>
        <g v-for="t in trips" :key="t.id" @click="selected=t.id">
          <circle :cx="x(t.x)" :cy="y(t.y)" r="5" stroke="#fff" stroke-width="2" fill="#2267c0"/>
          <rect :x="x(t.dx)-4" :y="y(t.dy)-4" width="9" height="9" fill="#da711f"/>
          <circle v-if="t.lon!=null && t.lat!=null" :cx="x(t.lon)" :cy="y(t.lat)" r="7" fill="#007b66" stroke="white" stroke-width="2"/>
        </g>
      </svg>
      <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noreferrer">© OpenStreetMap · ODbL</a>
    </div>
    <div class="row"><small><b style="color:#2267c0">●</b> Partida　<b style="color:#da711f">■</b> Destino　<b style="color:#007b66">●</b> Motorista</small><button v-if="focus" @click="selected=''">Ver todas</button></div>
    <p v-if="!trips.length && !error">Sem viagens activas.</p>
    <button v-for="t in trips" :key="t.id" class="trip" :aria-pressed="selected===t.id" @click="selected=t.id">{{t.id.slice(0,8)}} · {{t.category}} · {{labels[t.status]}} · {{t.driver||'Por atribuir'}} · {{t.observed_at?'GPS às '+new Date(t.observed_at).toLocaleTimeString('pt-PT'):'Sem GPS'}}</button>
  </section>
</template>
