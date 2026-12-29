# OpenCode V2: Claude Code y modelos Codex/OpenAI

HORUS instala OpenCode V2 (versión fijada 2.6.7) en un directorio propio del HOME privado de OpenCode. No sustituye Qwen ni modifica la lógica de los agentes existentes.

## Agentes HORUS en el selector

Antes de abrir OpenCode, HORUS ejecuta su script de preparación. Este valida la versión, prepara Claude Code en el HOME de OpenCode y fusiona los accesos directos HORUS con `~/.config/opencode/opencode.json`, conservando los demás ajustes y agentes JSON existentes.

- **`horus-claude-code`**: agente principal fijado al proveedor nativo `claude-agent/opus#high`. Solo se añade cuando Claude Code está disponible.
- **`horus-codex`**: agente principal que hereda el modelo activo. Para usarlo como Codex, primero selecciona un modelo OpenAI/Codex en `/models`.

Si el archivo de configuración del usuario contiene comentarios o sintaxis JSONC, HORUS lo conserva intacto y crea los accesos directos como agentes Markdown globales en `~/.config/opencode/agents/`. Si el usuario ya tiene un archivo con ese nombre, HORUS lo conserva sin sobrescribirlo. Así los agentes aparecen en el selector sin reescribir la configuración personal.

## Claude Code dentro de OpenCode

OpenCode V2 incorpora el proveedor oficial Claude Agent. HORUS prepara Claude Code en el HOME privado de OpenCode y comprueba la versión mínima 2.1.248.

1. Abre la sesión OpenCode y espera a que termine la preparación inicial.
2. Ejecuta `claude auth login` en esa sesión y completa el inicio de sesión.
3. En OpenCode, ejecuta `/connect` y elige **Claude Agent** si solicita autenticarlo.
4. En el selector de agentes, elige `horus-claude-code`.

Claude y OpenCode tienen HOME separados. HORUS no copia `~/.claude`, tokens ni credenciales desde el perfil Claude independiente.

## Codex y modelos OpenAI dentro de OpenCode

La vía compatible es el proveedor OpenAI integrado en OpenCode V2. Permite iniciar sesión con ChatGPT, sin introducir una API key. OpenCode indica que el acceso ChatGPT requiere un plan Plus o Pro; con una cuenta Free puede que ese método o esos modelos no estén disponibles.

1. En OpenCode, ejecuta `/connect`.
2. Elige **OpenAI** y el método de inicio de sesión con ChatGPT o **Codex device code**, si aparece.
3. Si eliges código de dispositivo, abre `https://auth.openai.com/codex/device` en el navegador del teléfono e introduce el código temporal.
4. Ejecuta `/models` y selecciona un modelo OpenAI/Codex disponible en tu cuenta.
5. En el selector de agentes, elige `horus-codex`.

El agente `horus-codex` hereda el modelo activo, por lo que no fuerza un identificador de modelo que quizá no esté disponible en la cuenta.

**Importante:** esto integra los modelos OpenAI/Codex en el selector de OpenCode; no ejecuta el agente autónomo Codex CLI.

## Codex CLI mediante app-server: pendiente

HORUS no activa un complemento de terceros para `codex app-server`. El runtime Android PRoot no dispone del sandbox Linux de Codex ni del ciclo de vida de app-server requerido. No se desactiva el sandbox ni se concede `danger-full-access` para simular compatibilidad.

La sesión Codex independiente de HORUS sigue disponible. Sus credenciales no se mezclan con las de OpenCode.

## Seguridad y límites

- No se copian credenciales entre los HOME de Claude, Codex y OpenCode.
- No se sobrescribe una configuración JSONC del usuario.
- No se habilita acceso total para ocultar limitaciones de PRoot.
- La disponibilidad de modelos depende de la cuenta y de la autenticación realizada.
- No se compila ni genera ninguna APK en esta fase.
