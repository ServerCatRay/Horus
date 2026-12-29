# OpenCode V2: Claude y OpenAI/Codex

HORUS mantiene una única interfaz OpenCode V2. Añade los accesos `horus-claude-code` y `horus-codex` al menú de agentes cuando sus proveedores están disponibles. No se abren terminales de agente independientes.

## Claude Agent

OpenCode V2 incorpora el proveedor oficial Claude Agent. HORUS instala Claude Code en el HOME privado de OpenCode y comprueba la versión mínima compatible.

1. Abre OpenCode y espera al aprovisionamiento inicial.
2. Ejecuta `claude auth login` en esa sesión.
3. Ejecuta `/connect` y elige **Claude Agent**.
4. Ejecuta `/models` y selecciona el modelo Claude.

La autenticación se realiza en el HOME de OpenCode. HORUS no copia credenciales desde el HOME aislado de Claude.

## Modelos OpenAI mediante inicio de sesión ChatGPT

OpenCode V2 incluye el proveedor OpenAI. Para conectarlo:

1. Ejecuta `/connect`.
2. Elige **OpenAI** y **Codex device code**.
3. Abre `https://auth.openai.com/codex/device` en el navegador.
4. Introduce el código temporal que muestra OpenCode.
5. Vuelve a OpenCode y ejecuta `/models` para elegir un modelo.

El código de dispositivo evita el callback localhost:1455 y no necesita una API key.

El acceso `horus-codex` aparece en el menú de agentes y hereda el modelo OpenAI/Codex seleccionado. Esto permite usar modelos OpenAI dentro de OpenCode, pero **no ejecuta el agente autónomo Codex CLI**.

## Codex CLI

La integración directa de Codex CLI mediante `codex app-server` queda desactivada hasta disponer de un puente compatible y probado en Android/PRoot. No se instalará un complemento de terceros que necesite simular un sandbox Linux inexistente ni se concederá acceso total para ocultar esa limitación.

La sesión Codex independiente de HORUS sigue disponible. No se mezclan sus credenciales con OpenCode.

## Seguridad

- No se copian tokens ni credenciales entre los HOME.
- No se modifica Qwen ni la lógica de los agentes existentes.
- No se habilita Full access automáticamente.
- La integración de Codex CLI requiere pruebas de permisos, cancelación, cierre y aislamiento en el dispositivo.

Procedimiento y límites: [opencode-v2-claude-codex.md](opencode-v2-claude-codex.md).
