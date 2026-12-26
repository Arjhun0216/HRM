import { PushNotifications } from '@capacitor/push-notifications';
import { notificationApi } from '../api/services';
import { isNativeAndroid } from './capacitorInit';

const PUSH_TOKEN_KEY = 'cryohrm_fcm_token';
const CHANNEL_ID = 'cryohrm_alerts';

let activeCleanup = null;

/**
 * Registers the Android device for Firebase Cloud Messaging (FCM) push notifications.
 * Safe no-op on web browsers or before google-services.json is configured.
 */
export async function setupPushNotifications({ onForegroundNotification, onNotificationTap }) {
  if (!isNativeAndroid()) {
    return () => {};
  }

  // Tear down any previous listeners before re-registering (e.g. re-login)
  if (activeCleanup) {
    activeCleanup();
    activeCleanup = null;
  }

  const listenerHandles = [];

  try {
    // Ensure high-importance Android notification channel exists (Android 8+)
    await PushNotifications.createChannel({
      id: CHANNEL_ID,
      name: 'CryoHRM Alerts',
      description: 'Leave requests, approvals, and 9:45 AM attendance reminders',
      importance: 5,
      visibility: 1,
      vibration: true,
    });

    // Request POST_NOTIFICATIONS runtime permission (Android 13+)
    let perm = await PushNotifications.checkPermissions();
    if (perm.receive === 'prompt') {
      perm = await PushNotifications.requestPermissions();
    }
    if (perm.receive !== 'granted') {
      return () => {};
    }

    listenerHandles.push(
      await PushNotifications.addListener('registration', async (tokenObj) => {
        const token = tokenObj?.value;
        if (!token) return;
        try {
          localStorage.setItem(PUSH_TOKEN_KEY, token);
          await notificationApi.registerToken(token, 'android');
        } catch {
          // Ignore temporary network failures; will retry on next app open
        }
      }),
    );

    listenerHandles.push(
      await PushNotifications.addListener('registrationError', () => {
        // Safely ignore when google-services.json is not yet added during local testing
      }),
    );

    listenerHandles.push(
      await PushNotifications.addListener('pushNotificationReceived', (notification) => {
        if (onForegroundNotification) {
          onForegroundNotification(notification);
        }
      }),
    );

    listenerHandles.push(
      await PushNotifications.addListener('pushNotificationActionPerformed', (action) => {
        const route = action?.notification?.data?.route;
        if (route && onNotificationTap) {
          onNotificationTap(route);
        }
      }),
    );

    await PushNotifications.register();
  } catch {
    // Gracefully ignore if Firebase isn't configured in the current APK build yet
  }

  const cleanup = () => {
    listenerHandles.forEach((h) => {
      try { h.remove(); } catch { /* ignore */ }
    });
  };
  activeCleanup = cleanup;
  return cleanup;
}

/**
 * Unregisters the current FCM token from the backend on logout
 * so shared devices never receive the previous user's alerts.
 */
export async function unregisterPushToken() {
  if (!isNativeAndroid()) {
    return;
  }
  const token = localStorage.getItem(PUSH_TOKEN_KEY);
  try {
    if (token) {
      await notificationApi.unregisterToken(token);
      localStorage.removeItem(PUSH_TOKEN_KEY);
    }
  } catch {
    // Do not block logout if offline
  }
  if (activeCleanup) {
    activeCleanup();
    activeCleanup = null;
  }
}
