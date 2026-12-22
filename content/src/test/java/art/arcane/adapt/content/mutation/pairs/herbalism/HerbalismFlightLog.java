package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A mod client's flight port that records every flight it is asked to draw. */
public final class HerbalismFlightLog implements AutoCloseable {
  public record Flight(ItemRef item, Loc from, @Nullable Loc to, @Nullable EntityRef target, FlyInSpec spec, long tick) {
  }

  private final List<Flight> flights = new ArrayList<>();
  private long tick;

  public HerbalismFlightLog() {
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean fly(ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
        record(new Flight(item.copy(), from, null, to, spec, tick));
        return true;
      }

      @Override
      public boolean fly(ItemRef item, Loc from, Loc to, FlyInSpec spec) {
        record(new Flight(item.copy(), from, to, null, spec, tick));
        return true;
      }
    });
  }

  private synchronized void record(Flight flight) {
    flights.add(flight);
  }

  /** Stamps flights recorded from now on with {@code now}. */
  public synchronized void at(long now) {
    tick = now;
  }

  public synchronized List<Flight> all() {
    return List.copyOf(flights);
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(FlyInPort.class);
  }
}
