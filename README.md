# Doce Atelier

E-commerce de confeitaria com **microsserviços Spring Boot** (back-end) e **React + Vite** (front-end).

```
Navegador ──► Vercel (site React)
                 │  /api/*  (função frontend/api/[...path].ts, GATEWAY_URL)
                 ▼
            Render: gateway ──► login      ──► MongoDB Atlas
                       │──────► gestao     ──► H2 ──► publica evento ──┐
                       │──────► venda      ──► H2 ──► publica evento ──┤  RabbitMQ Cloud
                       └──────► relatorio  ──► H2 ◄── consome eventos ◄┘  (CloudAMQP)
```

| Serviço   | Porta local | Função |
|-----------|-------------|--------|
| gateway   | 8080 | Porta única, valida JWT, controle de acesso por rota |
| login     | 8081 | Cadastro/login, emite o cookie `access_token` (MongoDB) |
| gestao    | 8082 | Produtos e estoque |
| venda     | 8083 | Pedidos (chama gestao para baixar estoque) |
| relatorio | 8084 | Dashboard (consome eventos de venda/produto) |

---

## 1. Retry (retentativas)

Usa o `RetryTemplate` do **Spring Framework 7** (`org.springframework.core.retry`), já incluso no Spring Boot 4 (sem dependência extra). Backoff exponencial: **1 s → 2 s → 4 s** (máx. 10 s), 1 tentativa + 3 retentativas. Tudo configurável por variável de ambiente.

| Ponto crítico | Onde está o código | Comportamento |
|---|---|---|
| **API externa:** venda → gestao (baixar/repor estoque) | `venda/.../client/GestaoEstoqueClient.java` + `venda/.../resilience/ChamadaResiliente.java` | Repete em timeout, conexão recusada e **502/503/504**. **Não** repete 4xx nem 500 (a baixa de estoque não é idempotente: repetir poderia baixar duas vezes). |
| **API externa:** relatório → gestao e login (GET) | `relatorio/.../client/GestaoCatalogoClient.java`, `LoginClientesClient.java` | GET é idempotente: repete qualquer 5xx/timeout. |
| **Leitura das filas RabbitMQ** (relatório) | `relatorio/.../messaging/ConsumidorResiliente.java`, usado por `VendaEventoConsumer` e `ProdutoEventoConsumer` | Falhou ao processar? Tenta de novo com backoff. Esgotou? Publica a mensagem na **DLQ** (`<fila>.dlq`) com o erro no header `x-erro`, em vez de perder ou ficar em loop. |
| **Publicação no RabbitMQ** (venda e gestao) | `VendaPublisherImpl.java`, `ProdutoPublisherImpl.java` | Repete em erro de conexão/IO/timeout do broker. |
| **Proxy do front** (Vercel → gateway) | `frontend/api/[...path].ts` | GET repetido se o Render responder 502/503/504 (serviço "acordando"). |

Também foram adicionados **timeouts** no `RestTemplate` (5 s conexão / 15 s leitura): sem timeout uma chamada travada nunca falha e o Retry nunca age. Quando as tentativas acabam, a API responde **503** (`ServicoIndisponivelException`) em vez de 500.

**Justificativa técnica (para a apresentação):** no Render gratuito os serviços "dormem" e levam ~30–50 s para acordar, e o RabbitMQ/MongoDB em nuvem oscilam. Falhas assim são **transitórias**: repetir com espera crescente resolve sem intervenção e sem sobrecarregar o serviço (backoff). Só repetimos o que é seguro repetir (idempotente ou falha antes de processar), e o que esgota vai para a DLQ.

**Demonstração rápida do Retry:**
1. Suspenda o `doce-gestao` no painel do Render (ou rode local sem o gestao).
2. Faça uma compra: nos logs do `doce-venda` aparecem `[retry] baixar-estoque - tentativa 1 falhou ...`, 2, 3, e então a resposta **503**.
3. Religue o gestao durante as tentativas: a compra passa sozinha.
4. Fila: gere uma falha no consumidor (ex.: pare o banco) e veja `[retry] fila venda-events-relatorio ...` e depois a mensagem em `venda-events-relatorio.dlq` no painel do CloudAMQP.

