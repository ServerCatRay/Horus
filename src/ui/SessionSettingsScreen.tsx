import React from 'react';
import {Linking, ScrollView, StyleSheet, Text, TextInput, View} from 'react-native';
import {ScreenShell} from '../screen/ScreenShell';
import {BackgroundPermissionsPanel} from './BackgroundPermissions';
import {BrandBackButton, BrandHeader, uiColors} from './brand';
import {DownloadSourcesPanel} from './DownloadSourcesPanel';
import {InteractivePressable as Pressable} from './InteractivePressable';
import {RemoteAccessPanel} from './RemoteAccessPanel';
import {SettingsAction, SettingsExternalMark, SettingsRow, SettingsSection} from './SettingsList';
import {UI_FONT_FAMILY} from './typography';
import {getHorusMasterDuration, getHorusMasterOwnershipStatus, isHorusMasterActive, requestHorusMaster, revokeHorusMaster, setHorusMasterDuration, type LinuxDistro} from '../profile/profileStore';
import {useHardwareBack} from './useHardwareBack';
import {
  readSessionSettings,
  TERMINAL_SESSION_LIMIT_MAX,
  TERMINAL_SESSION_LIMIT_MIN,
  writeSessionLimit,
  type SessionSettings,
  type SessionSettingsResult,
} from '../terminal/session/sessionSettings';

export const HORUS_DOCS_URL = 'https://www.scariflabs.com/horus/docs';

type SessionSettingsScreenProps = Readonly<{
  onBack: () => void;
  openUrl?: (url: string) => Promise<unknown>;
  readSettings?: () => Promise<SessionSettingsResult>;
  saveLimit?: (limit: number) => Promise<SessionSettingsResult>;
  distro?: LinuxDistro;
}>;

function errorLabel(errorCode: string): string {
  if (errorCode === 'unavailable') return 'The native runtime is unavailable. Reopen Horus and try again.';
  if (errorCode === 'invalid_response') return 'Horus returned an unreadable settings response. Try again.';
  return 'Could not save this setting. Try again.';
}

function limitLabel(limit: number): string {
  return limit === 1 ? '1 app' : `${limit} apps`;
}

