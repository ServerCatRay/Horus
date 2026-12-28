# Auditoría de importación — HORUS v1.2.2

Fecha de referencia: 28-12-2026  
Origen comparado: `scarif-labs/horus`, tag `v1.2.2`  
Destino: `ServerCatRay/Horus`, rama `main`

## Resultado actualizado de la comparación

La comparación se realizó contra los árboles Git recursivos de ambos repositorios, por ruta y tipo de objeto.

| Métrica | Resultado |
|---|---:|
| Entradas del árbol del destino | 515 |
| Entradas del árbol upstream | 587 |
| Archivos normales upstream | 480 |
| Archivos upstream que aún no están en el destino | 72 |

Los 72 archivos ausentes se distribuyen así:

| Área | Archivos ausentes |
|---|---:|
| Documentación upstream | 28 |
| Fastlane / metadatos de publicación | 22 |
| CLI | 12 |
| Configuración GitHub | 8 |
| Artefactos | 1 |
| Script auxiliar de generación | 1 |

## Recuperaciones completadas

- Los seis recursos de terminal ausentes bajo `src/terminal/` han sido restaurados.
- Los 63 recursos gráficos de la carpeta raíz `assets/` han sido restaurados: avatares, recursos de marca e iconos UI.
- `package-lock.json` se ha restaurado desde el tag upstream v1.2.2. El `package.json` local coincide con el upstream en esta referencia.
- Se han restaurado las 44 pruebas JavaScript/TypeScript que faltaban.
- Se han restaurado las 55 pruebas y recursos Android (18 instrumentadas y 37 de test/unitarios y fixtures).
- Se añadió selector de destino HOME/WORKSPACE al gestor de archivos para permitir copiar y mover entre ambas raíces.

## Interpretación

La cifra de archivos ausentes no equivale a funciones de producto que falten. Los elementos pendientes son principalmente documentación, herramientas CLI, metadatos Fastlane, configuración comunitaria y un script auxiliar.

No faltan archivos de producción bajo `android/app/src/main/`, ni recursos bajo `src/` o `assets/` respecto al tag comparado. Las pruebas restauradas proceden de HORUS v1.2.2; todavía deben ejecutarse y revisarse frente a las adaptaciones nuevas.

La recuperación de recursos, lockfile y suites de pruebas mejora la integridad del árbol, pero no demuestra que la aplicación compile o que las pruebas pasen.

## Próximos pasos

1. Ejecutar typecheck, lint y las 44 pruebas JS/TS restauradas junto con las pruebas nuevas del proyecto.
2. Ejecutar las pruebas Kotlin restauradas y las pruebas específicas del gestor de archivos.
3. Revisar CLI, scripts, documentación, configuración GitHub y Fastlane para determinar qué sigue siendo aplicable a esta nueva distribución.
4. Auditar el registro de módulos nativos, las configuraciones MCP y el control de permisos del navegador.
5. Completar HORUS-MASTER con identidad propietaria fiable, reautenticación nativa, concesión temporal y comprobación en cada operación privilegiada.
6. Ejecutar Codegen y build APK en un entorno con Android SDK/NDK.

## Restricción de integración

La importación se hace por rutas ausentes. No se deben sobrescribir silenciosamente las adaptaciones HORUS ya existentes (Browser/MCP, gestor de archivos, seguridad y documentación del proyecto). Cada conflicto debe revisarse manualmente y conservar el diseño de HORUS.

## Estado

Recursos gráficos, lockfile y suites de pruebas restaurados. Selector de destino entre raíces añadido al gestor de archivos. Ejecución de pruebas, auditoría de seguridad, compilación y APK final siguen pendientes.
