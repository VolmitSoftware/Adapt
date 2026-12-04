package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.platform.entity.display.DisplayRef;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A skill's masterwork ceremony: its motifs, at most {@link Stage#MAX_PARTS} parts between them, and up to
 * {@link #MAX_ACCENTS} short particle or sound accents on the timeline.
 */
public record CeremonyScript(List<Motif> motifs, List<Accent> accents) {
  public static final int MAX_ACCENTS = 3;

  public CeremonyScript {
    motifs = List.copyOf(motifs);
    accents = List.copyOf(accents);
    int parts = 0;
    for (Motif motif : motifs) {
      parts += motif.parts();
    }
    if (motifs.isEmpty() || parts > Stage.MAX_PARTS) {
      throw new IllegalArgumentException("A ceremony needs 1 to " + Stage.MAX_PARTS + " parts, not " + parts);
    }
    if (accents.size() > MAX_ACCENTS) {
      throw new IllegalArgumentException("A ceremony takes at most " + MAX_ACCENTS + " accents");
    }
    for (Accent accent : accents) {
      if (accent.tick() < 0 || accent.tick() > Stage.LENGTH) {
        throw new IllegalArgumentException("Accent at tick " + accent.tick() + " is off the timeline");
      }
    }
  }

  public static CeremonyScript of(Motif... motifs) {
    return new CeremonyScript(List.of(motifs), List.of());
  }

  /** This script with an accent drawn at {@code tick}. */
  public CeremonyScript accent(int tick, Consumer<FxEmitter> draw) {
    List<Accent> more = new ArrayList<>(accents);
    more.add(new Accent(tick, draw));
    return new CeremonyScript(motifs, more);
  }

  public int parts() {
    int parts = 0;
    for (Motif motif : motifs) {
      parts += motif.parts();
    }
    return parts;
  }

  /** Spawns every part at its first pose, tracks each through the timeline and schedules the accents. */
  void play(Stage stage) {
    for (Motif motif : motifs) {
      for (int part = 0; part < motif.parts(); part++) {
        int index = part;
        DisplayRef shown = motif.item(part)
            ? stage.item(motif.look(part), motif.pose(part, 0))
            : stage.block(motif.look(part), motif.pose(part, 0));
        stage.track(shown, 0, Stage.LENGTH, motif.step(), (int tick) -> motif.pose(index, tick));
      }
    }
    for (Accent accent : accents) {
      stage.accent(accent.tick(), accent.draw());
    }
  }

  /** A short particle or sound accent at the ceremony's anchor. */
  public record Accent(int tick, Consumer<FxEmitter> draw) {
  }
}
