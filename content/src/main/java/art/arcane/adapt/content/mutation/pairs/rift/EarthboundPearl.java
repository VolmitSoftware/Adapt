package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Rift leading Excavation, third ability: an ender pearl landing on soft ground hurts less. */
public final class EarthboundPearl extends PairAbility<EarthboundPearl.Config> {
  private static final Id CUE = Id.adapt("rift/earthbound_pearl");

  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public EarthboundPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !ENDER_PEARL.equals(e.damageType()) || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || !onSoftGround(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double left = e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level()));
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    PlayerRef player = use.player();
    BlockRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    FxCue landing = ground.type().isAir() ? FxCue.of(CUE)
        : new FxCue(CUE, FxArgs.builder().id("block", ground.type()).build());
    cue(player.location(), landing, FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CLOUD, 6, 0, 0.1D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private static boolean onSoftGround(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return ExcavationSoftFall.isSoftGround(feet.type())
        || ExcavationSoftFall.isSoftGround(feet.relative(BlockFace.DOWN).type());
  }

  @ConfigDescription("Ender pearl landings on soft ground hurt you less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of ender pearl damage taken away at levels 1, 2 and 3.", impact = "Higher values make soft landings safer; 1 removes the damage.")
    double[] reductionByLevel = {0.5D, 0.75D, 1D};
  }
}
