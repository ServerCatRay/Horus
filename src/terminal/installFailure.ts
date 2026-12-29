import type {TerminalToolchainTarget} from '../native/NativeTerminalRuntime';
import {isValidTerminalRuntimeErrorCode} from './distroContract';
import {readProvisionDiagnostics, safeExitCode, safeProvisionStage, sanitizeProvisionLog, type ProvisioningDiagnostics} from './provisioningDiagnostics';
import {toolchainInstallLabel} from './toolchainLabels';

/** Why a first-run install stopped, as far as Horus can tell. */
export type InstallFailureKind = 'offline' | 'network' | 'storage' | 'permissions' | 'node_version' | 'packages' | 'unknown';

export type InstallFailure = Readonly<{
  kind: InstallFailureKind;
  errorCode?: string;
  diagnostics?: ProvisioningDiagnostics;
  /** The last provisioning stage, e.g. `codex_failed`. */
  stage?: string;
  /** The end of the install log, cleaned for reading. */
  log?: string;
}>;

// Output kept while an install runs. The end of the log explains a failure.
export const INSTALL_LOG_TAIL_CHARS = 8000;
const SHOWN_LOG_LINES = 40;

const NETWORK_PATTERN = new RegExp([
  'ENOTFOUND', 'EAI_AGAIN', 'ENETUNREACH', 'ECONNREFUSED', 'ECONNRESET', 'ETIMEDOUT', 'EHOSTUNREACH',
  'fetch failed', 'network request to', 'Could not resolve host', 'Could not resolve',
  'Temporary failure (in name )?resolution', 'Network is unreachable', 'Failed to fetch',
  'Connection timed out', 'Failed to connect', 'unable to (select packages|fetch)', 'temporary error',
  // Alpine's apk prints musl's wording and its own DNS/TLS prefixes.
  'Network unreachable', 'Host is unreachable', 'Connection refused', 'Connection reset', 'DNS:', 'TLS:',
  'secure download connection failed',
].join('|'), 'i');

/** Classifies a failed install from its log, its last stage, and whether Android sees a network. */
export function classifyInstallFailure(log: string, stage: string | undefined, online: boolean | undefined): InstallFailureKind {
  if (online === false) return 'offline';
  if (/ENOSPC|No space left on device/i.test(log)) return 'storage';
  if (NETWORK_PATTERN.test(log)) return 'network';
  if (/EBADENGINE/i.test(log)) return 'node_version';
  if (/EACCES|permission denied/i.test(log)) return 'permissions';
  if (stage === 'apk_failed' || stage === 'github_failed') return 'packages';
  return 'unknown';
}

const ANSI_PATTERN = /\u001b\[[0-?]*[ -/]*[@-~]|\u001b\][^\u0007\u001b]*(?:\u0007|\u001b\\)|\u001b[@-Z\\-_]/g;
const PROGRESS_LINE = /^(Downloading|Installing) [^\n]*… (\d+%|\d+ MB)/;

/** The readable end of an install log: no escapes, markers, or progress ticks. */
export function cleanInstallLog(raw: string): string | undefined {
  const lines = raw
    .replace(ANSI_PATTERN, '')
    .split('\n')
    // A carriage return redraws its line; keep what was drawn last.
    .map(line => (line.split('\r').filter(part => part.length > 0).pop() ?? '').trimEnd())
    .filter(line => line.length > 0 && !line.startsWith('HORUS_'));
  // Progress lines repeat; only the last one says how far it got.
  const kept = lines.filter((line, index) => !PROGRESS_LINE.test(line) || !lines.slice(index + 1).some(next => PROGRESS_LINE.test(next)));
  const tail = kept.slice(-SHOWN_LOG_LINES).join('\n').trim();
  return tail.length > 0 ? tail : undefined;
}

export type InstallFailureCopy = Readonly<{title: string; reason: string; advice: string}>;

