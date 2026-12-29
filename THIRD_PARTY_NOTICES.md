# Avisos de terceros

## Referencias técnicas

- HORUS upstream — https://github.com/scarif-labs/horus — licencia MIT publicada en su repositorio.
- AndCode — https://github.com/yuga-hashimoto/and-code — licencia MIT publicada en su repositorio.

Estas entradas registran referencias técnicas; no implican que se haya copiado código fuente de esos proyectos.

## Herramientas instaladas en tiempo de ejecución

HORUS instala estas herramientas en los perfiles privados de PRoot. No se incluyen sus binarios en el repositorio:

- **OpenCode CLI V2** — paquete `@opencode/cli@2.6.7`, proyecto https://github.com/anomalyco/opencode, licencia MIT. El paquete se descarga durante el aprovisionamiento del perfil OpenCode.
- **Codex CLI** — paquete `@openai/codex`, proyecto https://github.com/openai/codex, licencia Apache-2.0. Se instala en el perfil Codex de HORUS.
- **Claude Code CLI** — instalador oficial https://claude.ai/install.sh. Se instala en los perfiles Claude y OpenCode según el destino solicitado. Su uso está sujeto a los términos y licencia de Anthropic; HORUS no redistribuye su binario.

Las integraciones oficiales de proveedores de OpenCode usan la autenticación propia de cada herramienta. HORUS no copia credenciales ni tokens entre perfiles.

## Dependencias opcionales no activadas

El complemento de terceros `codex-opencode-multiuser` se evaluó como vía para ejecutar `codex app-server` dentro de OpenCode, pero no se activa en HORUS: el entorno Android/PRoot no ofrece el sandbox Linux esperado por Codex y no se ha validado una equivalencia segura de permisos. No forma parte de las dependencias activas de HORUS.
