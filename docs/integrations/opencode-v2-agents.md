# OpenCode V2: Claude y Codex

## Objetivo

HORUS mantiene una única interfaz OpenCode. Claude y los modelos Codex/OpenAI se seleccionan desde el flujo de proveedores y modelos de OpenCode; no se abren terminales de agente independientes.

## Runtime

- HORUS instala y valida `@opencode/cli@2.6.7` en el perfil OpenCode.
- La validación exige que el ejecutable responda exactamente `opencode v2.6.7`.
- El lanzador se reconstruye desde la ruta del paquete y conserva `~/.config/opencode`.
- La instalación no cambia Qwen ni copia credenciales entre perfiles.

## Claude Code

OpenCode V2 incluye el proveedor **Claude Agent**. Requiere Claude Code 2.1.248 o posterior y una sesión iniciada en Claude Code.

En OpenCode:
1. Ejecutar `/connect`.
2. Elegir **Claude Agent**.
3. Ejecutar `/models` y seleccionar el modelo.

La instalación de HORUS mantiene los perfiles de Claude y OpenCode separados. Por tanto, no se debe asumir que el login guardado en el perfil Claude ya está disponible para OpenCode. La conexión de Claude Agent solo se considera operativa cuando el ejecutable y la sesión autenticada son accesibles desde el perfil OpenCode. No copiar `~/.claude`, tokens ni archivos de autenticación de forma automática.

## Codex / OpenAI

OpenCode V2 permite conectar el proveedor OpenAI con **Sign in with ChatGPT** o los métodos heredados de inicio de sesión Codex. No requiere una API key.

En OpenCode:
1. Ejecutar `/connect`.
2. Elegir **OpenAI** y el inicio de sesión con ChatGPT.
3. Ejecutar `/models` y elegir un modelo disponible.

Esto ofrece modelos OpenAI/Codex dentro del selector de OpenCode, pero no es lo mismo que ejecutar el bucle autónomo de Codex CLI mediante `codex app-server`.

## Codex CLI mediante app-server

No se instala ni activa automáticamente un plugin externo de Codex todavía. Los plugins de terceros revisados tienen requisitos y superficies de permisos que deben probarse en el entorno PRoot/Android de HORUS. En particular, no se debe activar un modo `danger-full-access` ni desactivar las aprobaciones para compensar la falta de sandbox Linux.

La integración de Codex CLI solo se considerará lista cuando:
- el plugin y sus dependencias estén fijados a versiones concretas y auditados;
- `codex app-server` arranque dentro del PRoot de HORUS;
- los permisos de lectura, escritura, shell y red se traduzcan correctamente a aprobaciones visibles de OpenCode;
- las cancelaciones, reanudación de hilos y cierre del proceso estén probados;
- el perfil Codex existente se use sin copiar tokens ni mezclar homes.

## Restricciones

- No modificar Qwen ni su lógica.
- No copiar credenciales entre los homes Claude, Codex y OpenCode.
- No habilitar acceso total ni eludir aprobaciones humanas.
- No compilar ni generar APK durante esta fase.
