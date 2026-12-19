import {defineStore} from 'pinia'
export const applicant=location.hash==='#candidatura'
let refreshing:Promise<{accessToken:string,refreshToken:string}>|undefined
class Expired extends Error {}
async function api(path:string, body?:object, token?:string) {
  const res = await fetch('/api/v1/'+path,{method:body?'POST':'GET',
    headers:{...(body instanceof FormData?{}:{'Content-Type':'application/json'}),...(token?{Authorization:'Bearer '+token}:{})},
    body:body instanceof FormData?body:body?JSON.stringify(body):undefined})
  if(res.status===401 && token)throw new Expired('Sessão expirada.')
  if(path.startsWith('auth/otp/') && [401,403].includes(res.status))
    throw new Error('Verificação indisponível ou código inválido.')
  if (!res.ok) throw new Error(res.status===403?'A tua conta não tem acesso administrativo.':
    res.status===429?'Limite atingido. Tenta mais tarde.':'O pedido falhou. Verifica os dados e tenta novamente.')
  if(res.headers.get('content-type')?.includes('image/jpeg'))return res.blob()
  return res.headers.get('content-type')?.includes('json')?res.json():null
}
export const useSession = defineStore('session',{
  state:()=>({challenge:'',hint:'',name:'',refresh:'',access:''}),
  actions:{
    async request(phone:string){
      const data=await api('auth/otp/request',{phone})
      this.challenge=data.challengeId
      this.hint=data.developmentCode
    },
    async verify(code:string){
      const tokens=await api('auth/otp/verify',{challengeId:this.challenge,code})
      this.challenge=''; this.hint=''
      try {
        const profile=await api(applicant?'me':'admin/me',undefined,tokens.accessToken)
        this.name=profile.displayName
        this.access=tokens.accessToken
        this.refresh=tokens.refreshToken
      } catch(err) {
        await api('auth/logout',{refreshToken:tokens.refreshToken})
        throw err
      }
    },
    async admin(path:string,body?:object){
      const previous=this.refresh
      try {return await api((applicant?'':'admin/')+path,body,this.access)}
      catch(error){
        if(!(error instanceof Expired) || !previous || !this.refresh)throw error
        if(this.refresh!==previous)return api((applicant?'':'admin/')+path,body,this.access)
        refreshing??=api('auth/token/refresh',{refreshToken:previous}).finally(()=>{refreshing=undefined})
        const next=await refreshing
        if(this.refresh!==previous && this.refresh!==next.refreshToken)throw error
        this.access=next.accessToken
        this.refresh=next.refreshToken
        return api((applicant?'':'admin/')+path,body,this.access)
      }
    },
    async logout(){
      await api('auth/logout',{refreshToken:this.refresh})
      this.$reset()
    }
  }
})
