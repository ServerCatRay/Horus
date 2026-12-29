# OpenCode V2: Claude Code y Codex CLI

HORUS utiliza una sola interfaz OpenCode V2. Claude Code y Codex CLI aparecen como proveedores/modelos dentro de OpenCode; no se abren terminales de agente independientes.

## Claude Code

OpenCode V2 incluye el proveedor oficial **Claude Agent**. Requiere Claude Code 2.1.248 o posterior y una sesión iniciada desde el mismo HOME privado de OpenCode.

1. Abre OpenCode.
2. Ejecuta `claude auth login` si todavía no has iniciado sesión en ese HOME.
3. Ejecuta `/connect` y elige **Claude Agent**.
4. Ejecuta `/models` y selecciona el modelo Claude.

HORUS no copia credenciales desde el HOME aislado de Claude.

## Codex CLI

HORUS configura el complemento V2 `codex-opencode-multiuser@0.2.6`, que conecta Codex mediante `codex app-server` y presenta sus modelos dentro del selector de OpenCode.

1. Abre OpenCode y espera a que termine el aprovisionamiento inicial de Codex.
2. Ejecuta `/codex-profiles`.
3. Inicia sesión en el perfil `codex-default` con tu cuenta ChatGPT/Codex.
4. Abre un chat nuevo y selecciona el proveedor/modelo Codex.

El complemento traduce las solicitudes de aprobación de Codex a permisos visibles de OpenCode. El modo predeterminado es Auto, con escritura limitada al espacio de trabajo y aprobación cuando Codex necesita salir de esos límites. No se activa Full access automáticamente.

## Límites de seguridad

- Los homes y credenciales de Claude, Codex y OpenCode permanecen separados.
- No se copian tokens ni archivos de autenticación.
- No se cambia Qwen ni la lógica de los agentes HORUS.
- El complemento Codex es de terceros, licencia MIT; HORUS fija su versión.
- La compatibilidad real con Android/PRoot requiere pruebas funcionales en el dispositivo.

Consulta `opencode-v2-claude-codex.md` para el procedimiento y las limitaciones completas.
