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
- [ ] Incorporar la base de código HORUS al repositorio independiente.
- [ ] Adaptar e integrar el navegador y las herramientas MCP.
- [ ] Completar el gestor de archivos HORUS.
- [ ] Ejecutar pruebas y generar APK verificable.

Consulta [la arquitectura de integración](docs/architecture/andcode-in-horus.md).

## Licencias y atribución

Las referencias upstream indican licencia MIT. Antes de incorporar archivos o dependencias concretas se conservarán sus avisos de copyright y se actualizará el inventario de terceros. Véanse los repositorios originales y sus archivos `LICENSE`.
