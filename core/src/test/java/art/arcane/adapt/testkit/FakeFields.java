package art.arcane.adapt.testkit;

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

/**
 * A field port that keeps every field it opens. Like the modded one, a field never counts its host among the entities
 * inside it, and losing the host closes the field without a callback.
 */
public final class FakeFields implements FieldPort, AutoCloseable {
  private final List<Opened> opened = new ArrayList<>();

  private FakeFields() {
  }

  public static FakeFields install() {
    FakeFields port = new FakeFields();
    AdaptPorts.install(FieldPort.class, port);
    return port;
  }

  /** Every field opened or attached so far, closed ones included. */
  public List<Opened> opened() {
    return List.copyOf(opened);
  }

  /** The fields still open. */
  public List<Opened> active() {
    return opened.stream().filter(Opened::active).toList();
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Optional<Field> open(Loc center, FieldSpec spec) {
    Opened field = new Opened(center, spec, null);
    opened.add(field);
    return Optional.of(field);
  }

  @Override
  public Optional<Field> attach(EntityRef entity, FieldSpec spec) {
    Opened field = new Opened(entity.location(), spec, entity);
    opened.add(field);
    return Optional.of(field);
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(FieldPort.class);
  }

  public static final class Opened implements Field {
    private final Loc center;
    private final FieldSpec spec;
    private final EntityRef host;
    private double radius;
    private boolean active = true;

    private Opened(Loc center, FieldSpec spec, EntityRef host) {
      this.center = center;
      this.spec = spec;
      this.host = host;
      this.radius = spec.radius();
    }

    public FieldSpec spec() {
      return spec;
    }

    /** The entity the field follows, or null for a field opened at a spot. */
    public EntityRef host() {
      return host;
    }

    /** Closes the field as the port does when its host is removed: no callback reaches the owner. */
    public void loseHost() {
      active = false;
    }

    @Override
    public Loc center() {
      return center;
    }

    @Override
    public double radius() {
      return radius;
    }

    @Override
    public boolean active() {
      return active;
    }

    @Override
    public Collection<EntityRef> inside() {
      return List.of();
    }

    @Override
    public void resize(double radius) {
      this.radius = radius;
    }

    @Override
    public void update(FxArgs args) {
    }

    @Override
    public void close() {
      active = false;
    }
  }
}
