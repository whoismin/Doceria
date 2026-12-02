# ---------- Etapa 1: build do React (Vite) ----------
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# O front chama "/api/..." (mesmo domínio). O nginx abaixo repassa ao gateway.
# VITE_API_URL é lido NO BUILD; não coloque segredos aqui.
ARG VITE_API_URL=/api
ENV VITE_API_URL=$VITE_API_URL
RUN npm run build

# ---------- Etapa 2: nginx servindo o site + proxy /api -> gateway ----------
FROM nginx:1.27-alpine
# Render injeta PORT em tempo de execução; localmente usa 80.
ENV PORT=80
# GATEWAY_URL (obrigatória, em runtime): ex. https://doce-gateway.onrender.com
# O template é processado na subida do container (envsubst do próprio nginx).
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
