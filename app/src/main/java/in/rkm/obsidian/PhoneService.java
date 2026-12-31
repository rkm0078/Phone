package in.rkm.obsidian;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.telecom.*;
import android.text.TextUtils;
import java.util.*;

public class PhoneService extends InCallService {
  static final String REPLIES = "Can I call you later?\nI'm in a meeting.\nPlease text me.";
  static PhoneService instance;
  static Conversation ui;
  static Main home;
  final ArrayList<Call> calls = new ArrayList<>();
  final Map<Call, String> names = new HashMap<>();
  final Map<Call, String> handles = new HashMap<>();
  final Map<Call, Integer> tokens = new HashMap<>();
  final Set<Call> connected = new HashSet<>();
  final Map<Call, Boolean> wasRinging = new HashMap<>();
  static int serial = 1;
  private final CallerAvatar avatar = new CallerAvatar();

  static final int RING_ID = 47, LIVE_ID = 49;
  final Map<Call, Long> startTimes = new HashMap<>();

  private Call answering;
  private final Handler handler = new Handler(Looper.getMainLooper());

  // The carrier may take a moment to confirm an answer. Keep a late name lookup
  // from reposting the old Answer/Decline notification during that interval.
  boolean answer(Call c) {
    if (c == null || c != current() || c.getState() != Call.STATE_RINGING || c == answering)
      return false;
    answering = c;
    getSystemService(NotificationManager.class).cancel(RING_ID);
    try {
      c.answer(VideoProfile.STATE_AUDIO_ONLY);
    } catch (RuntimeException e) {
      answering = null;
      update();
      return false;
    }
    handler.postDelayed(
        () -> {
          if (instance != this || answering != c) return;
          answering = null;
          // Restore the controls if Telecom still says this call is ringing.
          if (calls.contains(c)) update();
        },
        3000);
    return true;
  }

  void clearStaleRing() {
    Call top = current();
    if (top == null || top.getState() != Call.STATE_RINGING || top == answering)
      getSystemService(NotificationManager.class).cancel(RING_ID);
  }

  static Call current() {
    return select(false);
  }

  static Call ongoing() {
    return select(true);
  }

  private static Call select(boolean ongoingOnly) {
    if (instance == null) return null;
    Call best = null;
    int rank = 0;
    for (Call c : instance.calls) {
      int r;
      switch (c.getState()) {
        case Call.STATE_DISCONNECTED:
          continue;
        case Call.STATE_RINGING:
          if (ongoingOnly) continue;
          r = 9;
          break;
        case Call.STATE_SELECT_PHONE_ACCOUNT:
          r = 8;
          break;
        case Call.STATE_DIALING:
        case Call.STATE_CONNECTING:
          r = 7;
          break;
        case Call.STATE_ACTIVE:
          r = 6;
          break;
        case Call.STATE_HOLDING:
          r = 5;
          break;
        default:
          r = 1;
      }
      if (c.getParent() == null && r >= rank) {
        rank = r;
        best = c;
      }
    }
    return best;
  }

  static String number(Call c) {
    Call.Details d = c.getDetails();
    Uri u = d.getHandle();
    return u == null || d.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED
        ? ""
        : u.getSchemeSpecificPart();
  }

  String name(Call c) {
    if (c.getDetails().hasProperty(Call.Details.PROPERTY_CONFERENCE)) return "Conference";
    String n = names.get(c);
    if (!TextUtils.isEmpty(n)) return n;
    if (!number(c).isEmpty()) {
      String caller = c.getDetails().getCallerDisplayName();
      if (!TextUtils.isEmpty(caller)) return caller;
      return number(c);
    }
    return "Private number";
  }

