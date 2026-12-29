# HORUS + Decepticon: integración modular

## Objetivo

Integrar Decepticon como subsistema opcional de HORUS, controlado por el propietario mediante un interruptor global. HORUS conserva su runtime, autenticación, Qwen, OpenCode y agentes actuales. Decepticon mantiene su propio runtime, ciclo de vida, catálogo de especialistas, herramientas, modelos, almacenes y políticas.

Esta integración no copia a ciegas el monorepo ni intenta ejecutar Docker dentro de Android/PRoot. HORUS actúa como cliente/controlador de un runtime Decepticon compatible, local o remoto, con conexión autenticada y estado verificable.

## Control principal

Estados: `OFF`, `STARTING`, `READY`, `STOPPING`, `ERROR`, `DISCONNECTED`.

- OFF por defecto; ningún servicio Decepticon se inicia automáticamente.
- ON solicita el arranque al gestor del runtime y espera health/readiness antes de habilitar los agentes.
- OFF cancela nuevas tareas, permite cierre ordenado de las tareas en curso, solicita parada del runtime y confirma el resultado.
- No declarar OFF/READY si el backend no ha confirmado el estado.
- Recuperación ante caída, timeout, reinicio de HORUS y desconexión; nunca dejar procesos huérfanos silenciosamente.
- Configuración de endpoint, credencial y runtime protegida; secretos nunca en logs, argumentos visibles ni repositorio.
- Indicador de actividad, tareas activas, uso/estado de servicios y errores.

## Agentes propios visibles en HORUS

HORUS tendrá un catálogo Decepticon separado del catálogo HORUS/OpenCode. Cada agente se crea como perfil/adaptador HORUS con ID estable, nombre, propósito, capacidades, herramientas permitidas y requisitos. La ejecución real se delega al rol equivalente del runtime Decepticon; no se simula un agente si el backend no está disponible.

Catálogo verificado en `runtime/quantum-agent/role_model_catalog.json` de la rama `main` auditada: 28 IDs de rol. Los IDs se conservan exactamente; los nombres visibles en español son etiquetas de HORUS, no nombres de API:

| ID de runtime | Nombre visible en HORUS |
|---|---|
| `decepticon` | Coordinador Decepticon |
| `exploit` | Especialista Exploit |
| `exploiter` | Ejecutor Exploit |
| `patcher` | Patcher |
| `contract_auditor` | Auditor de contratos |
| `analyst` | Analista |
| `vulnresearch` | Investigador de vulnerabilidades |
| `detector` | Detector |
| `verifier` | Verificador |
| `finding_reporter` | Informes de hallazgos |
| `blue_cell` | Blue Team |
| `autobot` | AutoBot |
| `postexploit` | Post-explotación |
| `ad_operator` | Operador Active Directory |
| `cloud_hunter` | Analista cloud |
| `reverser` | Ingeniería inversa |
| `phisher` | Simulación de phishing |
| `mobile_operator` | Operador móvil |
| `iot_operator` | Operador IoT |
| `ics_operator` | Operador ICS/OT |
| `forensicator` | Análisis forense |
| `supply_chain_operator` | Cadena de suministro |
| `soundwave` | Soundwave |
| `autohunt` | AutoHunt |
| `recon` | Reconocimiento |
| `scanner` | Escáner |
| `wireless_operator` | Operador wireless |
| `osint_operator` | Operador OSINT |

El catálogo anterior era orientativo y contenía IDs incorrectos o no confirmados. Queda sustituido por esta lista exacta. La disponibilidad efectiva de cada rol debe comprobarse en el runtime y no inferirse solo por estar en el JSON.

La clasificación de propósito que aporta el registro de roles también importa para la política de HORUS: `soundwave` se clasifica como `planning`, `blue_cell` como `observation` y los demás roles, por defecto, como `execution`. HORUS debe tratar los roles de ejecución como activos y someterlos a scope/RoE; no debe inferir que un rol es inocuo por su nombre.

## Herramientas y capacidades

Integrar a través del SDK/API/MCP oficial y adaptadores tipados, agrupando las herramientas que el runtime realmente exponga:
- Engagements: crear, listar, reanudar, observar, enviar instrucciones, cancelar/cerrar.
- Estado y coordinación: transcript, eventos, progreso, objetivos y estado de ejecución.
- Evidencias: findings, artefactos, SARIF, informes y exportación.
- Reconocimiento y análisis de activos en alcance.
- Escaneo, detección y verificación de hallazgos.
- Pruebas de seguridad de aplicaciones, APIs, cloud, móvil, wireless, IoT, AD e ICS/OT cuando estén disponibles.
- Investigación, análisis forense e ingeniería inversa.
- Capacidades Blue/defensivas y observación.
- Skills, workflows, plugins y catálogos de conocimiento que Decepticon registre.

