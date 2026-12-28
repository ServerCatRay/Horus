# Adaptación de capacidades AndCode a HORUS

## 1. Objetivo

Incorporar en HORUS capacidades seleccionadas de AndCode sin trasladar la arquitectura de AndCode ni crear una segunda aplicación. HORUS sigue siendo el producto, la aplicación Android, el runtime y el entorno de ejecución.

## 2. Fuentes inspeccionadas

### HORUS v1.2.2

- Repositorio: https://github.com/scarif-labs/horus
- Tag: `v1.2.2`
- Commit de referencia: `02d6fdd495c3d1959054ac4f9200a7fe5ce6edaa`
- UI: React Native (`App.tsx`, `src/`).
- Capa Android: Kotlin, módulos nativos React Native y vistas nativas.
- Runtime: servicio de sesiones, PTY, PRoot y Alpine Linux.
- Explorador existente: `src/files/fileExplorer.ts` y `GuestFileBrowser.kt`; actualmente ofrece listado y previsualización acotados, no todas las operaciones de un gestor completo.

### AndCode

- Repositorio: https://github.com/yuga-hashimoto/and-code
- Rama inspeccionada: `main`.
- Archivos de referencia revisados:
  - `app/src/main/assets/scripts/andcode-browser-mcp.py`
  - `app/src/main/java/com/yugahashimoto/andcode/feature/browser/BrowserCommandWatcher.kt`
  - `app/src/main/java/com/yugahashimoto/andcode/feature/browser/GuestBrowserScreen.kt`
  - `app/src/main/java/com/yugahashimoto/andcode/feature/browser/GuestWebContent.kt`
  - `app/src/main/java/com/yugahashimoto/andcode/runtime/local/AgentMcpConfig.kt`
  - `app/src/main/java/com/yugahashimoto/andcode/feature/workspace/ExplorerFileActions.kt`

## 3. Arquitectura objetivo

```
HORUS React Native UI
  ├─ Pantalla de navegador HORUS
  ├─ Gestor de archivos HORUS
  └─ Ajustes y consentimiento de automatización
          │
          ▼
Módulos nativos Kotlin integrados en HORUS
  ├─ WebView / ciclo de vida / navegación
  ├─ Puente de comandos del navegador
  ├─ Descargas y selección de archivos
  └─ Operaciones seguras del sistema de archivos
          │
          ▼
Runtime y sesiones HORUS
  ├─ Workspace y HOME del usuario invitado
  ├─ Servicio de sesiones existente
  ├─ Python del entorno invitado, cuando esté disponible
  └─ Configuración MCP de cada agente compatible
          │
          ▼
Agentes que ya ejecuta HORUS
```

No se introduce Jetpack Compose como UI principal ni se cambia el modelo de sesiones de HORUS.

## 4. Navegador integrado y control por agentes

### Capacidades a adaptar

- Abrir una URL desde la interfaz HORUS o desde una orden del agente.
- Navegación atrás/adelante, recarga, progreso y estado de carga.
- Mantener la página visible mientras el usuario interactúa.
- Permitir que un agente solicite abrir una página y, con autorización, interactúe con ella.
- Inspección DOM, selección de elementos, clic, escritura y captura de pantalla mediante un puente controlado.
- Transferencia de control al usuario para autenticación, confirmaciones y pasos que requieren intervención humana.
- Descargas con destino y confirmación visibles en HORUS.

### Flujo de comandos

1. El agente emite una herramienta MCP de navegador.
2. El servidor MCP HORUS valida el esquema, la sesión y el destino.
3. La orden se entrega al módulo nativo de navegador de HORUS mediante un canal IPC local y acotado.
4. El navegador ejecuta únicamente la operación permitida.
5. El resultado vuelve al agente con límites de tamaño y tiempo.
6. Las acciones sensibles requieren confirmación explícita del usuario.

### Seguridad obligatoria