## 2. Cookie no DuckDuckGo (e outros navegadores)

Site (`*.vercel.app`) e API (`*.onrender.com`) são domínios diferentes. Um cookie que a API define para outro domínio é **de terceiros**, e o DuckDuckGo (assim como Safari, Firefox e Brave) bloqueia por padrão — daí o login "não segurar".

**Solução:** o navegador **nunca fala com o Render**. Ele chama `/api/...` no próprio domínio da Vercel; a função `frontend/api/[...path].ts` repassa ao gateway e devolve o `Set-Cookie`. O cookie fica no domínio do site (**primeira parte**), com `HttpOnly; Secure; SameSite=Lax`, e funciona em qualquer navegador.

- Front: `VITE_API_URL=/api`.
- Vercel (servidor): `GATEWAY_URL=https://SEU-GATEWAY.onrender.com`.
- Back-end: `COOKIE_SECURE=true`, `COOKIE_SAMESITE=Lax` (padrão). Código em `login/.../configuration/AuthCookieFactory.java` (centraliza o cookie de login, cadastro e logout).
- Plano B (chamar o gateway direto, sem proxy): `COOKIE_SAMESITE=None`, `COOKIE_SECURE=true`, `COOKIE_PARTITIONED=true` + `APP_CORS_ORIGINS`. Funciona no Chrome/Edge, mas **não é garantido no DuckDuckGo** — por isso o proxy é o caminho recomendado.

## 3. Variáveis de ambiente e Secrets

Nada sensível fica no código. O segredo do JWT (antes escrito no código do gateway e do login) agora vem de `JWT_SECRET`; **sem ele os serviços não sobem** (falha rápida, de propósito). Lista completa em [`backend/.env.example`](backend/.env.example) e [`frontend/.env.example`](frontend/.env.example).

| Onde | Variável | Obs. |
|---|---|---|
| login, gateway | `JWT_SECRET` | ≥ 32 caracteres, **igual** nos dois. `openssl rand -base64 48` |
| login | `MONGODB_URI`, `COOKIE_SECURE`, `COOKIE_SAMESITE` | |
| gestao, venda, relatorio | `RABBITMQ_HOST/PORT/SSL/USER/PASSWORD/VHOST` | CloudAMQP: porta `5671`, SSL `true` |
| venda | `GESTAO_URL` | URL pública do gestao |
| relatorio | `GESTAO_URL`, `LOGIN_URL` | |
| gateway | `LOGIN_URL`, `GESTAO_URL`, `VENDA_URL`, `RELATORIO_URL`, `APP_CORS_ORIGINS` | |
| todos H2 | `H2_CONSOLE_ENABLED=false` | desliga o console do H2 em produção |
| Vercel | `VITE_API_URL=/api` (build) e `GATEWAY_URL` (servidor) | |
| GitHub (Secrets) | `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`, `RENDER_HOOK_GATEWAY/LOGIN/GESTAO/VENDA/RELATORIO` | usados pelo workflow |

## 4. Deploy (passo a passo)

### 4.1 Serviços de nuvem
1. **MongoDB Atlas:** crie o cluster gratuito, um usuário de banco e, em *Network Access*, libere `0.0.0.0/0` (o Render não tem IP fixo). Copie a connection string para `MONGODB_URI` (com `/fatec` no final).
2. **RabbitMQ Cloud (CloudAMQP):** crie a instância *Little Lemur* (grátis) e copie host, usuário, senha e vhost para as variáveis `RABBITMQ_*` (porta `5671`, SSL `true`).

