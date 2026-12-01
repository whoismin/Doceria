/**
 * PROXY /api/* -> gateway no Render (Vercel Function, runtime Node.js).
 *
 * POR QUE EXISTE (cookie no DuckDuckGo, Safari, Firefox, Brave...)
 * ----------------------------------------------------------------
 * Se o navegador chamasse o gateway direto (https://...onrender.com) a partir
 * do site na Vercel (https://...vercel.app), o cookie de login seria "de
 * terceiros" (outro domínio) e o DuckDuckGo bloqueia isso por padrão.
 *
 * Com este proxy o navegador só conversa com UM domínio (o da Vercel):
 *   navegador -> https://SEU-SITE.vercel.app/api/fatec/login/v1/auth
 *             -> (esta função) -> https://SEU-GATEWAY.onrender.com/fatec/login/v1/auth
 * O Set-Cookie volta pelo mesmo caminho e fica registrado no domínio do SITE,
 * ou seja, vira cookie de PRIMEIRA PARTE: funciona em qualquer navegador.
 *
 * Configuração: variável de ambiente GATEWAY_URL no painel da Vercel
 * (só no servidor, sem prefixo VITE_, então não vai para o navegador).
 * Ex.: GATEWAY_URL=https://doce-gateway.onrender.com
 *
 * Retry: GET é repetido se o Render responder 502/503/504 ou a conexão falhar
 * (serviço "acordando"). POST/PUT/PATCH/DELETE não são repetidos aqui para
 * não duplicar operações (o back-end já tem o próprio Retry onde é seguro).
 */

// Plano gratuito do Render "dorme": a primeira chamada pode levar ~30-50 s.
export const config = { maxDuration: 60 }

const NAO_REPASSAR_REQUEST = new Set([
  'host', 'connection', 'keep-alive', 'transfer-encoding', 'upgrade', 'te', 'trailer',
  'content-length', 'accept-encoding',
  // identidade só quem define é o gateway (a partir do JWT); nunca confiar no cliente
  'x-user-name', 'x-user-roles',
])
const NAO_REPASSAR_RESPONSE = new Set([
  'connection', 'keep-alive', 'transfer-encoding', 'upgrade', 'te', 'trailer',
  'content-encoding', 'content-length', 'set-cookie',
])
const STATUS_TEMPORARIOS = new Set([502, 503, 504])
const dormir = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

const json = (status: number, message: string) =>
  new Response(JSON.stringify({ status, message }), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8' },
  })

export default {
  async fetch(request: Request): Promise<Response> {
    const gateway = process.env.GATEWAY_URL?.trim().replace(/\/+$/, '')
    if (!gateway) {
      return json(500, 'GATEWAY_URL não configurada na Vercel (Settings > Environment Variables).')
    }

    const entrada = new URL(request.url)
    // o vercel.json manda o caminho original em ?path=...
    const caminho = '/' + (entrada.searchParams.get('path') ?? '')
    entrada.searchParams.delete('path')
    // só repassa rotas do sistema (evita usar o proxy para outras URLs)
    if (!caminho.startsWith('/fatec/')) return json(404, 'Rota não encontrada.')
    const destino = gateway + caminho + entrada.search

    const headers = new Headers()
    request.headers.forEach((valor, nome) => {
      if (!NAO_REPASSAR_REQUEST.has(nome.toLowerCase())) headers.set(nome, valor)
    })

    const metodo = request.method.toUpperCase()
    const idempotente = metodo === 'GET' || metodo === 'HEAD'
    const corpo = idempotente || metodo === 'OPTIONS' ? undefined : await request.arrayBuffer()

    const tentativas = idempotente ? 2 : 1
    const limiteMs = idempotente ? 28_000 : 55_000

    let upstream: Response | null = null
    for (let i = 0; i < tentativas; i++) {
      const ultima = i === tentativas - 1
      try {
        upstream = await fetch(destino, {
          method: metodo,
          headers,
          body: corpo,
          redirect: 'manual',
          signal: AbortSignal.timeout(limiteMs),
        })
        if (!ultima && STATUS_TEMPORARIOS.has(upstream.status)) {
          await dormir(1500)
          continue
        }
        break
      } catch {
        upstream = null
        if (!ultima) await dormir(1500)
      }
    }

    if (!upstream) return json(502, 'Não foi possível falar com a API agora. Tente novamente em instantes.')

    const saida = new Headers()
    upstream.headers.forEach((valor, nome) => {
      if (!NAO_REPASSAR_RESPONSE.has(nome.toLowerCase())) saida.append(nome, valor)
    })
    // Cookies: sem "Domain=" para ficarem presos ao domínio do SITE (primeira parte)
    for (const cookie of upstream.headers.getSetCookie()) {
      saida.append('set-cookie', cookie.replace(/;\s*Domain=[^;]*/i, ''))
    }
    return new Response(upstream.body, { status: upstream.status, headers: saida })
  },
}
