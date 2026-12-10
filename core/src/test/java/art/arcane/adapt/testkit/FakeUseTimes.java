package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** A use time port that records the items it was asked to speed up and leaves every use factor at 1. */
public final class FakeUseTimes implements UseTimePort, AutoCloseable {
  private final List<Id> scaled = new ArrayList<>();

  private FakeUseTimes() {
  }

  public static FakeUseTimes install() {
    FakeUseTimes port = new FakeUseTimes();
    AdaptPorts.install(UseTimePort.class, port);
    return port;
  }

  /** The items sped up so far, in order. */
  public List<Id> scaled() {
    return List.copyOf(scaled);
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean scale(PlayerRef player, Id item, double factor, int ticks) {
    scaled.add(item);
    return true;
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(UseTimePort.class);
  }
}
