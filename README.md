# SICA 4FN — Sistema Integrado de Control de Acceso (Complejo Empresarial Zona Acme)

**SICA** es una aplicación de escritorio corporativa desarrollada en **Java 17** y **JavaFX 17** bajo **Arquitectura Hexagonal (Puertos y Adaptadores)** y respaldada por **MySQL 8.4 en Aiven Cloud** normalizado hasta la **Cuarta Forma Normal (4FN)**. Moderniza y automatiza el control de acceso peatonal y vehicular del Complejo Empresarial *Zona Acme* mediante códigos QR, reconocimiento facial biométrico en vivo, sincronización multi-PC en tiempo real, permisos RBAC y auditoría inmutable.

---

## Características Principales

- **Escáner Dual en Vivo (QR + Biometría Facial 256D):** Lectura simultánea con **OpenCV** y **ZXing** desde cámara física o desde archivo de imagen (`.jpg` / `.png`), con autocompletado inteligente y opción de ingreso automático.
- **Control Anti-Passback:** Impide mediante función SQL (`fn_tiene_visita_abierta`) que una misma persona registre un segundo ingreso mientras ya figura `"Dentro"` del complejo.
- **Sincronización Multi-PC en Tiempo Real:** Patrón `Observer` + hilo *daemon* de *polling* configurable (`3 s` por defecto) que actualiza automáticamente el Dashboard, el contador de aprobaciones y la barra *ticker* inferior en todas las estaciones conectadas.
- **Seguridad RBAC Dinámica:** Menú lateral y casos de uso protegidos según los roles y permisos granulares almacenados en base de datos.
- **Credenciales Temporales QR y SMTP:** Generación de tokens (`PIN`, `Código QR`, `Código de Barras`) con vigencia controlada directamente en el reloj del servidor MySQL, cuenta regresiva visual, exportación a `.PNG` y envío por correo con **Jakarta Mail**.
- **Protocolo de Evacuación PDF y Alertas Sonoras:** Exportación inmediata del listado oficial de personas en sitio con **OpenPDF** y síntesis de alertas acústicas diferenciadas (acceso concedido, denegado, persona prohibida y evacuación).
- **Base de Datos en 4FN + Auditoría Inmutable:** Separación estricta de dependencias multivaluadas (teléfonos y correos de contactos corporativos, vehículos por persona y visita) y bitácora JSON de cada operación crítica.

---

## Stack Tecnológico y Arquitectura

| Capa / Componente | Tecnología |
|---|---|
| Lenguaje | Java 17 (`release 17`, compatible con JDK 17 y JDK 21) |
| Interfaz Gráfica | JavaFX 17.0.12 + AtlantaFX (`PrimerLight`) + Ikonli MaterialDesign2 + fuente `Inter` embebida |
| Visión Artificial y QR | OpenCV `4.9.0-0` (`org.openpnp`) + Google ZXing `3.5.3` |
| Base de Datos y Pool | MySQL 8.4 (Aiven Cloud SSL) + MySQL Connector/J `9.2.0` + HikariCP `5.1.0` |
| Reportes y Correo | OpenPDF `2.0.3` + Jakarta Mail `2.0.3` |
| Pruebas | JUnit Jupiter `5.10.2` |

### Estructura del Proyecto (Arquitectura Hexagonal)

```text
proyecto_final/
├── DataBase/
│   ├── schema.sql                  # Esquema relacional en 4FN, índices, vistas y funciones SQL
│   └── data.sql                    # Datos semilla (20 registros por catálogo/entidad)
├── src/main/java/com/zonaacme/sica/
│   ├── Main.java                   # Punto de entrada (lanzador indirecto JavaFX)
│   ├── config/                     # AppConfig (Singleton) y SicaApplicationContext (Composition Root)
│   ├── domain/                     # Entidades puras (Builders) e interfaces de Repositorio
│   ├── application/                # Casos de Uso, Puertos de salida, Strategy de validación y Observer
│   └── infrastructure/
│       ├── database/               # Pool HikariCP hacia Aiven Cloud (zona horaria -05:00)
│       ├── persistence/            # Adaptadores JDBC 4FN
│       ├── hardware/               # Cámara OpenCV, Biometría Facial 256D, ZXing QR y Audio
│       ├── service/                # Exportador OpenPDF y Notificador SMTP Gmail
│       └── ui/                     # Vistas JavaFX 17 y componentes visuales reutilizables
└── src/main/resources/
    ├── config.properties           # Configuración activa de BD, SMTP y polling
    ├── config.properties.example   # Plantilla de configuración
    ├── css/sica-theme.css          # Hoja de estilos corporativa
    └── fonts/                      # Familia tipográfica Inter (.ttf)
```

