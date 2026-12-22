package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A use time port that records the items it was asked to speed up, leaves every use factor at 1, records remaining-use
 * writes per player and keeps use_effects stamps per item instance.
 */
public final class FakeUseTimes implements UseTimePort, AutoCloseable {
  private final List<Id> scaled = new ArrayList<>();
  private final Map<UUID, Integer> remaining = new ConcurrentHashMap<>();
  private final Map<ItemRef, Stamp> stamps = new IdentityHashMap<>();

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
  public boolean setUseRemaining(PlayerRef player, int ticks) {
    if (player == null || player.activeItem().isEmpty()) {
      return false;
    }
    remaining.put(player.uuid(), Math.max(0, ticks));
    return true;
  }

  /** The last remaining-use ticks set for the player, or -1. */
  public int useRemaining(PlayerRef player) {
    return remaining.getOrDefault(player.uuid(), -1);
  }

  @Override
  public boolean stampUseEffects(ItemRef item, double speedMultiplier, boolean canSprint) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    stamps.put(item, new Stamp(speedMultiplier, canSprint));
    return true;
  }

  @Override
  public void clearUseEffects(ItemRef item) {
    stamps.remove(item);
  }

  /** The stamp on this item instance, or null. */
  public Stamp stamp(ItemRef item) {
    return stamps.get(item);
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(UseTimePort.class);
  }

  public record Stamp(double speedMultiplier, boolean canSprint) {
  }
}
