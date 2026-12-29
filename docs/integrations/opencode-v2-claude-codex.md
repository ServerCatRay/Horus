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

## Codex CLI dentro de OpenCode

HORUS configura el complemento V2 `codex-opencode-multiuser@0.2.5` en el HOME privado de OpenCode. Antes de abrir OpenCode, un bootstrap instala y valida allí el ejecutable oficial `@openai/codex` (versión mínima 0.174.0). No depende del HOME de la sesión Codex de HORUS.

1. Abre OpenCode. En el primer inicio puede tardar mientras instala el complemento.
2. Ejecuta `/codex-profiles` para abrir la gestión de perfiles.
3. Inicia sesión en el perfil `codex-default` con tu cuenta ChatGPT/Codex.
4. Abre un chat nuevo y selecciona el proveedor/modelo Codex en el selector de OpenCode.

El complemento utiliza `codex app-server`: mantiene el hilo de Codex, expone sus modelos y traduce las solicitudes de aprobación a permisos de OpenCode. El modo predeterminado es Auto (escritura limitada al espacio de trabajo y aprobación bajo petición); también ofrece Ask y Plan. Full access requiere que lo selecciones expresamente.

El complemento es de terceros, licencia MIT, no un componente oficial de OpenAI. Su integración usa APIs experimentales de Codex App Server, por lo que una actualización futura de Codex podría requerir adaptar el puente. HORUS fija la versión del complemento para evitar actualizaciones inesperadas.

## Límites y privacidad

- Claude y Codex conservan sus propios procesos de autenticación.
- No se copian credenciales entre los HOME privados.
- No se modifican Qwen ni los agentes existentes.
- El Browser MCP de HORUS se mantiene como servidor independiente.
- La selección de proveedor/modelo requiere iniciar sesión en la cuenta correspondiente.
- La disponibilidad de modelos depende de la cuenta y de la versión del CLI.