### Patrones de Diseño Implementados
1. **Singleton:** `AppConfig`, `DatabaseConnectionPool` y `SesionUsuario`.
2. **Builder:** Construcción fluida e inmutable de `Visita` y `BitacoraAuditoria`.
3. **Strategy:** `ValidadorAccesoContext` delegando en `ValidacionPorDocumentoStrategy`, `ValidacionPorTokenStrategy` y `ValidacionBiometricaStrategy`.
4. **Observer:** `SincronizadorEstadoService` notificando cambios de aforo y solicitudes pendientes a `MainShellView`, `DashboardAforoView` y `AprobacionesPendientesView`.

---

## Instalación, Configuración y Ejecución

### 1. Requisitos Previos
- **JDK 17** o superior instalado (`java -version` y `javac -version`).
- Conexión a Internet activa para conectar con **Aiven Cloud MySQL** por SSL.
- *(Opcional)* Cámara web USB o integrada. Si el equipo no cuenta con cámara física, el sistema permite validar y enrolar rostros o códigos QR cargando imágenes `.jpg` / `.png`.

### 2. Configurar `config.properties`
Verifica el archivo `src/main/resources/config.properties` (puedes guiarte por `config.properties.example`):

```properties
db.url=jdbc:mysql://<HOST_AIVEN>:<PUERTO>/defaultdb?sslMode=REQUIRED&useUnicode=true&characterEncoding=UTF-8&serverTimezone=America/Bogota
db.user=avnadmin
db.password=<TU_PASSWORD_DE_AIVEN>
mail.smtp.host=smtp.gmail.com
mail.smtp.port=587
mail.user=
mail.password=
polling.interval.seconds=3
```
> **Nota SMTP:** Si deseas enviar credenciales QR por correo real, coloca tu correo de Gmail en `mail.user` y una *Contraseña de Aplicación* de 16 caracteres en `mail.password`. Si los dejas vacíos, el módulo funcionará en modo local permitiéndote generar y guardar el código QR en `.PNG`.

### 3. Cómo Ejecutar la Aplicación

**Opción A — Desde tu IDE (VS Code, IntelliJ IDEA, NetBeans, Antigravity):**
1. Abre el archivo **`src/main/java/com/zonaacme/sica/Main.java`** *(usa siempre `Main.java` y no `SicaJavaFxApp.java` directamente para cargar el runtime de JavaFX sin requerir `module-info.java`)*.
2. Haz clic en **Run**.

**Opción B — Desde la Terminal con Maven:**
```powershell
# Con Maven Wrapper en Windows
.\mvnw.cmd javafx:run

# O con Maven instalado globalmente
mvn javafx:run
```

> **Importante al reiniciar tras cambios:** Si modificas `config.properties` o recompilas el proyecto, cierra completamente la ventana de la aplicación con la **`X`** antes de volver a ejecutarla (el botón *"Cerrar sesión"* solo regresa al Login dentro del mismo proceso Java).

---

## Guía Paso a Paso para Usar SICA Correctamente

### Paso 1: Iniciar Sesión (Credenciales de Prueba RBAC)
En la pantalla de Login espera a que el indicador confirme **`● Conectado a Aiven MySQL 8.4 (SSL)`**. Para todos los usuarios de prueba la contraseña es:

```text
$2a$10$hash...
```
*(Por comodidad ya viene precargada en el formulario de inicio).*

Puedes probar distintos perfiles de permisos con estos correos:

