// Build only with: npx vite build --config vite.demo.mjs
import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'
import {fileURLToPath} from 'node:url'
export default defineConfig({
  resolve:{alias:[{find:/^\.\/session$/,replacement:fileURLToPath(new URL('./demo.mjs',import.meta.url))}]},
  plugins:[vue(),{
    name:'isolated-demo',enforce:'pre',
    transformIndexHtml:{order:'pre',handler(html){
      return html.replace('/src/main.ts','/demo.mjs')
        .replace('NODI · Administração','NODI · Demonstração')
        .replace('<head>',`<head><meta name="robots" content="noindex"><meta http-equiv="Content-Security-Policy" content="default-src 'self'; connect-src 'none'; img-src 'self' blob: data:; style-src 'self' 'unsafe-inline'; form-action 'none'; base-uri 'none'">`)
        .replace('<body>',`<body><style>.desk{position:relative}.stats strong{overflow-wrap:anywhere}</style><div style="padding:10px 18px;background:#ffefc5;color:#493710;text-align:center;font-size:14px"><b>Demonstração NODI</b> · Dados fictícios. As alterações desaparecem ao recarregar. Não introduzas dados pessoais.</div>`)
    }},
    transform(code,id){
      if(id.endsWith('/AdminDesk.vue'))return code.replace('Terminar sessão','Reiniciar demo')
    },
    generateBundle(_,files){
      for(const file of Object.values(files)){
        if(file.type==='chunk' && Object.keys(file.modules).some(path=>path.endsWith('/session.ts')))this.error('Real session included')
      }
    }
  }]
})
