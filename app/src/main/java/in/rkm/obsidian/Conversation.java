package in.rkm.obsidian;

import android.app.*;
import android.content.*;
import android.os.*;
import android.telecom.*;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

public class Conversation extends Screen {
  Call call;
  PhoneService service;
  boolean pad;
  String tones = "";
  TextView status;
  Handler clock = new Handler(Looper.getMainLooper());
  PowerManager.WakeLock near;
  AlertDialog dialog;
  int state = -1;
  Runnable tick =
      new Runnable() {
        public void run() {
          if (call != null && call.getState() == Call.STATE_ACTIVE) {
            long start = call.getDetails().getConnectTimeMillis();
            status.setText(
                DateUtils.formatElapsedTime(
                    start > 0 ? Math.max(0, (System.currentTimeMillis() - start) / 1000) : 0));
            clock.postDelayed(this, 1000);
          }
        }
      };

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (Build.VERSION.SDK_INT >= 27) {
      setShowWhenLocked(true);
      setTurnScreenOn(true);
    } else
      getWindow()
          .addFlags(
              WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                  | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    PowerManager pm = getSystemService(PowerManager.class);
    if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
      near = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "Obsidian:proximity");
      near.setReferenceCounted(false);
    }
  }

  protected void onStart() {
    super.onStart();
    PhoneService.ui = this;
    render();
  }

  protected void onStop() {
    if (PhoneService.ui == this) PhoneService.ui = null;
    clock.removeCallbacks(tick);
    // Refresh the return action when the call UI is minimized.
    if (PhoneService.ongoing() != null) {
      PhoneService.instance.clearStaleRing();
      LiveCallService.sync(PhoneService.instance, PhoneService.ongoing());
    }
    proximity(false);
    super.onStop();
  }

  public void onBackPressed() {
    if (pad) {
      pad = false;
      render();
    } else moveTaskToBack(true);
  }

  void proximity(boolean enable) {
    if (near == null) return;
    try {
      if (enable && opt("prox")) {
        if (!near.isHeld()) near.acquire();
      } else if (near.isHeld()) near.release();
    } catch (RuntimeException ignored) {
    }
  }

  void digit(char ch) {
    Call target = call;
    target.playDtmfTone(ch);
    clock.postDelayed(target::stopDtmfTone, 180);
    tones += ch;
    status.setText(tones);
    clock.removeCallbacks(tick);
  }

  void render() {
    clock.removeCallbacks(tick);
    service = PhoneService.instance;
    Call active = PhoneService.current();
    if (active == null || service == null) {
      proximity(false);
      finish();
      return;
    }
    if (active != call || active.getState() != state) {
      if (dialog != null) dialog.dismiss();
      if (active != call) tones = "";
      pad = false;
    }
    call = active;
    state = call.getState();
    boolean ringing = state == Call.STATE_RINGING;
    CallAudioState audio = service.getCallAudioState();
    boolean speaker = audio != null && audio.getRoute() == CallAudioState.ROUTE_SPEAKER;
    boolean mute = audio != null && audio.isMuted();
    proximity(
        !ringing
            && !pad
            && audio != null
            && audio.getRoute() == CallAudioState.ROUTE_EARPIECE
            && (state == Call.STATE_ACTIVE || state == Call.STATE_DIALING));
    root.removeAllViews();
    LinearLayout top = put(root, box(false), F, 52);
    inset(top, 10, 0);
    action(top, R.drawable.down, "Minimize", WHITE, () -> moveTaskToBack(true));
    spring(top);
    if (opt("sim"))
      try {
        PhoneAccount a =
            getSystemService(TelecomManager.class)
                .getPhoneAccount(call.getDetails().getAccountHandle());
        if (a != null) put(top, line(a.getLabel().toString(), 13, GRAY), W, F);
      } catch (Exception ignored) {
      }
    LinearLayout who = put(root, box(true), F, 0, pad ? 1.55f : 3.2f);
    inset(who, 20, 0);
    who.setGravity(Gravity.CENTER);
    if (!pad) {
      if (ringing) {
        boolean spam = CallerScreening.marked(this, PhoneService.number(call));
        boolean failed = CallerScreening.failed(call.getDetails());
        put(
            who,
            center(
                spam ? "Marked as spam" : failed ? "Caller verification failed" : "Incoming call",
                16,
                spam || failed ? RED : GRAY),
            F,
            53);
      }
      put(who, icon(R.drawable.person, WHITE, 5), F, 62);
      gap(who, 16);
    }
    String title = service.name(call), num = PhoneService.number(call);
    TextView name = put(who, center(title, pad ? 23 : 32, WHITE), F, pad ? 36 : 50);
    name.setAutoSizeTextTypeUniformWithConfiguration(
        15, pad ? 23 : 32, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    if (!pad && !num.isEmpty() && !num.equals(title)) put(who, center(num, 16, GRAY), F, 26);
    status = put(who, center("", 20, WHITE), F, 37);
    if (pad && !tones.isEmpty()) status.setText(tones);
    else
      switch (state) {
        case Call.STATE_DIALING:
          status.setText("Calling…");
          break;
        case Call.STATE_HOLDING:
          status.setText("On hold");
          break;
        case Call.STATE_ACTIVE:
          tick.run();
          break;
        case Call.STATE_RINGING:
          break;
        case Call.STATE_SELECT_PHONE_ACCOUNT:
          status.setText("Choose a SIM");
          break;
        case Call.STATE_DISCONNECTING:
          status.setText("Ending call…");
          break;
        default:
          status.setText("Connecting…");
      }
    if (ringing) {
      spring(root);
      LinearLayout row = put(root, box(false), F, 118);
      row.setGravity(Gravity.CENTER);
      spring(row);
      ringButton(row, R.drawable.hang, "Decline", RED, () -> call.reject(false, null));
      spring(row);
      ringButton(row, R.drawable.phone, "Accept", GREEN, () -> service.answer(call));
      spring(row);
      LinearLayout bottom = put(root, box(false), F, 95);
      bottom.setGravity(Gravity.CENTER);
      if (call.getDetails().can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT))
        pill(bottom, "Reply with message", WHITE, this::reply);
      else pill(bottom, "Silence", WHITE, this::silence);
      return;
    }
    if (state == Call.STATE_SELECT_PHONE_ACCOUNT) {
      LinearLayout options = scroll();
      Bundle extras = call.getDetails().getIntentExtras();
      ArrayList<PhoneAccountHandle> ids =
          extras == null
              ? null
              : extras.getParcelableArrayList("android.telecom.extra.PHONE_ACCOUNT_HANDLES");
      TelecomManager tm = getSystemService(TelecomManager.class);
      try {
        if (ids == null || ids.isEmpty()) ids = new ArrayList<>(tm.getCallCapablePhoneAccounts());
        for (PhoneAccountHandle a : ids) {
          PhoneAccount account = tm.getPhoneAccount(a);
          if (account != null)
            item(
                options,
                R.drawable.phone,
                account.getLabel().toString(),
                GREEN,
                () -> call.phoneAccountSelected(a, false));
        }
      } catch (Exception e) {
        sub(options, "Cannot list SIMs. Check Phone permissions.");
      }
    } else if (pad) {
      LinearLayout keys = put(root, box(true), F, 0, 4);
      inset(keys, 18, 0);
      keypad(keys, true);
    } else {
      LinearLayout controls = put(root, box(true), F, 0, 3.3f);
      inset(controls, 13, 0);
      LinearLayout first = put(controls, box(false), F, 0, 1);
      control(first, R.drawable.mute, "Mute", WHITE, mute, () -> service.setMuted(!mute));
      control(
          first,
          R.drawable.pad,
          "Keypad",
          WHITE,
          false,
          () -> {
            pad = true;
            render();
          });
      control(
          first,
          R.drawable.speaker,
          "Speaker",
          WHITE,
          speaker,
          () ->
              service.setAudioRoute(
                  speaker ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_SPEAKER));
      LinearLayout second = put(controls, box(false), F, 0, 1);
      boolean add = service.canAddCall(),
          held = state == Call.STATE_HOLDING,
          hold = call.getDetails().can(Call.Details.CAPABILITY_HOLD);
      control(
          second,
          R.drawable.plus,
          "Add call",
          add ? WHITE : GRAY,
          false,
          () -> {
            if (!add) {
              toast("Another call is unavailable");
              return;
            }
            launch(
                new Intent(this, Main.class)
                    .setAction(Intent.ACTION_DIAL)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            moveTaskToBack(true);
          });
      control(
          second,
          held ? R.drawable.play : R.drawable.hold,
          held ? "Resume" : "Hold",
          hold || held ? WHITE : GRAY,
          held,
          () -> {
            if (held) call.unhold();
            else if (hold) call.hold();
            else toast("Hold is unavailable for this call");
          });
      control(second, R.drawable.extra, "More", WHITE, false, this::more);
      gap(root, 16);
    }
    LinearLayout end = put(root, box(false), F, 118);
    end.setGravity(Gravity.CENTER);
    if (pad) put(end, new Space(this), 72, 1);
    circle(end, R.drawable.hang, "End call", RED, () -> call.disconnect());
    if (pad) {
      put(end, new Space(this), 24, 1);
      action(
          end,
          R.drawable.close,
          "Hide keypad",
          WHITE,
          () -> {
            pad = false;
            render();
          });
    }
  }

  void ringButton(LinearLayout p, int icon, String label, int color, Runnable r) {
    LinearLayout l = put(p, box(true), 82, F);
    l.setGravity(Gravity.CENTER);
    circle(l, icon, label, color, r);
    put(l, center(label, 15, WHITE), F, 36);
  }

  void silence() {
    try {
      getSystemService(TelecomManager.class).silenceRinger();
    } catch (Exception e) {
      toast("Use the volume key to silence");
    }
  }

  public boolean onKeyDown(int code, KeyEvent event) {
    if (state == Call.STATE_RINGING
        && (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP)) {
      silence();
      return true;
    }
    return super.onKeyDown(code, event);
  }

  void reply() {
    String[] replies = prefs.getString("replies", PhoneService.REPLIES).split("\\n+");
    dialog =
        new AlertDialog.Builder(this)
            .setTitle("Decline and send SMS")
            .setItems(replies, (d, i) -> call.reject(true, replies[i]))
            .setNegativeButton("Cancel", null)
            .show();
  }

  void more() {
    ArrayList<Runnable> acts = new ArrayList<>();
    ArrayList<String> labels = new ArrayList<>();
    CallAudioState a = service.getCallAudioState();
    if (a != null) {
      int[] routes = {
        CallAudioState.ROUTE_EARPIECE,
        CallAudioState.ROUTE_SPEAKER,
        CallAudioState.ROUTE_BLUETOOTH,
        CallAudioState.ROUTE_WIRED_HEADSET
      };
      String[] names = {"Earpiece", "Speaker", "Bluetooth", "Wired headset"};
      for (int i = 0; i < routes.length; i++) {
        int r = routes[i];
        if ((a.getSupportedRouteMask() & r) != 0) {
          labels.add(names[i] + (a.getRoute() == r ? "  ✓" : ""));
          acts.add(() -> service.setAudioRoute(r));
        }
      }
    }
    for (Call other : service.calls)
      if (other != call && other.getState() == Call.STATE_HOLDING && other.getParent() == null) {
        labels.add("Swap to " + service.name(other));
        acts.add(other::unhold);
      }
    if (call.getDetails().can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) {
      labels.add("Swap calls");
      acts.add(call::swapConference);
    }
    if (call.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) {
      labels.add("Merge calls");
      acts.add(call::mergeConference);
    }
    for (Call other : call.getConferenceableCalls()) {
      labels.add("Merge with " + service.name(other));
      acts.add(() -> call.conference(other));
    }
    labels.add("Minimize call");
    acts.add(() -> moveTaskToBack(true));
    dialog =
        new AlertDialog.Builder(this)
            .setTitle("Call options")
            .setItems(labels.toArray(new String[0]), (d, i) -> acts.get(i).run())
            .show();
  }
}
