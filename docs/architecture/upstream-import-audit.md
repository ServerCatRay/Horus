# Auditoría de importación — HORUS v1.2.2

Fecha de referencia: 28-12-2026  
Origen comparado: `scarif-labs/horus`, tag `v1.2.2`  
Destino: `ServerCatRay/Horus`, rama `main`

## Resultado de la comparación de árboles

La comparación se realizó contra los árboles Git recursivos de ambos repositorios, por ruta y tipo de objeto.

| Métrica | Resultado |
|---|---:|
| Entradas del árbol del destino | 334 |
| Entradas del árbol upstream | 587 |
| Archivos normales upstream | 480 |
| Archivos upstream que aún no están en el destino | 241 |

Los 241 archivos ausentes se distribuyen así:

| Área | Archivos ausentes |
|---|---:|
| Android instrumented tests | 18 |
| Assets raíz | 63 |
| Pruebas JavaScript/TypeScript | 44 |
| Pruebas Android unitarias | 37 |
| Documentación | 28 |
| CLI | 12 |
| Configuración GitHub | 8 |
| Código/recursos adicionales bajo `src` | 6 |
| Otros (Fastlane, artefactos, package-lock y scripts) | 25 |

## Interpretación

La cifra de archivos ausentes no equivale a 241 funciones de la aplicación que falten. Incluye documentación, pruebas, recursos gráficos, fuentes, herramientas CLI y ficheros de configuración. En esta comparación no aparecen archivos ausentes bajo `android/app/src/main`: los 55 archivos de la carpeta Android que faltan pertenecen a pruebas instrumentadas o unitarias.

En la comparación, los seis elementos ausentes bajo `src` son recursos gráficos (SVG/PNG) de iconos del terminal; no se identificó un módulo de lógica de producto ausente bajo esa carpeta.

Sin embargo, la ausencia de recursos Android, assets, pruebas y CLI impide considerar la importación completa y reproducible. Tampoco se debe afirmar que la aplicación está lista para compilar.

## Orden de recuperación

1. Recuperar primero los recursos de producción requeridos por las pantallas, Android y el runtime.
2. Recuperar los ficheros Android de producción ausentes, diferenciándolos de las pruebas.
3. Recuperar las pruebas unitarias e instrumentadas y ejecutar las suites.
4. Recuperar CLI, scripts, documentación y configuración de desarrollo que sigan siendo aplicables.
5. Revisar dependencias, submódulos, licencias y referencias a rutas upstream antes de cerrar la importación.
6. Ejecutar typecheck, lint, pruebas JS, pruebas Kotlin, Codegen y build APK en un entorno con Android SDK/NDK.

## Restricción de integración

La importación se hace por rutas ausentes. No se deben sobrescribir silenciosamente las adaptaciones HORUS ya existentes (Browser/MCP, gestor de archivos, seguridad y documentación del proyecto). Cada conflicto debe revisarse manualmente y conservar el diseño de HORUS.

## Estado

Auditoría realizada. Importación completa, compilación y pruebas siguen pendientes.
