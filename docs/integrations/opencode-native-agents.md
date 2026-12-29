# Agentes nativos de OpenCode en HORUS

HORUS provisiona OpenCode V2 2.6.7 en el HOME privado de su sesión PRoot. Antes de abrir OpenCode, ejecuta un script propio de preparación desde ese HOME. El script instala o valida Claude Code, prepara los agentes y conserva la configuración personal.

## Agentes disponibles

- **horus-claude-code**: usa el proveedor nativo Claude Agent de OpenCode y la instalación local de Claude Code. El lanzador se pasa explícitamente mediante `OPENCODE_CLAUDE_PATH`. El perfil usa `claude-agent/opus#high`. Se crea cuando Claude Code está instalado y cumple la versión mínima 2.1.248; para utilizarlo hay que iniciar sesión con `claude auth login` y conectar Claude Agent desde OpenCode.
- **horus-codex**: usa el proveedor OpenAI de OpenCode mediante inicio de sesión ChatGPT y hereda el modelo seleccionado en `/models`. Es un agente de modelo OpenAI dentro de OpenCode; **no ejecuta Codex CLI ni su app-server**.

Los perfiles se crean como agentes Markdown globales cuando existe `opencode.jsonc`, sin modificar ese archivo. Con configuración JSON normal se fusionan los perfiles en `opencode.json`. En ambos casos se conservan los agentes personalizados ya existentes.

## Primer inicio de sesión

### Claude Code

1. Desde la sesión de OpenCode, ejecuta una vez `claude auth login`.
2. En OpenCode, usa `/connect` y selecciona **Claude Agent**.
3. El agente HORUS usa Opus con esfuerzo alto. También puedes cambiar el modelo desde `/models` si tu cuenta ofrece otras variantes.

OpenCode requiere Claude Code 2.1.248 o posterior y una sesión iniciada. Instalar la CLI no inicia sesión automáticamente.

### OpenAI / Codex

1. En OpenCode, usa `/connect`.
2. Selecciona **OpenAI** y el inicio de sesión con ChatGPT (o el método Codex device code si está disponible).
3. Usa `/models` y selecciona un modelo OpenAI/Codex disponible en tu cuenta.
4. Selecciona `horus-codex` en el selector de agentes.

La disponibilidad de OAuth y de los modelos depende del plan y de los métodos ofrecidos por OpenCode para la cuenta. No se configura ni se guarda una API key.

## Separación de credenciales y alcance

- OpenCode utiliza su propio HOME privado. HORUS no copia las credenciales de las sesiones independientes de Claude Code o Codex.
- Las credenciales introducidas dentro de OpenCode quedan en ese HOME.
- Qwen y la lógica de los agentes existentes no se sustituyen ni modifican.
- El agente `horus-codex` es el modelo OpenAI dentro de OpenCode, no el ejecutable Codex CLI.

## Por qué Codex CLI no se conecta como subproceso todavía

OpenCode ofrece integración nativa con Claude Agent y autenticación ChatGPT para modelos OpenAI. La ejecución del agente Codex CLI como agente ACP/app-server dentro de OpenCode requiere un puente adicional. HORUS no lo activa hasta validar su compatibilidad con Android/PRoot y sus límites de seguridad.

Por seguridad, HORUS no desactiva el sandbox ni las aprobaciones para simular compatibilidad. El acceso a Codex CLI continúa disponible desde su sesión propia de HORUS.

## Referencias oficiales

- [OpenCode: proveedores, ChatGPT OAuth y Claude Agent](https://opencode.ai/docs/providers/)
- [OpenCode: agentes personalizados](https://opencode.ai/docs/agents/)
- [OpenCode: configuración y variables de entorno](https://opencode.ai/docs/config/)
