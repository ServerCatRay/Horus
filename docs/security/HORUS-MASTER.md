# HORUS-MASTER — autorización administrativa

## Objetivo

`HORUS-MASTER` es el disparador explícito del modo de administración de máximo nivel del núcleo HORUS. No es una contraseña, un token ni una forma de autenticación.

## Regla de seguridad

La mención de la palabra clave nunca concede privilegios por sí sola. La autorización final debe depender de una identidad de propietario obtenida de una fuente nativa de confianza y de una reautenticación reciente del propietario.

Condiciones obligatorias:

1. Existe una sesión HORUS autenticada.
2. La identidad autenticada coincide con el propietario del dispositivo/instalación definido por HORUS.
3. La reautenticación se valida en la capa nativa, no mediante un booleano enviado desde JavaScript.
4. La concesión es temporal, queda ligada a la sesión autenticada y se revoca al cerrar sesión, bloquear la aplicación o expirar el tiempo de autorización.
5. Cada operación privilegiada vuelve a comprobar el alcance y registra un evento de auditoría sin contraseñas, tokens ni contenido privado.
6. La palabra clave puede solicitar el modo, pero nunca puede saltarse confirmaciones del sistema, permisos Android ni controles de seguridad.

## Estado actual del repositorio

Implementado:
- `src/security/horusMaster.ts`: detector de mención y evaluador de decisión de autorización.
- `__tests__/horusMaster.test.ts`: pruebas del disparador, ausencia de autenticación, usuario no propietario, reautenticación y concesión temporal.

Pendiente antes de considerarlo activo:
- HORUS todavía no define una identidad de propietario de instalación independiente de los usuarios Linux por distribución.
- El helper TypeScript aún no está conectado al flujo de autenticación ni a un estado de sesión nativo.
- La reautenticación debe validarse en Kotlin contra el mecanismo nativo existente; JavaScript no debe poder declarar por sí mismo que el propietario se ha reautenticado.
- Las operaciones administrativas del runtime deben consultar un servicio nativo de autorización antes de ejecutarse.
- Añadir pruebas instrumentadas para revocación, expiración, cambio de usuario y llamadas directas al módulo nativo.

**Por tanto, HORUS-MASTER está definido y probado a nivel de lógica aislada, pero todavía no está habilitado como privilegio real del núcleo.** No se debe mostrar como activo ni permitir operaciones privilegiadas hasta completar los puntos pendientes.

## Diseño de integración recomendado

- Definir y persistir el propietario de instalación durante el primer inicio protegido, usando almacenamiento privado Android y una clave protegida por Android Keystore.
- Exponer al runtime únicamente operaciones de `request`, `reauthenticate`, `authorize` y `revoke`; no exponer setters de identidad ni flags de autorización.
- Mantener la decisión y el vencimiento en Kotlin. El puente React Native solo presenta el estado y solicita acciones.
- Limitar el modo a la sesión actual, con vencimiento corto por inactividad y revocación inmediata al salir.
- Exigir confirmación adicional para operaciones irreversibles o que afecten a seguridad, cuentas, almacenamiento o configuración global.
