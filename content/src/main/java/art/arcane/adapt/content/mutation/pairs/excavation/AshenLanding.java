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
 * Excavation leading Nether, third ability: landings on soul sand, soul soil and magma are cut further, on top of
 * what Soft Fall already takes from soul ground.
 */
public final class AshenLanding extends PairAbility<AshenLanding.Config> {
  public AshenLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && onAsh(player)) {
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
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    Id ground = ashGround(use.player());
    if (ground != null) {
      ExcavationSoftFall.cushion(this, use.player().location(), ground, left <= 0.01D,
          Digging.is(ground, "magma_block") ? "magma_lick" : "ashen_cushion", use.player());
    }
    return Outcome.INSTANT;
  }

  private static boolean onAsh(PlayerRef player) {
    return ashGround(player) != null;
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
    return Digging.is(type, "soul_sand", "soul_soil", "magma_block");
  }

  @ConfigDescription("Landings on soul sand, soul soil and magma hurt less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall damage cut on those blocks at levels 1, 2 and 3.", impact = "Higher values soften Nether landings more.")
    double[] cutByLevel = {0.1D, 0.2D, 0.3D};
  }
}
