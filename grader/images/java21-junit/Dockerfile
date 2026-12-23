# La imagen del perfil java21-junit: un JDK 21, la consola de JUnit y el corredor compilado desde sus fuentes
# (PLAN.md §11 n.º 397). Todo lo que baja va fijado: la base por digest y la consola por su SHA-256. No lleva la línea
# "syntax=": bajaría de una etiqueta que se mueve el programa que lee este archivo; lo lee el BuildKit de la máquina.
# Desde grader/:  docker build -f images/java21-junit/Dockerfile -t aulaquest-grader/java21-junit:local .
# No se publica en ningún registro.

FROM eclipse-temurin@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
COPY src/main/java/com/aulaquest/grader/runner /src/com/aulaquest/grader/runner
RUN javac --release 21 -Xlint:all -Werror -d /classes /src/com/aulaquest/grader/runner/*.java

FROM eclipse-temurin@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d
ADD --chmod=0444 --checksum=sha256:7c6968cbcaf4301c729f202b23b7d736c5d88be625fc7d27ad5d746146a8bc28 \
    https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.14.4/junit-platform-console-standalone-1.14.4.jar \
    /libs/junit-platform-console-standalone.jar
COPY --from=build /classes /opt/grader
# /libs queda de root y de solo lectura para el alumno; la raíz del contenedor entera va de solo lectura.
RUN chmod -R a=rX /libs /opt/grader
# Ningún programa de la base cambia de usuario o de grupo al correr.
RUN find / -xdev -type f -perm /6000 -exec chmod a-s {} +
USER 1000:1000
ENTRYPOINT ["java", "-Xmx96m", "-XX:+UseSerialGC", "-XX:+DisableAttachMechanism", "-XX:-UsePerfData", \
    "-cp", "/opt/grader", "com.aulaquest.grader.runner.Runner"]