/** What the failure screen says, in plain words. */
export function installFailureCopy(failure: InstallFailure, toolchain: TerminalToolchainTarget): InstallFailureCopy {
  const label = toolchainInstallLabel(toolchain);
  const title = `No se pudo instalar ${label}`;
  // Claude Code always downloads from Anthropic; the others can use a mirror.
  const mirror = toolchain === 'claude' ? '' : ' También puedes elegir otro espejo en Ajustes › Descargas.';
  if (failure.diagnostics?.outcome === 'timed_out') return {title, reason: 'La instalación ha tardado demasiado.', advice: 'Inténtalo de nuevo. Si sigue fallando, envía los diagnósticos que aparecen abajo.'};
  if (failure.diagnostics?.outcome === 'cancelled') return {title, reason: 'La instalación se ha cancelado.', advice: 'Vuelve a intentarlo cuando quieras.'};
  switch (failure.kind) {
    case 'offline':
      return {title, reason: 'Tu teléfono no tiene conexión.', advice: `HORUS descarga ${label} la primera vez que lo abres. Activa el Wi-Fi o los datos móviles y vuelve a intentarlo.`};
    case 'network':
      return {title, reason: 'No se ha podido completar la descarga.', advice: `Comprueba que la conexión funciona y que no está bloqueada por una VPN, un cortafuegos o un portal cautivo. Después, vuelve a intentarlo.${mirror}`};
    case 'storage':
      return {title, reason: 'No queda espacio de almacenamiento en tu teléfono.', advice: `Libera espacio y vuelve a intentarlo. ${label} necesita varios cientos de MB.`};
    case 'permissions':
      return {title, reason: 'HORUS no ha podido escribir los archivos necesarios.', advice: 'Inténtalo de nuevo. Si sigue fallando, envía el informe con el registro que aparece abajo.'};
    case 'node_version':
      return {title, reason: `${label} necesita una versión de Node.js más reciente que la instalada en este Linux.`, advice: 'Envía el registro que aparece abajo para que podamos incluir una versión compatible en HORUS.'};
    case 'packages':
      return {title, reason: 'No se han podido instalar los paquetes del sistema.', advice: 'Normalmente se debe a la conexión o al espejo de paquetes. Vuelve a intentarlo o elige otro espejo en Ajustes › Descargas.'};
    case 'unknown':
      return {title, reason: 'El instalador se ha detenido antes de terminar.', advice: 'Inténtalo de nuevo. Si sigue fallando, envía el informe con el registro que aparece abajo.'};
  }
}

/** Safe for both the onboarding screen and a shareable report; no raw values survive. */
export function installFailureDetails(failure: InstallFailure): string {
  const diagnostics = failure.diagnostics === undefined ? undefined : readProvisionDiagnostics(failure.diagnostics);
  const stage = safeProvisionStage(diagnostics?.stage ?? failure.stage);
  const code = isValidTerminalRuntimeErrorCode(failure.errorCode) || ['unavailable', 'invalid_response'].includes(failure.errorCode ?? '') ? failure.errorCode : undefined;
  return [
    ...(code === undefined ? [] : [`Error: ${code}`]),
    ...(diagnostics === undefined ? [] : [`Resultado: ${diagnostics.outcome}`]),
    `Fase: ${stage ?? 'no disponible'}`,
    `Salida del proceso: ${safeExitCode(diagnostics?.exitCode) ?? 'no disponible'}`,
    ...(diagnostics?.commandExitCode === undefined ? [] : [`Salida del comando: ${diagnostics.commandExitCode}`]),
    sanitizeProvisionLog(diagnostics?.log ?? failure.log),
  ].join('\n');
}

export function provisioningInstallFailure(errorCode: string | undefined, diagnostics: ProvisioningDiagnostics | undefined): InstallFailure {
  return {
    kind: classifyInstallFailure(diagnostics?.log ?? '', diagnostics?.stage, undefined),
    ...(errorCode === undefined ? {} : {errorCode}),
    ...(diagnostics === undefined ? {} : {diagnostics}),
  };
}
