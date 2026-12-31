package in.rkm.obsidian;

import android.content.*;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.*;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;
import java.util.ArrayList;

final class ContactWriter {
  static ArrayList<ContentProviderOperation> operations(
      String accountName,
      String accountType,
      String name,
      String phone,
      String email,
      String company) {
    ArrayList<ContentProviderOperation> ops = new ArrayList<>();
    ops.add(
        ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
            .withValue(RawContacts.ACCOUNT_NAME, accountName)
            .withValue(RawContacts.ACCOUNT_TYPE, accountType)
            .build());
    if (!name.isEmpty())
      ops.add(
          data(StructuredName.CONTENT_ITEM_TYPE)
              .withValue(StructuredName.DISPLAY_NAME, name)
              .build());
    ops.add(
        data(Phone.CONTENT_ITEM_TYPE)
            .withValue(Phone.NUMBER, phone)
            .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
            .build());
    if (!email.isEmpty())
      ops.add(
          data(Email.CONTENT_ITEM_TYPE)
              .withValue(Email.ADDRESS, email)
              .withValue(Email.TYPE, Email.TYPE_OTHER)
              .build());
    if (!company.isEmpty())
      ops.add(
          data(Organization.CONTENT_ITEM_TYPE).withValue(Organization.COMPANY, company).build());
    return ops;
  }

  static ContentProviderOperation.Builder data(String mime) {
    return ContentProviderOperation.newInsert(Data.CONTENT_URI)
        .withValueBackReference(Data.RAW_CONTACT_ID, 0)
        .withValue(Data.MIMETYPE, mime);
  }

  static void save(Context c, String name, String phone, String email, String company)
      throws Exception {
    String accountName = null, accountType = null;
    if (Build.VERSION.SDK_INT >= 30) {
      accountName = RawContacts.getLocalAccountName(c);
      accountType = RawContacts.getLocalAccountType(c);
    }
    c.getContentResolver()
        .applyBatch(
            ContactsContract.AUTHORITY,
            operations(accountName, accountType, name, phone, email, company));
  }
}
