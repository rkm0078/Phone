package in.rkm.obsidian;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.SimPhonebookContract.ElementaryFiles;
import android.provider.SimPhonebookContract.SimRecords;
import java.util.*;

/** An ADN phonebook on one subscription. Slot numbers are for display only. */
final class SimBook {
  final int sub, slot, maxName, maxPhone, capacity, used;

  SimBook(int sub, int slot, int maxName, int maxPhone, int capacity, int used) {
    this.sub = sub;
    this.slot = slot;
    this.maxName = maxName;
    this.maxPhone = maxPhone;
    this.capacity = capacity;
    this.used = used;
  }

  String label() {
    return "SIM " + (slot + 1);
  }

  boolean full() {
    return capacity > 0 && used >= capacity;
  }

  boolean matches(SimBook other) {
    return other != null && sub == other.sub && slot == other.slot;
  }

  static List<SimBook> available(ContentResolver resolver) {
    ArrayList<SimBook> list = new ArrayList<>();
    if (Build.VERSION.SDK_INT < 31) return list;
    try (Cursor rows =
        resolver.query(
            ElementaryFiles.CONTENT_URI,
            new String[] {
              ElementaryFiles.SUBSCRIPTION_ID,
              ElementaryFiles.SLOT_INDEX,
              ElementaryFiles.EF_TYPE,
              ElementaryFiles.NAME_MAX_LENGTH,
              ElementaryFiles.PHONE_NUMBER_MAX_LENGTH,
              ElementaryFiles.MAX_RECORDS,
              ElementaryFiles.RECORD_COUNT
            },
            null,
            null,
            null)) {
      while (rows != null && rows.moveToNext()) {
        if (rows.getInt(2) != ElementaryFiles.EF_ADN || rows.getInt(0) < 0 || rows.getInt(1) < 0)
          continue;
        list.add(
            new SimBook(
                rows.getInt(0),
                rows.getInt(1),
                rows.getInt(3),
                rows.getInt(4),
                rows.getInt(5),
                rows.getInt(6)));
      }
    } catch (RuntimeException unavailable) {
      list.clear();
    }
    list.sort(Comparator.comparingInt(s -> s.slot));
    return list;
  }

  static class Problem extends Exception {
    Problem(String message) {
      super(message);
    }
  }

  ContentValues values(String name, String number, int encodedBytes) throws Problem {
    if (full()) throw new Problem(label() + " is full. Choose another location.");
    String digits = number.replaceAll("[ ().-]", "");
    if (!digits.matches("[+]?[0-9]+")) throw new Problem("Check the phone number.");
    if (maxPhone > 0 && digits.length() > maxPhone)
      throw new Problem(label() + " allows up to " + maxPhone + " phone characters.");
    if (!name.isEmpty() && (encodedBytes < 0 || (maxName > 0 && encodedBytes > maxName)))
      throw new Problem("Use a shorter or simpler name for " + label() + ".");
    ContentValues v = new ContentValues();
    v.put(SimRecords.PHONE_NUMBER, digits);
    if (!name.isEmpty()) v.put(SimRecords.NAME, name);
    return v;
  }

  void insert(ContentResolver resolver, String name, String number) throws Problem {
    // Re-resolve the subscription just before writing in case a SIM was replaced.
    SimBook current = null;
    for (SimBook s : available(resolver))
      if (matches(s)) {
        current = s;
        break;
      }
    if (current == null)
      throw new Problem(label() + " is unavailable. Select the destination again.");
    try {
      int bytes = name.isEmpty() ? 0 : SimRecords.getEncodedNameLength(resolver, name);
      ContentValues v = current.values(name, number, bytes);
      Uri target = SimRecords.getContentUri(sub, ElementaryFiles.EF_ADN);
      Uri row = resolver.insert(target, v);
      if (row == null)
        throw new Problem("Could not confirm the save. Check " + label() + " before retrying.");
    } catch (SecurityException ex) {
      throw new Problem("SIM access denied. Check Contacts permission.");
    } catch (IllegalArgumentException ex) {
      throw new Problem("The SIM rejected this name or phone number.");
    } catch (RuntimeException ex) {
      throw new Problem("Could not write to " + label() + ". Check its storage and permissions.");
    }
  }
}
