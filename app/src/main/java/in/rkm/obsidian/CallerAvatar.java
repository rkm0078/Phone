package in.rkm.obsidian;

import android.graphics.*;
import android.graphics.drawable.Icon;

/** Caller artwork supplied to System UI. Never draw the app badge into this bitmap. */
final class CallerAvatar {
  private static final int SIZE = 144;
  private String lastInitial;
  private Icon lastIcon;

  static String initial(String label) {
    if (label != null) {
      for (int i = 0; i < label.length();) {
        int cp = label.codePointAt(i);
        if (Character.isLetter(cp)) {
          return new String(Character.toChars(Character.toUpperCase(cp)));
        }
        i += Character.charCount(cp);
      }
    }
    return "?";
  }

  static Bitmap draw(String initial) {
    Bitmap image = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(image);
    // System UI can display every pixel of the square bitmap. Leave its corners clear.
    image.eraseColor(Color.TRANSPARENT);
    Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    disc.setColor(Color.BLACK);
    float radius = SIZE / 2f;
    canvas.drawCircle(radius, radius, radius, disc);
    Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    ink.setColor(Color.WHITE);
    ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    ink.setTextSize(SIZE * .60f);
    Rect bounds = new Rect();
    ink.getTextBounds(initial, 0, initial.length(), bounds);
    float span = Math.max(bounds.width(), bounds.height());
    if (span > SIZE * .56f) {
      ink.setTextSize(ink.getTextSize() * SIZE * .56f / span);
      ink.getTextBounds(initial, 0, initial.length(), bounds);
    }
    canvas.drawText(initial, SIZE / 2f - bounds.exactCenterX(), SIZE / 2f - bounds.exactCenterY(), ink);
    return image;
  }

  Icon forLabel(String label) {
    String letter = initial(label);
    if (!letter.equals(lastInitial)) {
      lastIcon = Icon.createWithBitmap(draw(letter));
      lastInitial = letter;
    }
    return lastIcon;
  }
}
