# ---- build (Vite) ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
# O navegador chama /api no proprio dominio; o nginx repassa ao gateway
ARG VITE_API_URL=/api
ENV VITE_API_URL=$VITE_API_URL
RUN npm run build

# ---- runtime (nginx) ----
FROM nginx:1.27-alpine
# valores padrao; no Render, defina GATEWAY_URL e GATEWAY_HOST se precisar
ENV PORT=80 \
    GATEWAY_URL=https://doce-gateway.onrender.com \
    GATEWAY_HOST=doce-gateway.onrender.com
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80