Superficie MCP identificada en los módulos fuente auditados (los nombres son exactos y no implican que todos los servicios opcionales estén desplegados):

- Ciclo de vida: `decepticon_list_graphs`, `decepticon_start_engagement`, `decepticon_engagement_status`, `decepticon_engagement_findings`, `decepticon_cancel_engagement`.
- Control interactivo: `decepticon_list_engagements`, `decepticon_send_message`, `decepticon_transcript`, `decepticon_engagement_state`, `decepticon_watch`.
- Blue Team: `decepticon_blue_status`, `decepticon_blue_sources`, `decepticon_blue_events`, `decepticon_blue_incidents`, `decepticon_blue_notifications`, `decepticon_blue_body`, `decepticon_blue_search`, `decepticon_blue_timeline`.
- Plugins: `decepticon_plugin_bundles`, `decepticon_plugin_enable`, `decepticon_plugin_disable`.

Las herramientas de plugins cambian el estado de bundles en el servidor; HORUS debe exigir confirmación antes de habilitar o deshabilitar. Las herramientas de ciclo de vida pueden iniciar o cancelar engagements y requieren validación de alcance y permisos. Las herramientas Blue marcadas como lectura deben permanecer de solo lectura en HORUS.

**Límite importante verificado:** el MCP de Decepticon es un plano de control sobre un LangGraph server ya activo; no arranca por sí solo todos los contenedores ni sustituye el despliegue. La documentación de MCP externo indica que la conexión a servidores como Kali MCP o HexStrike es opt-in mediante `langchain-mcp-adapters` y `DECEPTICON_MCP__SERVERS`. HORUS no debe mostrar esas herramientas externas como integradas hasta que estén configuradas y el runtime confirme su carga.

El adaptador no expondrá herramientas inexistentes ni traducirá nombres técnicos de comandos/API. La interfaz básica de HORUS estará en español; identificadores, código, comandos y nombres técnicos conservarán su forma original.

## Runtime y dependencias

Auditar y fijar una versión/release concreta de Decepticon antes de integrar. Inventariar sus paquetes Python, CLI, SDK, MCP, LangGraph/Quantum API, LiteLLM, base de datos, servicios de sandbox/OpenShell, imágenes, volúmenes, puertos, modelos/proveedores y herramientas de los contenedores. Distinguir dependencias obligatorias de perfiles opcionales.

La ruta preferida es un runtime Linux aislado y compatible (local en equipo con recursos suficientes o remoto de confianza), controlado desde HORUS. Android/PRoot no se considerará compatible con Docker/OpenShell hasta demostrarlo mediante pruebas reales. No instalar servicios pesados en la tablet por suposición.

### Contrato de conexión MCP verificado

- El MCP bridge controla un LangGraph server ya iniciado; el endpoint por defecto es `http://localhost:2024` (`DECEPTICON_API_URL`). El timeout por defecto de las peticiones es 60 segundos.
- El proceso `decepticon-mcp` usa `stdio` por defecto. El transporte de red se activa explícitamente con `--transport streamable-http`; su host predeterminado es `127.0.0.1` y su puerto predeterminado es `8765`. No confundir el endpoint MCP (`8765`) con el endpoint LangGraph (`2024`).
- El bridge soporta autenticación `shared-secret` mediante bearer token (`DECEPTICON_MCP_TOKEN`) y JWT con issuer, audience y JWKS o clave pública.
- El modo de autenticación puede configurarse explícitamente; si no se configura y no hay token/JWT, el modo efectivo es `none`. El propio código impide exponer el transporte HTTP en una interfaz no-loopback sin autenticación, pero HORUS debe exigir autenticación para cualquier conexión remota y no depender solo de esa protección del servidor.
- Para la primera integración se priorizará endpoint loopback/local con secreto compartido almacenado fuera del repositorio. La conexión remota solo se habilitará con TLS, autenticación fuerte y canal privado. Nunca guardar tokens en AsyncStorage ni incluirlos en logs, comandos o parámetros visibles.
- El Compose auditado declara servicios de infraestructura y runtime (entre ellos LiteLLM, PostgreSQL, Neo4j, sandbox/OpenShell gateway, LangGraph y componentes auxiliares). Por tanto, el interruptor de HORUS no puede tratar el MCP bridge como si fuera el gestor de todos los contenedores: necesita un adaptador de despliegue separado o un runtime prearrancado.

