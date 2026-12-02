# ---- build (Vite) ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG VITE_API_URL=/api
ENV VITE_API_URL=$VITE_API_URL
RUN npm run build

# ---- runtime (nginx) ----
FROM nginx:1.27-alpine
ENV PORT=80 \
    GATEWAY_URL=https://doce-gateway.onrender.com \
    GATEWAY_HOST=doce-gateway.onrender.com
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