- Automatización desactivada por defecto.
- Consentimiento explícito por sesión y posibilidad de revocarlo.
- No publicar un socket CDP accesible sin autorización.
- Vincular cualquier canal de depuración al WebView concreto de HORUS; nunca seleccionar sockets de otras aplicaciones.
- Validar esquema URL, origen, tamaño de mensajes, tiempos de espera y rutas de archivos.
- No exponer cookies, contraseñas, tokens ni contenido privado al registro de diagnóstico.
- No resolver CAPTCHA, saltar MFA ni simular la intervención humana requerida por un sitio.
- Al transferir el control al usuario, pausar la operación del agente cuando corresponda.

La técnica CDP de AndCode es una referencia, no una obligación. Se elegirá el puente más seguro y mantenible compatible con el runtime HORUS.

## 5. Integración MCP

- Los servidores y herramientas deben configurarse en el entorno invitado y en las ubicaciones reales de configuración de cada agente soportado por HORUS.
- No reutilizar nombres de directorio como `.and-code` ni rutas de configuración de AndCode.
- Definiciones MCP locales/remotas deben validar nombre, transporte, argumentos, variables y cabeceras.
- Los secretos se almacenan de forma privada; nunca se devuelven en listados de configuración ni se imprimen en logs.
- La ausencia de Python o de un agente compatible debe producir un estado explícito, no una falsa disponibilidad.

## 6. Gestor de archivos HORUS

El gestor se desarrollará sobre las raíces y permisos que HORUS ya controla. Funciones objetivo:

- Navegación por HOME y workspace.
- Selección individual, múltiple y seleccionar todo.
- Crear archivos y carpetas.
- Leer, previsualizar y editar texto con límites.
- Copiar, mover, renombrar y eliminar con confirmación.
- Importar y exportar mediante Storage Access Framework.
- Descargar/exportar archivos y carpetas.
- Mostrar tamaño, tipo, fecha y errores de permisos.
- Operaciones seguras frente a traversal, enlaces simbólicos, carreras de rutas y archivos excesivamente grandes.

No se concederá acceso indiscriminado al almacenamiento completo del dispositivo.

## 7. Secuencia de implementación

1. Importar la base HORUS v1.2.2 al repositorio nuevo y comprobar una compilación limpia.
2. Definir contratos TypeScript/Kotlin para navegador, archivos y eventos.
3. Implementar el WebView HORUS y su pantalla React Native.
4. Implementar el canal nativo de comandos y la gestión de consentimiento.
5. Portar el servidor MCP de navegador, sustituyendo completamente rutas y convenciones AndCode por contratos HORUS.
6. Conectar las herramientas a los agentes/runtime soportados.
7. Completar el gestor de archivos.
8. Añadir pruebas unitarias, instrumentadas y de seguridad.
9. Ejecutar CI y generar APK debug/release; publicar solo tras verificar el artefacto.

## 8. Criterios de aceptación

- La aplicación se instala y arranca como HORUS.
- Los agentes existentes siguen funcionando sin cambios no justificados en su lógica.
- Navegador y archivos utilizan sesiones, rutas y permisos HORUS.
- El agente no puede controlar el navegador sin consentimiento.
- No hay rutas `.and-code` ni dependencias de UI Compose en el producto final.
- Los tests cubren rutas inválidas, symlinks, límites, cancelación, revocación del consentimiento y errores de WebView.
- El APK se genera desde este repositorio y el commit exacto queda registrado.

## 9. Licencias

HORUS upstream y AndCode publican licencias MIT en sus repositorios. Cualquier código adaptado debe conservar sus avisos aplicables y aparecer en el inventario de terceros de HORUS. Las dependencias y bibliotecas nativas se revisarán individualmente antes de empaquetarlas.

## 10. Primera implementación en el repositorio HORUS

Se han añadido los siguientes elementos al código de HORUS:

- `HorusBrowserActivity.kt`: navegador WebView nativo con navegación HTTP/HTTPS, bloqueo de errores TLS, Safe Browsing y barra de dirección.
- `HorusBrowserModule.kt`: puente React Native para abrir el navegador.
- `TerminalRuntimePackage.kt` y `AndroidManifest.xml`: registro del módulo y de la actividad.
- `src/browser/horusBrowser.ts`, `MetroHomeScreen.tsx` y `App.tsx`: entrada del navegador desde la pantalla principal.
- `ProotSessionLauncher.kt`: copia el servidor MCP al rootfs invitado como `/usr/local/bin/horus-browser-mcp.py`.
- `scripts/horus-browser-mcp.py`: servidor MCP stdio con estado, navegación, lectura de página, clic, escritura sin envío automático, atrás y recarga.

