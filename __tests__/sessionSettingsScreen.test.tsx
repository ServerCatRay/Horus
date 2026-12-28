import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import {NativeModules} from 'react-native';
import {SessionSettingsScreen} from '../src/ui/SessionSettingsScreen';
import type {SessionSettingsResult} from '../src/terminal/session/sessionSettings';

function settings(limit: number): SessionSettingsResult {
  return {
    kind: 'success',
    settings: {
      maxConcurrentSessions: limit,
      minConcurrentSessions: 1,
      maxSupportedConcurrentSessions: 4,
    },
  };
}

describe('SessionSettingsScreen', () => {
  test('loads the limit, saves a selected value, and exposes bounded controls', async () => {
    const readSettings = jest.fn(async () => settings(1));
    const saveLimit = jest.fn(async (limit: number) => settings(limit));
    const onBack = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<SessionSettingsScreen onBack={onBack} readSettings={readSettings} saveLimit={saveLimit} />);
      await Promise.resolve();
    });

    expect(readSettings).toHaveBeenCalledTimes(1);
    expect(renderer?.root.findByProps({testID: 'settings-session-limit-1'})).toBeDefined();
    expect(renderer?.root.findByProps({testID: 'settings-session-limit-4'})).toBeDefined();
    expect(renderer?.root.findByProps({testID: 'settings-session-limit-current'}).props.children).toContain('1 app');

    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-session-limit-3'}).props.onPress();
      await Promise.resolve();
    });
    expect(saveLimit).toHaveBeenCalledWith(3);
    expect(renderer?.root.findByProps({testID: 'settings-session-limit-current'}).props.children).toContain('3 apps');

    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-back'}).props.onPress();
    });
    expect(onBack).toHaveBeenCalledTimes(1);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });


  test('shows owner-only HORUS-MASTER expiry controls and saves the selected duration', async () => {
    const setDuration = jest.fn(async (_distro: string, value: number) => value);
    NativeModules.HorusDevice = {
      getHorusMasterOwnershipStatus: jest.fn(async () => 'owner'),
      isHorusMasterOwner: jest.fn(async () => true),
      getHorusMasterDuration: jest.fn(async () => 0),
      setHorusMasterDuration: setDuration,
    };
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionSettingsScreen onBack={() => undefined} distro="alpine" readSettings={async () => settings(1)} />,
      );
      await Promise.resolve();
      await Promise.resolve();
    });
    expect(renderer?.root.findByProps({testID: 'settings-master-duration-0'})).toBeDefined();
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-duration-3600000'}).props.onPress();
      await Promise.resolve();
    });
    expect(setDuration).toHaveBeenCalledWith('alpine', 60 * 60 * 1000);
    expect(renderer?.root.findByProps({testID: 'settings-master-duration-3600000'})).toBeDefined();
    await ReactTestRenderer.act(async () => { renderer?.unmount(); });
    delete NativeModules.HorusDevice;
  });

  test('activates HORUS-MASTER only after the owner enters the exact trigger', async () => {
    const requestMaster = jest.fn(async () => ({status: 'success', active: true}));
    const readMasterActive = jest.fn().mockResolvedValueOnce(false).mockResolvedValue(true);
    NativeModules.HorusDevice = {
      getHorusMasterOwnershipStatus: jest.fn(async () => 'owner'),
      isHorusMasterOwner: jest.fn(async () => true),
      getHorusMasterDuration: jest.fn(async () => 0),
      isHorusMasterActive: readMasterActive,
      requestHorusMaster: requestMaster,
      revokeHorusMaster: jest.fn(async () => undefined),
    };
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionSettingsScreen onBack={() => undefined} distro="alpine" readSettings={async () => settings(1)} />,
      );
      await Promise.resolve();
      await Promise.resolve();
    });
    expect(renderer?.root.findByProps({testID: 'settings-master-trigger'})).toBeDefined();
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-trigger'}).props.onChangeText('HORUS MASTER');
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-activate'}).props.onPress();
    });
    expect(requestMaster).not.toHaveBeenCalled();
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-trigger'}).props.onChangeText('HORUS-MASTER');
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-activate'}).props.onPress();
      await Promise.resolve();
      await Promise.resolve();
    });
    expect(requestMaster).toHaveBeenCalledWith({input: 'HORUS-MASTER', distro: 'alpine', password: ''});
    expect(renderer?.root.findByProps({testID: 'settings-master-toggle'})).toBeDefined();
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-toggle'}).props.onPress();
      await Promise.resolve();
    });
    expect(NativeModules.HorusDevice.revokeHorusMaster).toHaveBeenCalledTimes(1);
    await ReactTestRenderer.act(async () => { renderer?.unmount(); });
    delete NativeModules.HorusDevice;
  });

  test('allows the first profile to claim ownership through native confirmation', async () => {
    const ownership = jest.fn().mockResolvedValueOnce('unclaimed').mockResolvedValue('owner');
    const requestMaster = jest.fn(async () => ({status: 'success', active: true}));
    NativeModules.HorusDevice = {
      getHorusMasterOwnershipStatus: ownership,
      isHorusMasterOwner: jest.fn(async () => true),
      getHorusMasterDuration: jest.fn(async () => 0),
      isHorusMasterActive: jest.fn(async () => true),
      requestHorusMaster: requestMaster,
    };
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionSettingsScreen onBack={() => undefined} distro="alpine" readSettings={async () => settings(1)} />,
      );
      await Promise.resolve();
      await Promise.resolve();
    });
    expect(renderer?.root.findByProps({testID: 'settings-master-trigger'})).toBeDefined();
    expect(renderer?.root.findAllByProps({testID: 'settings-master-duration-0'})).toHaveLength(0);
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-trigger'}).props.onChangeText('HORUS-MASTER');
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-master-activate'}).props.onPress();
      await Promise.resolve();
      await Promise.resolve();
      await Promise.resolve();
    });
    expect(requestMaster).toHaveBeenCalledWith({input: 'HORUS-MASTER', distro: 'alpine', password: ''});
    expect(ownership).toHaveBeenCalledTimes(2);
    await ReactTestRenderer.act(async () => { renderer?.unmount(); });
    delete NativeModules.HorusDevice;
  });

  test('does not expose HORUS-MASTER expiry settings to a non-owner profile', async () => {
    NativeModules.HorusDevice = {getHorusMasterOwnershipStatus: jest.fn(async () => 'not_owner'), isHorusMasterOwner: jest.fn(async () => false)};
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionSettingsScreen onBack={() => undefined} distro="debian" readSettings={async () => settings(1)} />,
      );
      await Promise.resolve();
    });
    expect(renderer?.root.findAllByProps({testID: 'settings-master-duration-0'})).toHaveLength(0);
    await ReactTestRenderer.act(async () => { renderer?.unmount(); });
    delete NativeModules.HorusDevice;
  });

  test('opens the documentation from the Help section', async () => {
    const openUrl = jest.fn(async () => undefined);
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<SessionSettingsScreen onBack={() => undefined} openUrl={openUrl} readSettings={async () => settings(1)} />);
      await Promise.resolve();
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({testID: 'settings-docs'}).props.onPress();
    });
    expect(openUrl).toHaveBeenCalledWith('https://www.scariflabs.com/horus/docs');
    await ReactTestRenderer.act(async () => { renderer?.unmount(); });
  });
});
