# syntax=docker/dockerfile:1
# Imagen del front en modo monolito: se compila y la sirve nginx, que además pasa /api al backend. El contexto es
# frontend/. Las pantallas entran a develop de a partes: qué hay y qué falta está en docs/despliegue.md, "El front".

FROM node:22-alpine AS build
# Configuración de compilación de angular.json: la de producción con el modo monolito.
ARG FRONT_CONFIGURATION=monolith-produccion
WORKDIR /src
# La librería de componentes se usa desde el código de al lado, no desde un registro: se compila primero.
COPY ui-kit ui-kit
RUN --mount=type=cache,target=/root/.npm cd ui-kit && npm ci --ignore-scripts && npm run build && rm -rf node_modules
# El postinstall de la aplicación (fuente de Monaco) necesita su script antes de instalar.
COPY app/package.json app/package-lock.json app/
COPY app/scripts/patch-monaco-codicon-font.mjs app/scripts/
# "--install-links" copia la librería como un paquete más. Enlazada, resuelve su propio Angular y la compilación
# falla con dos copias (TS2551 en los INPUT_SIGNAL).
RUN --mount=type=cache,target=/root/.npm cd app && npm ci --install-links --no-audit --no-fund
COPY app app
RUN cd app && npx ng build --configuration "$FRONT_CONFIGURATION"

# nginx sin privilegios: corre como un usuario común y escucha en el 8080.
FROM nginxinc/nginx-unprivileged:1.27-alpine
COPY --from=build /src/app/dist/app/browser /usr/share/nginx/html
COPY --from=despliegue nginx.conf.template /etc/nginx/templates/default.conf.template
ENV NGINX_ENVSUBST_FILTER=^AULAQUEST_ \
    AULAQUEST_BACKEND=http://backend:8080
EXPOSE 8080
