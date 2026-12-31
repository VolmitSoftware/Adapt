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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Rift leading Excavation, third ability: pearl jumps soften on rock and give a digging burst on soil. */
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

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !ENDER_PEARL.equals(e.damageType()) || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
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
    PlayerRef player = use.player();
    BlockRef ground = landingBlock(player);
    boolean soft = ExcavationSoftFall.isSoftGround(ground.type());
    double reduction = byLevel(getConfig().reductionByLevel, use.level());
    double left = e.damage() * (1D - reduction * (soft ? 1D : getConfig().hardGroundShare));
    if (soft) {
      player.addEffect(EffectInstance.of(Id.minecraft("haste"), byLevel(getConfig().hasteTicksByLevel, use.level()), 1));
    }
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    Id fall = RiftPairs.blockSound(ground.state().breakSound(), "fall");
    FxCue landing = new FxCue(CUE, FxArgs.builder().id("block", ground.type()).id("fall", fall).build());
    cue(player.location(), landing, FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.blockCrack(ground.state()), 8, 0D, 0.05D, 0D, 0.35D, 0.05D)
        .sound(fall, 0.7F, 0.9F));
    return Outcome.INSTANT;
  }

  /** The block the player landed on, the one the feet stand in (snow layer, mud, soul sand), else the one below. */
  private static BlockRef landingBlock(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return ExcavationSoftFall.isSoftGround(feet.type()) ? feet : feet.relative(BlockFace.DOWN);
  }

  @ConfigDescription("Take less damage from every pearl jump. Soft ground doubles the protection and gives you Haste II to dig in.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fraction of the normal protection applied to hard ground.", impact = "Higher values make jumps onto rock safer.")
    double hardGroundShare = 0.5D;
    @ConfigDoc(value = "Duration of Haste II after a soft landing in ticks.", impact = "Higher values allow more digging after a pearl jump.")
    int[] hasteTicksByLevel = {120, 200, 300};
    @ConfigDoc(value = "Share of ender pearl damage taken away at levels 1, 2 and 3.", impact = "Higher values make soft landings safer; 1 removes the damage.")
    double[] reductionByLevel = {0.5D, 0.75D, 1D};
  }
}
