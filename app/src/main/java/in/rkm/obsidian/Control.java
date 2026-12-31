package in.rkm.obsidian;

import android.content.*;
import android.telecom.*;

public class Control extends BroadcastReceiver {
  public void onReceive(Context context, Intent i) {
    PhoneService s = PhoneService.instance;
    Call c = "end".equals(i.getAction()) ? PhoneService.ongoing() : PhoneService.current();
    if (c == null || s == null || !Integer.valueOf(i.getIntExtra("id", -1)).equals(s.tokens.get(c)))
      return;
    boolean ring = c.getState() == Call.STATE_RINGING;
    if (ring && "answer".equals(i.getAction())) {
      if (s.answer(c)) s.show();
    }
    if (ring && "decline".equals(i.getAction())) c.reject(false, null);
    if (!ring && "end".equals(i.getAction())) c.disconnect();
  }
}
