<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {useSession} from './session'
const api=useSession()
const labels:Record<string,string>={fares:'Tarifas',zones:'Zonas',categories:'Categorias',promotions:'Cupões'}
const fields:Record<string,string>={name:'Nome',code:'Código',category:'Categoria',zone_id:'Zona',start_hour:'Início (hora)',end_hour:'Fim (hora)',base_cents:'Base (MZN)',km_cents:'Por km (MZN)',minute_cents:'Por minuto (MZN)',minimum_cents:'Mínimo (MZN)',cancellation_cents:'Cancelamento (MZN)',multiplier:'Multiplicador',priority:'Prioridade',west:'Oeste',east:'Este',south:'Sul',north:'Norte',percent:'Desconto (%)',expires:'Último dia',enabled:'Activo'}
type Form=Record<string,string|number|boolean>
const defaults:Record<string,Form>={
 fares:{category:'STANDARD',zone_id:1,start_hour:0,end_hour:24,base_cents:4000,km_cents:1800,minute_cents:250,minimum_cents:10000,cancellation_cents:2000,multiplier:1},
 zones:{name:'',priority:1,west:32.32,east:32.77,south:-26.08,north:-25.72},
 categories:{code:'',name:'',enabled:true},
 promotions:{code:'',percent:10,expires:'',enabled:true}
}
const data=ref<Record<string,Form[]>>({}), section=ref('fares'),draft=ref<Form>({}),notice=ref(''),busy=ref(false)
function edit(row:Form){
 draft.value={...row}
 for(const k in row)if(k.endsWith('_cents'))draft.value[k]=Number(row[k])/100
 notice.value=''
}
async function refresh(save=false){
 busy.value=true
 try{
   if(save){
     const body={...draft.value}
     if(section.value==='fares')delete body.id
     for(const k in body)if(k.endsWith('_cents'))body[k]=Math.round(Number(body[k])*100)
     await api.admin(section.value,body)
   }
   data.value=await api.admin('settings')
   draft.value={}
   notice.value=save?'Regra guardada. As cotações anteriores mantêm o preço.':''
 }catch{notice.value='Verifica os campos, limites geográficos e códigos.'}
 finally{busy.value=false}
}
onMounted(()=>refresh())
</script>
<template>
  <section class="panel">
    <div class="flex gap-2 flex-wrap"><button v-for="(label,key) in labels" :key="key" :disabled="busy" :aria-pressed="section===key" @click="section=String(key);draft={};notice=''">{{label}}</button></div>
    <p class="my-4" role="status">{{notice}}</p>
    <p v-if="section==='fares'">A categoria, zona e hora inicial identificam a tarifa. A prioridade mais alta prevalece.</p>
    <p v-if="section==='zones'">Limites do piloto · longitude 32,32 a 32,77 e latitude −26,08 a −25,72.</p>
    <p v-if="section==='promotions'">Cupões reutilizáveis de 1 a 90% aplicados a novas estimativas.</p>
    <form v-if="Object.keys(draft).length" @submit.prevent="refresh(true)">
      <div class="grid sm:grid-cols-2 xl:grid-cols-3 gap-x-4 mt-4">
        <label v-for="key in Object.keys(defaults[section])" :key="key">{{fields[key]}}
          <select v-if="key==='category'||key==='zone_id'" v-model="draft[key]" required>
            <option v-for="o in data[key==='category'?'categories':'zones']" :key="String(o.name)" :value="o.code??o.id">{{o.name}}</option>
          </select>
          <input v-else-if="key==='enabled'" type="checkbox" v-model="draft[key]">
          <input v-else-if="typeof defaults[section][key]==='number'" required type="number" step="any" v-model.number="draft[key]">
          <input v-else required :type="key==='expires'?'date':'text'" v-model.trim="draft[key]" :placeholder="key==='code'?'Ex. MAPUTO10':''">
        </label>
      </div>
      <button :disabled="busy">Guardar regra</button> <button type="button" @click="draft={}">Cancelar</button>
    </form>
    <button v-else class="my-4" :disabled="busy" @click="edit(defaults[section])">Adicionar regra</button>
    <div class="scroll"><table><thead><tr><th>Acção</th><th v-for="k in Object.keys(defaults[section])" :key="k">{{fields[k]}}</th></tr></thead>
      <tbody><tr v-for="(row,i) in data[section]" :key="i"><td><button :disabled="busy" @click="edit(row)">Editar</button></td>
      <td v-for="k in Object.keys(defaults[section])" :key="k">{{k.endsWith('_cents')?(Number(row[k])/100).toFixed(2):k==='enabled'?(row[k]?'Sim':'Não'):k==='zone_id'?data.zones.find(z=>z.id===row[k])?.name:row[k]}}</td></tr></tbody>
    </table></div>
  </section>
</template>
