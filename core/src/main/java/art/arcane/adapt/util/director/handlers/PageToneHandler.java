package art.arcane.adapt.util.director.handlers;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.director.DirectorParameterHandler;
import art.arcane.volmlib.util.director.exceptions.DirectorParsingException;

import java.util.List;
import java.util.Locale;

/** A page tone by name, {@code light} or {@code dark}; {@code toggle} parses to null, for the other tone. */
public class PageToneHandler implements DirectorParameterHandler<PageTone> {
  public static final String TOGGLE = "toggle";

  @Override
  public KList<PageTone> getPossibilities() {
    return new KList<>(List.of(PageTone.values()));
  }

  @Override
  public String toString(PageTone tone) {
    return tone.name().toLowerCase(Locale.ROOT);
  }

  @Override
  public PageTone parse(String in, boolean force) throws DirectorParsingException {
    if (in == null || in.isBlank() || in.trim().equalsIgnoreCase(TOGGLE)) {
      return null;
    }
    return PageTone.parse(in).orElseThrow(() -> new DirectorParsingException("Invalid theme: " + in));
  }

  @Override
  public boolean supports(Class<?> type) {
    return type.equals(PageTone.class);
  }
}
