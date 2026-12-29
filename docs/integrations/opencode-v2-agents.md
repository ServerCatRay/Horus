# Agentes Claude y Codex en OpenCode V2

HORUS instala OpenCode V2 2.6.7 y prepara dos perfiles en su selector:

- `horus-claude-code`: usa el proveedor nativo Claude Agent con `claude-agent/opus#high`. Requiere iniciar sesión con `claude auth login`.
- `horus-codex`: hereda el modelo activo. Conecta OpenAI desde `/connect`, selecciona un modelo Codex/OpenAI en `/models` y después elige este agente.

Para OpenAI, usa el inicio de sesión ChatGPT o el método **Codex device code** si aparece. El código de dispositivo se introduce en `https://auth.openai.com/codex/device`; no requiere API key.

HORUS fusiona los perfiles en la configuración JSON normal y conserva el resto de ajustes. Si el archivo usa JSONC/comentarios, no lo modifica y deja los accesos directos sin inyectar.

`horus-codex` permite usar modelos OpenAI/Codex dentro de OpenCode, pero no ejecuta el agente autónomo Codex CLI. La integración directa de Codex CLI por `codex app-server` sigue desactivada hasta poder validar su sandbox y ciclo de vida en Android/PRoot.

No se copian credenciales entre HOME, no se modifica Qwen y no se genera APK en esta fase. Consulta [el procedimiento completo](opencode-v2-claude-codex.md).