| Correo Electrónico | Rol Asignado | Módulos y Permisos Habilitados (RBAC) |
|---|---|---|
| `admin@zonaacme.com` | **Superusuario** | **Los 6 módulos completos** + todas las acciones (altas, bloqueo, PDF evacuación, bitácora) |
| `nrios@gerencia.com` | **Administrador del Complejo** | **Los 6 módulos completos** + todas las acciones |
| `cruiz@seguridad.com` | **Supervisor de Seguridad** | **4 módulos:** Dashboard (con PDF evacuación y salidas), Portería, Personas/Empresas *(solo consulta y bloqueo)*, Incidentes *(sin bitácora)* |
| `jdiaz@seguridad.com` | **Guarda de Entrada Principal** | **3 módulos:** Dashboard *(con salidas, sin PDF evacuación)*, Portería, Incidentes *(sin bitácora)* |
| `agomez@empresa1.com` | **Funcionario RRHH** | **4 módulos:** Dashboard *(solo lectura)*, Aprobaciones, Personas/Empresas *(altas y biometría, sin bloqueo)*, Tokens/QR |
| `lperez@logistica.com` | **Gerente de Empresa** | **3 módulos:** Dashboard *(solo lectura)*, Aprobaciones, Tokens/QR |
| `fmorales@auditoria.com` | **Auditor Externo** | **2 módulos (100% solo lectura):** Dashboard, Incidentes & Bitácora de Auditoría *(sin crear incidentes)* |

---

### Paso 2: Monitorear el Aforo y Liberar Salidas (`Dashboard & Aforo`)
1. Al ingresar verás los **3 KPIs en tiempo real**, la animación de **Flujo en vivo de portería**, las barras horizontales de **Aforo por empresa** y el gráfico *donut* de **Distribución por tipo de persona**.
2. En la tabla inferior **Personas actualmente en sitio** puedes filtrar por nombre, documento o empresa.
3. Haz clic en **`Registrar salida`** sobre cualquier fila para marcar inmediatamente la salida de esa persona *(esto es indispensable antes de volver a darle ingreso a esa misma persona debido al control **Anti-Passback**)*.
4. En caso de emergencia, pulsa el botón rojo **`Reporte evacuación PDF`**, confirma el diálogo y elige dónde guardar el documento oficial listo para verificación en el punto de encuentro (se activará también la alarma sonora de evacuación).

---

### Paso 3: Enrolar tu Rostro o Gestionar Perfiles (`Personas & Empresas`)
Para que el reconocimiento facial en vivo identifique tu propio rostro:
1. Entra a **`Personas & Empresas`** → pestaña **Personas y estado de acceso**.
2. **Opción A (Actualizar una persona existente):** Haz clic sobre una fila de la tabla (por ejemplo, `Sebastian Chaves` o `Alberto Ruiz`) para seleccionarla.
3. **Opción B (Persona nueva):** Llena *Nombre completo*, *Documento*, selecciona *Empresa* y *Tipo*.
4. En la franja **Enrolar biometría**:
   - Pulsa **`Capturar rostro con cámara`** mirando de frente y con buena iluminación *(la aplicación descarta los primeros cuadros mientras la cámara ajusta exposición y guarda automáticamente el vector facial `Rostro 256D` en Aiven)*; **o**
   - Pulsa **`Cargar foto (.jpg/.png)`** y selecciona una fotografía frontal clara.
5. Si era una persona nueva, finaliza haciendo clic en **`Registrar persona`**.
6. Desde la columna **Control** puedes **`Bloquear`** (cambia a *Prohibición Definitiva*) o **`Reactivar`** el acceso de cualquier persona en tiempo real.
7. En la segunda pestaña **Empresas y contactos corporativos** puedes crear nuevas empresas y asociarles contactos con teléfonos y correos normalizados en 4FN.

---

### Paso 4: Emitir y Probar un Código QR (`Tokens & Códigos QR`)
Sigue este orden exacto para generar y validar un código QR sin tropiezos:
1. Primero revisa en el **Dashboard** qué persona **NO** esté actualmente `"Dentro"` (o regístrale salida desde el Dashboard). Por ejemplo:
   - La **Visita `1`** pertenece a *Sebastian Chaves* (está *Fuera*).
   - La **Visita `3`** pertenece a *Camila Londoño* (está *Fuera*).
   - La **Visita `4`** pertenece a *Daniela Vargas* (si aparece en el Dashboard como *Dentro*, regístrale salida primero para que Anti-Passback permita su nuevo ingreso).
