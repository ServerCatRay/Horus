# OpenCode V2: Claude y OpenAI/Codex

HORUS mantiene una única interfaz OpenCode V2. Claude Agent y los modelos OpenAI se conectan desde el selector integrado de OpenCode. No se abren terminales de agente independientes.

## Claude Agent

OpenCode V2 incorpora el proveedor oficial Claude Agent. HORUS instala Claude Code en el HOME privado de OpenCode y comprueba la versión mínima compatible.

1. Abre OpenCode y espera al aprovisionamiento inicial.
2. Escribe `!` en el prompt vacío y ejecuta `claude auth login`; así haces el inicio de sesión dentro de la propia interfaz OpenCode.
3. Ejecuta `/connect` y elige **Claude Agent**.
4. Ejecuta `/models` y selecciona el modelo Claude. El agente `horus-claude-code` aparece en el selector de agentes.

La autenticación se realiza en el HOME de OpenCode. HORUS no copia credenciales desde el HOME aislado de Claude.

## Modelos OpenAI mediante inicio de sesión ChatGPT

OpenCode V2 incluye el proveedor OpenAI. Para conectarlo:

1. Ejecuta `/connect`.
2. Elige **OpenAI** y **Codex device code**.
3. Abre `https://auth.openai.com/codex/device` en el navegador.
4. Introduce el código temporal que muestra OpenCode.
5. Vuelve a OpenCode y ejecuta `/models` para elegir un modelo.

El código de dispositivo evita el callback localhost:1455 y no necesita una API key.

HORUS añade el agente `horus-codex` al selector. Esto permite usar modelos OpenAI dentro de OpenCode, pero **no ejecuta el agente autónomo Codex CLI**.

## Codex CLI

La integración directa de Codex CLI mediante `codex app-server` queda desactivada hasta disponer de un puente compatible y probado en Android/PRoot. No se instalará un complemento de terceros que necesite simular un sandbox Linux inexistente ni se concederá acceso total para ocultar esa limitación.

La sesión Codex independiente de HORUS sigue disponible. No se mezclan sus credenciales con OpenCode.

## Seguridad

- No se copian tokens ni credenciales entre los HOME.
- No se modifica Qwen ni la lógica de los agentes existentes.
- No se habilita Full access automáticamente.
- La integración de Codex CLI requiere pruebas de permisos, cancelación, cierre y aislamiento en el dispositivo.

Procedimiento y límites: [opencode-v2-claude-codex.md](opencode-v2-claude-codex.md).
