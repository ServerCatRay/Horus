# HORUS-MASTER — autorización administrativa

## Objetivo

`HORUS-MASTER` es el disparador explícito del modo de administración de máximo nivel del núcleo HORUS. No es una contraseña, un token, una identidad ni una forma de autenticación.

## Regla de seguridad

La mención de la palabra clave nunca concede privilegios por sí sola. La autorización final depende de una reautenticación de contraseña validada en Kotlin, del perfil propietario registrado y de una concesión nativa temporal.

Condiciones obligatorias:

1. La identidad propietaria debe proceder de un registro nativo de instalación íntegro.
2. La contraseña se verifica mediante `PasswordGate`, por lo que comparte el bloqueo persistente por intentos fallidos.
3. JavaScript no puede enviar un booleano de autenticación ni establecer directamente el propietario o el estado de autorización.
4. La concesión vive en memoria nativa, caduca por tiempo y debe revocarse al cerrar sesión, bloquear la aplicación o cambiar el perfil.
5. Cada operación privilegiada debe consultar el gate nativo justo antes de ejecutarse.
6. Las operaciones destructivas o externas requieren confirmación separada y registro de auditoría sin contraseñas, tokens ni contenido privado.
7. El modo nunca puede saltarse permisos Android, MFA, CAPTCHA, consentimiento ni aprobaciones humanas.

## Estado de implementación

Implementado en el repositorio:

- `src/security/horusMaster.ts`: detector de palabra clave y evaluador de decisión aislado.
- `HorusMasterOwnerStore.kt`: registro del propietario firmado con HMAC-SHA256 mediante una clave no exportable de Android Keystore; verifica la firma al leer y falla de forma cerrada si el registro heredado no está firmado, falta la clave o la firma no coincide.\n- `HorusMasterGate.kt`: exige la palabra clave como token separado, valida el perfil, exige confirmación explícita de reclamación cuando no hay propietario, verifica la contraseña a través de `PasswordGate` y emite una concesión solo en memoria.
- `HorusDeviceModule.kt`: expone solicitud, consulta y revocación del permiso nativo.
- `src/profile/profileStore.ts`: puente TypeScript hacia el módulo nativo.
- `HorusMasterGateTest.kt` y `__tests__/horusMaster.test.ts`: pruebas de lógica para disparador, autenticación, propietario, expiración y revocación.

## Limitaciones que impiden habilitarlo como administrador real

**HORUS-MASTER todavía no está habilitado para ejecutar operaciones administrativas privilegiadas.**

1. El nuevo registro usa HMAC-SHA256 con clave Android Keystore y rechaza los registros antiguos sin firma. No existe todavía una recuperación segura de una instalación cuyo registro o clave se haya perdido; en ese caso se bloquea, no se permite reclamar de nuevo.
2. La concesión nativa expira a los 15 minutos y desaparece al morir el proceso. La app ya solicita revocación al bloquear y al cerrar sesión/cambiar de perfil; aún falta probar esos recorridos en Android.
3. No hay todavía operaciones administrativas del runtime conectadas a una comprobación obligatoria de `HorusMasterGate.isActive()`. La mera existencia de la API no protege una operación que no la consulte.
4. El texto `HORUS-MASTER` aún no está conectado al flujo de mensajes de un agente conversacional de la app; el puente nativo está disponible para esa integración, pero no existe una pantalla de chat HORUS que lo invoque.
5. Las pruebas Kotlin añadidas no se han ejecutado en un entorno Gradle/Android; falta compilar y verificar el módulo React Native.
6. La confirmación explícita de reclamación está añadida al gate, pero falta comprobar que la interfaz nativa la presente y que ningún agente pueda simularla. La recuperación de instalaciones bloqueadas por pérdida de clave sigue pendiente.

Por tanto, el gate nativo es una primera implementación técnica, **no una garantía de seguridad terminada ni un modo de administración operativo**. No mostrar HORUS-MASTER como activo ni permitir acciones privilegiadas hasta cerrar y probar todos los puntos anteriores.

## Siguiente integración

1. Completar y probar la confirmación nativa de reclamación y definir recuperación segura sin permitir apropiación.
2. Conectar revocación al ciclo de vida real de autenticación y bloqueo de HORUS.
3. Envolver cada operación administrativa nativa con comprobación del gate; denegar por defecto.
4. Añadir auditoría de acciones, confirmación para cambios irreversibles y pruebas de llamadas directas al módulo.
5. Ejecutar pruebas unitarias/instrumentadas y build completo antes de habilitar el modo.

## Límites de privilegio

El modo de propietario puede administrar la configuración, los agentes, integraciones y operaciones locales de HORUS. No puede anular el sandbox de Android, permisos del sistema, autenticación externa, MFA, CAPTCHA, consentimiento del usuario ni aprobaciones humanas.
