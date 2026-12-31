package in.rkm.obsidian;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.telecom.*;
import android.telephony.PhoneNumberUtils;
import java.util.*;

/** Only user-marked numbers can be silenced. No provider or network calls on the screening path. */
public final class CallerScreening extends CallScreeningService {
  static String key(String number) {
    if (number == null || !number.matches("[+0-9 ().-]+")) return "";
    String digits = PhoneNumberUtils.normalizeNumber(number);
    return digits.matches("[+]?[0-9]{5,}") ? digits : "";
  }

  static Set<String> list(Context c) {
    return new TreeSet<>(
        c.getSharedPreferences("phone", 0).getStringSet("spam", Collections.emptySet()));
  }

  static boolean marked(Context c, String number) {
    String n = key(number);
    return !n.isEmpty()
        && c.getSharedPreferences("phone", 0)
            .getStringSet("spam", Collections.emptySet())
            .contains(n);
  }

  static void mark(Context c, String number, boolean value) {
    String n = key(number);
    if (n.isEmpty()) return;
    Set<String> all = list(c);
    if (value) all.add(n);
    else all.remove(n);
    c.getSharedPreferences("phone", 0).edit().putStringSet("spam", all).apply();
  }

  static boolean failed(Call.Details d) {
    return Build.VERSION.SDK_INT >= 30
        && d.getCallerNumberVerificationStatus() == Connection.VERIFICATION_STATUS_FAILED;
  }

  static boolean silence(Context c, String number) {
    return marked(c, number) && c.getSharedPreferences("phone", 0).getBoolean("quietSpam", false);
  }

  static CallResponse response(Context c, String number) {
    CallResponse.Builder b = new CallResponse.Builder();
    if (Build.VERSION.SDK_INT >= 29 && silence(c, number)) b.setSilenceCall(true);
    return b.build();
  }

  public void onScreenCall(Call.Details details) {
    if (Build.VERSION.SDK_INT >= 29
        && details.getCallDirection() == Call.Details.DIRECTION_OUTGOING) return;
    Uri u = details.getHandle();
    String n = u != null && "tel".equals(u.getScheme()) ? u.getSchemeSpecificPart() : "";
    CallResponse decision;
    try {
      decision = response(this, n);
    } catch (RuntimeException unavailable) {
      decision = new CallResponse.Builder().build();
    }
    respondToCall(details, decision);
    try {
      boolean spam = marked(this, n);
      if ((!spam && !failed(details)) || n == null || n.isEmpty()) return;
      NotificationManager nm = getSystemService(NotificationManager.class);
      if (!nm.areNotificationsEnabled()) return;
      NotificationChannel ch =
          new NotificationChannel(
              "caller_warnings", "Caller warnings", NotificationManager.IMPORTANCE_LOW);
      ch.setSound(null, null);
      nm.createNotificationChannel(ch);
      nm.notify(
          74,
          new Notification.Builder(this, "caller_warnings")
              .setSmallIcon(R.drawable.info)
              .setContentTitle(spam ? "Marked as spam" : "Caller verification failed")
              .setContentText(n)
              .setVisibility(Notification.VISIBILITY_PRIVATE)
              .setTimeoutAfter(45000)
              .setAutoCancel(true)
              .build());
    } catch (RuntimeException ignored) {
      /* Diagnostic notifications are optional. */
    }
  }
}