## Seguridad y alcance

- Cada engagement necesita alcance explícito, objetivos autorizados, exclusiones y reglas de ejecución (RoE) verificadas por el runtime.
- Separar permisos de lectura, análisis y acciones activas; las operaciones sensibles requieren confirmación del propietario.
- No permitir que texto de un agente, una skill o un documento modifique el alcance autorizado.
- Separación de workspace, credenciales y evidencias por engagement; permisos mínimos y sandbox.
- No exponer MCP/API a la red sin autenticación fuerte; por defecto loopback o canal privado autenticado.
- Registro auditable de quién inició, qué agente actuó, sobre qué alcance, qué herramienta se invocó y qué resultado produjo.
- El botón OFF detiene la admisión de nuevas tareas y ejecuta el cierre controlado; una tarea activa no se mata abruptamente salvo acción explícita de emergencia.

## Estado de implementación en HORUS

Primera base de código añadida en `src/decepticon/decepticonRuntime.ts`:

- Catálogo TypeScript con los 28 IDs exactos auditados.
- Clasificación de propósito de roles según el registro de Decepticon.
- Controlador de ciclo de vida con estado inicial `OFF`, conexión solo tras acción explícita, filtrado de roles desconocidos, desconexión con drenaje, estado de error y notificación de desconexión.
- Protección contra resultados de conexión obsoletos, drenaje de conexiones que llegan tarde tras una desconexión, cierre de sesiones que anuncian cero roles conocidos y contra excepciones de observadores de UI.
- Driver inyectable: la lógica de estado no contiene comandos de shell, no instala Docker y no inicia servicios por su cuenta.

Pruebas unitarias añadidas en `__tests__/decepticonRuntime.test.ts` para catálogo, estado OFF, conexión, filtrado de roles, llamadas concurrentes, apagado ordenado, errores, sesiones sin roles reconocidos y carreras de desconexión durante conexión/apagado.

Se ha añadido `src/decepticon/decepticonMcpClient.ts`: cliente MCP Streamable HTTP con validación HTTPS (salvo loopback), Bearer token solo en memoria, negociación de protocolo, gestión de `Mcp-Session-Id`, descubrimiento paginado de herramientas y llamadas únicamente a herramientas anunciadas.

Se ha añadido `src/decepticon/decepticonMcpDriver.ts`: consulta `decepticon_list_graphs`, reconoce exclusivamente `graph_id`/`assistant_id` que coinciden con IDs auditados, y expone solo esos agentes confirmados por el runtime. Deja de admitir llamadas nuevas y drena las llamadas MCP en curso antes de desconectar. No confunde el catálogo estático de 28 roles con disponibilidad real.

Pruebas añadidas en `__tests__/decepticonMcpClient.test.ts` y `__tests__/decepticonMcpDriver.test.ts` para transporte, sesión, descubrimiento, validación de roles y drenaje.

**Pendiente y no simulado:** todavía no existe almacenamiento seguro/persistente de credenciales, health/readiness independiente, gestor del despliegue Docker, pantalla ni interruptor en la UI. El cliente y el driver están añadidos, pero las pruebas Jest/TypeScript no se han ejecutado en esta sesión; no se declaran pasadas.

## Fases de implementación

1. Auditoría de compatibilidad y pin de versión: API/MCP, roles, herramientas, dependencias, requisitos y licencias.
2. Contrato HORUS-Decepticon: cliente, autenticación, health/readiness, errores, timeout y ciclo de vida.
3. Catálogo de agentes y herramientas con disponibilidad derivada del runtime.
4. Servicio gestor ON/OFF y persistencia segura de configuración.
5. Pantalla/panel de Decepticon, agentes, engagements, actividad, evidencias y resultados.
6. Pruebas unitarias, integración con backend simulado, pruebas reales en Linux compatible, reconexión y apagado.
7. Revisión de seguridad y CI. No compilar APK hasta que el usuario lo solicite.

## Criterios de aceptación

- HORUS funciona igual con Decepticon apagado o desconectado.
- ON solo habilita agentes tras health/readiness real.
- OFF no deja tareas ni procesos huérfanos y no pierde evidencias.
- Ningún agente o herramienta aparece como funcional sin confirmación del runtime.
- Todos los perfiles y herramientas se mapean desde contratos/versiones verificadas.
- Pruebas cubren fallos, timeouts, credenciales inválidas, desconexión, reinicio y concurrencia.
- Qwen, OpenCode, login original y sesiones existentes no sufren regresiones.
