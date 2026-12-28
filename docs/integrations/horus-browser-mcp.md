# HORUS Browser y MCP de agentes

## Componentes

- `HorusBrowserActivity.kt`: WebView nativa y controles de sesión.
- `HorusBrowserModule.kt`: abre la actividad desde React Native.
- `HorusGuestStorage.kt`: resuelve las carpetas privadas de cada harness de HORUS.
- `horus-browser-mcp.py`: servidor MCP stdio adaptado desde la referencia AndCode.
- `src/browser/horusBrowser.ts`: puente TypeScript usado por la pantalla principal.

## Flujo

1. El usuario abre HORUS Browser.
2. HORUS instala el servidor MCP en `~/.horus/browser-mcp.py` de los HOME separados de Claude Code, Codex y OpenCode.
3. HORUS prepara la configuración MCP del harness: archivo JSON de sesión para Claude, tabla `mcp_servers.horus-browser` en Codex y servidor local en la configuración OpenCode.
4. El agente inicia el servidor MCP por stdio.
5. El usuario activa expresamente el control del navegador. Solo entonces la actividad habilita WebView debugging y publica el socket DevTools en los HOME de los harnesses.
6. Las órdenes MCP se intercambian mediante archivos privados `browser-command.json` y `browser-status.json` dentro del HOME del agente. No se usa un directorio de proyecto como canal de control.
7. `browser_handoff` cede el control a la persona para autenticaciones, MFA, CAPTCHA o confirmaciones; el agente espera hasta que se pulse «Devolver control al agente».

## Herramientas MCP

La implementación adaptada expone apertura/preview, estado, navegación, clics, desplazamiento, teclas, historial, escritura, carga de archivos y capturas de pantalla. Las operaciones aceptan únicamente páginas HTTP/HTTPS. La carga de archivos desde el dispositivo está deshabilitada hasta integrar un selector SAF con autorización puntual del usuario; el agente no puede leer ni adjuntar archivos arbitrarios del almacenamiento.

## Seguridad

- El control remoto está desactivado por defecto.
- Desactivar la casilla o cerrar la actividad deshabilita DevTools y elimina los marcadores de socket.
- El servidor MCP exige estado `agent` antes de las acciones del agente y bloquea cambios mientras el estado es `user`.
- El navegador cancela errores TLS y bloquea esquemas distintos de HTTP/HTTPS.
- No se automatizan ni eluden CAPTCHA, MFA ni pasos de aprobación humana.
- La herramienta de carga de archivos está deshabilitada: se reactivará solo con selección explícita de archivo mediante Android Storage Access Framework.
- La configuración Codex conserva el contenido existente y añade su bloque solo si no existe.
- La configuración OpenCode se fusiona con el JSON existente; si el archivo no es JSON válido, se conserva sin sobrescribirlo.
- La configuración Claude se guarda en un archivo dedicado bajo `~/.horus` y se pasa con `--mcp-config`.

## Limitaciones pendientes

- Verificar en dispositivo real la conexión del socket abstracto desde cada HOME PRoot.
- Confirmar compatibilidad de las versiones instaladas de Claude Code, Codex y OpenCode con las configuraciones generadas.
- Añadir selector SAF y autorización puntual para adjuntar archivos, sin acceso general del agente al almacenamiento.
- Añadir pruebas de instrumentación para apertura, navegación, handoff, revocación y cierre.
- Ejecutar build Android y pruebas unitarias/instrumentadas antes de declarar esta integración estable.
