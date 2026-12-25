# Poner AulaQuest en producción

Sin GitHub Actions: las imágenes se arman con Docker en tu máquina o en el servidor, desde el repositorio. Todo lo de
acá es para preparar; nada se hizo todavía en un servidor real.

Son tres contenedores: la base (PostgreSQL), el backend y la web (nginx). Solo la web se publica; la web le pasa al
backend lo que empieza con `/api`. Los archivos están en `despliegue/`.

La web que arman trae el front en modo monolito: qué pantallas tiene y qué conviene probar antes está en "El front", al
final.

## Qué necesita el servidor

- Linux de 64 bits con Docker y Docker Compose al día (se probó con 5.5). Los comandos `docker` de esta guía son los mismos en
  PowerShell y en bash.
- 4 GB de memoria como mínimo. Si las imágenes se arman ahí, 6 GB o memoria de intercambio.
- Disco: unos 10 GB para Docker más lo que ocupen la base y los archivos subidos (hasta 500 MB por cohorte). La
  aplicación deja de aceptar subidas cuando en el disco de los archivos queda libre menos del 10 % **y** menos de 5 GB.
- Una dirección con **HTTPS**. Sin HTTPS no se puede entrar: el navegador descarta las cookies de sesión. Este compose
  no lo trae: la web escucha solo en la propia máquina (puerto 8080) y delante va un proxy que ponga el certificado.
- Un servidor de correo (SMTP con STARTTLS). Por correo salen las activaciones y el código para entrar.

## Antes de la primera instalación

1. Cloná el repositorio y parate en el commit que vas a instalar. Tiene que ser uno de `main` con el gate en verde.
2. Copiá `despliegue/.env.example` **fuera del repositorio** y completalo.
3. Generá las claves. En PowerShell:

   ```powershell
   function Azar { $b = New-Object byte[] 32
     [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b) }
   "AULAQUEST_DB_PASSWORD='$(Azar)'"
   "AULAQUEST_JWT_SECRET='$(Azar)'"
   "AULAQUEST_CHAT_ENCRYPTION_KEYS=k1:$(Azar)"
   "AULAQUEST_CHAT_ENCRYPTION_ACTIVE_KEY=k1"
   ```

   **Guardá una copia de ese archivo fuera del servidor.** Si se pierde la clave del chat, los mensajes no se pueden
   leer nunca más.
4. `AULAQUEST_VERSION` es el hash corto del commit: `git rev-parse --short HEAD`.
5. Definí un atajo para no repetir lo largo (vale mientras dure la ventana):

   ```powershell
   $env:AULAQUEST_ENV = 'C:\ruta\fuera\del\repo\aulaquest.env'
   function dc { docker compose --env-file $env:AULAQUEST_ENV -f despliegue/compose.yaml @args }
   ```

## Primera instalación

```powershell
docker volume create aulaquest-prod-base
docker volume create aulaquest-prod-archivos
dc build
dc run --rm --no-deps --entrypoint mkdir backend /datos/archivos
dc up -d
dc ps
```

- Los dos volúmenes se crean a mano a propósito: así `dc down -v` no los puede borrar.
- El `mkdir` crea la carpeta de los archivos. **Si te lo saltás, la aplicación arranca igual con los archivos apagados**
  (503 al subir) y lo dice en el log.
- En una instalación vacía el log trae un `WARN` "No se pudo revisar la carpeta de archivos al arrancar" (todavía no hay
  ninguna organización). No es un problema.
- `dc ps` tiene que mostrar los tres en `healthy`. Si el backend no llega, `dc logs backend` dice qué variable falta.

### Primer administrador

```powershell
dc run --rm backend `
  "--aulaquest.identity.first-admin.organization=escuela-demo" `
  "--aulaquest.identity.first-admin.name=Escuela de ejemplo" `
  "--aulaquest.identity.first-admin.email=direccion@escuela.test" `
  "--aulaquest.identity.first-admin.first-names=Nombre" `
  "--aulaquest.identity.first-admin.last-names=Apellido"
