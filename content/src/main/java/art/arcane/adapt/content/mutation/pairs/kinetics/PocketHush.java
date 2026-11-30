package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Stealth, third ability: in Pocket form, mobs notice you from a shorter distance. */
public final class PocketHush extends PairAbility<PocketHush.Config> {
  private static final double DEFAULT_FOLLOW = 16D;

  public PocketHush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_sensor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shorterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef mob)
        || mob.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !KineticsKit.pocket(p)
        || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY) {
      return;
    }
    double follow = mob.hasAttribute(Attributes.FOLLOW_RANGE) ? mob.attributeValue(Attributes.FOLLOW_RANGE) : DEFAULT_FOLLOW;
    double reach = follow * (1D - byLevel(getConfig().shorterByLevel, getActiveLevel(p)));
    if (mob.location().sameWorld(p.location()) && mob.location().distance(p.location()) > reach) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("In Mass Shift's Pocket form, mobs notice you from a shorter distance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much shorter mobs notice you from at levels 1, 2 and 3, as a share of their follow range.", impact = "Higher values let a small player slip closer.")
    double[] shorterByLevel = {0.3D, 0.45D, 0.6D};
  }
}
