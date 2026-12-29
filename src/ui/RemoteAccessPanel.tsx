import React from 'react';
import {StyleSheet, Text} from 'react-native';
import {uiColors} from './brand';
import {SettingsAction, SettingsRow, SettingsSection, SettingsSwitch} from './SettingsList';
import {UI_FONT_FAMILY} from './typography';
import {
  readRemoteAccess,
  remoteAccessStatusLabel,
  revokeRemoteComputer,
  setRemoteAccessEnabled,
  type RemoteAccessResult,
  type RemoteAccessSnapshot,
} from '../remote/remoteAccess';

type RemoteAccessPanelProps = Readonly<{
  read?: () => Promise<RemoteAccessResult>;
  setEnabled?: (enabled: boolean) => Promise<RemoteAccessResult>;
  revoke?: (fingerprint: string) => Promise<RemoteAccessResult>;
}>;

const TRANSITION_POLL_MS = 1500;
const STEADY_POLL_MS = 5000;

export function RemoteAccessPanel({
  read = readRemoteAccess,
  setEnabled = setRemoteAccessEnabled,
  revoke = revokeRemoteComputer,
}: RemoteAccessPanelProps): React.JSX.Element {
  const [snapshot, setSnapshot] = React.useState<RemoteAccessSnapshot | undefined>();
  const [busy, setBusy] = React.useState(false);
  const [error, setError] = React.useState(false);
  const mountedRef = React.useRef(true);

  const apply = React.useCallback((result: RemoteAccessResult) => {
    if (!mountedRef.current) return;
    if (result.kind === 'success') {
      setSnapshot(result.snapshot);
      setError(false);
    } else {
      setError(true);
    }
  }, []);

  React.useEffect(() => {
    mountedRef.current = true;
    read().then(apply).catch(() => undefined);
    return () => {
      mountedRef.current = false;
    };
  }, [apply, read]);

  // Follow the server closely while it installs or starts. Otherwise check
  // now and then: a paired computer can turn it off (`horus stop`) or on
  // (`horus pair`) while this screen is open.
  const transitioning = snapshot?.enabled === true && (snapshot.state === 'starting' || snapshot.state === 'installing' || snapshot.state === 'stopped');
  React.useEffect(() => {
    const timer = setInterval(() => {
      read().then(apply).catch(() => undefined);
    }, transitioning ? TRANSITION_POLL_MS : STEADY_POLL_MS);
    return () => clearInterval(timer);
  }, [apply, read, transitioning]);

  const run = React.useCallback(async (action: () => Promise<RemoteAccessResult>) => {
    if (busy) return;
    setBusy(true);
    apply(await action());
    if (mountedRef.current) setBusy(false);
  }, [apply, busy]);

  const enabled = snapshot?.enabled === true;
  const computers = snapshot?.computers ?? [];
  return (
    <SettingsSection
      footer={error && snapshot !== undefined ? 'No se pudo actualizar el acceso remoto. Inténtalo de nuevo.' : 'Opcional. Ejecuta `horus pair` en un ordenador conectado por USB para abrir aquí una terminal mediante SSH. Solo pueden iniciar sesión los ordenadores vinculados con tu contraseña de HORUS. No se escucha en la red Wi-Fi.'}
      footerTone={error && snapshot !== undefined ? 'danger' : 'muted'}
      testID="remote-access-panel"
      title="ACCESO REMOTO">
      <SettingsRow
        below={<Text style={styles.status} testID="remote-access-status">{snapshot === undefined ? (error ? 'No disponible' : 'Cargando…') : remoteAccessStatusLabel(snapshot)}</Text>}
        icon="laptop"
        label="Usar desde un ordenador"
        right={(
          <SettingsSwitch
            accessibilityLabel={enabled ? 'Desactivar acceso remoto' : 'Activar acceso remoto'}
            disabled={snapshot === undefined || busy}
            onPress={() => { void run(() => setEnabled(!enabled)); }}
            testID="remote-access-toggle"
            value={enabled}
          />
        )}
      />
      {computers.map(computer => (
        <SettingsRow
          detail={computer.fingerprint}
          key={computer.fingerprint}
          label={computer.label === '' ? 'Clave sin nombre' : computer.label}
          right={(
            <SettingsAction
              accessibilityLabel={`Revocar ${computer.label}`}
              disabled={busy}
              label="REVOCAR"
              onPress={() => { void run(() => revoke(computer.fingerprint)); }}
              testID="remote-access-revoke"
              tone="danger"
            />
          )}
          testID="remote-access-computer"
        />
      ))}
    </SettingsSection>
  );
}

const styles = StyleSheet.create({
  status: {color: uiColors.subdued, fontFamily: UI_FONT_FAMILY, fontSize: 9, lineHeight: 13, marginLeft: 32, marginTop: 4},
});
