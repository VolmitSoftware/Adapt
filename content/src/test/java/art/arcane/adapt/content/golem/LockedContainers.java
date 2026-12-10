package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** A claim that keeps every player out of its containers while it is registered, as after trust is revoked. */
public final class LockedContainers implements Protector, AutoCloseable {
  private LockedContainers() {
  }

  /** Registers a new claim; closing it unregisters it. */
  public static LockedContainers register() {
    LockedContainers claim = new LockedContainers();
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Override
  public String name() {
    return "claims";
  }

  @Override
  public boolean enabledByDefault() {
    return true;
  }

  @Override
  public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
    return check != ProtectionCheck.ACCESS_CHEST;
  }

  @Override
  public void close() {
    AdaptApi.protection().unregister(this);
  }
}
