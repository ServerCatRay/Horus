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

Perfiles especialistas a mapear desde el catálogo oficial (confirmar nombres/roles contra la versión fijada del runtime):
- Coordinación: Decepticon / coordinator.
- Reconocimiento: Recon.
- Análisis: Analyst.
- Investigación de vulnerabilidades: VulnResearch.
- Detección y escaneo: Detector, Scanner.
- Explotación controlada y validación: Exploit, Exploiter, FindingVerifier.
- Post-explotación en laboratorio autorizado: PostExploit.
- Informes: FindingReporter.
- Forense: Forensicator.
- Ingeniería inversa: Reverser.
- Seguridad cloud: CloudHunter.
- Active Directory: ADOperator.
- IoT: IoTOperator.
- Wireless: WirelessOperator.
- Móvil: MobileOperator.
- ICS/OT: ICSOperator.
- OSINT: OSINTOperator.
- Cadena de suministro: SupplyChainOperator.
- Auditoría contractual: ContractAuditor.
- Planificación: Soundwave.
- Observación/defensa: Blue (validar el rol y sus herramientas con la versión instalada).

No crear identidades falsas: el catálogo solo marcará un rol como disponible cuando la API de runtime confirme que está registrado. Los perfiles deshabilitados o ausentes aparecerán como no disponibles.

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

El adaptador no expondrá herramientas inexistentes ni traducirá nombres técnicos de comandos/API. La interfaz básica de HORUS estará en español; identificadores, código, comandos y nombres técnicos conservarán su forma original.

## Runtime y dependencias

Auditar y fijar una versión/release concreta de Decepticon antes de integrar. Inventariar sus paquetes Python, CLI, SDK, MCP, LangGraph/Quantum API, LiteLLM, base de datos, servicios de sandbox/OpenShell, imágenes, volúmenes, puertos, modelos/proveedores y herramientas de los contenedores. Distinguir dependencias obligatorias de perfiles opcionales.

La ruta preferida es un runtime Linux aislado y compatible (local en equipo con recursos suficientes o remoto de confianza), controlado desde HORUS. Android/PRoot no se considerará compatible con Docker/OpenShell hasta demostrarlo mediante pruebas reales. No instalar servicios pesados en la tablet por suposición.

## Seguridad y alcance

- Cada engagement necesita alcance explícito, objetivos autorizados, exclusiones y reglas de ejecución (RoE) verificadas por el runtime.
- Separar permisos de lectura, análisis y acciones activas; las operaciones sensibles requieren confirmación del propietario.
- No permitir que texto de un agente, una skill o un documento modifique el alcance autorizado.
- Separación de workspace, credenciales y evidencias por engagement; permisos mínimos y sandbox.
- No exponer MCP/API a la red sin autenticación fuerte; por defecto loopback o canal privado autenticado.
- Registro auditable de quién inició, qué agente actuó, sobre qué alcance, qué herramienta se invocó y qué resultado produjo.
- El botón OFF detiene la admisión de nuevas tareas y ejecuta el cierre controlado; una tarea activa no se mata abruptamente salvo acción explícita de emergencia.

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
