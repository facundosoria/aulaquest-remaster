# syntax=docker/dockerfile:1
# Imagen del monolito. El contexto es backend/ (lo pone despliegue/compose.yaml). No lleva secretos: todo llega por
# variables al arrancar. Los tests no corren acá: se despliega un commit que ya pasó el gate (docs/despliegue.md).

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
# /datos es el punto de montaje del volumen de archivos. La carpeta de adentro (/datos/archivos) NO se crea acá: se
# crea a mano en la primera instalación, para que un volumen vacío o sin montar se note (backend/README.md, "Archivos").
RUN addgroup -S -g 10001 aulaquest && adduser -S -u 10001 -G aulaquest aulaquest \
    && mkdir /datos && chown aulaquest:aulaquest /datos
WORKDIR /app
COPY --from=build /src/target/aulaquest-backend-*.jar app.jar
USER aulaquest
EXPOSE 8080
# Argumentos después del nombre de la imagen van a la aplicación (primer administrador).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
