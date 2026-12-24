import { Capacitor } from '@capacitor/core';
import { StatusBar, Style } from '@capacitor/status-bar';
import { SplashScreen } from '@capacitor/splash-screen';
import { Keyboard, KeyboardResize } from '@capacitor/keyboard';

export function isNativeAndroid() {
  return Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';
}

/**
 * Initializes minimal native Android behaviors for Phase 1.
 * Hardware back-button navigation is registered inside React Router (AndroidBackHandler in App.jsx)
 * so route history, modals, and drawers always stay in sync.
 */
export async function initCapacitor() {
  if (!Capacitor.isNativePlatform()) {
    return;
  }

  if (isNativeAndroid()) {
    document.documentElement.classList.add('android-app');
  }

  try {
    await StatusBar.setOverlaysWebView({ overlay: false });
    await StatusBar.setBackgroundColor({ color: '#0369a1' });
    await StatusBar.setStyle({ style: Style.Dark });
  } catch {
    // Ignore status bar errors on unsupported WebView/Android versions
  }

  try {
    await Keyboard.setResizeMode({ mode: KeyboardResize.Body });
  } catch {
    // Ignore keyboard plugin errors if unavailable
  }

  try {
    await SplashScreen.hide();
  } catch {
    // Ignore splash screen errors
  }
}