  final Call.Callback callback =
      new Call.Callback() {
        public void onStateChanged(Call c, int state) {
          if (state != Call.STATE_RINGING && c == answering) answering = null;
          update();
          // Check again after queued system notification work, including headset answers.
          if (state == Call.STATE_ACTIVE)
            handler.postDelayed(
                () -> {
                  if (instance == PhoneService.this) clearStaleRing();
                },
                750);
        }

        public void onDetailsChanged(Call c, Call.Details d) {
          update();
        }

        public void onParentChanged(Call c, Call p) {
          update();
        }

        public void onChildrenChanged(Call c, List<Call> l) {
          update();
        }

        public void onConferenceableCallsChanged(Call c, List<Call> l) {
          update();
        }
      };

  public void onCallAdded(Call c) {
    super.onCallAdded(c);
    instance = this;
    calls.add(c);
    tokens.put(c, serial++);
    wasRinging.put(c, c.getState() == Call.STATE_RINGING);
    c.registerCallback(callback);
    update();
    NotificationManager manager = getSystemService(NotificationManager.class);
    NotificationChannel incoming = manager.getNotificationChannel("incoming");
    if (c.getState() != Call.STATE_RINGING
        || !manager.areNotificationsEnabled()
        || (incoming != null && incoming.getImportance() == NotificationManager.IMPORTANCE_NONE))
      show();
  }

  public void onCallRemoved(Call c) {
    c.unregisterCallback(callback);
    DisconnectCause why = c.getDetails().getDisconnectCause();
    if (Boolean.TRUE.equals(wasRinging.get(c))
        && !connected.contains(c)
        && why != null
        && why.getCode() == DisconnectCause.MISSED) missed(c);
    if (answering == c) answering = null;
    calls.remove(c);
    names.remove(c);
    handles.remove(c);
    tokens.remove(c);
    connected.remove(c);
    startTimes.remove(c);
    wasRinging.remove(c);
    update();
    super.onCallRemoved(c);
  }

