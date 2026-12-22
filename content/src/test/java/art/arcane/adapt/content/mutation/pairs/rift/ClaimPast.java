package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** A claim plugin that refuses the named checks at every spot past {@code x}; close it to lift the claim. */
final class ClaimPast implements Protector, AutoCloseable {
  private final double x;
  private final Set<ProtectionCheck> refused;

  private ClaimPast(double x, Set<ProtectionCheck> refused) {
    this.x = x;
    this.refused = refused;
  }

  static ClaimPast open(double x, ProtectionCheck... refused) {
    ClaimPast claim = new ClaimPast(x, Set.of(refused));
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Override
  public void close() {
    AdaptApi.protection().unregister(this);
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
  public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                        @Nullable Id adaptation) {
    return !refused.contains(check) || location == null || location.x() <= x;
  }
}
