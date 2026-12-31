package in.rkm.obsidian;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.*;
import android.net.*;
import android.telecom.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h804dp-xxhdpi")
public class FlowTest {
  private static View find(View v, String label) {
    if (label.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()))
      return v;
    if (v instanceof TextView && label.contentEquals(((TextView) v).getText())) return v;
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) {
        View child = find(group.getChildAt(i), label);
        if (child != null) return child;
      }
    }
    return null;
  }

  private static EditText findInput(View v, String label) {
    if (v instanceof EditText && label.equals(v.getContentDescription())) return (EditText) v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        EditText child = findInput(g.getChildAt(i), label);
        if (child != null) return child;
      }
    }
    return null;
  }

  private static void tap(Screen s, String label) {
    View view = find(s.root, label);
    assertNotNull(label, view);
    while (!view.isClickable() && view.getParent() instanceof View) {
      view = (View) view.getParent();
    }
    assertTrue(label, view.performClick());
  }

  @Test
  public void homeAndDial() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    assertNull(find(m.root, "Favorites"));
    tap(m, "Contacts");
    assertTrue(m.contacts);
    tap(m, "Recents");
    assertFalse(m.contacts);
    tap(m, "Open dialpad");
    assertEquals("dial", m.page);
    tap(m, "2 ABC");
    tap(m, "5 JKL");
    assertEquals("25", m.number);
    tap(m, "Backspace");
    assertEquals("2", m.number);
    find(m.root, "Backspace").performLongClick();
    assertEquals("", m.number);
    find(m.root, "0 +").performLongClick();
    assertEquals("+", m.number);
    tap(m, "Back");
    assertEquals("home", m.page);
    tap(m, "Search");
    assertTrue(m.search);
    tap(m, "Close search");
    assertFalse(m.search);
    m.go("settings");
    assertNotNull(find(m.root, "Calling SIM"));
    m.info(new Entry("Ada", "5550100"));
    assertNotNull(find(m.root, "Message"));
    tap(m, "Back");
    tap(m, "More options");
  }

  @Test
  public void externalDialDoesNotCall() {
    Intent i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:%2B1555-0123"));
    Main m = Robolectric.buildActivity(Main.class, i).setup().get();
    assertEquals("dial", m.page);
    assertEquals("+15550123", m.number);
  }

  @Test
  public void contactMatches() {
    Entry e = new Entry("Ava Carter", "+1 (555) 123-4567");
    assertTrue(e.matches("ava", false));
    assertTrue(e.matches("282", true));
    assertFalse(e.matches("282", false));
    assertTrue(e.matches("555123", false));
    assertFalse(e.matches("not here", true));
  }

  @Test
  public void incomingToActive() {
    PhoneService s = Robolectric.buildService(PhoneService.class).create().get();
    Call c = mock(Call.class);
    Call.Details d = mock(Call.Details.class);
    when(c.getDetails()).thenReturn(d);
    when(c.getState()).thenReturn(Call.STATE_RINGING);
    when(d.getHandle()).thenReturn(Uri.parse("tel:5550100"));
    when(d.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
    s.onCallAdded(c);
    try {
      Conversation activity = Robolectric.buildActivity(Conversation.class).setup().get();
      tap(activity, "Accept");
      assertNull(
          Shadows.shadowOf(s.getSystemService(NotificationManager.class))
              .getNotification(PhoneService.RING_ID));
      verify(c).answer(VideoProfile.STATE_AUDIO_ONLY);
      when(c.getState()).thenReturn(Call.STATE_ACTIVE);
      s.update();
      tap(activity, "Keypad");
      tap(activity, "2 ABC");
      verify(c).playDtmfTone('2');
      tap(activity, "Hide keypad");
      tap(activity, "End call");
      verify(c).disconnect();
      s.onCallRemoved(c);
      assertTrue(activity.isFinishing());
    } finally {
      s.onDestroy();
      PhoneService.ui = null;
    }
  }

  @Test
  public void recycledRowsKeepTheRightContact() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    tap(m, "Contacts");
    m.people.add(new Entry("Ava", "5550100"));
    m.people.add(new Entry("Rae", "5550102"));
    m.filter();
    View row = m.rows.getView(0, null, m.list);
    row = m.rows.getView(1, row, m.list);
    assertNull(find(row, "Ava"));
    assertNotNull(find(row, "Rae"));
    find(row, "Info for Rae").performClick();
    assertEquals("5550102", m.selected.number);
  }

  @Test
  public void declineFromNotification() {
    PhoneService s = Robolectric.buildService(PhoneService.class).create().get();
    Call c = mock(Call.class);
    Call.Details d = mock(Call.Details.class);
    when(c.getDetails()).thenReturn(d);
    when(c.getState()).thenReturn(Call.STATE_RINGING);
    s.onCallAdded(c);
    try {
      android.app.NotificationManager n = s.getSystemService(android.app.NotificationManager.class);
      assertNotNull(Shadows.shadowOf(n).getNotification(47));
      Control receiver = new Control();
      Intent i = new Intent("decline").putExtra("id", -1);
      receiver.onReceive(s, i);
      verify(c, never()).reject(false, null);
      receiver.onReceive(s, i.putExtra("id", s.tokens.get(c).intValue()));
      verify(c).reject(false, null);
      s.onCallRemoved(c);
      assertNull(Shadows.shadowOf(n).getNotification(47));
    } finally {
      s.onDestroy();
      PhoneService.ui = null;
    }
  }

  @Test
  public void nativeContactFormPrefillsNumberAndKeepsDraft() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    m.number = "9876543210";
    m.go("dial");
    tap(m, "Save number");
    assertEquals("add", m.page);
    assertEquals("9876543210", findInput(m.root, "Phone number").getText().toString());
    findInput(m.root, "Name").setText("Example");
    m.render();
    assertEquals("Example", findInput(m.root, "Name").getText().toString());
    tap(m, "Back");
    assertEquals("dial", m.page);
  }

  @Test
  public void simRecordsAreMergedWithoutExactDuplicates() {
    java.util.ArrayList<Entry> people = new java.util.ArrayList<>();
    Entry local = new Entry("Google contact", "+91 98765 43210");
    local.contact = 42;
    people.add(local);
    Entry duplicate = new Entry("SIM duplicate", "+919876543210");
    duplicate.source = "SIM 1";
    Entry sim = new Entry("SIM contact", "1234567890");
    sim.source = "SIM 2";
    Entry.mergeSimContacts(people, java.util.Arrays.asList(duplicate, sim));
    assertEquals(2, people.size());
    assertTrue(people.contains(local));
    assertTrue(people.contains(sim));
    assertNull(sim.uri());
    assertTrue(sim.matches("1234", true));
  }

  @Test
  public void createsOneRawContactWithRequestedFields() {
    java.util.ArrayList<ContentProviderOperation> ops =
        ContactWriter.operations(null, null, "Ada", "5550100", "ada@example.com", "Studio");
    assertEquals(5, ops.size());
    assertEquals(android.provider.ContactsContract.RawContacts.CONTENT_URI, ops.get(0).getUri());
    for (int i = 1; i < ops.size(); i++) {
      assertEquals(android.provider.ContactsContract.Data.CONTENT_URI, ops.get(i).getUri());
      assertTrue(ops.get(i).isInsert());
    }
  }

  @Test
  public void twoSimChoicesAndDeviceKeepDraft() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    m.add("9876543210");
    findInput(m.root, "Name").setText("Ada");
    SimBook a = new SimBook(7, 0, 16, 20, 100, 1), b = new SimBook(42, 1, 18, 20, 100, 1);
    m.showDestinations(java.util.Arrays.asList(a, b), false);
    assertTrue(find(m.root, "Device").isSelected());
    tap(m, "SIM 2");
    assertEquals(42, m.destination.sub);
    assertEquals(View.GONE, m.optionalFields.getVisibility());
    tap(m, "SIM 1");
    assertEquals(7, m.destination.sub);
    m.showDestinations(java.util.Collections.singletonList(b), false);
    assertFalse(m.saveButton.isEnabled());
    assertEquals("Ada", m.draftName);
    assertEquals("9876543210", m.draftPhone);
    tap(m, "Device");
    assertNull(m.destination);
    assertEquals(View.VISIBLE, m.optionalFields.getVisibility());
    findInput(m.root, "Company (optional)").setText("Studio");
    tap(m, "SIM 2");
    assertNull(m.destination);
    assertEquals("Studio", m.draftCompany);
  }

  @Test
  public void simWriteValidatesStorageNameAndNumber() throws Exception {
    SimBook card = new SimBook(42, 1, 8, 14, 100, 90);
    ContentValues v = card.values("Ada", "+91 98765-43210", 3);
    assertEquals("+919876543210", v.getAsString("phone_number"));
    assertEquals("Ada", v.getAsString("name"));
    assertEquals(2, v.size());
    assertThrows(SimBook.Problem.class, () -> card.values("Long name", "9876543210", 9));
    assertThrows(SimBook.Problem.class, () -> card.values("Ada", "123456789012345", 3));
    assertThrows(
        SimBook.Problem.class, () -> new SimBook(7, 0, 16, 20, 1, 1).values("Ada", "123456789", 3));
  }

  @Test
  public void simInsertTargetsSelectedSubscriptionAndStopsOnChange() throws Exception {
    android.content.ContentResolver resolver = mock(android.content.ContentResolver.class);
    android.database.MatrixCursor files =
        new android.database.MatrixCursor(
            new String[] {
              "subscription_id",
              "slot_index",
              "ef_type",
              "name_max_length",
              "phone_number_max_length",
              "max_records",
              "record_count"
            });
    files.addRow(new Object[] {42, 1, 1, 20, 20, 200, 1});
    when(resolver.query(any(Uri.class), any(String[].class), isNull(), isNull(), isNull()))
        .thenReturn(files)
        .thenReturn(null);
    Uri uri = android.provider.SimPhonebookContract.SimRecords.getContentUri(42, 1);
    when(resolver.insert(eq(uri), any(ContentValues.class)))
        .thenReturn(Uri.withAppendedPath(uri, "1"));
    SimBook card = new SimBook(42, 1, 20, 20, 200, 1);
    card.insert(resolver, "", "5550100");
    assertThrows(SimBook.Problem.class, () -> card.insert(resolver, "", "5550101"));
    verify(resolver, times(1)).insert(eq(uri), any(ContentValues.class));
  }

  @Test
  public void screeningOnlySilencesExplicitlyMarkedNumbersWhenEnabled() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    m.go("settings");
    tap(m, "Caller ID and spam");
    assertEquals("spam", m.page);
    assertFalse(m.opt("quietSpam"));
    CallerScreening.mark(m, "+91 98765 43210", true);
    assertFalse(CallerScreening.response(m, "+919876543210").getSilenceCall());
    m.prefs.edit().putBoolean("quietSpam", true).apply();
    assertTrue(CallerScreening.response(m, "+919876543210").getSilenceCall());
    assertFalse(CallerScreening.response(m, "+919876543210").getDisallowCall());
    assertFalse(CallerScreening.response(m, "+919876543211").getSilenceCall());
    assertFalse(CallerScreening.response(m, "").getSilenceCall());
    CallerScreening.mark(m, "+919876543210", false);
    assertFalse(CallerScreening.response(m, "+919876543210").getSilenceCall());
    tap(m, "Back");
    assertEquals("settings", m.page);
  }

  @Test
  public void screeningServiceIsDiscoverableAndProtected() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    android.content.pm.ServiceInfo info =
        c.getPackageManager().getServiceInfo(new ComponentName(c, CallerScreening.class), 0);
    assertTrue(info.exported);
    assertEquals("android.permission.BIND_SCREENING_SERVICE", info.permission);
    assertNotNull(
        c.getPackageManager()
            .resolveService(
                new Intent("android.telecom.CallScreeningService").setPackage(c.getPackageName()),
                0));
  }

  @Test
  public void initialIsDynamic() {
    assertEquals("J", CallerAvatar.initial("Jiraya"));
    assertEquals("J", CallerAvatar.initial("  jiraya"));
    assertEquals("A", CallerAvatar.initial("Ava Carter"));
    assertEquals("र", CallerAvatar.initial("रिशभ"));
    assertEquals("?", CallerAvatar.initial("+91 1234"));
    CallerAvatar avatar = new CallerAvatar();
    assertSame(avatar.forLabel("Joy"), avatar.forLabel("Jiraya"));
    assertNotSame(avatar.forLabel("Joy"), avatar.forLabel("Ava"));
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  public void incomingNotificationCarriesWhiteJOnBlack() throws Exception {
    PhoneService s = Robolectric.buildService(PhoneService.class).create().get();
    Call c = mock(Call.class);
    Call.Details d = mock(Call.Details.class);
    when(c.getDetails()).thenReturn(d);
    when(c.getState()).thenReturn(Call.STATE_RINGING);
    when(d.getHandle()).thenReturn(Uri.parse("tel:5550100"));
    when(d.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
    s.onCallAdded(c);
    try {
      s.names.put(c, "Jiraya");
      s.notifyCall(c);
      android.app.NotificationManager nm =
          s.getSystemService(android.app.NotificationManager.class);
      android.app.Notification notification = Shadows.shadowOf(nm).getNotification(47);
      android.app.Person caller =
          notification.extras.getParcelable(
              android.app.Notification.EXTRA_CALL_PERSON, android.app.Person.class);
      assertNotNull(caller);
      assertEquals("Jiraya", caller.getName());
      assertNotNull(caller.getIcon());
      android.graphics.drawable.BitmapDrawable drawable =
          (android.graphics.drawable.BitmapDrawable) caller.getIcon().loadDrawable(s);
      android.graphics.Bitmap bitmap = drawable.getBitmap();
      assertTrue(bitmap.sameAs(CallerAvatar.draw("J")));
      int whites = 0, blacks = 0;
      for (int y = 0; y < bitmap.getHeight(); y++)
        for (int x = 0; x < bitmap.getWidth(); x++) {
          int pixel = bitmap.getPixel(x, y);
          assertDiscPixel(bitmap, x, y);
          assertEquals(android.graphics.Color.red(pixel), android.graphics.Color.green(pixel));
          assertEquals(android.graphics.Color.red(pixel), android.graphics.Color.blue(pixel));
          if (pixel == android.graphics.Color.BLACK) blacks++;
          if (pixel == android.graphics.Color.WHITE) whites++;
        }
      assertTrue(blacks > whites && whites > 100);
      assertEquals(2, notification.actions.length);
      String preview = System.getProperty("avatar.preview");
      if (preview != null)
        try (java.io.FileOutputStream stream = new java.io.FileOutputStream(preview)) {
          bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream);
        }
    } finally {
      s.onCallRemoved(c);
      s.onDestroy();
    }
  }

  private static void assertDiscPixel(android.graphics.Bitmap b, int x, int y) {
    double r = b.getWidth() / 2.0;
    double distance = Math.hypot(x + 0.5 - r, y + 0.5 - r);
    int alpha = android.graphics.Color.alpha(b.getPixel(x, y));
    if (distance > r + 1.5) assertEquals("Outside circle", 0, alpha);
    if (distance < r - 1.5) assertEquals("Inside circle", 255, alpha);
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  public void everyCallerHasACircularAvatar() throws Exception {
    String[] labels = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".split("");
    java.util.List<String> examples = new java.util.ArrayList<>(java.util.Arrays.asList(labels));
    examples.add("रिशभ");
    examples.add("+91 98765 43210");
    examples.add("Private number");
    examples.add("Conference");
    android.graphics.Bitmap sheet =
        android.graphics.Bitmap.createBitmap(
            6 * 160, 5 * 160, android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Canvas canvas = new android.graphics.Canvas(sheet);
    canvas.drawColor(0xff404040);
    int index = 0;
    for (String label : examples) {
      if (label.isEmpty()) continue;
      android.graphics.Bitmap image = CallerAvatar.draw(CallerAvatar.initial(label));
      assertEquals(image.getWidth(), image.getHeight());
      int whiteCount = 0;
      for (int y = 0; y < image.getHeight(); y++)
        for (int x = 0; x < image.getWidth(); x++) {
          assertDiscPixel(image, x, y);
          if (image.getPixel(x, y) == android.graphics.Color.WHITE) whiteCount++;
        }
      assertTrue(label, whiteCount > 20);
      canvas.drawBitmap(image, 8 + (index % 6) * 160, 8 + (index / 6) * 160, null);
      index++;
    }
    assertEquals(30, index);
    String path = System.getProperty("avatar.sheet");
    if (path != null)
      try (java.io.FileOutputStream out = new java.io.FileOutputStream(path)) {
        sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
      }
  }

  private Call fakeCall(int state) {
    Call c = mock(Call.class);
    Call.Details d = mock(Call.Details.class);
    when(c.getDetails()).thenReturn(d);
    when(c.getState()).thenReturn(state);
    return c;
  }

  private Notification live(PhoneService phone) {
    return Shadows.shadowOf(phone.getSystemService(NotificationManager.class))
        .getNotification(PhoneService.LIVE_ID);
  }

  private LiveCallService launchLive(PhoneService phone) {
    Intent start = Shadows.shadowOf((android.app.Service) phone).getNextStartedService();
    assertNotNull(start);
    assertEquals(new ComponentName(phone, LiveCallService.class), start.getComponent());
    LiveCallService service = Robolectric.buildService(LiveCallService.class).create().get();
    service.onStartCommand(start, 0, 1);
    return service;
  }

  @Test
  public void answerMinimizeHoldAndHangUp() throws Exception {
    PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
    Call c = fakeCall(Call.STATE_RINGING);
    phone.onCallAdded(c);
    NotificationManager manager = phone.getSystemService(NotificationManager.class);
    try {
      assertNotNull(Shadows.shadowOf(manager).getNotification(PhoneService.RING_ID));
      assertNull(live(phone));
      long start = System.currentTimeMillis() - 440000;
      when(c.getDetails().getConnectTimeMillis()).thenReturn(start);
      when(c.getState()).thenReturn(Call.STATE_ACTIVE);
      phone.callback.onStateChanged(c, Call.STATE_ACTIVE);
      LiveCallService svc = launchLive(phone);
      assertNull(Shadows.shadowOf(manager).getNotification(PhoneService.RING_ID));
      assertEquals(PhoneService.LIVE_ID, Shadows.shadowOf(svc).getLastForegroundNotificationId());
      org.robolectric.android.controller.ActivityController<Conversation> ui =
          Robolectric.buildActivity(Conversation.class).setup();
      tap(ui.get(), "Minimize");
      ui.pause().stop();
      Notification n = live(phone);
      assertNotNull(n);
      assertEquals(Notification.CATEGORY_CALL, n.category);
      assertEquals("ongoing", n.getChannelId());
      assertEquals(
          Notification.CallStyle.class.getName(), n.extras.getString(Notification.EXTRA_TEMPLATE));
      assertTrue((n.flags & Notification.FLAG_ONGOING_EVENT) != 0);
      assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
      assertEquals(start, n.when);
      assertNull(n.fullScreenIntent);
      assertEquals(
          new ComponentName(phone, Conversation.class),
          Shadows.shadowOf(n.contentIntent).getSavedIntent().getComponent());
      when(c.getState()).thenReturn(Call.STATE_HOLDING);
      phone.update();
      assertEquals(start, live(phone).when);
      Intent action = null;
      for (Notification.Action a : live(phone).actions) {
        Intent target = Shadows.shadowOf(a.actionIntent).getSavedIntent();
        if ("end".equals(target.getAction())) action = target;
      }
      assertNotNull(action);
      new Control().onReceive(phone, action);
      verify(c).disconnect();
      when(c.getState()).thenReturn(Call.STATE_DISCONNECTED);
      phone.update();
      assertNull(live(phone));
      assertTrue(Shadows.shadowOf(svc).isStoppedBySelf());
      phone.onCallRemoved(c);
      ui.destroy();
    } finally {
      phone.onDestroy();
      PhoneService.ui = null;
    }
  }

  @Test
  public void dialingAndCallWaitingHaveIndependentControls() {
    PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
    Call a = fakeCall(Call.STATE_DIALING);
    phone.onCallAdded(a);
    try {
      launchLive(phone);
      assertFalse(live(phone).extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
      when(a.getState()).thenReturn(Call.STATE_ACTIVE);
      phone.update();
      long start = live(phone).when;
      assertTrue(start > 0);
      phone.callback.onStateChanged(a, Call.STATE_ACTIVE);
      Call b = fakeCall(Call.STATE_RINGING);
      phone.onCallAdded(b);
      Shadows.shadowOf(android.os.Looper.getMainLooper())
          .idleFor(1, java.util.concurrent.TimeUnit.SECONDS);
      assertEquals(start, live(phone).when);
      assertNotNull(
          Shadows.shadowOf(phone.getSystemService(NotificationManager.class))
              .getNotification(PhoneService.RING_ID));
      Intent end = Shadows.shadowOf(phone.control(a, "end")).getSavedIntent();
      new Control().onReceive(phone, end);
      verify(a).disconnect();
      verify(b, never()).disconnect();
      phone.onCallRemoved(a);
      assertNull(live(phone));
      phone.onCallRemoved(b);
    } finally {
      phone.onDestroy();
    }
  }

  @Test
  public void fallbackHasReturnAndHangupAndNoFullScreenIntent() {
    PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
    Call c = fakeCall(Call.STATE_ACTIVE);
    phone.onCallAdded(c);
    try {
      LiveCallService.fallback(phone, c);
      Notification n = live(phone);
      assertEquals(Notification.CATEGORY_CALL, n.category);
      assertNull(n.fullScreenIntent);
      assertNotNull(n.contentIntent);
      assertEquals("end", Shadows.shadowOf(n.actions[0].actionIntent).getSavedIntent().getAction());
      phone.onCallRemoved(c);
      launchLive(phone);
      assertNull(live(phone));
    } finally {
      phone.onDestroy();
    }
  }

  @Test
  public void ongoingNotificationSettingsRespectChannel() {
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    m.go("settings");
    NotificationManager manager = m.getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("ongoing", "Ongoing calls", NotificationManager.IMPORTANCE_LOW));
    tap(m, "Ongoing call notifications");
    Intent i = Shadows.shadowOf(m).getNextStartedActivity();
    assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, i.getAction());
    assertEquals("ongoing", i.getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID));
    assertEquals(
        NotificationManager.IMPORTANCE_LOW,
        manager.getNotificationChannel("ongoing").getImportance());
  }

  private Intent actionByName(Notification n, String action) {
    for (Notification.Action button : n.actions) {
      Intent i = Shadows.shadowOf(button.actionIntent).getSavedIntent();
      if (action.equals(i.getAction())) return i;
    }
    return null;
  }

  @Test
  public void notificationAnswerDoesNotLeaveRingingControls() {
    PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
    Call c = fakeCall(Call.STATE_RINGING);
    phone.onCallAdded(c);
    try {
      NotificationManager nm = phone.getSystemService(NotificationManager.class);
      Notification ring = Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID);
      Intent answer = actionByName(ring, "answer");
      Intent decline = actionByName(ring, "decline");
      assertNotNull(answer);
      assertNotNull(decline);
      Control control = new Control();
      control.onReceive(phone, answer);
      control.onReceive(phone, answer);
      verify(c, times(1)).answer(VideoProfile.STATE_AUDIO_ONLY);
      assertNull(Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID));
      phone.names.put(c, "Alex");
      phone.callback.onDetailsChanged(c, c.getDetails());
      assertNull(Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID));
      when(c.getState()).thenReturn(Call.STATE_ACTIVE);
      phone.callback.onStateChanged(c, Call.STATE_ACTIVE);
      launchLive(phone);
      // Simulate a late delivery of the previous heads-up card.
      nm.notify(PhoneService.RING_ID, ring);
      Shadows.shadowOf(android.os.Looper.getMainLooper())
          .idleFor(1, java.util.concurrent.TimeUnit.SECONDS);
      assertNull(Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID));
      Notification active = live(phone);
      assertEquals(1, nm.getActiveNotifications().length);
      assertNotNull(active);
      assertEquals(
          "Ongoing call", active.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
      assertNotNull(actionByName(active, "end"));
      assertNull(actionByName(active, "answer"));
      assertNull(actionByName(active, "decline"));
      control.onReceive(phone, decline);
      verify(c, never()).reject(false, null);
      phone.onCallRemoved(c);
      assertEquals(0, nm.getActiveNotifications().length);
    } finally {
      phone.onDestroy();
    }
  }

  @Test
  public void unansweredAfterTimeoutCanStillBeAnswered() {
    PhoneService phone = Robolectric.buildService(PhoneService.class).create().get();
    Call c = fakeCall(Call.STATE_RINGING);
    phone.onCallAdded(c);
    try {
      NotificationManager nm = phone.getSystemService(NotificationManager.class);
      assertTrue(phone.answer(c));
      assertNull(Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID));
      Shadows.shadowOf(android.os.Looper.getMainLooper())
          .idleFor(4, java.util.concurrent.TimeUnit.SECONDS);
      assertNotNull(Shadows.shadowOf(nm).getNotification(PhoneService.RING_ID));
      assertNull(live(phone));
    } finally {
      phone.onDestroy();
    }
  }
}