### Consentimiento y alcance

El control DevTools se habilita únicamente al marcar la casilla de consentimiento dentro del navegador. HORUS publica el nombre del socket en `~/.horus/browser-devtools.txt` de los HOME de usuario y de harness disponibles; el servidor MCP solo acepta ese nombre publicado y nunca escanea sockets de otras aplicaciones. El marcador se retira al desactivar el control o cerrar el navegador.

El servidor MCP necesita Python 3 en el rootfs invitado y que el agente compatible registre el comando `python3 /usr/local/bin/horus-browser-mcp.py` como servidor MCP local. La configuración automática de agentes aún está pendiente. No se automatizan CAPTCHA, MFA ni pasos que requieren intervención humana.

### Pendiente de verificación

El código se ha incorporado al repositorio, pero todavía no se ha ejecutado la compilación Android ni las pruebas en un dispositivo. La CI añadida debe validar TypeScript, lint y APK debug; cualquier error que aparezca se corregirá antes de considerar esta integración lista.


## 11. Estado real de implementación en el repositorio

Esta sección actualiza cualquier referencia anterior que describa el navegador o el gestor como todavía no conectados. El estado se ha contrastado con los archivos del árbol actual; no implica que la compilación o las pruebas se hayan ejecutado.

### Navegador y MCP

- `HorusBrowserActivity.kt`: WebView nativo, navegación HTTP/HTTPS, bloqueo de errores TLS y Safe Browsing, consentimiento por sesión para control del agente y transferencia de control al usuario.
- `HorusBrowserModule.kt`: módulo React Native que abre la actividad.
- `TerminalRuntimePackage.kt`: registra `HorusBrowserModule` y `HorusFileManagerModule` junto a los módulos de runtime existentes.
- `src/browser/horusBrowser.ts` y `src/ui/MetroHomeScreen.tsx`: puente TypeScript y acceso desde Home.
- `scripts/horus-browser-mcp.py` y copias de recursos: servidor MCP adaptado a los directorios privados `.horus` de los harnesses.
- La actividad instala el script y configura Claude Code, Codex y OpenCode en sus HOME separados. La configuración exacta debe verificarse con las versiones CLI que se empaqueten.
- El control DevTools continúa desactivado por defecto y requiere consentimiento explícito. No se automatizan CAPTCHA ni MFA.

### Gestor de archivos

- `HorusFileManager.kt` y `HorusFileManagerModule.kt`: operaciones nativas de crear, renombrar, copiar, mover y borrar dentro de HOME/workspace.
- `src/files/horusFileOperations.ts`: contrato TypeScript del módulo.
- `src/ui/FileExplorerScreen.tsx`: interfaz para crear, renombrar, borrar, copiar y mover elementos. Copiar/mover permite indicar una carpeta relativa a la raíz seleccionada y nunca sobrescribe un destino existente.
- Las operaciones rechazan traversal y enlaces simbólicos, limitan la copia de directorios y rechazan archivos especiales. Las pruebas nativas existen, pero todavía no se han ejecutado.

### HORUS-MASTER

El detector y la evaluación aislada están en `src/security/horusMaster.ts`, con pruebas en `__tests__/horusMaster.test.ts`. Todavía no existe una identidad de propietario de instalación ni una autorización nativa conectada a todas las operaciones administrativas. Por seguridad, la palabra clave no debe conceder privilegios reales hasta completar esa integración. Véase `docs/security/HORUS-MASTER.md`.

### Verificación pendiente

- Importar y revisar los recursos restantes de HORUS v1.2.2; el árbol actual sigue siendo una importación parcial.
- Ejecutar TypeScript, lint, pruebas unitarias, pruebas instrumentadas y compilación Android.
- Probar Browser/MCP y operaciones de archivos en un dispositivo real, incluyendo revocación del consentimiento y errores de permisos.
- Generar y verificar la APK únicamente después de superar las comprobaciones anteriores.
