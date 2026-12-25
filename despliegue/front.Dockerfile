# syntax=docker/dockerfile:1
# Imagen del front en modo monolito: se compila y la sirve nginx, que además pasa /api al backend. El contexto es
# frontend/. TODAVÍA NO SIRVE: falta lo que dice docs/despliegue.md, "El front". No se construyó nunca.

FROM node:22-alpine AS build
# Configuración de compilación de angular.json. Tiene que juntar "production" y el modo monolito en una sola.
ARG FRONT_CONFIGURATION=monolith-produccion
WORKDIR /src
# La librería de componentes se usa desde el código de al lado, no desde un registro: se compila primero.
COPY ui-kit ui-kit
RUN --mount=type=cache,target=/root/.npm cd ui-kit && npm ci --ignore-scripts && npm run build
# El postinstall de la aplicación (fuente de Monaco) necesita su script antes de instalar.
COPY app/package.json app/
COPY app/scripts/patch-monaco-codicon-font.mjs app/scripts/
# La aplicación no tiene package-lock.json: "npm install" y no "npm ci".
RUN --mount=type=cache,target=/root/.npm cd app && npm install --no-audit --no-fund
COPY app app
RUN cd app && npx ng build --configuration "$FRONT_CONFIGURATION"

# nginx sin privilegios: corre como un usuario común y escucha en el 8080.
FROM nginxinc/nginx-unprivileged:1.27-alpine
COPY --from=build /src/app/dist/app/browser /usr/share/nginx/html
COPY --from=despliegue nginx.conf.template /etc/nginx/templates/default.conf.template
ENV NGINX_ENVSUBST_FILTER=^AULAQUEST_ \
    AULAQUEST_BACKEND=http://backend:8080
EXPOSE 8080
