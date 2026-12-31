package in.rkm.obsidian;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CallLog.Calls;
import android.provider.ContactsContract.*;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.SimPhonebookContract.ElementaryFiles;
import android.provider.SimPhonebookContract.SimRecords;
import android.telephony.PhoneNumberUtils;
import java.time.*;
import java.time.format.*;
import java.util.*;

final class Entry {
  String name = "", number = "", key = "", t9 = "", lookup = "", source = "";
  int type;
  long date, duration, id, contact;

  Entry(String name, String n) {
    this.number = n == null ? "" : n;
    this.name =
        (name == null || name.isEmpty()) ? (number.isEmpty() ? "Private number" : number) : name;
    key = PhoneNumberUtils.normalizeNumber(number);
    t9 = PhoneNumberUtils.convertKeypadLettersToDigits(this.name).replaceAll("[^0-9]", "");
  }

  boolean matches(String q, boolean smart) {
    if (q.isEmpty()) return true;
    String k = q.replaceAll("[^0-9]", "");
    return name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))
        || number.contains(q)
        || (!k.isEmpty() && (key.contains(k) || (smart && t9.startsWith(k))));
  }

  boolean same(Entry e) {
    return !key.isEmpty() && (key.equals(e.key) || PhoneNumberUtils.compare(number, e.number));
  }

  boolean missed() {
    return type == Calls.MISSED_TYPE || type == Calls.BLOCKED_TYPE;
  }

  String kind() {
    switch (type) {
      case Calls.MISSED_TYPE:
        return "Missed";
      case Calls.OUTGOING_TYPE:
        return "Outgoing";
      case Calls.REJECTED_TYPE:
        return "Declined";
      case Calls.BLOCKED_TYPE:
        return "Blocked";
      case Calls.VOICEMAIL_TYPE:
        return "Voicemail";
      default:
        return "Incoming";
    }
  }

  int arrow() {
    return missed()
        ? R.drawable.missed
        : type == Calls.OUTGOING_TYPE ? R.drawable.outgoing : R.drawable.incoming;
  }

  String group() {
    if (type == 0)
      return name.isEmpty() ? "#" : name.substring(0, 1).toUpperCase(Locale.getDefault());
    LocalDate d = Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()).toLocalDate(),
        today = LocalDate.now();
    if (d.equals(today)) return "Today";
    if (d.equals(today.minusDays(1))) return "Yesterday";
    return d.format(DateTimeFormatter.ofPattern("d MMM yyyy"));
  }

  String time(Context c) {
    return android.text.format.DateFormat.getTimeFormat(c).format(new Date(date));
  }

  String length() {
    return android.text.format.DateUtils.formatElapsedTime(duration);
  }

  Uri uri() {
    return contact == 0 ? null : Contacts.getLookupUri(contact, lookup);
  }

  static String find(Context c, String n) {
    if (n == null || n.isEmpty()) return null;
    try (Cursor a =
        c.getContentResolver()
            .query(
                Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)),
                new String[] {PhoneLookup.DISPLAY_NAME},
                null,
                null,
                null)) {
      if (a != null && a.moveToFirst()) return a.getString(0);
    } catch (Exception ignored) {
    }
    Entry needle = new Entry("", n);
    for (Entry e : simContacts(c)) if (e.same(needle)) return e.name;
    return null;
  }

  static ArrayList<Entry> simContacts(Context c) {
    ArrayList<Entry> result = new ArrayList<>();
    if (Build.VERSION.SDK_INT < 31) return result;
    try (Cursor files =
        c.getContentResolver()
            .query(
                ElementaryFiles.CONTENT_URI,
                new String[] {
                  ElementaryFiles.SUBSCRIPTION_ID,
                  ElementaryFiles.SLOT_INDEX,
                  ElementaryFiles.EF_TYPE
                },
                null,
                null,
                null)) {
      while (files != null && files.moveToNext()) {
        if (files.getInt(2) != ElementaryFiles.EF_ADN) continue;
        try (Cursor sim =
            c.getContentResolver()
                .query(
                    SimRecords.getContentUri(files.getInt(0), ElementaryFiles.EF_ADN),
                    new String[] {SimRecords.NAME, SimRecords.PHONE_NUMBER},
                    null,
                    null,
                    null)) {
          while (sim != null && sim.moveToNext()) {
            Entry e = new Entry(sim.getString(0), sim.getString(1));
            if (e.key.isEmpty()) continue;
            e.source = "SIM " + (files.getInt(1) + 1);
            result.add(e);
          }
        } catch (RuntimeException ignored) {
          /* SIM removed or not exposed by device */
        }
      }
    } catch (RuntimeException ignored) {
      /* SIM provider unavailable */
    }
    return result;
  }

  static void mergeSimContacts(ArrayList<Entry> list, List<Entry> sims) {
    HashSet<String> numbers = new HashSet<>();
    for (Entry e : list) numbers.add(e.key);
    for (Entry e : sims) if (!e.key.isEmpty() && numbers.add(e.key)) list.add(e);
    java.text.Collator collator = java.text.Collator.getInstance();
    list.sort((a, b) -> collator.compare(a.name, b.name));
  }

  static ArrayList<Entry> contacts(Context c) {
    ArrayList<Entry> list = new ArrayList<>();
    HashSet<String> seen = new HashSet<>();
    try (Cursor a =
        c.getContentResolver()
            .query(
                Phone.CONTENT_URI,
                new String[] {Phone.DISPLAY_NAME, Phone.NUMBER, Phone.CONTACT_ID, Phone.LOOKUP_KEY},
                null,
                null,
                Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
      while (a != null && a.moveToNext()) {
        Entry e = new Entry(a.getString(0), a.getString(1));
        e.contact = a.getLong(2);
        e.lookup = a.getString(3);
        if (!e.number.isEmpty() && seen.add(e.contact + ":" + e.key)) list.add(e);
      }
    }
    mergeSimContacts(list, simContacts(c));
    return list;
  }

  static ArrayList<Entry> history(Context c, List<Entry> people) {
    HashMap<String, String> names = new HashMap<>();
    for (Entry e : people) names.put(e.key, e.name);
    ArrayList<Entry> list = new ArrayList<>();
    try (Cursor a =
        c.getContentResolver()
            .query(
                Calls.CONTENT_URI,
                new String[] {
                  Calls.CACHED_NAME,
                  Calls.NUMBER,
                  Calls.TYPE,
                  Calls.DATE,
                  Calls.DURATION,
                  Calls._ID,
                  Calls.NUMBER_PRESENTATION
                },
                null,
                null,
                Calls.DEFAULT_SORT_ORDER)) {
      while (a != null && a.moveToNext()) {
        Entry e =
            a.getInt(6) == Calls.PRESENTATION_ALLOWED
                ? new Entry(a.getString(0), a.getString(1))
                : new Entry("Private number", "");
        if (names.containsKey(e.key)) e.name = names.get(e.key);
        e.type = a.getInt(2);
        e.date = a.getLong(3);
        e.duration = a.getLong(4);
        e.id = a.getLong(5);
        list.add(e);
      }
    }
    return list;
  }
}
