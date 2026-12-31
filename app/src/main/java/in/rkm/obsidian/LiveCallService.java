package in.rkm.obsidian;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.telecom.Call;
import android.util.Log;

/**
 * Owns only the ongoing notification. Telecom manages the lifetime of PhoneService separately. All
 * callbacks run on the main thread. Never start an activity from this service.
 */
public final class LiveCallService extends Service {
  private static LiveCallService running;
  private static boolean pending;

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }

  static void sync(PhoneService phone, Call call) {
    if (call == null) {
      if (running != null) running.finish();
      phone.getSystemService(NotificationManager.class).cancel(PhoneService.LIVE_ID);
      return;
    }
    if (running != null) {
      running.publish(phone, call);
    } else if (!pending) {
      pending = true;
      try {
        if (phone.startForegroundService(new Intent(phone, LiveCallService.class)) != null) return;
      } catch (RuntimeException e) {
        Log.w("Phone", "Call service start unavailable", e);
      }
      pending = false;
      fallback(phone, call);
    }
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    pending = false;
    // The call may have ended or changed while the start request was queued.
    Call call = PhoneService.ongoing();
    if (call == null) {
      stopSelf(startId);
    } else {
      running = this;
      publish(PhoneService.instance, call);
    }
    return START_NOT_STICKY;
  }

  private void publish(PhoneService phone, Call call) {
    try {
      Notification n = phone.callNotification(call, true);
      if (Build.VERSION.SDK_INT >= 29)
        startForeground(PhoneService.LIVE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL);
      else startForeground(PhoneService.LIVE_ID, n);
    } catch (RuntimeException e) {
      Log.w("Phone", "Foreground call unavailable", e);
      finish();
      fallback(phone, call);
    }
  }

  static void fallback(PhoneService phone, Call call) {
    // Use a standard call-category notification if foreground promotion is restricted.
    try {
      phone
          .getSystemService(NotificationManager.class)
          .notify(PhoneService.LIVE_ID, phone.callNotification(call, false));
    } catch (RuntimeException e) {
      Log.w("Phone", "Call notification unavailable", e);
    }
  }

  private void finish() {
    running = null;
    stopForeground(STOP_FOREGROUND_REMOVE);
    stopSelf();
  }

  @Override
  public void onDestroy() {
    if (running == this) {
      running = null;
      stopForeground(STOP_FOREGROUND_REMOVE);
      Call call = PhoneService.ongoing();
      if (call != null) fallback(PhoneService.instance, call);
    }
    super.onDestroy();
  }
}
