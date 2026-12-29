# Agentes Claude y Codex en OpenCode V2

HORUS instala OpenCode V2 2.6.7 y prepara perfiles para su selector:

- `horus-claude-code`: agente principal basado en el proveedor nativo Claude Agent, con `claude-agent/opus#high`. Solo se crea cuando Claude Code está instalado en el HOME privado de OpenCode y cumple la versión mínima. Para usarlo, inicia sesión con `claude auth login` y conecta Claude Agent con `/connect`.
- `horus-codex`: agente principal que hereda el modelo activo de OpenCode. Conecta OpenAI desde `/connect`, selecciona un modelo OpenAI/Codex en `/models` y elige este agente.

Para OpenAI, usa el inicio de sesión ChatGPT o el método **Codex device code** si aparece. El código de dispositivo se introduce en `https://auth.openai.com/codex/device`; no requiere API key. La disponibilidad depende de los métodos y modelos que ofrezca la cuenta.

## Configuración JSON y JSONC

- Con `opencode.json`, HORUS fusiona los agentes en la configuración existente sin eliminar los demás ajustes.
- Con `opencode.jsonc`, HORUS conserva el archivo byte por byte y crea los perfiles Markdown globales en `~/.config/opencode/agents/`.
- Los archivos de agente existentes se conservan; HORUS no sobrescribe personalizaciones.
- Si la configuración o las rutas están enlazadas simbólicamente en ubicaciones protegidas, la preparación se detiene para evitar escribir fuera del HOME.

`horus-codex` permite usar modelos OpenAI/Codex dentro de OpenCode, pero no ejecuta el agente autónomo Codex CLI. La integración directa de Codex CLI mediante `codex app-server` sigue pendiente de una integración que pueda validarse con el sandbox y el ciclo de vida de Android/PRoot. La sesión Codex independiente de HORUS continúa disponible.

No se copian credenciales entre HOME, no se modifica Qwen y no se genera APK en esta fase. Consulta [el procedimiento completo](opencode-v2-claude-codex.md).
