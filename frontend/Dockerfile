# Imagen del frontend en dos etapas:
#   1. Node compila React + TypeScript a ficheros estáticos (carpeta dist).
#   2. Nginx sirve esos ficheros y reenvía /api al backend.

FROM node:26-alpine AS compilacion
WORKDIR /fuente
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build


FROM nginx:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=compilacion /fuente/dist /usr/share/nginx/html
EXPOSE 80
