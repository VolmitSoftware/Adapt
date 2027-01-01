package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Nether, third ability: Nether ground cushions falls and magma no longer burns through boots as quickly.
 */
public final class AshenLanding extends PairAbility<AshenLanding.Config> {
  public AshenLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.damage() > 0D && (e.cause() == DamageCause.FALL || e.cause() == DamageCause.HOT_FLOOR)
        && e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && ashGround(player) != null) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double left = e.damage() * (1D - byLevel(getConfig().cutByLevel, use.level()));
    double prevented = e.damage() - left;
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    Id ground = ashGround(use.player());
    if (ground != null) {
      ExcavationSoftFall.cushion(this, use.player().location(), ground, left <= 0.01D, prevented,
          Digging.is(ground, "magma_block") ? "magma_lick" : "ashen_cushion", use.player());
    }
    return Outcome.INSTANT;
  }

  private static @Nullable Id ashGround(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    if (ash(feet.type())) {
      return feet.type();
    }
    Id below = feet.relative(BlockFace.DOWN).type();
    return ash(below) ? below : null;
  }

  private static boolean ash(Id type) {
    return Digging.is(type, "soul_sand", "soul_soil", "magma_block", "netherrack", "basalt", "blackstone",
        "smooth_basalt", "crimson_nylium", "warped_nylium", "nether_bricks", "red_nether_bricks");
  }

  @ConfigDescription("Nether terrain cushions your falls and reduces damage from walking on magma. At rank III both hits are harmless.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of fall and hot floor damage prevented on Nether ground at levels 1, 2 and 3.", impact = "Higher values soften Nether landings more.")
    double[] cutByLevel = {0.5D, 0.75D, 1D};
  }
}
