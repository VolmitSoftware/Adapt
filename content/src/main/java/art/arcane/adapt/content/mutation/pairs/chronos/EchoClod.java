package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Excavation, first ability: Temporal Echo replays Clod Hurler. A clod that hits a mob hits it again a
 * second later for part of its damage, if the mob still stands.
 */
public final class EchoClod extends EchoHit<EchoClod.Config> {
  public EchoClod(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  protected boolean echoes(ProjectileRef projectile) {
    return projectile.data().has(AxeThrow.FLUNG_KEY);
  }

  @Override
  protected Id ghostStyle() {
    return AdaptIds.EntityStyles.THROWN_ITEM;
  }

  @ConfigDescription("Temporal Echo replays your Clod Hurler clods a second later.")
  public static class Config extends EchoHit.Config {
  }
}
