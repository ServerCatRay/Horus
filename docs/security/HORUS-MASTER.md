# HORUS-MASTER — autorización administrativa

## Objetivo

`HORUS-MASTER` es el disparador explícito del modo de administración de máximo nivel del núcleo HORUS. No es una contraseña, un token, una identidad ni una forma de autenticación.

## Regla de seguridad

La mención de la palabra clave nunca concede privilegios por sí sola. La autorización final depende de una reautenticación de contraseña validada en Kotlin, del perfil propietario registrado y de una concesión nativa temporal.

Condiciones obligatorias:

1. La identidad propietaria debe proceder de un registro nativo de instalación íntegro.
2. La autenticación principal usa `BiometricPrompt` con un `CryptoObject` HMAC cuya clave exige autenticación biométrica fuerte por operación y permanece en Android Keystore.
3. La contraseña se mantiene como alternativa explícita y se verifica mediante `PasswordGate`, por lo que comparte el bloqueo persistente por intentos fallidos.
4. JavaScript no puede enviar un booleano de autenticación ni establecer directamente el propietario o el estado de autorización.
5. La concesión vive en memoria nativa. Su caducidad temporal la configura el propietario; cero significa sin caducidad temporal. El bloqueo, cierre de sesión, cambio de perfil y muerte del proceso siguen revocándola.
6. El servicio en primer plano solo mantiene vivo el proceso que contiene esa concesión; no restaura ni persiste autorizaciones después de la muerte del proceso o un reinicio.
7. Cada operación privilegiada debe consultar el gate nativo justo antes de ejecutarse.
8. Las operaciones destructivas o externas requieren confirmación separada y registro de auditoría sin contraseñas, tokens ni contenido privado.
9. El modo nunca puede saltarse permisos Android, MFA, CAPTCHA, consentimiento ni aprobaciones humanas.

## Estado de implementación

Implementado en el repositorio:

- `src/security/horusMaster.ts`: detector de palabra clave y evaluador de decisión aislado.
- `HorusMasterOwnerStore.kt`: registro del propietario firmado con HMAC-SHA256 mediante una clave no exportable de Android Keystore; verifica la firma al leer y falla de forma cerrada si el registro heredado no está firmado, falta la clave o la firma no coincide.
- `HorusMasterBiometricAuthenticator.kt`: crea una clave HMAC por operación en Android Keystore, vinculada a autenticación biométrica fuerte; Android no entrega datos biométricos a HORUS.
- `HorusMasterGate.kt`: exige la palabra clave como token separado, valida el perfil, exige confirmación explícita de reclamación cuando no hay propietario y acepta autenticación biométrica verificada o contraseña a través de `PasswordGate`.
- `HorusDeviceModule.kt`: expone solicitud, consulta, revocación y configuración de duración; la duración se guarda en preferencias privadas y se aplica a la siguiente concesión.
- `HorusMasterRuntime.kt`: comparte una única instancia del gate entre el módulo React Native y el servicio Android, dentro del proceso principal.
- `HorusMasterForegroundService.kt`: mantiene una concesión ya autorizada mientras HORUS está en segundo plano, con notificación persistente y acción **DESACTIVAR**. No concede permisos ni restaura autorizaciones; al destruirse revoca el gate.
- `src/profile/profileStore.ts`: puente TypeScript hacia el módulo nativo y configuración de caducidad para el propietario.
- `src/ui/SessionSettingsScreen.tsx`: la sección aparece al propietario registrado y también permite al primer perfil reclamar una instalación aún no reclamada. La reclamación se confirma en un diálogo Android nativo y exige autenticación biométrica o contraseña antes de registrar al propietario.
- `HorusMasterGateTest.kt` y `__tests__/horusMaster.test.ts`: pruebas de lógica para disparador, autenticación, propietario, expiración y revocación.

## Limitaciones que impiden habilitarlo como administrador real

**HORUS-MASTER todavía no es un administrador operativo completo.** La primera operación protegida es el borrado global de datos; aún no existe un catálogo completo de acciones administrativas.

