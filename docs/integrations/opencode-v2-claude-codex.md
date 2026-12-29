# OpenCode V2: Claude Agent y modelos Codex

HORUS instala OpenCode V2 en cada HOME privado de agente. Esta integración conserva la autenticación de cada herramienta y no modifica Qwen ni los agentes de HORUS.

## Claude Code dentro de OpenCode

OpenCode V2 incluye el proveedor oficial `claude-agent`. Ejecuta Claude Code en el mismo entorno local y muestra sus modelos en el selector de OpenCode.

1. Abre la sesión OpenCode del HOME `opencode`.
2. Si `claude` no está instalado en ese HOME, instala Claude Code ahí con el instalador oficial: `curl -fsSL https://claude.ai/install.sh | bash`.
3. Ejecuta `claude auth login` desde esa misma sesión OpenCode.
4. En OpenCode, ejecuta `/connect` y elige **Claude Agent**.
5. Ejecuta `/models` y selecciona el modelo Claude.

Cada agente HORUS usa un UID y un HOME privados. Por eso OpenCode no puede ejecutar el binario que está dentro del HOME privado de la sesión Claude. Claude Code debe tener su propio ejecutable y su propio inicio de sesión dentro del HOME `opencode`. No se copian tokens ni se reutilizan credenciales entre los HOME.

## Modelos Codex con tu cuenta ChatGPT

OpenCode V2 incluye el proveedor OpenAI y permite iniciar sesión con ChatGPT:

1. En OpenCode, ejecuta `/connect`.
2. Elige **OpenAI** y el método de inicio de sesión **ChatGPT**.
3. Completa el flujo de autenticación.
4. Ejecuta `/models` y selecciona un modelo Codex disponible en el catálogo de tu cuenta.

Esto integra los modelos Codex en el selector de modelos de OpenCode. No equivale a ejecutar el bucle de agente de Codex CLI.

## Codex CLI como agente externo

La integración de Codex CLI mediante `codex app-server` necesita un puente compatible con la API de proveedores V2. OpenCode no ofrece actualmente un cliente ACP genérico que convierta cualquier adaptador ACP en un agente seleccionable. Los adaptadores oficiales `codex-acp` y `claude-agent-acp` son servidores ACP; por sí solos no hacen que OpenCode actúe como cliente ACP.

No se instala un plugin V1 como si fuera compatible con V2 ni se inyectan credenciales en configuraciones. Esta parte queda pendiente de una integración V2 probada de extremo a extremo.

## Límites y privacidad

- Claude y OpenAI conservan sus propios procesos de autenticación.
- No se copian credenciales entre los HOME privados.
- No se modifican Qwen ni los agentes existentes.
- El Browser MCP de HORUS se mantiene como servidor independiente.
- La selección de proveedor/modelo requiere iniciar sesión en la cuenta correspondiente.
- La disponibilidad de modelos depende de la cuenta y de la versión del CLI.

