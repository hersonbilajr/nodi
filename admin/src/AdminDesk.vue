<script setup lang="ts">
import {computed,onUnmounted,ref,watch} from 'vue'
import {useSession} from './session'
import Fleet from './AdminFleet.vue'
import SosAlerts from './SosAlerts.vue'
import Rules from './AdminRules.vue'
const session=useSession()
const pages=['Visão geral','Viagens ao vivo','Utilizadores','Candidaturas','Tarifas e zonas','Denúncias','Relatórios','Alertas SOS']
const icons=['M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z','M3 5l6-2 6 2 6-2v16l-6 2-6-2-6 2z M9 3v16 M15 5v16','M16 21v-3a6 6 0 0 0-12 0v3 M14 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0 M17 4q6 3 0 7 M18 14q4 1 4 6','M4 3h16v18H4z M8 8h8 M8 13l3 3 5-5','M3 7h18 M3 17h18 M8 4v6 M15 14v6','M5 21V3l14 3-14 7','M4 3v17h17 M9 16v-5 M14 16V5 M19 16V8','M12 2L2 21h20z M12 9v5 M12 17v1']
type Daily={day:string,completed:number,cancelled:number,gross:number,fee:number,net:number,simulated:number}
type Entry={author:string,id:string,display_name:string,phone:string,category:string,rating:number,admin:boolean,suspended:boolean,revision:string,plate:string,state:string,reason:string,trip_id:string,message:string,resolution:string,handler:string,created:string,handled_at:string}
const tab=ref(0),days=ref(7),offset=ref(0),search=ref(''),notice=ref(''),busy=ref(false)
const totals=ref<Record<string,number>>({}),daily=ref<Daily[]>([]),items=ref<Entry[]>([])
const docs=ref<Record<string,string>>({}),open=ref(''),reason=ref('')
const money=(n:number)=>(n/100).toLocaleString('pt-PT',{minimumFractionDigits:2,maximumFractionDigits:2})+' MZN'
const sum=(key:Exclude<keyof Daily,'day'>)=>daily.value.reduce((a,d)=>a+d[key],0)
const peak=computed(()=>Math.max(1,...daily.value.map(d=>d.completed+d.cancelled)))
const stats=computed(()=>[['Viagens concluídas',sum('completed')],['Recebido em dinheiro',money(sum('gross'))],['Comissões',money(sum('fee'))],['Ganhos líquidos',money(sum('net'))]])
function clear(){
  Object.values(docs.value).forEach(url=>URL.revokeObjectURL(url))
  docs.value={};open.value='';reason.value=''
}
let generation=0
onUnmounted(()=>{generation++;clear()})
async function load(path?:string,body?:object){
  const id=++generation
  clear();notice.value='';busy.value=true
  try{
    if(path)await session.admin(path,body)
    if(generation!==id)return
    const endpoint=['summary?days='+days.value,'','users?search='+encodeURIComponent(search.value)+'&offset='+offset.value,'applications','','reports','summary?days='+days.value,''][tab.value]
    if(!endpoint)return
    const data=await session.admin(endpoint)
    if(generation!==id)return
    items.value=data.items||[]
    if(data.daily){daily.value=data.daily;totals.value=data.totals}
    if(path)notice.value='Alteração guardada.'
  }catch{if(id===generation)notice.value='Pedido recusado ou ligação indisponível. Actualiza os dados.'}
  finally{if(id===generation)busy.value=false}
}
watch([tab,days],()=>{items.value=[];offset.value=0;load()},{immediate:true})
const documents={BI:'Bilhete de identidade',LICENCE:'Carta',REGISTRATION:'Documento do veículo',PHOTO:'Fotografia'}
async function inspect(revision:string){
  const id=++generation
  clear();busy.value=true;notice.value=''
  try{
    for(const [key,label] of Object.entries(documents)){
      const blob=await session.admin('applications/'+revision+'/'+key)
      if(id!==generation)return
      docs.value[label]=URL.createObjectURL(blob)
    }
    open.value=revision
  }catch{if(id===generation){clear();notice.value='Não foi possível consultar os documentos.'}}
  finally{if(id===generation)busy.value=false}
}
function download(){
  const lines=['Data;Concluídas;Canceladas;Dinheiro MZN;Comissão MZN;Líquido MZN;Simulado MZN']
  for(const d of daily.value)lines.push([d.day,d.completed,d.cancelled,...[d.gross,d.fee,d.net,d.simulated].map(n=>(n/100).toFixed(2).replace('.',','))].join(';'))
  const link=document.createElement('a')
  link.href=URL.createObjectURL(new Blob(['\uFEFF'+lines.join('\r\n')],{type:'text/csv;charset=utf-8'}))
  link.download='nodi-'+days.value+'-dias.csv';link.click();setTimeout(()=>URL.revokeObjectURL(link.href),1000)
}
</script>
<template>
  <div class="desk">
    <aside>
      <div class="brand"><svg width="32" height="32" viewBox="0 0 32 32"><rect width="32" height="32" rx="10" fill="#a5edbd"/><path d="M8 23V9l16 14V9" fill="none" stroke="#0e3936" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></svg>NODI</div>
      <small>ADMINISTRAÇÃO</small>
      <nav><button v-for="(p,i) in pages" :key="p" :aria-current="tab===i?'page':undefined" @click="tab=i">
        <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path :d="icons[i]"/></svg>{{p}}</button></nav>
      <footer>{{session.name}}<button @click="session.logout()">Terminar sessão</button></footer>
    </aside>
    <main>
      <header class="row"><div><small>MAPUTO E MATOLA</small><h1>{{pages[tab]}}</h1></div>
        <div class="flex gap-2" v-if="[0,6].includes(tab)">
          <select aria-label="Período" v-model="days"><option v-for="n in [7,30,90]" :key="n" :value="n">{{n}} dias</option></select>
          <button :disabled="busy" @click="load()">Actualizar</button>
        </div>
      </header>
      <p role="status">{{busy?'A carregar…':notice}}</p>
      <template v-if="tab===0||tab===6">
        <div class="stats"><div class="panel" v-for="[label,value] in stats" :key="label"><small>{{label}}</small><strong>{{value}}</strong></div></div>
        <div v-if="tab===0" class="overview">
          <div>
            <section class="panel"><h2>Actividade diária</h2>
              <small><b style="color:#087962">●</b> Concluídas　<b style="color:#e48842">●</b> Canceladas</small>
              <div class="bars"><div v-for="d in daily" :key="d.day" :title="d.day+' · '+d.completed+' concluídas, '+d.cancelled+' canceladas'">
                <span v-if="days===7">{{d.completed+d.cancelled}}</span>
                <i :style="{height:d.cancelled*78/peak+'%'}"></i><b :style="{height:d.completed*78/peak+'%'}"></b>
              </div></div>
              <div class="row"><small>{{daily[0]?.day}}</small><small>Hoje</small></div>
            </section>
            <section class="panel mt-4"><h2>Operações</h2>
              <button v-for="[key,label,page] in [['users','Utilizadores','2'],['drivers','Motoristas aprovados','2'],['pending','Candidaturas pendentes','3'],['reports','Denúncias abertas','5']]" :key="key" class="trip row" @click="tab=Number(page)">{{label}}<strong>{{totals[key]}} →</strong></button>
            </section>
          </div>
          <Fleet/>
        </div>
        <section v-else class="panel scroll">
          <div class="row"><h2>Movimentos diários</h2><button @click="download">Exportar CSV</button></div>
          <p>Hora de Maputo · viagens por data de pedido e pagamentos por data de confirmação.</p>
          <p>Simulações excluídas das receitas · {{money(sum('simulated'))}}</p>
          <table><thead><tr><th v-for="h in ['Data','Concluídas','Canceladas','Dinheiro','Comissão','Líquido','Simulado']" :key="h">{{h}}</th></tr></thead>
          <tbody><tr v-for="d in daily" :key="d.day"><td>{{d.day}}</td><td>{{d.completed}}</td><td>{{d.cancelled}}</td><td>{{money(d.gross)}}</td><td>{{money(d.fee)}}</td><td>{{money(d.net)}}</td><td>{{money(d.simulated)}}</td></tr></tbody></table>
        </section>
      </template>
      <Fleet v-if="tab===1"/>
      <section v-if="tab===2" class="panel scroll">
        <form class="row" @submit.prevent="offset=0;load()"><input aria-label="Nome ou telefone" placeholder="Pesquisar por nome ou telefone" v-model="search"><button>Pesquisar</button></form>
        <table><thead><tr><th>Nome</th><th>Telefone</th><th>Perfil</th><th>Novas viagens</th></tr></thead>
        <tbody><tr v-for="u in items" :key="u.id"><td>{{u.display_name}}</td><td>{{u.phone}}</td><td>{{u.admin?'Administrador':u.category?u.category+' · '+u.rating+'/5':'Passageiro'}}</td>
          <td><button v-if="!u.admin" :disabled="busy" @click="load('users/'+u.id,{enabled:u.suspended})">{{u.suspended?'Reactivar':'Suspender'}}</button></td></tr></tbody></table>
        <div class="row"><button :disabled="offset===0" @click="offset-=50;load()">Anterior</button><button :disabled="items.length<50" @click="offset+=50;load()">Seguinte</button></div>
      </section>
      <template v-if="tab===3">
        <article class="panel mb-4" v-for="a in items" :key="a.revision">
          <div class="row"><h2>{{a.display_name}} · {{a.plate}} · {{a.category}}</h2>
            <button v-if="a.state==='PENDING'" :disabled="busy" @click="inspect(a.revision)">Analisar documentos</button>
            <p v-else>{{a.state==='APPROVED'?'Aprovada':'Recusada'}} · {{a.reason}}</p>
          </div>
          <template v-if="open===a.revision">
            <div class="grid sm:grid-cols-2 gap-3"><figure v-for="(url,label) in docs" :key="label"><figcaption>{{label}}</figcaption><img :src="url" :alt="String(label)"></figure></div>
            <label>Fundamentação<input maxlength="250" v-model.trim="reason"></label>
            <div class="flex gap-2"><button v-for="v in [true,false]" :key="String(v)" :disabled="!reason||busy" @click="load('applications/'+open,{approve:v,reason})">{{v?'Aprovar':'Recusar'}}</button><button @click="clear">Fechar</button></div>
          </template>
        </article>
      </template>
      <Rules v-if="tab===4"/>
      <template v-if="tab===5">
        <article class="panel mb-4" v-for="r in items" :key="r.id">
          <small>Viagem {{r.trip_id}} · {{new Date(r.created).toLocaleString('pt-PT')}}</small><p>Autor · {{r.author}}</p><h2>{{r.message}}</h2>
          <p v-if="r.resolution">Resolvida por {{r.handler}} · {{new Date(r.handled_at).toLocaleString('pt-PT')}} · {{r.resolution}}</p>
          <form v-else-if="open===r.id" @submit.prevent="load('reports/'+r.id,{resolution:reason})"><label>Medidas tomadas<input v-model.trim="reason" maxlength="500" required></label><button :disabled="busy||!reason">Guardar resolução</button></form>
          <button v-else @click="open=r.id;reason=''">Tratar denúncia</button>
        </article>
      </template>
      <section class="panel" v-if="[3,5].includes(tab)&&!items.length&&!busy&&!notice">Sem registos.</section>
      <SosAlerts v-if="tab===0||tab===7"/>
    </main>
  </div>
</template>
