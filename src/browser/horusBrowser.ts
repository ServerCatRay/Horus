import { NativeModules } from 'react-native';

type HorusBrowserNativeModule = {
  openBrowser(url: string | null): Promise<boolean>;
};

const nativeBrowser = NativeModules.HorusBrowser as HorusBrowserNativeModule | undefined;

/** Opens a URL in HORUS's built-in browser. Agent control remains disabled until opted in. */
export async function openHorusBrowser(url = ''): Promise<boolean> {
  if (!nativeBrowser?.openBrowser) {
    throw new Error('El navegador nativo de HORUS no está disponible en esta compilación.');
  }
  if (!url.trim()) return nativeBrowser.openBrowser('');
  if (url === undefined || url.trim() === '') {
    return nativeBrowser.openBrowser(null);
  }
  const parsed = new URL(url);
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error('El navegador de HORUS solo admite direcciones HTTP y HTTPS.');
  }
  return nativeBrowser.openBrowser(parsed.toString());
}