  public void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    answering = null;
    if (instance == this) {
      for (Call c : calls) c.unregisterCallback(callback);
      calls.clear();
      update();
      instance = null;
    }
    super.onDestroy();
  }

  public void onBringToForeground(boolean pad) {
    show();
  }

  public void onCallAudioStateChanged(CallAudioState a) {
    if (ui != null) ui.render();
  }

  public void onCanAddCallChanged(boolean b) {
    if (ui != null) ui.render();
  }

  void show() {
    try {
      startActivity(open());
    } catch (Exception ignored) {
    }
  }

  Intent open() {
    return new Intent(this, Conversation.class)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
  }

  void update() {
    Call c = current();
    if (c != null) {
      String num = number(c);
      if (!num.equals(handles.get(c))) {
        handles.put(c, num);
        names.remove(c);
        if (!num.isEmpty())
          Main.IO.execute(
              () -> {
                String found = Entry.find(this, num);
                new Handler(getMainLooper())
                    .post(
                        () -> {
                          if (found != null && calls.contains(c) && num.equals(handles.get(c))) {
                            names.put(c, found);
                            update();
                          }
                        });
              });
      }
      if (c.getState() == Call.STATE_ACTIVE
          && connected.add(c)
          && getSharedPreferences("phone", 0).getBoolean("buzz", false)) {
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null)
          v.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE));
      }
      try {
        notifyCall(c);
      } catch (RuntimeException err) {
        if (c.getState() == Call.STATE_RINGING) show();
        else android.util.Log.w("Phone", "Unable to post call notification", err);
      }
    } else {
      getSystemService(NotificationManager.class).cancel(RING_ID);
      LiveCallService.sync(this, null);
    }
    if (ui != null) ui.render();
    if (home != null) {
      home.refreshLive();
      if (c == null)
        home.root.postDelayed(
            () -> {
              if (home != null) home.reload();
            },
            700);
    }
  }

  static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

  PendingIntent control(Call c, String a) {
    int token = tokens.get(c);
    Intent i = new Intent(this, Control.class).setAction(a).putExtra("id", token);
    return PendingIntent.getBroadcast(this, token, i, FLAGS);
  }

  static NotificationChannel ongoingChannel(NotificationManager manager) {
    // Keep the user's channel preferences across app updates.
    NotificationChannel channel = manager.getNotificationChannel("ongoing");
    if (channel == null) {
      channel =
          new NotificationChannel(
              "ongoing", "Ongoing calls", NotificationManager.IMPORTANCE_DEFAULT);
      channel.setSound(null, null);
      channel.enableVibration(false);
      channel.setShowBadge(false);
      manager.createNotificationChannel(channel);
    }
    return channel;
  }

  void notifyCall(Call c) {
    NotificationManager manager = getSystemService(NotificationManager.class);
    boolean ring = c.getState() == Call.STATE_RINGING && c != answering;
    if (!ring) manager.cancel(RING_ID);
    LiveCallService.sync(this, ongoing());
    if (ring) {
      NotificationChannel channel =
          new NotificationChannel(
              "incoming", "Incoming calls", NotificationManager.IMPORTANCE_HIGH);
      channel.setSound(null, null);
      channel.enableVibration(false);
      manager.createNotificationChannel(channel);
      manager.notify(RING_ID, callNotification(c, true));
    }
  }

  Notification callNotification(Call c, boolean useStyle) {
    boolean ring = c.getState() == Call.STATE_RINGING;
    String id =
        ring ? "incoming" : ongoingChannel(getSystemService(NotificationManager.class)).getId();
    PendingIntent open = PendingIntent.getActivity(this, 0, open(), FLAGS);
    String label = name(c);
    android.graphics.drawable.Icon portrait = avatar.forLabel(label);
    Notification.Builder b =
        new Notification.Builder(this, id)
            .setSmallIcon(R.drawable.phone)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(label)
            .setContentText(ring ? "Incoming call" : "Ongoing call")
            .setContentIntent(open)
            .setLargeIcon(portrait)
            .setColor(android.graphics.Color.BLACK);
    if (ring) b.setFullScreenIntent(open, true);
    else {
      int state = c.getState();
      boolean active = state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING;
      if (active) {
        long now = System.currentTimeMillis();
        long start = c.getDetails().getConnectTimeMillis();
        if (start <= 0 || start > now) start = startTimes.getOrDefault(c, now);
        startTimes.put(c, start);
        b.setWhen(start).setShowWhen(true).setUsesChronometer(true);
        if (state == Call.STATE_HOLDING) b.setContentText("On hold");
      } else {
        b.setShowWhen(false)
            .setContentText(
                state == Call.STATE_SELECT_PHONE_ACCOUNT
                    ? "Choose a SIM"
                    : state == Call.STATE_DISCONNECTING ? "Ending call…" : "Calling…");
      }
      if (Build.VERSION.SDK_INT >= 31)
        b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    }
    PendingIntent end = control(c, ring ? "decline" : "end"), answer = control(c, "answer");
    if (useStyle && Build.VERSION.SDK_INT >= 31) {
      Person p = new Person.Builder().setName(label).setIcon(portrait).setImportant(true).build();
      b.setStyle(
          ring
              ? Notification.CallStyle.forIncomingCall(p, end, answer)
              : Notification.CallStyle.forOngoingCall(p, end));
    } else {
      b.addAction(R.drawable.hang, ring ? "Decline" : "End call", end);
      if (ring) b.addAction(R.drawable.phone, "Answer", answer);
    }
    return b.build();
  }

  void missed(Call c) {
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("missed", "Missed calls", NotificationManager.IMPORTANCE_DEFAULT));
    PendingIntent open =
        PendingIntent.getActivity(
            this,
            1,
            new Intent(this, Main.class)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            FLAGS);
    manager.notify(
        48,
        new Notification.Builder(this, "missed")
            .setSmallIcon(R.drawable.missed)
            .setContentTitle("Missed call")
            .setContentText(name(c))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build());
  }
}
