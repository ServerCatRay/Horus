# OpenCode V2: Claude Code y Codex

HORUS mantiene una única interfaz OpenCode. Los proveedores y modelos se seleccionan desde OpenCode; no se abren terminales de agente independientes.

## Claude Code

OpenCode V2 incorpora el proveedor oficial **Claude Agent**. HORUS instala Claude Code en el HOME privado de OpenCode y valida la versión mínima compatible.

1. Abre la sesión OpenCode.
2. Ejecuta `claude auth login` una vez y completa el inicio de sesión.
3. Ejecuta `/connect` y elige **Claude Agent**.
4. Ejecuta `/models` y selecciona el modelo Claude.

No se copian tokens ni archivos de autenticación desde el HOME aislado de Claude.

## Modelos OpenAI/Codex

OpenCode V2 permite conectar el proveedor OpenAI mediante **Sign in with ChatGPT**, sin introducir una API key:

1. Ejecuta `/connect`.
2. Elige **OpenAI → Sign in with ChatGPT**.
3. Completa la autenticación.
4. Ejecuta `/models` y selecciona un modelo disponible.

Esto permite usar los modelos OpenAI/Codex en el selector de OpenCode, pero no ejecuta el agente autónomo Codex CLI.

## Codex CLI mediante app-server

La integración directa del agente Codex CLI queda pendiente. Los complementos de terceros revisados necesitan el sandbox de Codex, que no está disponible en el PRoot Android de HORUS. No se instalará un puente que desactive aprobaciones o use `danger-full-access` para compensar esa limitación.

Se retomará cuando podamos garantizar permisos verificables, aislamiento del HOME, ciclo de vida controlado, cancelación y reanudación probadas dentro de HORUS.

## Garantías

- No se modifica Qwen ni la lógica de los agentes existentes.
- Los HOME de Claude, Codex y OpenCode siguen separados.
- No se copian credenciales entre perfiles.
- No se compila ni genera ninguna APK en esta fase.

Para los pasos completos y las limitaciones técnicas, consulta `opencode-v2-claude-codex.md`.