2. Ve a **`Tokens & Códigos QR`**:
   - En **ID de visita** escribe el número de visita (ej. `1`, `3` o `4`).
   - En **Tipo de token** deja `2 - Codigo_QR`.
   - En **Vigencia (min)** escribe `120` (o los minutos deseados).
   - Haz clic en **`Generar token y código QR`**.
3. Verás a la derecha el código QR generado, el código alfanumérico (`QR-...`) y el anillo de cuenta regresiva activo.
4. Pulsa **`Guardar imagen QR (.PNG)`** y guárdalo en tu equipo *(usa siempre el `.PNG` recién generado; cada código QR es de **un solo uso** y pasa a estado `Usado` tras registrar el ingreso)*.
5. En la sección **3. Consultar estado de un token** puedes pulsar **`Validar estado`** para confirmar que aparece como **`Vigente`**.

---

### Paso 5: Validar Ingresos y Salidas en Portería (`Portería & Escáner QR`)
Tienes **3 formas** de validar el acceso en Portería:

1. **Con Cámara Física en Vivo (QR o Reconocimiento Facial):**
   - Haz clic en **`Iniciar cámara`**.
   - Encuadra tu rostro enrolado (superando el `72%` de similitud) o muestra el código QR frente a la lente.
   - Verás que los campos del formulario y la tarjeta **Persona detectada (pre-validación)** se autocompletan solos.
   - Marca la casilla **`Dar entrada automática al detectar`** si deseas que el ingreso se registre sin hacer clic manual, o pulsa **`Validar y registrar ingreso`**.
   - Recuerda pulsar **`Detener cámara`** al terminar (o el sistema la apagará automáticamente al cambiar de módulo o cerrar sesión).

2. **Desde Fotografía en Disco (ideal si no tienes webcam o tienes el `.PNG` del QR):**
   - Haz clic en **`Validar desde foto`** y selecciona el archivo `.PNG` del QR recién generado o una foto `.JPG`/`.PNG` de un rostro enrolado.
   - Una vez pre-validada la persona en verde, haz clic en **`Validar y registrar ingreso`**.

3. **Por Documento, PIN o Vector Demo:**
   - **Ingreso permitido manual:** Selecciona `Manual_Documento`, escribe `1098000111` (*Sebastian Chaves*, activo) y pulsa **`Validar y registrar ingreso`**.
   - **Prueba de alerta por persona bloqueada:** Escribe `1098001666` (*Pablo Emilio*, con *Prohibición Definitiva*) y pulsa **`Validar y registrar ingreso`** para verificar el bloqueo y la alarma sonora de seguridad.
   - **Prueba rápida biométrica 4D:** Pulsa el botón **`Demo 4D`** y luego **`Validar y registrar ingreso`**.

- **Para registrar una salida desde Portería:** En **2. Registro de salida (check-out)** escribe el **ID de la visita activa** (o regístrala directamente con un clic desde la tabla del Dashboard).

---

### Paso 6: Aprobaciones Pendientes e Incidentes (`Aprobaciones` / `Incidentes & Auditoría`)
- **Aprobaciones Pendientes:** Muestra las solicitudes en estado `Pendiente Aprobacion` (`vw_visitas_pendientes`). Pulsa **`Aprobar`** o **`Rechazar`**; el cambio se sincroniza en menos de 3 segundos con todas las demás computadoras abiertas.
- **Incidentes & Auditoría:**
  - En **Incidentes de seguridad** registra novedades operativas asociando opcionalmente el `ID visita`.
  - En **Bitácora de auditoría (trazabilidad)** consulta en tiempo real los últimos 100 eventos inmutables del sistema (`LOGIN_EXITOSO`, `CHECK_IN_BIOMETRICO`, `CHECK_IN_MANUAL`, `ACCESO_DENEGADO`, `ACTUALIZACION_BIOMETRIA`, `CREACION_INCIDENTE`, etc.) con su detalle en JSON.

---

## Ejecución de Pruebas Automatizadas

Para ejecutar la suite de pruebas unitarias y de integración (conexión HikariCP SSL a Aiven, vistas SQL, funciones `fn_validar_estado_token` y `fn_tiene_visita_abierta`, estrategias de acceso, biometría OpenCV, ZXing QR y PDF):

```powershell
.\mvnw.cmd test
```
