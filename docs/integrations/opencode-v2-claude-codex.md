# OpenCode V2: Claude Code y modelos Codex/OpenAI

## Agentes HORUS en el selector

Al abrir OpenCode, HORUS añade dos agentes principales a la configuración en memoria, sin sobrescribir el archivo global del usuario:

- **`horus-claude-code`**: usa el proveedor nativo Claude Agent y el modelo inicial `claude-agent/opus#high`. HORUS le pasa la ruta de la CLI instalada en el HOME privado de OpenCode.
- **`horus-codex`**: usa el proveedor OpenAI con autenticación ChatGPT. No ejecuta Codex CLI; hereda el modelo OpenAI que selecciones en `/models`.

Conecta cada proveedor y selecciona sus modelos antes de usar el agente correspondiente. El agente Claude tiene un modelo inicial recomendado; el agente Codex no fija una versión concreta para respetar los modelos disponibles en tu cuenta.

HORUS mantiene una única interfaz OpenCode. Claude y los modelos OpenAI se seleccionan desde el flujo de proveedores/modelos de OpenCode, sin abrir terminales de agente independientes.

## Claude Code dentro de OpenCode

OpenCode V2 incluye el proveedor oficial `Claude Agent`. HORUS intenta instalar Claude Code en el HOME privado de OpenCode y valida que la versión sea 2.1.248 o posterior. En el primer inicio el acceso puede aparecer mientras se completa esa instalación; si la descarga falla, OpenCode sigue arrancando, pero el agente no funcionará hasta que la CLI esté disponible.

1. Abre la sesión OpenCode.
2. Ejecuta `claude auth login` una sola vez en ese HOME y completa el inicio de sesión.
3. En OpenCode, ejecuta `/connect` y elige **Claude Agent**.
4. En el selector de agentes, elige `horus-claude-code`.
5. El modelo inicial es `claude-agent/opus#high`; puedes cambiarlo desde `/models` si tu cuenta ofrece otra variante.

Claude y OpenCode tienen HOME separados. HORUS instala un ejecutable propio de Claude en el HOME de OpenCode; no copia `~/.claude`, tokens ni credenciales desde el perfil Claude independiente.

## Codex y modelos OpenAI dentro de OpenCode

La vía compatible que se debe usar ahora es el proveedor OpenAI integrado en OpenCode V2. Permite iniciar sesión con ChatGPT sin introducir una API key y seleccionar los modelos disponibles desde OpenCode.

1. En OpenCode, ejecuta `/connect`.
2. Elige **OpenAI** y selecciona **Sign in with ChatGPT** o el método heredado de código de dispositivo Codex si aparece.
3. Si eliges código de dispositivo, abre `https://auth.openai.com/codex/device` en el navegador del teléfono.
4. Introduce el código temporal que muestra OpenCode y autoriza la cuenta.
5. Vuelve a OpenCode, ejecuta `/models` y selecciona un modelo OpenAI disponible.
6. En el selector de agentes, elige `horus-codex`.

La autenticación ChatGPT evita introducir una API key. El flujo de código de dispositivo evita el callback localhost:1455, que no es fiable cuando el navegador Android y el proceso PRoot están separados. La documentación de OpenCode indica que el acceso con ChatGPT requiere un plan Plus o Pro; con una cuenta Free puede que ese método o esos modelos no estén disponibles.

Esto ofrece modelos OpenAI/Codex dentro del selector de modelos de OpenCode. No equivale a ejecutar el agente autónomo Codex CLI.

## Codex CLI mediante app-server: pendiente de compatibilidad

HORUS no activa el complemento de terceros `codex-opencode-multiuser`. Aunque el complemento ofrece integración mediante `codex app-server` y solicitudes de aprobación en OpenCode, el runtime Android PRoot de HORUS no dispone del sandbox Linux de Codex y el arranque en segundo plano de app-server no está soportado por la configuración actual.

La sesión Codex independiente de HORUS utiliza un wrapper específico para PRoot. No se debe reutilizar ese wrapper ni conceder `danger-full-access` al complemento para simular el sandbox: eso daría al proceso acceso a todos los archivos del usuario del entorno invitado y dejaría de ofrecer el aislamiento esperado.

La integración Codex CLI solo se activará cuando exista un puente compatible con PRoot que:
- mantenga el proceso en primer plano o gestione su ciclo de vida de forma controlada;
- traduzca cada operación de lectura, escritura, shell y red a permisos visibles y verificables;
- no desactive las aprobaciones ni simule un sandbox inexistente;
- conserve la autenticación en un HOME propio, sin copiar tokens entre perfiles;
- tenga pruebas de cancelación, cierre, reanudación y aislamiento.

## Privacidad y límites

- No se modifican Qwen ni la lógica de los agentes existentes.
- No se copian credenciales entre los HOME de Claude, Codex y OpenCode.
- No se habilita acceso total para ocultar limitaciones del entorno.
- La autenticación de Claude y ChatGPT se realiza una sola vez desde la sesión OpenCode.
- La disponibilidad de modelos depende de la cuenta y de las versiones instaladas.
- No se compila ni genera ninguna APK en esta fase.
