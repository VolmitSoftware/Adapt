package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/** A bolt port that reports bolts as available and counts every request to swap a projectile for a stand-in. */
public final class StandInBolts implements BoltPort, AutoCloseable {
  private final AtomicInteger requests = new AtomicInteger();

  private StandInBolts() {
  }

  public static StandInBolts install() {
    StandInBolts port = new StandInBolts();
    AdaptPorts.install(BoltPort.class, port);
    return port;
  }

  public int requests() {
    return requests.get();
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
    requests.incrementAndGet();
    return Optional.empty();
  }

  @Override
  public Optional<Bolt> fire(EntityRef shooter, Loc from, Vec3 velocity, BoltSpec spec) {
    requests.incrementAndGet();
    return Optional.empty();
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(BoltPort.class);
  }
}
