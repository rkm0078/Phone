package in.rkm.obsidian;

import static android.Manifest.permission.*;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.ClipboardManager;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.provider.ContactsContract.*;
import android.provider.Settings;
import android.telecom.*;
import android.telephony.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Screen {
  static final ExecutorService IO = Executors.newSingleThreadExecutor();
  ArrayList<Entry> people = new ArrayList<>(),
      history = new ArrayList<>(),
      visible = new ArrayList<>();
  TelecomManager telecom;
  ListView list;
  Rows rows;
  String page = "home", number = "", query = "", error = "";
  boolean contacts = false, missed = false, search = false;
  Entry selected;
  TextView digits, empty;
  LinearLayout suggestions, live;
  int generation = 0;
  Runnable afterPermission;
  String draftName = "", draftPhone = "", draftEmail = "", draftCompany = "";
  boolean savingContact = false;
  SimBook destination;
  boolean copyingToSim;
  int formVersion;
  TextView saveButton;
  LinearLayout destinationRow;
  TextView destinationNote;
  LinearLayout optionalFields;

  String previousPage = "home";

  boolean primary() {
    return getPackageName().equals(telecom.getDefaultDialerPackage());
  }

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    telecom = getSystemService(TelecomManager.class);
    if (b != null) {
      number = b.getString("n", "");
      page = b.getString("p", "home");
      contacts = b.getBoolean("c");
      if (page.equals("info") || page.equals("add")) page = "home";
    } else handle(getIntent());
  }

  void handle(Intent i) {
    if (Intent.ACTION_MAIN.equals(i.getAction())) {
      page = "home";
      contacts = false;
      search = false;
      missed = false;
      query = "";
    }
    if (Intent.ACTION_DIAL.equals(i.getAction()) || Intent.ACTION_VIEW.equals(i.getAction())) {
      number =
          i.getData() != null && "tel".equals(i.getScheme())
              ? clean(i.getData().getSchemeSpecificPart())
              : "";
      page = "dial";
    }
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    handle(i);
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putString("p", page);
    b.putString("n", number);
    b.putBoolean("c", contacts);
  }

  protected void onResume() {
    super.onResume();
    render();
    reload();
    PhoneService.home = this;
  }

  protected void onPause() {
    if (PhoneService.home == this) PhoneService.home = null;
    super.onPause();
  }

  void reload() {
    int g = ++generation;
    boolean cp = allowed(READ_CONTACTS), log = primary() && allowed(READ_CALL_LOG);
    IO.execute(
        () -> {
          ArrayList<Entry> a = new ArrayList<>(), h = new ArrayList<>();
          String err = "";
          try {
            if (cp) a = Entry.contacts(this);
          } catch (Exception e) {
            err = "Contacts unavailable";
          }
          try {
            if (log) h = Entry.history(this, a);
          } catch (Exception e) {
            err = "History unavailable";
          }
          ArrayList<Entry> aa = a, hh = h;
          String msg = err;
          runOnUiThread(
              () -> {
                if (g != generation || isDestroyed()) return;
                people = aa;
                history = hh;
                error = msg;
                if (page.equals("home")) filter();
                if (page.equals("dial")) updateDigits();
                if (page.equals("info")) details();
              });
        });
  }

  void go(String p) {
    page = p;
    render();
  }

  void render() {
    root.removeAllViews();
    live = null;
    switch (page) {
      case "add":
        contactForm();
        break;
      case "info":
        details();
        break;
      case "dial":
        dial();
        break;
      case "spam":
        spamSettings();
        break;
      case "settings":
        settings();
        break;
      default:
        home();
    }
  }

  public void onBackPressed() {
    if (page.equals("spam")) {
      go("settings");
      return;
    }
    if (page.equals("add")) {
      if (!savingContact) go(previousPage);
      return;
    }
    if (!page.equals("home")) {
      go("home");
      return;
    }
    if (search || missed) {
      search = false;
      query = "";
      missed = false;
      render();
      return;
    }
    super.onBackPressed();
  }

  void role() {
    if (primary()) {
      launch(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
      return;
    }
    try {
      Intent i =
          Build.VERSION.SDK_INT >= 29
              ? getSystemService(RoleManager.class).createRequestRoleIntent(RoleManager.ROLE_DIALER)
              : new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                  .putExtra(
                      TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
      startActivityForResult(i, 11);
    } catch (Exception e) {
      launch(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }
  }

  void request() {
    ArrayList<String> p =
        new ArrayList<>(Arrays.asList(READ_CONTACTS, CALL_PHONE, READ_PHONE_STATE));
    if (primary()) p.add(READ_CALL_LOG);
    if (Build.VERSION.SDK_INT >= 33) p.add(POST_NOTIFICATIONS);
    p.removeIf(this::allowed);
    if (p.isEmpty()) {
      launch(
          new Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.parse("package:" + getPackageName())));
      return;
    }
    requestPermissions(p.toArray(new String[0]), 12);
  }

  public void onRequestPermissionsResult(int r, String[] p, int[] grants) {
    super.onRequestPermissionsResult(r, p, grants);
    if (r == 13 && afterPermission != null) {
      Runnable a = afterPermission;
      afterPermission = null;
      if (grants.length > 0 && grants[0] == 0) a.run();
      else toast("Permission denied");
    }
  }

  void with(String perm, Runnable action) {
    if (allowed(perm)) {
      action.run();
      return;
    }
    afterPermission = action;
    requestPermissions(new String[] {perm}, 13);
  }

  protected void onActivityResult(int r, int result, Intent data) {
    super.onActivityResult(r, result, data);
    if (r == 25 && result != RESULT_OK) toast("Caller ID setting unchanged");
    if (r == 11
        && primary()
        && (!allowed(READ_CONTACTS)
            || !allowed(CALL_PHONE)
            || !allowed(READ_CALL_LOG)
            || !allowed(READ_PHONE_STATE)
            || (Build.VERSION.SDK_INT >= 33 && !allowed(POST_NOTIFICATIONS)))) request();
    if (r == 21 && result == RESULT_OK && data != null && data.getData() != null)
      export(data.getData());
    if (r == 22 && result == RESULT_OK && data != null && data.getData() != null)
      launch(
          new Intent(Intent.ACTION_VIEW)
              .setDataAndType(data.getData(), "text/x-vcard")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
  }

  void home() {
    gap(root, 10);
    if (search) {
      LinearLayout h = put(root, box(false), F, 68);
      inset(h, 8, 0);
      action(h, R.drawable.back, "Close search", WHITE, this::onBackPressed);
      EditText input = put(h, new EditText(this), 0, F, 1);
      input.setHint("Name or number");
      input.setTextColor(WHITE);
      input.setTextSize(20);
      input.setSingleLine();
      input.setText(query);
      input.setSelection(query.length());
      input.setBackground(null);
      input.addTextChangedListener(
          new TextWatcher() {
            public void afterTextChanged(Editable e) {
              query = e.toString();
              filter();
            }

            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            public void onTextChanged(CharSequence s, int a, int b, int c) {}
          });
      action(h, R.drawable.close, "Clear", WHITE, () -> input.setText(""));
      input.requestFocus();
      input.postDelayed(
          () -> {
            if (input.hasFocus())
              getSystemService(InputMethodManager.class).showSoftInput(input, 0);
          },
          150);
    } else {
      LinearLayout h = bar("Calls", null);
      action(
          h,
          R.drawable.search,
          "Search",
          WHITE,
          () -> {
            search = true;
            render();
          });
      ImageView more = action(h, R.drawable.more, "More options", WHITE, () -> {});
      more.setOnClickListener(v -> menu(v));
    }
    LinearLayout tabs = put(root, box(false), F, 66);
    inset(tabs, 18, 0);
    pill(
            tabs,
            "Recents",
            WHITE,
            () -> {
              contacts = false;
              missed = false;
              render();
            })
        .setBackground(border(contacts ? 0 : WHITE, 40));
    pill(
            tabs,
            "Contacts",
            WHITE,
            () -> {
              contacts = true;
              missed = false;
              render();
            })
        .setBackground(border(contacts ? WHITE : 0, 40));
    spring(tabs);
    if (contacts) action(tabs, R.drawable.addperson, "Add contact", WHITE, () -> add(""));
    else if (missed)
      action(
          tabs,
          R.drawable.close,
          "Show all calls",
          RED,
          () -> {
            missed = false;
            render();
          });
    live = put(root, box(false), F, 48);
    inset(live, 20, 0);
    action(live, R.drawable.phone, "Return to call", GREEN, this::returnToCall);
    put(live, line("Return to call", 16, GREEN), 0, F, 1);
    tap(live, this::returnToCall);
    refreshLive();
    if (!primary() && !contacts) banner("Set as default Phone app", this::role);
    else if ((!allowed(READ_CONTACTS) && (contacts || primary()))
        || (!contacts && !allowed(READ_CALL_LOG))
        || !allowed(CALL_PHONE)
        || (primary() && Build.VERSION.SDK_INT >= 33 && !allowed(POST_NOTIFICATIONS)))
      banner("Allow phone and contact access", this::request);
    else if (primary()
        && Build.VERSION.SDK_INT >= 34
        && !getSystemService(NotificationManager.class).canUseFullScreenIntent())
      banner("Allow full-screen incoming calls", this::fullScreen);
    if (missed) put(root, center("Missed calls", 14, RED), F, 36);
    FrameLayout wrap = put(root, new FrameLayout(this), F, 0, 1);
    empty = center("", 15, GRAY);
    empty.setSingleLine(false);
    inset(empty, 30, 0);
    wrap.addView(empty, new FrameLayout.LayoutParams(F, F));
    list = new ListView(this);
    list.setDivider(null);
    list.setSelector(android.R.color.transparent);
    list.setVerticalScrollBarEnabled(false);
    wrap.addView(list, new FrameLayout.LayoutParams(F, F));
    rows = new Rows();
    list.setAdapter(rows);
    list.setEmptyView(empty);
    filter();
    list.setFastScrollEnabled(contacts);
    LinearLayout foot = put(root, box(false), F, 106);
    foot.setGravity(Gravity.CENTER);
    circle(
        foot,
        R.drawable.pad,
        "Open dialpad",
        GREEN,
        () -> {
          number = "";
          go("dial");
        });
  }

  void refreshLive() {
    if (live != null) live.setVisibility(PhoneService.current() != null ? View.VISIBLE : View.GONE);
  }

  void returnToCall() {
    launch(new Intent(this, Conversation.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }

  void banner(String label, Runnable r) {
    TextView t = put(root, center(label + "  ›", 15, GREEN), F, 46);
    tap(t, r);
  }

  void filter() {
    visible.clear();
    for (Entry e : contacts ? people : history)
      if ((!missed || e.missed()) && e.matches(query.trim(), opt("t9"))) visible.add(e);
    empty.setText(
        !error.isEmpty()
            ? error
            : !query.isEmpty()
                ? "No matches"
                : contacts
                    ? (allowed(READ_CONTACTS)
                        ? "No contacts with phone numbers"
                        : "Allow contacts access to see your contacts")
                    : (!primary()
                        ? "Your recent calls will appear here once Phone is your default phone"
                            + " app."
                        : missed ? "No missed calls" : "No recent calls"));
    rows.sections();
    rows.notifyDataSetChanged();
  }

  class Rows extends BaseAdapter implements SectionIndexer {
    ArrayList<String> titles = new ArrayList<>();
    ArrayList<Integer> indexes = new ArrayList<>();

    void sections() {
      titles.clear();
      indexes.clear();
      for (int i = 0; i < visible.size(); i++) {
        String s = visible.get(i).group();
        if (titles.isEmpty() || !s.equals(titles.get(titles.size() - 1))) {
          titles.add(s);
          indexes.add(i);
        }
      }
    }

    public Object[] getSections() {
      return titles.toArray();
    }

    public int getPositionForSection(int i) {
      return indexes.isEmpty() ? 0 : indexes.get(Math.max(0, Math.min(i, indexes.size() - 1)));
    }

    public int getSectionForPosition(int p) {
      int i = Collections.binarySearch(indexes, p);
      return i >= 0 ? i : Math.max(0, -i - 2);
    }

    public int getCount() {
      return visible.size();
    }

    public Entry getItem(int i) {
      return visible.get(i);
    }

    public long getItemId(int i) {
      return i;
    }

    class Cell {
      final LinearLayout outer = box(true), row, meta;
      final TextView tag, title, subtitle;
      final ImageView arrow, more;
      Entry entry;

      Cell() {
        outer.setTag(this);
        inset(outer, 14, 0);
        tag = put(outer, line("", 16, WHITE), F, 49);
        inset(tag, 9, 0);
        row = put(outer, box(false), F, 72);
        put(row, icon(R.drawable.person, WHITE, 9), 48, 48);
        LinearLayout col = put(row, box(true), 0, F, 1);
        inset(col, 10, 0);
        title = put(col, line("", 17, WHITE), F, 26);
        meta = put(col, box(false), F, 22);
        arrow = put(meta, icon(R.drawable.incoming, WHITE, 1), 17, 17);
        subtitle = put(meta, line("", 13, GRAY), 0, F, 1);
        more = action(row, R.drawable.info, "Info", WHITE, () -> info(entry));
        tap(
            row,
            () -> {
              if (contacts) info(entry);
              else call(entry.number);
            });
        row.setOnLongClickListener(
            x -> {
              actions(entry);
              return true;
            });
      }
    }

    public View getView(int pos, View old, ViewGroup parent) {
      Cell v = old == null ? new Cell() : (Cell) old.getTag();
      Entry e = getItem(pos);
      v.entry = e;
      boolean header = Collections.binarySearch(indexes, pos) >= 0;
      v.tag.setVisibility(header ? View.VISIBLE : View.GONE);
      if (header) v.tag.setText(e.group());
      int c = e.missed() ? RED : WHITE;
      v.title.setText(e.name);
      v.title.setTextColor(c);
      v.arrow.setVisibility(contacts ? View.GONE : View.VISIBLE);
      if (!contacts) {
        v.arrow.setImageResource(e.arrow());
        v.arrow.setColorFilter(c);
      }
      v.subtitle.setText(
          contacts
              ? e.number + (e.source.isEmpty() ? "" : "  ·  " + e.source)
              : " " + e.kind() + "  ·  " + e.time(Main.this));
      v.subtitle.setTextColor(e.missed() ? RED : GRAY);
      v.more.setContentDescription("Info for " + e.name);
      return v.outer;
    }
  }

  void menu(View anchor) {
    LinearLayout p = box(true);
    p.setBackground(border(0xff777777, 18));
    inset(p, 6, 6);
    PopupWindow popup = new PopupWindow(p, dp(222), W, true);
    popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    popup.setOutsideTouchable(true);
    int[] icons = {
      R.drawable.phone,
      R.drawable.addperson,
      R.drawable.missed,
      R.drawable.block,
      R.drawable.settings,
      R.drawable.info
    };
    String[] labels = {
      "New call", "Add contact", "Missed calls", "Blocked numbers", "Settings", "About"
    };
    Runnable[] acts = {
      () -> {
        number = "";
        go("dial");
      },
      () -> add(""),
      () -> {
        contacts = false;
        missed = true;
        render();
      },
      this::blocked,
      () -> go("settings"),
      this::about
    };
    for (int i = 0; i < labels.length; i++) {
      Runnable a = acts[i];
      item(
          p,
          icons[i],
          labels[i],
          WHITE,
          () -> {
            popup.dismiss();
            a.run();
          });
    }
    popup.showAsDropDown(anchor, 0, 0, Gravity.END);
  }

  void info(Entry e) {
    selected = e;
    go("info");
  }

  void add(String n) {
    copyingToSim = false;
    destination = null;
    previousPage = page;
    draftName = "";
    draftPhone = n;
    draftEmail = "";
    draftCompany = "";
    go("add");
  }

  EditText contactField(
      LinearLayout l,
      String label,
      String value,
      int input,
      java.util.function.Consumer<String> change) {
    sub(l, label);
    EditText e = new EditText(this);
    e.setTextColor(WHITE);
    e.setHintTextColor(GRAY);
    e.setSingleLine(true);
    e.setInputType(input);
    e.setText(value);
    e.setHint(label);
    e.setTextSize(17);
    e.setBackground(border(0xff777777, 12));
    inset(e, 14, 0);
    e.setContentDescription(label);
    put(l, e, F, 55);
    e.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int c, int f) {}

          public void onTextChanged(CharSequence s, int a, int b, int c) {
            change.accept(s.toString());
          }

          public void afterTextChanged(Editable ed) {}
        });
    return e;
  }

  void contactForm() {
    LinearLayout h = bar(copyingToSim ? "Copy to SIM" : "New contact", this::onBackPressed);
    saveButton = pill(h, savingContact ? "Saving…" : "Save", GREEN, this::saveContact);
    saveButton.setEnabled(!savingContact);
    LinearLayout l = scroll();
    l.setFocusableInTouchMode(true);
    l.requestFocus();
    gap(l, 14);
    put(l, icon(R.drawable.person, WHITE, 6), F, 76);
    gap(l, 12);
    sub(l, "Save to");
    destinationRow = put(l, box(false), F, 50);
    destinationRow.setGravity(Gravity.CENTER);
    destinationNote = put(l, txt("", 13, GRAY), F, W);
    inset(destinationNote, 7, 6);

    contactField(
        l,
        "Name",
        draftName,
        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
        v -> draftName = v);
    contactField(l, "Phone number", draftPhone, InputType.TYPE_CLASS_PHONE, v -> draftPhone = v);
    optionalFields = put(l, box(true), F, W);
    contactField(
        optionalFields,
        "Email (optional)",
        draftEmail,
        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        v -> draftEmail = v);
    contactField(
        optionalFields,
        "Company (optional)",
        draftCompany,
        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
        v -> draftCompany = v);
    gap(l, 22);
    refreshDestinations();
  }

  void destinationChoice(String label, boolean selected, Runnable choose) {
    TextView t = put(destinationRow, center(label, 15, selected ? GREEN : WHITE), 0, 44, 1);
    outline(t, selected ? GREEN : 0);
    t.setSelected(selected);
    tap(
        t,
        () -> {
          if (!savingContact) choose.run();
        });
  }

  void refreshDestinations() {
    int ticket = ++formVersion;
    if (Build.VERSION.SDK_INT < 31 || !allowed(READ_CONTACTS)) {
      showDestinations(Collections.emptyList(), false);
      return;
    }
    showDestinations(Collections.emptyList(), true);
    IO.execute(
        () -> {
          List<SimBook> books = SimBook.available(getContentResolver());
          runOnUiThread(
              () -> {
                if (!isDestroyed() && page.equals("add") && ticket == formVersion)
                  showDestinations(books, false);
              });
        });
  }

  void showDestinations(List<SimBook> books, boolean loading) {
    destinationRow.removeAllViews();
    if (!copyingToSim)
      destinationChoice(
          "Device",
          destination == null,
          () -> {
            destination = null;
            showDestinations(books, loading);
          });
    boolean available = false;
    for (SimBook book : books) {
      if (book.matches(destination)) available = true;
      destinationChoice(
          book.label(),
          book.matches(destination),
          () -> {
            if (book.full()) {
              toast(book.label() + " is full");
              return;
            }
            if (!draftCompany.trim().isEmpty() || !draftEmail.trim().isEmpty()) {
              toast("Clear email and company first. A SIM only stores name and number.");
              return;
            }
            destination = book;
            showDestinations(books, false);
          });
    }
    if (books.isEmpty())
      destinationChoice(
          "SIM",
          destination != null,
          () -> {
            if (Build.VERSION.SDK_INT < 31) {
              toast("SIM saving requires Android 12 or later");
              return;
            }
            with(READ_CONTACTS, this::refreshDestinations);
          });
    optionalFields.setVisibility(!copyingToSim && destination == null ? View.VISIBLE : View.GONE);
    String note = "";
    if (loading) note = "Checking SIM storage…";
    else if (Build.VERSION.SDK_INT < 31) note = "SIM saving requires Android 12 or later.";
    else if (!allowed(READ_CONTACTS)) note = "Tap SIM to allow contact access.";
    else if (destination != null && !available)
      note = destination.label() + " unavailable. Choose a location.";
    else if (books.isEmpty()) note = "No SIM phonebook available. Tap SIM to retry.";
    else if (destination != null) note = "SIM stores a name and phone number only.";
    else if (copyingToSim) note = "Select a SIM to save a copy.";
    destinationNote.setText(note);
    destinationNote.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
    saveButton.setEnabled(!savingContact && (destination == null ? !copyingToSim : available));
    saveButton.setAlpha(saveButton.isEnabled() ? 1f : 0.45f);
  }

  void saveContact() {
    if (savingContact) return;
    String name = draftName.trim(),
        num = draftPhone.trim(),
        email = draftEmail.trim(),
        company = draftCompany.trim();
    if (!num.matches("[+0-9() .-]+") || !num.matches(".*[0-9].*")) {
      toast("Enter a valid phone number");
      return;
    }
    final SimBook target = destination;
    if (copyingToSim && target == null) return;
    if (target != null && (!email.isEmpty() || !company.isEmpty())) {
      toast("Choose Device to keep email and company.");
      return;
    }
    with(
        WRITE_CONTACTS,
        () -> {
          if (savingContact) return;
          savingContact = true;
          saveButton.setEnabled(false);
          saveButton.setText("Saving…");
          IO.execute(
              () -> {
                try {
                  if (target == null) ContactWriter.save(this, name, num, email, company);
                  else target.insert(getContentResolver(), name, num);
                  runOnUiThread(
                      () -> {
                        savingContact = false;
                        toast("Saved to " + (target == null ? "device" : target.label()));
                        contacts = true;
                        search = false;
                        query = "";
                        missed = false;
                        go("home");
                        reload();
                      });
                } catch (Exception ex) {
                  runOnUiThread(
                      () -> {
                        savingContact = false;
                        saveButton.setText("Save");
                        refreshDestinations();
                        toast(
                            ex instanceof SimBook.Problem
                                ? ex.getMessage()
                                : "Could not save contact. Check contact permission.");
                      });
                }
              });
        });
  }

  void copy(String n) {
    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Phone", n));
    if (Build.VERSION.SDK_INT < 33) toast("Number copied");
  }

  void actions(Entry e) {
    ArrayList<String> options = new ArrayList<>();
    ArrayList<Runnable> acts = new ArrayList<>();
    if (!e.number.isEmpty()) {
      options.add("Call");
      acts.add(() -> call(e.number));
      options.add("Copy number");
      acts.add(() -> copy(e.number));
      if (!CallerScreening.key(e.number).isEmpty()) {
        options.add(CallerScreening.marked(this, e.number) ? "Remove spam label" : "Mark as spam");
        acts.add(() -> changeSpam(e));
      }
      options.add("Block or unblock");
      acts.add(() -> block(e));
    }
    if (e.type != 0) {
      options.add("Delete call");
      acts.add(() -> delete(Collections.singletonList(e)));
    }
    new AlertDialog.Builder(this)
        .setTitle(e.name)
        .setItems(options.toArray(new String[0]), (d, i) -> acts.get(i).run())
        .show();
  }

  void confirm(String title, String message, String yes, Runnable a) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(yes, (d, i) -> a.run())
        .show();
  }

  void delete(List<Entry> entries) {
    if (!primary()) {
      role();
      return;
    }
    ArrayList<Entry> snapshot = new ArrayList<>(entries);
    confirm(
        "Delete call history?",
        "This removes " + snapshot.size() + " call record(s) from this phone.",
        "Delete",
        () ->
            with(
                WRITE_CALL_LOG,
                () ->
                    IO.execute(
                        () -> {
                          try {
                            for (int i = 0; i < snapshot.size(); i += 400) {
                              StringJoiner ids = new StringJoiner(",");
                              for (Entry e :
                                  snapshot.subList(i, Math.min(i + 400, snapshot.size())))
                                ids.add(Long.toString(e.id));
                              getContentResolver()
                                  .delete(CallLog.Calls.CONTENT_URI, "_id IN (" + ids + ")", null);
                            }
                            runOnUiThread(
                                () -> {
                                  if (page.equals("info")) go("home");
                                  reload();
                                });
                          } catch (Exception ex) {
                            runOnUiThread(() -> toast("Unable to remove history"));
                          }
                        })));
  }

  void blocked() {
    if (!primary()) {
      role();
      return;
    }
    try {
      launch(telecom.createManageBlockedNumbersIntent());
    } catch (Exception e) {
      toast("Blocking unavailable");
    }
  }

  void block(Entry e) {
    if (!primary()) {
      role();
      return;
    }
    try {
      if (!BlockedNumberContract.canCurrentUserBlockNumbers(this)) {
        toast("Blocking unavailable");
        return;
      }
      boolean b = BlockedNumberContract.isBlocked(this, e.number);
      String label = b ? "Unblock" : "Block";
      confirm(
          label + " number?",
          e.number,
          label,
          () -> {
            try {
              if (b) BlockedNumberContract.unblock(this, e.number);
              else {
                ContentValues v = new ContentValues();
                v.put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, e.number);
                getContentResolver().insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
              }
              toast(b ? "Number unblocked" : "Number blocked");
            } catch (Exception err) {
              toast("Could not change block list");
            }
          });
    } catch (Exception ex) {
      blocked();
    }
  }

  void details() {
    root.removeAllViews();
    Entry e = selected;
    Entry found = null;
    for (Entry f : people)
      if ((e.contact != 0 && e.contact == f.contact) || (e.contact == 0 && f.same(e))) {
        found = f;
        break;
      }
    final Entry person = found;
    LinearLayout head = bar("", this::onBackPressed);
    if (person != null && person.contact != 0)
      action(
          head,
          R.drawable.edit,
          "Edit contact",
          WHITE,
          () -> launch(new Intent(Intent.ACTION_EDIT, person.uri())));
    else if (!e.number.isEmpty())
      action(
          head,
          R.drawable.addperson,
          "Add contact",
          WHITE,
          () -> {
            add(e.number);
            if (page.equals("add") && person != null) {
              draftName = person.name;
              render();
            }
          });
    action(head, R.drawable.more, "More options", WHITE, () -> actions(e));
    LinearLayout l = scroll();
    put(l, icon(R.drawable.person, WHITE, 5), F, 66);
    gap(l, 16);
    put(l, center(person == null ? e.name : person.name, 26, WHITE), F, 42);
    if (!e.number.isEmpty()) {
      put(l, center(e.number, 17, GRAY), F, 30);
      if (person != null && !person.source.isEmpty())
        put(l, center(person.source, 14, GRAY), F, 26);
      gap(l, 17);
      LinearLayout tools = put(l, box(false), F, 88);
      control(tools, R.drawable.phone, "Call", GREEN, false, () -> call(e.number));
      control(
          tools,
          R.drawable.message,
          "Message",
          WHITE,
          false,
          () -> launch(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", e.number, null))));
      control(tools, R.drawable.copy, "Copy", WHITE, false, () -> copy(e.number));
      gap(l, 8);
      item(
          l,
          R.drawable.share,
          "Share contact",
          WHITE,
          () ->
              launch(
                  Intent.createChooser(
                      new Intent(Intent.ACTION_SEND)
                          .setType("text/plain")
                          .putExtra(
                              Intent.EXTRA_TEXT,
                              (person == null ? e.name : person.name) + "\n" + e.number),
                      null)));
      if (person != null && person.contact != 0)
        item(
            l,
            R.drawable.person,
            "Open in Contacts",
            WHITE,
            () -> launch(new Intent(Intent.ACTION_VIEW, person.uri())));
      if (person != null && person.contact != 0)
        item(
            l,
            R.drawable.addperson,
            "Copy to SIM",
            WHITE,
            () -> {
              add(e.number);
              draftName = person.name;
              copyingToSim = true;
              render();
            });
      if (!CallerScreening.key(e.number).isEmpty())
        item(
            l,
            R.drawable.info,
            CallerScreening.marked(this, e.number) ? "Remove spam label" : "Mark as spam",
            WHITE,
            () -> changeSpam(e));
      item(l, R.drawable.block, "Block or unblock number", RED, () -> block(e));
    }
    ArrayList<Entry> all = new ArrayList<>();
    for (Entry f : history) if (f.same(e) || (e.id != 0 && e.id == f.id)) all.add(f);
    sub(l, all.isEmpty() ? "No recent calls" : "Call history");
    if (!all.isEmpty()) item(l, R.drawable.trash, "Delete history", RED, () -> delete(all));
    for (Entry f : all) {
      LinearLayout row = put(l, box(false), F, 65);
      put(row, icon(f.arrow(), f.missed() ? RED : WHITE, 10), 42, 42);
      LinearLayout col = put(row, box(true), 0, F, 1);
      put(col, line(f.kind(), 16, f.missed() ? RED : WHITE), F, 25);
      put(col, line(f.group() + "  ·  " + f.time(this), 13, GRAY), F, 22);
      if (f.duration > 0) put(row, line(f.length(), 14, GRAY), W, F);
      tap(row, () -> actions(f));
    }
  }

  String clean(String n) {
    return n == null ? "" : n.replaceAll("[^0-9+*#,;]", "");
  }

  void dial() {
    LinearLayout h = bar("", this::onBackPressed);
    action(h, R.drawable.addperson, "Save number", WHITE, () -> add(number));
    action(
        h,
        R.drawable.copy,
        "Paste number",
        WHITE,
        () -> {
          ClipData d = getSystemService(ClipboardManager.class).getPrimaryClip();
          if (d != null && d.getItemCount() > 0) {
            number = clean(String.valueOf(d.getItemAt(0).getText()));
            updateDigits();
          }
        });
    suggestions = put(root, box(true), F, 0, 1.4f);
    suggestions.setGravity(Gravity.BOTTOM);
    inset(suggestions, 24, 0);
    LinearLayout field = put(root, box(false), F, 82);
    inset(field, 12, 0);
    put(field, new Space(this), 40, 1);
    digits = put(field, center("", 28, WHITE), 0, F, 1);
    digits.setAutoSizeTextTypeUniformWithConfiguration(
        15, 31, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    digits.setEllipsize(TextUtils.TruncateAt.START);
    ImageView del =
        action(
            field,
            R.drawable.erase,
            "Backspace",
            WHITE,
            () -> {
              if (!number.isEmpty()) {
                number = number.substring(0, number.length() - 1);
                updateDigits();
              }
            });
    del.setOnLongClickListener(
        v -> {
          number = "";
          updateDigits();
          return true;
        });
    LinearLayout pad = put(root, box(true), F, 0, 4);
    inset(pad, 22, 0);
    keypad(pad, false);
    LinearLayout foot = put(root, box(false), F, 114);
    foot.setGravity(Gravity.CENTER);
    circle(
        foot,
        R.drawable.phone,
        "Call",
        GREEN,
        () -> {
          if (!number.isEmpty()) call(number);
          else if (!history.isEmpty()) {
            number = history.get(0).number;
            updateDigits();
          }
        });
    updateDigits();
  }

  void digit(char c) {
    if (number.length() < 150 && (c != '+' || number.isEmpty())) {
      number += c;
      updateDigits();
    }
  }

  void updateDigits() {
    String country = Locale.getDefault().getCountry();
    try {
      String s = getSystemService(TelephonyManager.class).getNetworkCountryIso();
      if (!s.isEmpty()) country = s.toUpperCase(Locale.ROOT);
    } catch (Exception ignored) {
    }
    String pretty =
        number.matches("[+]?[0-9]+") ? PhoneNumberUtils.formatNumber(number, country) : null;
    digits.setText(pretty == null ? number : pretty);
    suggestions.removeAllViews();
    if (number.isEmpty()) return;
    int n = 0;
    for (Entry e : people)
      if (e.matches(number, opt("t9"))) {
        TextView t = put(suggestions, center(e.name + "   ·   " + e.number, 15, GRAY), F, 43);
        tap(
            t,
            () -> {
              number = clean(e.number);
              updateDigits();
            });
        if (++n >= 2) break;
      }
  }

  void call(String raw) {
    String n = clean(raw);
    if (n.isEmpty()) {
      toast("No callable number");
      return;
    }
    with(
        CALL_PHONE,
        () -> {
          try {
            Bundle b = new Bundle();
            if (allowed(READ_PHONE_STATE)) {
              String id = prefs.getString("account", "");
              for (PhoneAccountHandle h : telecom.getCallCapablePhoneAccounts())
                if (h.getId().equals(id))
                  b.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
            }
            telecom.placeCall(Uri.fromParts("tel", n, null), b);
          } catch (Exception e) {
            toast("Call unavailable. Check phone permissions and SIM.");
          }
        });
  }

  void toggle(LinearLayout l, String key, String title) {
    LinearLayout r = put(l, box(false), F, 57);
    inset(r, 7, 0);
    put(r, txt(title, 16, WHITE), 0, F, 1);
    Switch s = put(r, new Switch(this), W, W);
    s.setChecked(opt(key));
    s.setContentDescription(title);
    s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
    tap(r, () -> s.toggle());
  }

  void accounts() {
    with(
        READ_PHONE_STATE,
        () -> {
          try {
            List<PhoneAccountHandle> h = telecom.getCallCapablePhoneAccounts();
            String[] labels = new String[h.size() + 1];
            labels[0] = "Use system preference";
            int pos = 0;
            for (int i = 0; i < h.size(); i++) {
              labels[i + 1] = String.valueOf(telecom.getPhoneAccount(h.get(i)).getLabel());
              if (h.get(i).getId().equals(prefs.getString("account", ""))) pos = i + 1;
            }
            new AlertDialog.Builder(this)
                .setTitle("Calling SIM")
                .setSingleChoiceItems(
                    labels,
                    pos,
                    (d, i) -> {
                      prefs.edit().putString("account", i == 0 ? "" : h.get(i - 1).getId()).apply();
                      d.dismiss();
                    })
                .show();
          } catch (Exception ex) {
            toast("SIM selection unavailable");
          }
        });
  }

  void fullScreen() {
    if (Build.VERSION.SDK_INT >= 34)
      launch(
          new Intent(
              Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
              Uri.parse("package:" + getPackageName())));
  }

  void about() {
    new AlertDialog.Builder(this)
        .setTitle("Phone   1.5")
        .setMessage(
            "A minimal phone app for Android.\n\n"
                + "Contacts and call history stay on this device unless you share or export them."
                + " No network permission, analytics or ads.\n\n"
                + "Calls use your phone service. Test incoming and outgoing calls before relying on"
                + " this build.")
        .setPositiveButton("Done", null)
        .show();
  }

  void duplicates() {
    HashMap<String, Integer> counts = new HashMap<>();
    for (Entry e : people) counts.put(e.key, counts.getOrDefault(e.key, 0) + 1);
    ArrayList<Entry> matches = new ArrayList<>();
    ArrayList<String> labels = new ArrayList<>();
    for (Entry e : people)
      if (!e.key.isEmpty() && counts.get(e.key) > 1) {
        matches.add(e);
        labels.add(e.name + "\n" + e.number);
      }
    if (matches.isEmpty()) {
      toast("No repeated numbers found");
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("Repeated numbers")
        .setItems(labels.toArray(new String[0]), (d, i) -> info(matches.get(i)))
        .setNegativeButton("Close", null)
        .show();
  }

  void changeSpam(Entry e) {
    boolean mark = !CallerScreening.marked(this, e.number);
    confirm(
        mark ? "Mark as spam?" : "Remove spam label?",
        e.number + (mark ? "\nThis label stays on your phone." : ""),
        mark ? "Mark" : "Remove",
        () -> {
          CallerScreening.mark(this, e.number, mark);
          toast(mark ? "Marked as spam" : "Spam label removed");
          render();
        });
  }

  void screeningRole() {
    if (Build.VERSION.SDK_INT < 29) return;
    try {
      RoleManager roles = getSystemService(RoleManager.class);
      if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
        toast("Caller ID selection is unavailable on this device.");
        return;
      }
      if (roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
        launch(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        return;
      }
      startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 25);
    } catch (RuntimeException e) {
      launch(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }
  }

  void spamSettings() {
    bar("Caller ID and spam", this::onBackPressed);
    LinearLayout l = scroll();
    boolean active = false;
    if (Build.VERSION.SDK_INT >= 29)
      try {
        active = getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
      } catch (RuntimeException ignored) {
      }
    sub(l, active ? "Phone is your caller ID app." : "Choose Phone for caller ID and spam checks.");
    pill(l, active ? "Manage default apps" : "Set as caller ID app", GREEN, this::screeningRole);
    gap(l, 16);
    toggle(l, "quietSpam", "Silence marked numbers");
    sub(
        l,
        "Only numbers you mark as spam can be silenced. Carrier verification warnings do not"
            + " silence calls.");
    sub(l, "Marked as spam");
    Set<String> numbers = CallerScreening.list(this);
    if (numbers.isEmpty()) sub(l, "Open a caller’s details and tap Mark as spam.");
    for (String n : numbers)
      item(l, R.drawable.close, n, WHITE, () -> changeSpam(new Entry("", n)));
  }

  void settings() {
    bar("Settings", this::onBackPressed);
    LinearLayout l = scroll();
    sub(l, "Phone setup");
    item(
        l,
        R.drawable.phone,
        primary() ? "Default phone · Phone" : "Make default phone app",
        WHITE,
        this::role);
    if (Build.VERSION.SDK_INT >= 29)
      item(l, R.drawable.info, "Caller ID and spam", WHITE, () -> go("spam"));
    item(l, R.drawable.person, "App permissions", WHITE, this::request);
    if (Build.VERSION.SDK_INT >= 34)
      item(l, R.drawable.pad, "Full-screen call access", WHITE, this::fullScreen);
    item(
        l,
        R.drawable.settings,
        "Call notifications",
        WHITE,
        () ->
            launch(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
    item(
        l,
        R.drawable.phone,
        "Ongoing call notifications",
        WHITE,
        () -> {
          NotificationManager manager = getSystemService(NotificationManager.class);
          NotificationChannel channel = PhoneService.ongoingChannel(manager);
          Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
          if (manager.areNotificationsEnabled()) {
            intent
                .setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, channel.getId());
          }
          launch(intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        });
    item(l, R.drawable.phone, "Calling SIM", WHITE, this::accounts);
    item(l, R.drawable.block, "Blocked numbers", WHITE, this::blocked);
    sub(l, "Dialpad and calls");
    toggle(l, "haptic", "Haptic feedback");
    toggle(l, "sound", "Keypad tones");
    toggle(l, "t9", "T9 name search");
    toggle(l, "sim", "Show SIM label");
    toggle(l, "prox", "Proximity sensor");
    toggle(l, "buzz", "Vibrate on connection");
    item(
        l,
        R.drawable.message,
        "Quick replies",
        WHITE,
        () -> {
          EditText t = new EditText(this);
          t.setText(prefs.getString("replies", PhoneService.REPLIES));
          t.setMinLines(3);
          new AlertDialog.Builder(this)
              .setTitle("One reply per line")
              .setView(t)
              .setPositiveButton(
                  "Save",
                  (d, i) -> {
                    String s = t.getText().toString().trim();
                    prefs
                        .edit()
                        .putString("replies", s.isEmpty() ? PhoneService.REPLIES : s)
                        .apply();
                  })
              .setNegativeButton("Cancel", null)
              .show();
        });
    sub(l, "Contacts and history");
    if (allowed(READ_CONTACTS))
      item(l, R.drawable.person, "Review duplicate numbers", WHITE, this::duplicates);
    item(
        l,
        R.drawable.addperson,
        "Import .vcf via Contacts",
        WHITE,
        () -> {
          try {
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                22);
          } catch (Exception e) {
            toast("File picker unavailable");
          }
        });
    item(
        l,
        R.drawable.share,
        "Export names and numbers",
        WHITE,
        () ->
            with(
                READ_CONTACTS,
                () -> {
                  try {
                    startActivityForResult(
                        new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .setType("text/x-vcard")
                            .putExtra(Intent.EXTRA_TITLE, "Phone.vcf"),
                        21);
                  } catch (Exception e) {
                    toast("File picker unavailable");
                  }
                }));
    if (!history.isEmpty())
      item(l, R.drawable.trash, "Clear call history", RED, () -> delete(history));
    item(l, R.drawable.info, "About Phone", WHITE, this::about);
  }

  void export(Uri to) {
    IO.execute(
        () -> {
          try (Writer w =
              new OutputStreamWriter(getContentResolver().openOutputStream(to), "UTF-8")) {
            for (Entry e : Entry.contacts(this)) {
              String name =
                  e.name
                      .replace("\\", "\\\\")
                      .replace(";", "\\;")
                      .replace(",", "\\,")
                      .replace("\r", "")
                      .replace("\n", "\\n");
              w.write(
                  "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:"
                      + name
                      + "\r\nN:"
                      + name
                      + ";;;;\r\nTEL:"
                      + clean(e.number)
                      + "\r\nEND:VCARD\r\n");
            }
          } catch (Exception ex) {
            runOnUiThread(() -> toast("Export failed"));
            return;
          }
          runOnUiThread(() -> toast("Export complete"));
        });
  }
}