### 4.2 Back-end no Render
1. No GitHub, cadastre os **Secrets** `DOCKERHUB_USERNAME` e `DOCKERHUB_TOKEN`. Dê push na `main`: o workflow `.github/workflows/ci-cd.yml` constrói e publica `doce-gateway`, `doce-login`, `doce-gestao`, `doce-venda` e `doce-relatorio` no Docker Hub (deixe os repositórios **públicos** ou configure credenciais no Render).
2. No Render: **New > Blueprint**, aponte para este repositório (usa `render.yaml`; troque antes `SEU_USUARIO_DOCKERHUB`). Preencha as variáveis `sync: false` pedidas. *(Se preferir manual: New > Web Service > Existing image, uma vez por serviço, com as mesmas variáveis.)*
3. Ordem das URLs: crie **login, gestao, venda, relatorio**; anote cada URL (`https://doce-xxx.onrender.com`); só então preencha `LOGIN_URL`, `GESTAO_URL`, `VENDA_URL`, `RELATORIO_URL` no **gateway** (e `GESTAO_URL`/`LOGIN_URL` em venda/relatório).
4. **Deploy automático:** em cada serviço, *Settings > Deploy Hook*, copie a URL e salve como Secret `RENDER_HOOK_<SERVICO>` no GitHub. A partir daí, cada push em `backend/**` publica a imagem nova e dispara o redeploy.

### 4.3 Front-end na Vercel
1. **Add New > Project**, importe o repositório e defina **Root Directory = `frontend`** (Framework: Vite).
2. *Environment Variables:* `VITE_API_URL=/api` e `GATEWAY_URL=https://doce-gateway.onrender.com`.
3. Deploy. Cada push na `main` gera novo deploy automaticamente (integração Git da Vercel).
4. Volte ao gateway no Render e coloque a URL da Vercel em `APP_CORS_ORIGINS`.

### 4.4 Validação online (checklist)
- [ ] Abrir o site da Vercel e ver o catálogo (GET público via `/api`).
- [ ] Cadastrar e fazer login → recarregar a página e continuar logado (`/me`). **Repetir no DuckDuckGo.**
- [ ] Logar como admin, criar produto → evento chega no relatório (log `[relatorio] Novo produto cadastrado`).
- [ ] Fazer compra como cliente → estoque baixa, pedido avança de status, dashboard do admin atualiza.
- [ ] Painel do CloudAMQP: filas `venda-events-relatorio` e `produto-events-relatorio` consumindo; DLQs vazias.
- [ ] Demonstrar o Retry (seção 1) e o deploy automático (alterar um texto, `git push`, ver Actions → Render/Vercel).

> Plano gratuito do Render: a **primeira** requisição após ~15 min parada leva 30–50 s. Abra o site e os serviços 2 minutos antes da apresentação.

## 5. Rodar localmente

```bash
export JWT_SECRET="$(openssl rand -base64 48)"      # obrigatório (gateway e login)
# MongoDB em localhost:27017 e RabbitMQ em localhost:5672 (guest/guest)
# em cada módulo: cd backend/<servico>[/springframework] && mvn spring-boot:run
cd frontend && cp .env.example .env && npm install && npm run dev   # http://localhost:5173
```

## 6. Pontos de atenção (leia antes de apresentar)

- **Compilação:** as alterações de Retry/cookie/variáveis foram escritas e revisadas sem acesso ao Maven, então rode `mvn -DskipTests package` em cada serviço (o workflow já faz isso) e ajuste algo se o compilador reclamar.
- **Dados do H2:** o disco do Render é efêmero; produtos/vendas/relatório **voltam ao zero** a cada deploy ou reinício. Só o login (MongoDB Atlas) persiste. Para persistir, aponte `DB_URL`/`DB_USER`/`DB_PASSWORD` para um banco gerenciado.
- **Microsserviços públicos:** no Render, gestao/venda/relatório/login têm URL pública e confiam nos headers `X-User-*` que só o gateway deveria enviar. Em produção real, use *Private Services* (rede interna do Render) e deixe só o gateway público.
- **Código de admin no front:** `DOCE2025` (em `frontend/src/api.ts`) é só uma trava visual — qualquer pessoa pode se cadastrar como `ADMIN` chamando a API direto. O ideal é validar um código secreto (`ADMIN_SIGNUP_CODE`) no `login-service`.
- **Filas já existentes:** as DLQs são filas novas (`*.dlq`); as filas originais não mudaram, então não há conflito com filas já criadas.