1. El nuevo registro usa HMAC-SHA256 con clave Android Keystore y rechaza los registros antiguos sin firma. No existe todavía una recuperación segura de una instalación cuyo registro o clave se haya perdido; en ese caso se bloquea, no se permite reclamar de nuevo.
2. La concesión nativa usa la duración que el propietario haya configurado: cero (valor inicial) significa sin caducidad temporal; también se admiten valores entre 1 minuto y 365 días. El servicio en primer plano mantiene el proceso principal mientras Android lo permita y muestra una notificación persistente con acción **DESACTIVAR**. La concesión desaparece al morir el proceso, forzar la detención o reiniciar el dispositivo. El servicio no es sticky y no se inicia al arrancar el teléfono. La app ya solicita revocación al bloquear y al cerrar sesión/cambiar de perfil; aún falta probar esos recorridos en Android.
3. La operación nativa `resetRuntime(scope=all-user-data)` ya consulta `HorusMasterGate.isActive()` antes de borrar los datos y devuelve `horus_master_required` cuando no existe una concesión válida. La política está cubierta por pruebas del contrato Kotlin. Las demás operaciones administrativas futuras aún deben integrarse individualmente; la mera existencia de la API no las protege.
4. La activación manual está disponible en Ajustes para el propietario. Si la instalación está sin reclamar, el primer perfil puede iniciar la reclamación escribiendo exactamente `HORUS-MASTER`; un diálogo Android nativo exige confirmación explícita y autenticación biométrica o contraseña. Las instalaciones con registro inválido no permiten reclamar de nuevo. No existe todavía un chat de agente dentro de HORUS, por lo que la detección automática de la palabra clave en mensajes del agente sigue pendiente.
5. Las pruebas Kotlin añadidas no se han ejecutado en un entorno Gradle/Android; falta validar el servicio y el módulo React Native en CI/dispositivo. La notificación requiere que las notificaciones de HORUS estén permitidas; si están desactivadas, la solicitud revoca la concesión y devuelve `notifications_required`.
6. La confirmación explícita de propiedad se solicita mediante un diálogo Android nativo. La biometría puede usar huella u otro método fuerte admitido por el dispositivo; Android decide el sensor y HORUS no puede forzar exclusivamente el lector de huellas. Falta probarlo en dispositivo y revisar el ciclo completo con el futuro chat/agente. La recuperación de instalaciones bloqueadas por pérdida de clave sigue pendiente.
7. La configuración de duración está disponible en el puente nativo/TypeScript y en Ajustes; solo se muestra después de que el registro nativo identifique al propietario. La primera reclamación se muestra únicamente cuando el registro está realmente sin reclamar; un registro inválido o perteneciente a otro perfil no ofrece esa opción.

Por tanto, el estado «activo» solo confirma que existe una concesión nativa en memoria; **no significa que HORUS-MASTER sea todavía un administrador completo ni una garantía de seguridad terminada**. No habilitar nuevas operaciones privilegiadas hasta integrar y probar cada control.

## Siguiente integración

1. Añadir y ejecutar pruebas de ciclo de vida del servicio y de la nueva activación en Ajustes: arranque con gate activo, rechazo sin gate, acción de notificación, expiración, bloqueo, logout y destrucción del servicio.
2. Probar en dispositivo la reclamación, autenticación biométrica, fallback de contraseña, notificación persistente y revocación desde la notificación.
3. Conectar revocación al ciclo de vida real de autenticación y bloqueo de HORUS.
4. Envolver cada operación administrativa nativa con comprobación del gate; denegar por defecto.
5. Añadir auditoría de acciones, confirmación para cambios irreversibles y pruebas de llamadas directas al módulo.
6. Validar el flujo completo antes de habilitar el modo administrativo real.

## Límites de privilegio

El modo de propietario puede administrar la configuración, los agentes, integraciones y operaciones locales de HORUS. No puede anular el sandbox de Android, permisos del sistema, autenticación externa, MFA, CAPTCHA, consentimiento del usuario ni aprobaciones humanas.
