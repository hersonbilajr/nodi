import {createApp} from 'vue'
import Desk from './src/AdminDesk.vue'
import './src/style.css'

const now=()=>new Date().toISOString()
const users=['Ana M.','Bento J.','Carla S.','Tomás L.','Dina A.','Luís B.','Sofia M.'].map((display_name,i)=>({
  display_name,id:String(i),phone:'84 ••• •• 0'+i,category:['STANDARD','MOTO','CONFORTO'][i],rating:4.8
}))
const candidate={revision:'7',category:'MOTO',plate:'DEMO 07',state:'PENDING',display_name:'Júlia C.'}
const report={id:'1',author:'Sofia M.',message:'Objecto esquecido no veículo',created:now(),trip_id:'NOD-028'}
const alerts=[{id:1,name:'Dina A.',phone:users[4].phone,trip:'NOD-031',reported:now(),observed:now(),lat:-25.95,lon:32.57}]
const categories=['STANDARD','MOTO','CONFORTO'].map(code=>({code,name:'Nodi '+code[0]+code.slice(1).toLowerCase(),enabled:true}))
const settings={
  categories,zones:[{id:1,name:'Maputo e Matola',priority:1,west:32.32,east:32.77,south:-26.08,north:-25.72}],
  promotions:[{code:'MAPUTO10',percent:10,expires:'2028-12-31',enabled:true}],
  fares:categories.map(({code},i)=>({category:code,zone_id:1,start_hour:0,end_hour:24,base_cents:[4000,2200,6500][i],km_cents:1800,minute_cents:250,minimum_cents:10000,cancellation_cents:2000,multiplier:1}))
}
const daily=Array.from({length:90},(_,i)=>{
  const day=new Date(Date.now()+7200000-(89-i)*86400000).toISOString().slice(0,10)
  const completed=24+(i*17)%29,cancelled=2+i%6,gross=completed*15700,fee=gross*0.15
  return {day,completed,cancelled,gross,fee,net:gross-fee,simulated:0}
})
function live(){
  return [[32.55,-25.95,32.59,-25.97],[32.44,-25.96,32.49,-25.93],[32.57,-25.88,32.58,-25.94]].map(([x,y,dx,dy],i)=>{
    const fraction=(Date.now()/180000+i/3)%1
    return {id:'NOD-03'+(i+1),status:'IN_PROGRESS',driver:users[i].display_name,category:users[i].category,x,y,dx,dy,lon:x+(dx-x)*fraction,lat:y+(dy-y)*fraction,observed_at:now()}
  })
}
async function admin(path,body){
  const [route,query]=path.split('?'),params=new URLSearchParams(query)
  const [key,id,doc]=route.split('/')
  if(body){
    if(key==='users')users.find(u=>u.id===id).suspended=!body.enabled
    else if(key==='reports')Object.assign(report,body,{handler:'Demo',handled_at:now()})
    else if(key==='sos')alerts.splice(0)
    else if(key==='applications'){
      candidate.state=body.approve?'APPROVED':'REJECTED'
      candidate.reason=body.reason
      if(body.approve&&!users.some(u=>u.id===id))users.push({...candidate,id,phone:'84 ••• •• 07',rating:5})
    }else if(Object.hasOwn(settings,key)){
      const rows=settings[key]
      const match=rows.find(r=>key==='fares'?['category','zone_id','start_hour','end_hour'].every(k=>r[k]===body[k]):(r.code??r.id)===(body.code??body.id))
      if(match)Object.assign(match,body)
      else rows.push(key==='zones'?{...body,id:rows.length+1}:body)
    }else throw Error('Unknown demo action')
    return
  }
  if(doc)return new Blob(['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 340 120"><rect width="340" height="120" fill="#e1efec"/><text x="20" y="66" fill="#124841">Amostra fictícia · '+doc+'</text></svg>'],{type:'image/svg+xml'})
  switch(key){
    case 'summary':return {daily:daily.slice(-Number(params.get('days'))),totals:{users:users.length,drivers:users.filter(u=>u.category).length,pending:Number(candidate.state==='PENDING'),reports:Number(!report.resolution)}}
    case 'live':return {items:live()}
    case 'users':return {items:users.filter(u=>(u.display_name+' '+u.phone).toLowerCase().includes(params.get('search').toLowerCase()))}
    case 'applications':return {items:[candidate]}
    case 'reports':return {items:[report]}
    case 'sos':return {items:[...alerts]}
    case 'settings':return structuredClone(settings)
    default:throw Error('Unknown demo request')
  }
}
export function useSession(){return {name:'Visitante',admin,logout:()=>location.reload()}}
createApp(Desk).mount('#app')
