# HORUS-MASTER — autoridad administrativa del núcleo

## Propósito

HORUS-MASTER es el modo de administración de máximo nivel integrado en el núcleo de HORUS. No es una segunda aplicación, un agente independiente ni un proveedor de IA.

## Activación

- La mención explícita de `HORUS-MASTER` solicita activar el modo.
- La mención solo dispara el flujo de autorización: no es una contraseña ni concede permisos por sí misma.
- HORUS debe verificar la identidad del propietario mediante su sistema de autenticación de confianza y exigir una reautenticación/confirmación antes de conceder privilegios.
- El nombre de usuario, perfil o texto aportado en el chat nunca se considera prueba de identidad.

## Autoridad

Una vez autorizado, HORUS-MASTER puede solicitar operaciones administrativas del núcleo y de la instalación, por ejemplo:

- inspeccionar configuración y estado;
- administrar agentes, herramientas y servidores MCP;
- crear, editar, respaldar y restaurar archivos de configuración;
- instalar, actualizar, probar y diagnosticar componentes;
- gestionar permisos y capacidades locales;
- preparar compilaciones y despliegues.

La autorización no anula los límites del sistema operativo, Android, las aplicaciones externas ni los permisos que el propietario no haya concedido.

## Protección obligatoria

1. Autorización exclusiva del propietario, con identidad obtenida del subsistema de autenticación de HORUS.
2. Reautenticación o confirmación reforzada al activar el modo.
3. Permisos mínimos por operación; las acciones destructivas o externas requieren confirmación específica.
4. Sesión administrativa temporal: revocar al cerrar sesión, bloquear la aplicación o terminar la sesión autorizada.
5. Registro de auditoría de operaciones, sin guardar contraseñas, tokens, cookies ni secretos.
6. No permitir que agentes subordinados se autoasignen el rol de propietario o modifiquen la identidad raíz.
7. Cambios en autenticación, permisos, claves, red, instalación o datos requieren aprobación explícita del propietario.
8. No desactivar controles de seguridad ni saltarse CAPTCHA, MFA u otras verificaciones humanas.

## Implementación inicial

`src/security/horusMaster.ts` contiene el detector del comando y la función de decisión. Es una pieza del núcleo, no una integración terminada por sí sola. La aplicación debe conectarla al estado de autenticación real, al gestor de sesiones y a las puertas de autorización de cada herramienta privilegiada antes de anunciar HORUS-MASTER como operativo.

## Pruebas mínimas

- Una mención no autenticada no concede acceso.
- Un usuario autenticado distinto del propietario no concede acceso.
- El propietario sin reautenticación no recibe acceso.
- Solo el propietario reautenticado obtiene el ámbito administrativo.
- La autorización se revoca al terminar la sesión.
- Ningún log registra secretos ni credenciales.
