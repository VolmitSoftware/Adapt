package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** An anchor port for tests that keeps every anchor placed, with its arguments as last updated and whether it was removed. */
final class RecordingAnchors implements AnchorPort, AutoCloseable {
  /** One placed anchor. */
  static final class Placed implements Anchor {
    final Loc location;
    final AnchorSpec spec;
    FxArgs args;
    int updates;
    boolean removed;

    private Placed(Loc location, AnchorSpec spec) {
      this.location = location;
      this.spec = spec;
      this.args = spec.cue().args();
    }

    @Override
    public Loc location() {
      return location;
    }

    @Override
    public boolean active() {
      return !removed;
    }

    @Override
    public String key() {
      return spec.key();
    }

    @Override
    public void update(FxArgs args) {
      this.args = args;
      updates++;
    }

    @Override
    public void remove() {
      removed = true;
    }
  }

  final List<Placed> placed = new ArrayList<>();

  RecordingAnchors() {
    AdaptPorts.install(AnchorPort.class, this);
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Optional<Anchor> place(Loc location, AnchorSpec spec) {
    Placed anchor = new Placed(location, spec);
    placed.add(anchor);
    return Optional.of(anchor);
  }

  List<Placed> live() {
    return placed.stream().filter((Placed anchor) -> !anchor.removed).toList();
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(AnchorPort.class);
  }
}
