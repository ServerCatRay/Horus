# HORUS-MASTER — autorización administrativa

## Objetivo

`HORUS-MASTER` es el disparador explícito del modo de administración de máximo nivel del núcleo HORUS. No es una contraseña, un token, una identidad ni una forma de autenticación.

## Regla de seguridad

La mención de la palabra clave nunca concede privilegios por sí sola. La autorización final debe depender de una identidad de propietario obtenida de una fuente nativa de confianza y de una reautenticación reciente del propietario.

Condiciones obligatorias:

1. Existe una sesión HORUS autenticada.
2. La identidad autenticada coincide con el propietario de la instalación, definido por HORUS y no por un nombre editable del perfil Linux ni por un nombre de usuario de GitHub.
3. La reautenticación se valida en la capa nativa; JavaScript no puede enviar un booleano que se acepte como prueba.
4. La concesión es temporal, está ligada a la sesión autenticada y se revoca al cerrar sesión, bloquear la aplicación, reiniciar el proceso, cambiar el propietario o expirar.
5. Cada operación privilegiada vuelve a comprobar el alcance y registra un evento de auditoría sin contraseñas, tokens ni contenido privado.
6. La palabra clave puede solicitar el modo, pero nunca puede saltarse confirmaciones del sistema, permisos Android ni controles de seguridad.

## Estado actual del repositorio

Implementado:
- `src/security/horusMaster.ts`: detector de mención y evaluador de decisión de autorización.
- `__tests__/horusMaster.test.ts`: pruebas de lógica aislada para el disparador, ausencia de autenticación, usuario no propietario, reautenticación y concesión ligada a sesión.

Pendiente antes de considerarlo activo:
- HORUS todavía no define una identidad de propietario de instalación independiente de los usuarios Linux por distribución.
- El helper TypeScript acepta datos de identidad como argumentos; por sí solo no autentica, no crea una concesión nativa y no protege operaciones.
- La reautenticación debe validarse en Kotlin contra un mecanismo nativo de confianza, preservando el bloqueo por intentos fallidos.
- Las operaciones administrativas del runtime deben consultar un servicio nativo de autorización antes de ejecutarse.
- Añadir pruebas instrumentadas para revocación, expiración, cambio de usuario y llamadas directas al módulo nativo.
- Verificar que un estado JavaScript falsificado no pueda elevar privilegios.

**Por tanto, HORUS-MASTER está definido y probado a nivel de lógica aislada, pero todavía no está habilitado como privilegio real del núcleo.** No se debe mostrar como activo ni permitir operaciones privilegiadas hasta completar los puntos pendientes.

## Diseño de integración requerido

- Definir el propietario de la instalación durante el primer inicio protegido.
- Guardar el identificador de propietario en almacenamiento privado Android, con integridad protegida por Android Keystore. No almacenar la contraseña en texto claro ni exportar el registro al HOME/WORKSPACE del invitado.
- Validar la credencial y emitir la concesión en Kotlin; no aceptar identidad, contraseña validada o estado de reautenticación enviados desde un prompt o perfil editable.
- Exponer al runtime únicamente operaciones nativas de solicitud, reautenticación, consulta de alcance y revocación. No exponer setters de identidad ni flags de autorización.
- Mantener la concesión en memoria nativa, ligada a la sesión, con vencimiento por inactividad y revocación inmediata al salir.
- Exigir confirmación adicional para operaciones irreversibles o que afecten a seguridad, cuentas, almacenamiento o configuración global.

## Límites de privilegio

El modo de propietario puede administrar la configuración, los agentes, integraciones y operaciones locales de HORUS. No puede anular el sandbox de Android, permisos del sistema, autenticación externa, MFA, CAPTCHA, consentimiento del usuario ni aprobaciones humanas. Las acciones destructivas o externas deben mostrar el objetivo exacto y pedir confirmación separada.
