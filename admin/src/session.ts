import {defineStore} from 'pinia'
async function api(path:string, body?:object, token?:string) {
  const res = await fetch('/api/v1/'+path,{method:body?'POST':'GET',
    headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},
    body:body?JSON.stringify(body):undefined})
  if (!res.ok) throw new Error(res.status===403?'A tua conta não tem acesso administrativo.':
    res.status===429?'Limite atingido. Tenta mais tarde.':'O pedido falhou. Verifica os dados e tenta novamente.')
  return res.status===204?null:res.json()
}
export const useSession = defineStore('session',{
  state:()=>({challenge:'',hint:'',name:'',refresh:''}),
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
        const profile=await api('admin/me',undefined,tokens.accessToken)
        this.name=profile.displayName
        this.refresh=tokens.refreshToken
      } catch(err) {
        await api('auth/logout',{refreshToken:tokens.refreshToken})
        throw err
      }
    },
    async logout(){
      await api('auth/logout',{refreshToken:this.refresh})
      this.$reset()
    }
  }
})
