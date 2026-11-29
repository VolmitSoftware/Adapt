package art.arcane.adapt.pack.text;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.theme.ToneRule;

/**
 * The inks of pack text. Pages are composed in the light book's colours and the title turns them to the viewer's tone
 * as it is written; item names and lore are turned here, by {@link #tooltip}, since they reach the client as they are.
 */
public final class PackInk {
  /** The darkest paper a skill's colour is written on. */
  public static final int PAPER = SkillInk.PAPER;
  /** The ink of plain text on a pack page or tooltip frame. */
  public static final int TEXT = 0x2E2216;

  private PackInk() {
  }

  /** The sixteen chat colours, by their legacy code {@code 0} to {@code f}. */
  public static final int[] CHAT = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555,
      0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
  private static final String DIGITS = "0123456789abcdef";
  private static final char SECTION = '§';
  /** A hex colour code: the x and six digit pairs after its section sign. */
  private static final int HEX_CODE = 14;

  /**
   * {@code legacy} text with every chat colour code (the colours server text and markup carry, {@code §a}, {@code §7}
   * ...) written as the hex code of its ink, so it reads on parchment; hex colours, which only the pack's own design
   * palette writes, and format codes stay as they are.
   */
  public static String inked(String legacy) {
    if (legacy == null || legacy.indexOf(SECTION) < 0) {
      return legacy;
    }
    StringBuilder out = new StringBuilder(legacy.length() + 16);
    int index = 0;
    while (index < legacy.length()) {
      char c = legacy.charAt(index);
      if (c != SECTION || index + 1 >= legacy.length()) {
        out.append(c);
        index++;
        continue;
      }
      char code = Character.toLowerCase(legacy.charAt(index + 1));
      if (code == 'x') {
        int end = Math.min(legacy.length(), index + HEX_CODE);
        out.append(legacy, index, end);
        index = end;
        continue;
      }
      int chat = DIGITS.indexOf(code);
      if (chat < 0) {
        out.append(c).append(legacy.charAt(index + 1));
      } else {
        out.append(hex(SkillInk.of(CHAT[chat])));
      }
      index += 2;
    }
    return out.toString();
  }

  /**
   * A tooltip line for a parchment frame: {@link #inked} chat colours, the text ink from the first character unless the
   * line opens with a colour, and the text ink again after every reset, every colour in the current tone. The client
   * writes an uncoloured name in its rarity colour (white) and uncoloured lore in purple, both unreadable on parchment.
   */
  public static String tooltip(String legacy) {
    if (legacy == null || legacy.isEmpty()) {
      return legacy;
    }
    return toned(lightTooltip(legacy));
  }

  private static String lightTooltip(String legacy) {
    String ink = hex(TEXT);
    String inked = inked(legacy).replace(SECTION + "r", ink).replace(SECTION + "R", ink);
    int index = 0;
    while (index + 1 < inked.length() && inked.charAt(index) == SECTION && "klmnoKLMNO".indexOf(inked.charAt(index + 1)) >= 0) {
      index += 2;
    }
    boolean coloured = index + 1 < inked.length() && inked.charAt(index) == SECTION
        && (DIGITS.indexOf(Character.toLowerCase(inked.charAt(index + 1))) >= 0 || Character.toLowerCase(inked.charAt(index + 1)) == 'x');
    return coloured ? inked : ink + inked;
  }

  /** The legacy hex colour code of 0xRRGGBB {@code rgb}. */
  private static String hex(int rgb) {
    StringBuilder out = new StringBuilder(HEX_CODE).append(SECTION).append('x');
    for (char digit : String.format("%06x", rgb & 0xFFFFFF).toCharArray()) {
      out.append(SECTION).append(digit);
    }
    return out.toString();
  }

  /** {@code legacy} with every hex colour code in the current tone. */
  public static String toned(String legacy) {
    if (!PageTone.dark() || legacy == null || legacy.indexOf(SECTION) < 0) {
      return legacy;
    }
    StringBuilder out = new StringBuilder(legacy.length());
    int index = 0;
    while (index < legacy.length()) {
      if (legacy.charAt(index) == SECTION && index + HEX_CODE <= legacy.length() && Character.toLowerCase(legacy.charAt(index + 1)) == 'x') {
        StringBuilder digits = new StringBuilder(6);
        for (int at = index + 3; at < index + HEX_CODE; at += 2) {
          digits.append(legacy.charAt(at));
        }
        out.append(hex(ToneRule.dark(Integer.parseInt(digits.toString(), 16))));
        index += HEX_CODE;
      } else {
        out.append(legacy.charAt(index));
        index++;
      }
    }
    return out.toString();
  }

  /** The WCAG contrast ratio of two 0xRRGGBB colours. */
  public static double contrast(int first, int second) {
    return ToneRule.contrast(first, second);
  }
}
