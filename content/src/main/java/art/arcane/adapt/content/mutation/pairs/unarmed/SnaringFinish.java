package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

/** Unarmed leading Herbalism, third ability: a combo finisher on a mob standing on grass sprouts a cobweb at its feet. */
public final class SnaringFinish extends PairAbility<SnaringFinish.Config> {
  private static final Id GRASS = Id.minecraft("grass_block");
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final Id AIR = Id.minecraft("air");

  public SnaringFinish(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || getActiveLevel(player) <= 0) {
      return;
    }
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (combo != null && combo.finished(player, e)) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null) {
      return Outcome.MISSED;
    }
    BlockRef feet = victim.world().blockAt(victim.location());
    BlockRef ground = feet.relative(BlockFace.DOWN);
    PlayerRef player = use.player();
    if (!GRASS.equals(ground.type()) || !feet.isAir() || !canBlockPlace(player, feet.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, feet)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    boolean snare = UnarmedDeclarations.SNARE_WEB.place(feet, ticks);
    if (!snare) {
      feet.setType(COBWEB, false);
    }
    TemporaryBlocks.hold(feet);
    BlockStateRef grass = ground.state();
    Fx.cue(this, feet.center(), FxCue.of(UnarmedDeclarations.cue("snare_sprout")), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.particle(Particles.blockCrack(grass), 6, 0D, -0.4D, 0D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_GRASS_PLACE, 0.6F, 0.8F));
    AdaptApi.scheduler().runAt(feet.location(), () -> {
      TemporaryBlocks.release(feet);
      if (!snare && COBWEB.equals(feet.type())) {
        feet.setType(AIR, false);
      }
      Fx.cue(this, feet.center(), FxCue.of(UnarmedDeclarations.cue("snare_release")), FxPriority.COMBAT, FxKind.AESTHETIC,
          player, (FxEmitter fx) -> fx.sound(Sounds.BLOCK_GRASS_BREAK, 0.4F, 1.2F));
    }, ticks);
    return Outcome.lasting(victim, ticks);
  }

  @ConfigDescription("A combo finisher on a mob standing on grass sprouts a cobweb at its feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the cobweb holds at levels 1, 2 and 3.", impact = "Higher values keep the mob stuck longer.")
    int[] holdTicksByLevel = {20, 30, 40};

    public Config() {
      cooldownMillisByLevel = new long[]{7000L, 5500L, 4000L};
    }
  }
}
