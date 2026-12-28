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
6. Cada operación privilegiada debe consultar el gate nativo justo antes de ejecutarse.
5. Cada operación privilegiada debe consultar el gate nativo justo antes de ejecutarse.
6. Las operaciones destructivas o externas requieren confirmación separada y registro de auditoría sin contraseñas, tokens ni contenido privado.
7. El modo nunca puede saltarse permisos Android, MFA, CAPTCHA, consentimiento ni aprobaciones humanas.

## Estado de implementación

Implementado en el repositorio:

- `src/security/horusMaster.ts`: detector de palabra clave y evaluador de decisión aislado.
- `HorusMasterOwnerStore.kt`: registro del propietario firmado con HMAC-SHA256 mediante una clave no exportable de Android Keystore; verifica la firma al leer y falla de forma cerrada si el registro heredado no está firmado, falta la clave o la firma no coincide.
- `HorusMasterBiometricAuthenticator.kt`: crea una clave HMAC por operación en Android Keystore, vinculada a autenticación biométrica fuerte; Android no entrega datos biométricos a HORUS.
- `HorusMasterGate.kt`: exige la palabra clave como token separado, valida el perfil, exige confirmación explícita de reclamación cuando no hay propietario y acepta autenticación biométrica verificada o contraseña a través de `PasswordGate`.
- `HorusDeviceModule.kt`: expone solicitud, consulta, revocación y configuración de duración; la duración se guarda en preferencias privadas y se aplica a la siguiente concesión.
- `src/profile/profileStore.ts`: expone `getHorusMasterDuration()` y `setHorusMasterDuration()` para que la interfaz de propietario permita configurar la caducidad.
- `src/profile/profileStore.ts`: puente TypeScript hacia el módulo nativo.
- `HorusMasterGateTest.kt` y `__tests__/horusMaster.test.ts`: pruebas de lógica para disparador, autenticación, propietario, expiración y revocación.

## Limitaciones que impiden habilitarlo como administrador real

**HORUS-MASTER todavía no está habilitado para ejecutar operaciones administrativas privilegiadas.**

1. El nuevo registro usa HMAC-SHA256 con clave Android Keystore y rechaza los registros antiguos sin firma. No existe todavía una recuperación segura de una instalación cuyo registro o clave se haya perdido; en ese caso se bloquea, no se permite reclamar de nuevo.
2. La concesión nativa usa la duración que el propietario haya configurado: cero (valor inicial) significa sin caducidad temporal; también se admiten valores entre 1 minuto y 365 días. La concesión desaparece al morir el proceso. La app ya solicita revocación al bloquear y al cerrar sesión/cambiar de perfil; aún falta probar esos recorridos en Android.
3. No hay todavía operaciones administrativas del runtime conectadas a una comprobación obligatoria de `HorusMasterGate.isActive()`. La mera existencia de la API no protege una operación que no la consulte.
4. El texto `HORUS-MASTER` aún no está conectado al flujo de mensajes de un agente conversacional de la app; el puente nativo está disponible para esa integración, pero no existe una pantalla de chat HORUS que lo invoque.
5. Las pruebas Kotlin añadidas no se han ejecutado en un entorno Gradle/Android; falta compilar y verificar el módulo React Native.
6. La confirmación explícita de propiedad se solicita mediante un diálogo Android nativo. La biometría puede usar huella u otro método fuerte admitido por el dispositivo; Android decide el sensor y HORUS no puede forzar exclusivamente el lector de huellas. Falta probarlo en dispositivo y revisar el ciclo completo con el futuro chat/agente. La recuperación de instalaciones bloqueadas por pérdida de clave sigue pendiente.
7. La configuración de duración ya está disponible en el puente nativo/TypeScript, pero todavía falta una pantalla de ajustes para que el propietario la cambie sin herramientas de desarrollo.

Por tanto, el gate nativo es una primera implementación técnica, **no una garantía de seguridad terminada ni un modo de administración operativo**. No mostrar HORUS-MASTER como activo ni permitir acciones privilegiadas hasta cerrar y probar todos los puntos anteriores.

## Siguiente integración

1. Añadir una pantalla de ajustes de propietario para elegir duración (cero = manual/sesión; 1 minuto–365 días).
2. Probar en dispositivo la reclamación, autenticación biométrica, fallback de contraseña y revocación.
3. Conectar revocación al ciclo de vida real de autenticación y bloqueo de HORUS.
4. Envolver cada operación administrativa nativa con comprobación del gate; denegar por defecto.
5. Añadir auditoría de acciones, confirmación para cambios irreversibles y pruebas de llamadas directas al módulo.
6. Ejecutar pruebas unitarias/instrumentadas y validaciones CI antes de habilitar el modo.

## Límites de privilegio

El modo de propietario puede administrar la configuración, los agentes, integraciones y operaciones locales de HORUS. No puede anular el sandbox de Android, permisos del sistema, autenticación externa, MFA, CAPTCHA, consentimiento del usuario ni aprobaciones humanas.