```

Con los datos verdaderos. Imprime el enlace para elegir la clave y termina; el detalle está en
`backend/README.md`, "Primer administrador". Usá siempre `--rm`: el enlace queda en el registro del contenedor.

## Actualizar a una versión

1. **Hacé una copia** (ver "Copia diaria"). Es la única forma de volver atrás.
2. Traé el código y mirá si la versión nueva cambia la base:

   ```powershell
   git fetch
   git diff --stat <commit que corre> <commit nuevo> -- backend/src/main/resources/db/migration
   git checkout <commit nuevo>
   ```

3. Cambiá `AULAQUEST_VERSION` en tu archivo por el hash nuevo.
4. `dc build` y después `dc up -d`. Hay uno o dos minutos sin servicio.
5. `dc ps` y `dc logs backend`: que esté `healthy` y sin `ERROR`.

No borres las imágenes de la versión anterior hasta estar conforme (`docker images aulaquest-backend`).

**Si el backend no arranca y el log dice `Detected resolved migration not applied to database`:** la versión nueva trae
un cambio de base con fecha anterior al último que ya estaba aplicado (pasa cuando dos ramas entran en otro orden). La
base no se tocó. Volvé a la versión anterior (abajo, caso sin cambios de base) y avisá antes de seguir.

### Armar las imágenes en tu máquina en vez de en el servidor

```powershell
dc build
docker save -o aulaquest.tar aulaquest-backend:<versión> aulaquest-web:<versión>
```

Pasá `aulaquest.tar` al servidor y allá `docker load -i aulaquest.tar`. El servidor necesita igual la carpeta
`despliegue/` y tu archivo de variables.

## Volver atrás

**Flyway no deshace cambios de base.** Depende de lo que haya mostrado el `git diff` de la actualización.

**Si no cambió nada de la base:** poné el hash anterior en `AULAQUEST_VERSION`, `git checkout` de ese commit y
`dc up -d`. No se pierde nada.

**Si cambió la base:** hay que restaurar la copia que hiciste antes de actualizar. **Se pierde todo lo cargado desde
esa copia.** Poné el hash anterior, `git checkout` de ese commit y seguí con "Restaurar una copia".

## Restaurar una copia

Hacé primero una copia del estado actual, aunque esté mal: lo que sigue borra la base.

```powershell
$copia = 'D:\copias\aulaquest'                      # la carpeta de destino de copia.ps1
$volcado = "$copia\base\aulaquest-AAAAMMDD-HHMM.dump"  # el que vas a restaurar
dc stop web backend
dc cp $volcado postgres:/tmp/aulaquest.dump
dc exec -T postgres sh -c 'dropdb --force -U $POSTGRES_USER $POSTGRES_DB && createdb -U $POSTGRES_USER $POSTGRES_DB && pg_restore --exit-on-error --no-owner -U $POSTGRES_USER -d $POSTGRES_DB /tmp/aulaquest.dump'
```

Si el último comando falla, no sigas: la base quedó a medias y hay que repetirlo.

Después los archivos, en una carpeta vacía (la actual queda guardada al lado):

```powershell
dc run --rm --no-deps --entrypoint sh backend -c 'mv /datos/archivos /datos/archivos.antes-$(date +%Y%m%d%H%M) && mkdir /datos/archivos'
dc cp "$copia\archivos\." backend:/datos/archivos
dc run --rm --no-deps --user root --entrypoint chown backend -R aulaquest:aulaquest /datos
```

El último es obligatorio: lo copiado queda a nombre de otro usuario y la aplicación no lo puede leer.

**Apartá los archivos que la base restaurada no conoce.** La copia guarda también lo que la aplicación ya había
borrado; con eso adentro, la limpieza nocturna frena. Se mueven, no se borran:

```powershell
dc cp despliegue/conocidos.sql postgres:/tmp/conocidos.sql
dc exec -T postgres sh -c 'psql -At -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB -f /tmp/conocidos.sql -o /tmp/conocidos.txt'
dc cp postgres:/tmp/conocidos.txt conocidos.txt
dc cp conocidos.txt backend:/datos/conocidos.txt
dc run --rm --no-deps --entrypoint sh backend -c 'test -s /datos/conocidos.txt || exit 1; mkdir -p /datos/apartados; for f in /datos/archivos/??/*; do test -f $f || continue; grep -qx ${f##*/} /datos/conocidos.txt || mv $f /datos/apartados/; done'
Remove-Item conocidos.txt
```

Si el último sale con error, la consulta no devolvió nada: es normal solo si nunca se subió un archivo.

```powershell
dc up -d
```

Entrá, abrí una cohorte y bajá un archivo. Si el log dice que faltan archivos que se están usando, la copia de la
carpeta no es la de esa base.

## Copia diaria

```powershell
.\despliegue\copia.ps1 -EnvFile $env:AULAQUEST_ENV -Destino D:\copias\aulaquest
```

Deja un volcado de la base con fecha en `base\` y suma los archivos en `archivos\`. Sale con 1 si algo falla.

- Programala todos los días (Programador de tareas, o `cron` con `pwsh` en Linux) y que **avise si falla**.
- El script **no saca la copia del servidor ni la cifra**. Eso hay que sumarlo: una copia en el mismo disco no sirve si
  se rompe el disco.
- Borrá los volcados viejos cada tanto. En `archivos\` no borres nada con menos de un mes.
- Probá restaurar una vez antes de confiar en la copia.

## Lo que tenés que decidir

1. **Dónde corre** y con qué dirección (dominio).
2. **Quién pone el HTTPS:** un proxy en el mismo servidor (nginx, Caddy, el del proveedor) o uno de afuera. Si está en
   otra máquina, poné su dirección en `AULAQUEST_PROXY_EXTERNO` y que pueda llegar a la web (`AULAQUEST_WEB_ESCUCHA`).
   El proxy tiene que mandar `X-Forwarded-For`.
3. **Qué correo** se usa y con qué remitente.
4. **Dónde van las copias**, cómo se cifran, cuánto se guardan y quién mira que hayan salido.
5. **Hora de la limpieza de archivos:** hoy 3:30 en hora UTC.
6. **Dónde se arman las imágenes:** en el servidor (necesita más memoria y sale a bajar dependencias) o en tu máquina.
7. **Cambios de base fuera de orden:** hoy el arranque se frena (arriba). Se puede permitir
   (`SPRING_FLYWAY_OUT_OF_ORDER=true`) o exigir que cada versión solo sume cambios más nuevos. No está decidido.
8. Si se usan **GitHub** (entregas prácticas) e **IA**: apagados mientras no se pongan sus variables
   (`backend/src/main/resources/application.yml`).

No incluye el **worker de corrección** (`grader/`): todavía no se habilita en producción (`PLAN.md` §11 n.º 616).

## El front

`dc build` arma la web con `despliegue/front.Dockerfile`: compila primero la librería `frontend/ui-kit` y después la
aplicación con la configuración `monolith-produccion` (la de producción, en modo monolito).

**No despliegues la web hasta que entre `front-textos` (T40).** Sin esa rama, las pantallas del modo monolito muestran
claves de traducción crudas (por ejemplo, `auth.monolith.accounts.title`) en lugar de los textos.

**Qué sirve esa imagen:** las pantallas conectadas al monolito (el detalle, en `docs/specs/front-monolito/tareas.md`):
entrar, activar la cuenta, registrarse e inscribirse con código, términos, administración de cuentas, parámetros y
ajustes, cursos y sus secciones, banco de preguntas, desafíos, camino, billetera y tienda, notas y progreso,
participantes, comunidad, avisos y chat. Lo que el monolito no tiene se oculta.

Antes de abrirla a los usuarios, probá con correo real la activación de la cuenta (incluido el enlace del primer
administrador): los recorridos del front se hicieron con cuentas de prueba ya activadas.

Cosas a saber:

- Los valores de esta imagen están en `frontend/app/src/environments/environment.monolith-produccion.ts`, y no en
  `environment.production.ts` (que es del sistema viejo). Van vacíos el inicio con Google (oculto en modo monolito) y la
  dirección del servidor MCP, y la ayuda usa las guías escritas en el front. El tutorial de acceso para agentes muestra
  esa dirección vacía: el monolito no tiene servidor MCP.
- La librería se instala copiada (`--install-links`). Enlazada trae un segundo Angular y la compilación falla.
- `frontend/app/package-lock.json` fija las versiones. Si cambian las dependencias del front o las de `ui-kit`, hay que
  regenerarlo, con la librería ya compilada: `npm install --install-links`.
- `frontend/app/Dockerfile` es del sistema viejo y no se usa acá.
