# HORUS

Nueva aplicación Android HORUS, desarrollada en un repositorio independiente bajo la cuenta `ServerCatRay`.

## Dirección del proyecto

HORUS conservará su identidad, su experiencia de usuario y su runtime. Las capacidades seleccionadas de AndCode se estudiarán y adaptarán a HORUS; no se incorporará la aplicación AndCode como segunda aplicación ni se sustituirá la arquitectura de HORUS por Jetpack Compose.

### Base técnica de referencia

- HORUS upstream: [scarif-labs/horus](https://github.com/scarif-labs/horus), versión `v1.2.2`, commit `02d6fdd495c3d1959054ac4f9200a7fe5ce6edaa`.
- AndCode: [yuga-hashimoto/and-code](https://github.com/yuga-hashimoto/and-code), rama `main`; referencia para capacidades de navegador integrado, control web del agente, MCP y flujos de trabajo locales.
- Este repositorio es independiente y no es un fork de ninguno de los dos proyectos.

## Principios no negociables

1. Una sola aplicación Android: **HORUS**.
2. Interfaz y navegación integradas en la estructura React Native de HORUS.
3. Runtime, sesiones, almacenamiento, usuarios y rutas de HORUS como fuente de verdad.
4. Sin dependencias de rutas, directorios, nombres de paquete o convenciones internas de AndCode.
5. Control del navegador por agentes desactivado por defecto y habilitado mediante consentimiento explícito.
6. Acciones web observables y revocables; no se eluden CAPTCHA, autenticaciones ni controles humanos.
7. No se declaran funciones como implementadas hasta que exista código y pruebas verificables.

## Estado

- [x] Repositorio nuevo creado y permisos de escritura verificados.
- [x] Versiones de referencia y arquitectura upstream inspeccionadas.
- [x] Diseño inicial de adaptación documentado.
- [x] Importar al repositorio el código principal de la UI React Native y del runtime Android de HORUS v1.2.2; quedan fuera algunos binarios, metadatos y archivos de desarrollo upstream.
- [x] Integrar HORUS Browser, servidor MCP adaptado y configuración de los tres harnesses (pendiente validación en dispositivo).
- [x] Añadir operaciones nativas de creación, renombrado, copia, movimiento y borrado; la UI expone creación, renombrado, borrado, copia y movimiento.
- [x] Exponer copia y movimiento en la UI del gestor de archivos.
- [ ] Importar los recursos restantes y revisar el árbol completo.
- [ ] Ejecutar pruebas unitarias e instrumentadas, verificar módulos nativos en dispositivo y generar APK verificable.

Consulta [la arquitectura de integración](docs/architecture/andcode-in-horus.md) y la política de [HORUS-MASTER](docs/security/HORUS-MASTER.md).

HORUS-MASTER está definido como disparador del modo de administración de máximo nivel. El detector y la lógica aislada tienen pruebas; todavía falta conectarlos a la identidad del propietario y a la reautenticación nativa. No concede privilegios reales hasta cerrar esa integración. Detalles: [política HORUS-MASTER](docs/security/HORUS-MASTER.md).

## Licencias y atribución

Las referencias upstream indican licencia MIT. Antes de incorporar archivos o dependencias concretas se conservarán sus avisos de copyright y se actualizará el inventario de terceros. Véanse los repositorios originales y sus archivos `LICENSE`.

## Navegador HORUS — primera integración

La pantalla principal incorpora **HORUS Browser**, una actividad Android con WebView. El control remoto se mantiene apagado hasta que el usuario activa expresamente la casilla de control de agentes. Durante esa sesión, HORUS publica el nombre del socket DevTools en los HOME invitados; al cerrar el navegador o desactivar el control, elimina los marcadores y deshabilita la depuración.

Al abrir HORUS Browser, el servidor MCP se instala en el HOME privado de cada harness y se registra en las configuraciones de Claude Code, Codex y OpenCode. El control remoto sigue desactivado hasta que el usuario activa la casilla correspondiente. La implementación y sus límites están descritos en [HORUS Browser MCP](docs/integrations/horus-browser-mcp.md).
