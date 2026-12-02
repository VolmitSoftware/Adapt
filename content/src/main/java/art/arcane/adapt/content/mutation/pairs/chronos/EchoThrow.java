package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Axes, second ability: Temporal Echo replays your axe throws. An after image of the axe strikes the
 * same mob a second later for part of the damage.
 */
public final class EchoThrow extends EchoHit<EchoThrow.Config> {
  public EchoThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_axe"));
  }

  @Override
  protected boolean echoes(ProjectileRef projectile) {
    return !projectile.data().has(AxeThrow.FLUNG_KEY);
  }

  @Override
  protected Id ghostStyle() {
    return AdaptIds.EntityStyles.THROWN_AXE;
  }

  @ConfigDescription("Temporal Echo replays your axe throws a second later.")
  public static class Config extends EchoHit.Config {
    public Config() {
      shareByLevel = new double[]{0.4D, 0.5D, 0.6D};
    }
  }
}