/** Device-wide settings. Users, switching, and log out live on the user card's screen. */
export function SessionSettingsScreen({onBack, openUrl = url => Linking.openURL(url), readSettings = readSessionSettings, saveLimit = writeSessionLimit, distro}: SessionSettingsScreenProps): React.JSX.Element {
  const [settings, setSettings] = React.useState<SessionSettings | undefined>();
  const [loading, setLoading] = React.useState(true);
  const [saving, setSaving] = React.useState(false);
  const [error, setError] = React.useState<string | undefined>();
  const [masterOwner, setMasterOwner] = React.useState(false);
  const [masterUnclaimed, setMasterUnclaimed] = React.useState(false);
  const [masterDuration, setMasterDuration] = React.useState<number>();
  const [masterSaving, setMasterSaving] = React.useState(false);
  const [masterActive, setMasterActive] = React.useState(false);
  const [masterTrigger, setMasterTrigger] = React.useState('');
  const [masterActivating, setMasterActivating] = React.useState(false);
  const [masterError, setMasterError] = React.useState<string | undefined>();
  const mountedRef = React.useRef(true);

  const refresh = React.useCallback(async () => {
    setLoading(true);
    setError(undefined);
    const result = await readSettings();
    if (!mountedRef.current) return;
    if (result.kind === 'success') {
      setSettings(result.settings);
    } else {
      setError(errorLabel(result.errorCode));
    }
    setLoading(false);
  }, [readSettings]);

  const refreshMasterSettings = React.useCallback(async () => {
    if (distro === undefined) {
      setMasterOwner(false);
      setMasterUnclaimed(false);
      setMasterDuration(undefined);
      setMasterActive(false);
      return;
    }
    const ownership = await getHorusMasterOwnershipStatus(distro);
    if (!mountedRef.current) return;
    const owner = ownership === 'owner';
    setMasterOwner(owner);
    setMasterUnclaimed(ownership === 'unclaimed');
    if (owner) {
      const [duration, active] = await Promise.all([getHorusMasterDuration(distro), isHorusMasterActive()]);
      if (mountedRef.current) {
        setMasterDuration(duration);
        setMasterActive(active);
      }
    } else {
      setMasterActive(false);
    }
  }, [distro]);

  React.useEffect(() => {
    mountedRef.current = true;
    void refresh();
    void refreshMasterSettings();
    return () => {
      mountedRef.current = false;
    };
  }, [refresh, refreshMasterSettings]);

  useHardwareBack(true, onBack);

  const chooseLimit = React.useCallback(async (limit: number) => {
    if (settings === undefined || saving || limit === settings.maxConcurrentSessions) return;
    setSaving(true);
    setError(undefined);
    const result = await saveLimit(limit);
    if (!mountedRef.current) return;
    if (result.kind === 'success') {
      setSettings(result.settings);
    } else {
      setError(errorLabel(result.errorCode));
    }
    setSaving(false);
  }, [saveLimit, saving, settings]);

  const chooseMasterDuration = React.useCallback(async (duration: number) => {
    if (!masterOwner || masterSaving || duration === masterDuration) return;
    setMasterSaving(true);
    setMasterError(undefined);
    const saved = distro === undefined ? false : await setHorusMasterDuration(distro, duration);
    if (!mountedRef.current) return;
    if (saved) setMasterDuration(duration);
    else setMasterError('No se pudo guardar la caducidad de HORUS-MASTER.');
    setMasterSaving(false);
  }, [distro, masterDuration, masterOwner, masterSaving]);

  const activateMaster = React.useCallback(async () => {
    if (distro === undefined || (!masterOwner && !masterUnclaimed) || masterActivating) return;
    if (masterTrigger.trim() !== 'HORUS-MASTER') {
      setMasterError('Escribe exactamente HORUS-MASTER para continuar.');
      return;
    }
    setMasterActivating(true);
    setMasterError(undefined);
    const result = await requestHorusMaster('HORUS-MASTER', distro);
    if (!mountedRef.current) return;
    if (result.kind === 'granted') {
      const active = await isHorusMasterActive();
      if (!mountedRef.current) return;
      setMasterActive(active);
      setMasterTrigger('');
      setMasterError(undefined);
      await refreshMasterSettings();
    } else {
      setMasterActive(false);
      setMasterError(`Autorización no concedida: ${result.reason}.`);
    }
    setMasterActivating(false);
  }, [distro, masterActivating, masterOwner, masterTrigger, masterUnclaimed, refreshMasterSettings]);

  const deactivateMaster = React.useCallback(async () => {
    setMasterActivating(true);
    await revokeHorusMaster();
    if (!mountedRef.current) return;
    setMasterActive(false);
    setMasterActivating(false);
  }, []);

  const masterDurationOptions = [
    {label: 'MANUAL', value: 0},
    {label: '15 MIN', value: 15 * 60 * 1000},
    {label: '1 H', value: 60 * 60 * 1000},
    {label: '8 H', value: 8 * 60 * 60 * 1000},
    {label: '24 H', value: 24 * 60 * 60 * 1000},
    {label: '7 D', value: 7 * 24 * 60 * 60 * 1000},
    {label: '30 D', value: 30 * 24 * 60 * 60 * 1000},
  ];

  return (
    <ScreenShell testID="session-settings-screen">
      <ScrollView contentContainerStyle={styles.content}>
        <BrandHeader
          eyebrow="HORUS"
          title="Ajustes"
          meta={null}
          action={(
            <BrandBackButton onPress={onBack} testID="settings-back" />
          )}
        />

        <SettingsSection
          footer={error === undefined ? (
            <Text style={styles.footer} testID="settings-session-limit-current">
              {loading ? 'Loading…' : settings === undefined ? 'Unavailable' : `Up to ${limitLabel(settings.maxConcurrentSessions)} at once. Each keeps its own notification while Horus is in the background.`}
            </Text>
          ) : (
            <View style={styles.errorRow}>
              <Text style={styles.error} testID="settings-error">{error}</Text>
              {loading ? null : <SettingsAction label="REINTENTAR" onPress={() => { void refresh(); }} testID="settings-retry" tone="danger" />}
            </View>
          )}
          title="SESIONES">
          <SettingsRow
            icon="layers"
            label="Aplicaciones simultáneas"
            right={(
              <View style={styles.options}>
                {Array.from({length: TERMINAL_SESSION_LIMIT_MAX - TERMINAL_SESSION_LIMIT_MIN + 1}, (_, index) => index + TERMINAL_SESSION_LIMIT_MIN).map(limit => {
                  const selected = settings?.maxConcurrentSessions === limit;
                  return (
                    <Pressable
                      key={limit}
                      accessibilityLabel={limitLabel(limit)}
                      accessibilityRole="button"
                      accessibilityState={{disabled: loading || saving, selected}}
                      disabled={loading || saving}
                      onPress={() => { void chooseLimit(limit); }}
                      style={[styles.option, selected && styles.optionSelected, (loading || saving) && styles.optionDisabled]}
                      testID={`settings-session-limit-${limit}`}>
                      <Text style={[styles.optionValue, selected && styles.optionValueSelected]}>{limit}</Text>
                    </Pressable>
                  );
                })}
              </View>
            )}
          />
        </SettingsSection>

        {masterOwner || masterUnclaimed ? (
          <SettingsSection
            title="HORUS-MASTER"
            footer={masterError ?? (masterDuration === 0 ? 'Sin caducidad temporal. Solo se revoca al desactivar HORUS-MASTER; la recuperación tras muerte del proceso aún está pendiente.' : 'La duración elegida se aplicará a la próxima activación de HORUS-MASTER.')}>
            <SettingsRow
              icon="layers"
              label="Estado"
              detail={masterActive ? "Autorización activa en este proceso" : "Inactivo"}
              right={masterActive ? (
                <SettingsAction
                  label="DESACTIVAR"
                  tone="danger"
                  disabled={masterActivating}
                  onPress={() => { void deactivateMaster(); }}
                  testID="settings-master-toggle"
                />
              ) : <Text style={styles.masterInactive}>INACTIVO</Text>}
              testID="settings-master-state"
            />
            {masterActive ? null : (
              <SettingsRow
                label="Palabra de activación"
                detail={masterUnclaimed ? "Esta instalación aún no tiene propietario. La primera activación solicitará confirmar la propiedad y verificar la contraseña de HORUS." : "Se solicitará la contraseña original de inicio de sesión de HORUS."}
                right={(
                  <View style={styles.masterActivation}>
                    <TextInput
                      accessibilityLabel="Escribe HORUS-MASTER"
                      autoCapitalize="characters"
                      autoCorrect={false}
                      editable={!masterActivating}
                      onChangeText={setMasterTrigger}
                      placeholder="HORUS-MASTER"
                      placeholderTextColor={uiColors.subdued}
                      value={masterTrigger}
                      style={styles.masterTriggerInput}
                      testID="settings-master-trigger"
                    />
                    <SettingsAction
                      label="VALIDAR"
                      disabled={masterActivating || masterTrigger.trim().length === 0}
                      onPress={() => { void activateMaster(); }}
                      testID="settings-master-activate"
                    />
                  </View>
                )}
                testID="settings-master-trigger-row"
              />
            )}
            {masterOwner ? (
              <SettingsRow
                icon="check"
                label="Caducidad"
                detail="La decide el propietario"
                right={(
                  <View style={styles.masterOptions}>
                    {masterDurationOptions.map(option => {
                      const selected = masterDuration === option.value;
                      return (
                        <Pressable
                          key={option.value}
                          accessibilityLabel={option.label}
                          accessibilityRole="button"
                          accessibilityState={{disabled: masterSaving, selected}}
                          disabled={masterSaving}
                          onPress={() => { void chooseMasterDuration(option.value); }}
                          style={[styles.masterOption, selected && styles.optionSelected, masterSaving && styles.optionDisabled]}
                          testID={`settings-master-duration-${option.value}`}>
                          <Text style={[styles.optionValue, selected && styles.optionValueSelected]}>{option.label}</Text>
                        </Pressable>
                      );
                    })}
                  </View>
                )}
              />
            ) : null}
          </SettingsSection>
        ) : null}
        <BackgroundPermissionsPanel />
        <RemoteAccessPanel />
        <DownloadSourcesPanel />

        <SettingsSection title="AYUDA">
          <SettingsRow
            accessibilityLabel="Abrir la documentación de HORUS en el navegador"
            detail="scariflabs.com/horus/docs"
            icon="book"
            label="Documentación"
            onPress={() => { openUrl(HORUS_DOCS_URL).catch(() => undefined); }}
            right={<SettingsExternalMark />}
            testID="settings-docs"
          />
        </SettingsSection>
      </ScrollView>
    </ScreenShell>
  );
}

