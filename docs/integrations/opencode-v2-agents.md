# OpenCode V2: Claude Code y Codex

HORUS mantiene una única interfaz OpenCode V2. Claude y los modelos Codex/OpenAI se seleccionan desde el flujo de proveedores de OpenCode; no se abren terminales de agente independientes.

## Claude Code

OpenCode V2 incluye el proveedor oficial **Claude Agent**. HORUS instala Claude Code en el HOME privado de OpenCode y comprueba que sea la versión 2.1.248 o posterior.

1. Abre la sesión OpenCode.
2. Ejecuta `claude auth login` una vez en ese HOME.
3. Ejecuta `/connect` y elige **Claude Agent**.
4. Ejecuta `/models` y selecciona el modelo Claude.

HORUS no copia credenciales desde el HOME aislado de Claude.

## Codex y modelos OpenAI

La vía compatible en Android/PRoot es el proveedor OpenAI integrado en OpenCode V2:

1. Ejecuta `/connect`.
2. Elige **OpenAI** y **Sign in with ChatGPT**.
3. Completa la autenticación en el navegador.
4. Ejecuta `/models` y selecciona el modelo disponible.

Esto permite usar modelos Codex/OpenAI en el selector de OpenCode sin introducir una API key. No es lo mismo que ejecutar el agente autónomo Codex CLI.

## Codex CLI mediante app-server

HORUS no activa el complemento de terceros `codex-opencode-multiuser`. El runtime Android PRoot actual no ofrece el sandbox Linux de Codex y no se ha demostrado que el proceso app-server funcione con el ciclo de vida y los permisos de HORUS.

No se concede `danger-full-access` para simular el sandbox. La integración de Codex CLI queda pendiente hasta validar aislamiento, aprobaciones, cancelación, cierre y reanudación en el dispositivo.

## Restricciones

- No modificar Qwen ni su lógica.
- No copiar credenciales entre los HOME de Claude, Codex y OpenCode.
- No desactivar aprobaciones ni habilitar acceso total para ocultar limitaciones de PRoot.
- No compilar ni generar APK durante esta fase.

Consulta `opencode-v2-claude-codex.md` para el procedimiento y las limitaciones completas.
