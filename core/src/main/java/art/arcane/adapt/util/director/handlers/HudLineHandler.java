package art.arcane.adapt.util.director.handlers;

import art.arcane.adapt.engine.preference.HudLines;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.director.DirectorParameterHandler;
import art.arcane.volmlib.util.director.exceptions.DirectorParsingException;

import java.util.List;

/** A HUD line by the name the {@code hud} command takes: {@code xp}, {@code level} or {@code widgets}. */
public class HudLineHandler implements DirectorParameterHandler<HudLines.Line> {
  @Override
  public KList<HudLines.Line> getPossibilities() {
    return new KList<>(List.of(HudLines.Line.values()));
  }

  @Override
  public String toString(HudLines.Line line) {
    return line.key();
  }

  @Override
  public HudLines.Line parse(String in, boolean force) throws DirectorParsingException {
    HudLines.Line line = HudLines.Line.of(in);
    if (line == null) {
      throw new DirectorParsingException("Invalid HUD line: " + in);
    }
    return line;
  }

  @Override
  public boolean supports(Class<?> type) {
    return type.equals(HudLines.Line.class);
  }
}