const styles = StyleSheet.create({
  content: {paddingHorizontal: 18, paddingBottom: 28},
  options: {backgroundColor: uiColors.background, borderColor: uiColors.borderSoft, borderRadius: 8, borderWidth: 1, flexDirection: 'row', gap: 2, marginLeft: 10, padding: 2},
  masterOptions: {alignItems: 'center', flexDirection: 'row', flexWrap: 'wrap', gap: 3, justifyContent: 'flex-end', marginLeft: 8, maxWidth: 210},
  masterActivation: {alignItems: 'center', flexDirection: 'row', gap: 4, marginLeft: 8, maxWidth: 210},
  masterTriggerInput: {backgroundColor: uiColors.background, borderColor: uiColors.borderSoft, borderRadius: 6, borderWidth: 1, color: uiColors.ink, fontFamily: UI_FONT_FAMILY, fontSize: 10, minWidth: 104, paddingHorizontal: 6, paddingVertical: 5},
  masterInactive: {color: uiColors.subdued, fontFamily: UI_FONT_FAMILY, fontSize: 9, fontWeight: '700', marginLeft: 8},
  masterOption: {alignItems: 'center', backgroundColor: uiColors.background, borderColor: uiColors.borderSoft, borderRadius: 6, borderWidth: 1, minHeight: 28, justifyContent: 'center', paddingHorizontal: 6},
  option: {alignItems: 'center', borderRadius: 6, height: 30, justifyContent: 'center', width: 32},
  optionSelected: {backgroundColor: uiColors.accent},
  optionDisabled: {opacity: 0.55},
  optionValue: {color: uiColors.muted, fontFamily: UI_FONT_FAMILY, fontSize: 12, fontWeight: '800'},
  optionValueSelected: {color: uiColors.background},
  footer: {color: uiColors.subdued, fontFamily: UI_FONT_FAMILY, fontSize: 9, lineHeight: 14, marginHorizontal: 4, marginTop: 8},
  errorRow: {alignItems: 'center', flexDirection: 'row', marginHorizontal: 4, marginTop: 8},
  error: {color: uiColors.danger, flex: 1, fontFamily: UI_FONT_FAMILY, fontSize: 9, lineHeight: 14},
});
