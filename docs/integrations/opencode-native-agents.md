# Agentes nativos de OpenCode en HORUS

HORUS provisiona OpenCode V2 en el home privado de `harness_opencode`. La sesión de OpenCode recibe una configuración adicional mediante `OPENCODE_CONFIG_CONTENT`; no reemplaza el archivo de configuración del propietario.

## Agentes disponibles

- **horus-claude-code**: usa el proveedor nativo Claude Agent de OpenCode y la instalación local de Claude Code. El lanzador se pasa explícitamente mediante `OPENCODE_CLAUDE_PATH`. El perfil usa `claude-agent/opus#high`. En el primer inicio HORUS intenta instalar Claude Code antes de arrancar OpenCode; si la descarga falla, el agente puede aparecer pero no funcionará hasta que la CLI esté disponible.
- **horus-codex**: usa el proveedor OpenAI de OpenCode mediante inicio de sesión ChatGPT y hereda el modelo que selecciones en `/models`. Es un agente de modelo OpenAI dentro de OpenCode; **no ejecuta Codex CLI ni su app-server**.

## Primer inicio de sesión

### Claude Code

1. Desde la sesión de OpenCode, ejecuta una vez `claude auth login`.
2. En OpenCode, usa `/connect` y selecciona **Claude Agent**.
3. El agente HORUS usa Opus con esfuerzo alto. También puedes cambiar el modelo desde `/models` si tu cuenta ofrece otras variantes.

OpenCode requiere Claude Code 2.1.248 o posterior y una sesión iniciada. Si la instalación de Claude no está disponible por falta de conexión, OpenCode sigue funcionando y el agente Claude no se muestra hasta que la CLI esté disponible.

### OpenAI / Codex

1. En OpenCode, usa `/connect`.
2. Selecciona **OpenAI** y el inicio de sesión con ChatGPT (o el método Codex heredado disponible).
3. Usa `/models` y selecciona un modelo Codex disponible en tu cuenta. GPT-6.1 Sol es una opción recomendada si aparece en tu catálogo.

El acceso por ChatGPT OAuth requiere un plan ChatGPT Plus o Pro según la documentación actual de OpenCode. No se configura ni se guarda una API key.

## Separación de credenciales y alcance

- OpenCode utiliza su propio home privado. HORUS no copia las credenciales de las sesiones independientes de Claude Code o Codex.
- El usuario inicia sesión una vez dentro del contexto de OpenCode; las credenciales quedan en ese home.
- Qwen y la lógica de los agentes existentes no se sustituyen ni modifican.
- El agente `horus-codex` es el modelo OpenAI dentro de OpenCode, no el ejecutable Codex CLI.

## Por qué Codex CLI no se conecta como subproceso todavía

OpenCode V2 ofrece integración nativa con Claude Agent y autenticación ChatGPT para modelos OpenAI. En cambio, la ejecución del agente Codex CLI como agente ACP/app-server dentro de OpenCode depende de un complemento externo. Los complementos examinados presuponen disponibilidad del sandbox Linux, que HORUS no puede garantizar dentro de Android PRoot. Activar un modo de acceso completo para sortearlo eliminaría protecciones importantes.

Por seguridad, HORUS no instala ese puente ni desactiva el sandbox/las aprobaciones. El acceso a Codex CLI continúa disponible desde su sesión propia de HORUS hasta que exista una integración PRoot compatible y verificable.

## Referencias oficiales

- [OpenCode: proveedores, ChatGPT OAuth y Claude Agent](https://opencode.ai/docs/providers/)
- [OpenCode: agentes personalizados](https://opencode.ai/docs/agents/)
- [OpenCode: configuración y variables de entorno](https://opencode.ai/docs/config/)
