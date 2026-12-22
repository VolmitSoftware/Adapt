package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** A field port for tests that keeps every field opened and whether it was closed. */
final class RecordingFields implements FieldPort, AutoCloseable {
  /** One opened field. */
  static final class Opened implements Field {
    final Loc center;
    final FieldSpec spec;
    boolean closed;

    private Opened(Loc center, FieldSpec spec) {
      this.center = center;
      this.spec = spec;
    }

    @Override
    public Loc center() {
      return center;
    }

    @Override
    public double radius() {
      return spec.radius();
    }

    @Override
    public boolean active() {
      return !closed;
    }

    @Override
    public Collection<EntityRef> inside() {
      return List.of();
    }

    @Override
    public void resize(double radius) {
    }

    @Override
    public void update(FxArgs args) {
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  final List<Opened> opened = new ArrayList<>();

  RecordingFields() {
    AdaptPorts.install(FieldPort.class, this);
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Optional<Field> open(Loc center, FieldSpec spec) {
    Opened field = new Opened(center, spec);
    opened.add(field);
    return Optional.of(field);
  }

  List<Opened> live() {
    return opened.stream().filter((Opened field) -> !field.closed).toList();
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(FieldPort.class);
  }
}
