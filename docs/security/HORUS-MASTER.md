# HORUS-MASTER — autorización administrativa

## Objetivo

`HORUS-MASTER` es el disparador explícito del modo de administración de máximo nivel del núcleo HORUS. No es una contraseña, un token ni una identidad.

HORUS es una instalación personal de un único propietario. No se implementan transferencia de titularidad ni gestión multiusuario de propietarios.

## Autenticación y propiedad

1. La autenticación reutiliza el inicio de sesión original de HORUS: `PasswordGate.verify()` y `ProfileUsersCore`.
2. El verificador PBKDF2, la sal y el bloqueo de intentos siguen siendo gestionados por el sistema original. HORUS-MASTER no almacena la contraseña ni crea un segundo verificador.
3. La primera activación requiere confirmación nativa y la contraseña correcta del perfil seleccionado. El perfil queda registrado como propietario local.
4. Cada activación posterior vuelve a comprobar la contraseña mediante `PasswordGate`.
5. No se utiliza Android Keystore, HMAC, BiometricPrompt ni permisos biométricos para HORUS-MASTER.
6. JavaScript no puede enviar un booleano de autenticación ni establecer directamente la concesión.
7. El marcador de propietario se guarda en las preferencias privadas de la aplicación. Al no estar firmado por Keystore, esto no protege frente a un atacante con root o capacidad para modificar los datos privados de la aplicación. Es una limitación deliberada de la decisión de reutilizar el login original y retirar Keystore.

## Concesión y ciclo de vida

- La duración temporal inicial es cero (sin caducidad temporal); el propietario puede configurar una duración.
- El usuario desactiva HORUS-MASTER explícitamente desde Ajustes o la notificación.
- El bloqueo de la interfaz y el cierre de sesión no deben revocar la concesión.
- La concesión sigue residiendo en memoria nativa. Aunque el servicio en primer plano ayuda a mantener el proceso, la autorización todavía no se recupera de forma durable después de una muerte completa del proceso o un reinicio.
- Android puede detener o restringir servicios, especialmente tras un force-stop o por políticas de batería. No se promete ejecución ininterrumpida en esas condiciones.
- Reanudar tareas interrumpidas requiere además persistencia de trabajos, checkpoints e idempotencia; no se debe repetir automáticamente un efecto externo sin reconciliar su resultado.

## Estado de implementación

Implementado en el repositorio:

- `HorusMasterOwnerStore.kt`: registro de un único perfil propietario en preferencias privadas, sin Keystore ni firma HMAC.
- `HorusMasterGate.kt`: valida el token separado `HORUS-MASTER`, el perfil propietario y la contraseña mediante el verificador original de HORUS.
- `HorusDeviceModule.kt`: diálogo nativo para confirmar la primera reclamación y solicitar la contraseña original de HORUS para activar el modo.
- `HorusMasterRuntime.kt`: comparte la instancia del gate entre el módulo React Native y el servicio.
- `HorusMasterForegroundService.kt`: notificación persistente con acción **DESACTIVAR**.
- `App.tsx`: bloquear la interfaz o cerrar sesión ya no revoca HORUS-MASTER.
- Pruebas Kotlin del gate cubren activación por contraseña, reclamación, propietario, bloqueo, expiración y revocación.

## Limitaciones pendientes

**HORUS-MASTER todavía no es un administrador operativo completo.**

1. El estado de autorización no se restaura tras la muerte del proceso ni tras reiniciar el dispositivo. Debe añadirse un registro durable de concesión y un arranque seguro del servicio, sin guardar contraseñas.
2. Las tareas en curso aún necesitan un almacén durable de trabajos, checkpoints e identificadores de idempotencia para reanudarse sin duplicar operaciones.
3. Cada operación administrativa debe consultar el gate nativo justo antes de ejecutarse y denegar por defecto.
4. La operación protegida de borrado global de datos y el resto de acciones administrativas requieren pruebas de integración adicionales.
5. Falta validar en dispositivo el comportamiento del servicio, la notificación y la recuperación tras cierre inesperado.
6. La autenticación no reemplaza permisos Android, MFA, CAPTCHA, consentimiento ni aprobaciones humanas.

No habilitar nuevas operaciones privilegiadas hasta integrar y probar cada control.
