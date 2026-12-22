package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Herbalism leading Stealth, first ability: when a mob targets you while you sneak, bees rise from the plants around
 * you and swarm it, blinding it so it loses you. Wild bees nearby answer first.
 */
public final class SwarmCover extends PairAbility<SwarmCover.Config> {
  private static final int SWARM_TICKS = 40;
  private static final Id BLINDNESS = Id.minecraft("blindness");

  public SwarmCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bee_nest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().blindMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob) || getActiveLevel(player) <= 0
        || HerbalismBeeShepherd.isBee(mob) || !player.isSneaking()) {
      return;
    }
    fire(player, mob, mob.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityTargetEvent e = context(EntityTargetEvent.class);
    LivingRef mob = use.target();
    if (e == null || mob == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef plant = HerbalismParts.plantNear(player.location(), getConfig().plantReach, player);
    if (plant == null) {
      return Outcome.MISSED;
    }
    List<MobRef> bees = SummonedBees.muster(player, plant, getConfig().beeReach,
        byLevel(getConfig().beesByLevel, use.level()), SWARM_TICKS + 20);
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    HerbalismBees.rise(this, player, plant, bees, true, SWARM_TICKS + 20);
    for (MobRef bee : bees) {
      BeeFlight.fly(bee, mob::location, 1.4D, 1D, SWARM_TICKS);
    }
    int ticks = (int) (byLevel(getConfig().blindMillisByLevel, use.level()) / 50L);
    mob.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
    e.setCancelled(true);
    if (mob instanceof MobRef hunter) {
      LoseTarget.drop(hunter);
    }
    cue(mob.location().add(0D, mob.height(), 0D), new FxCue(Id.adapt("herbalism/swarm_veil"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.SMOKE, 1, 0.12D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneaking, bees rise from the plants around you and blind a mob that targets you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bees sent at levels 1, 2 and 3.", impact = "Higher values send a thicker swarm.")
    int[] beesByLevel = {1, 2, 4};
    @ConfigDoc(value = "How long the mob stays blind at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it lost longer.")
    long[] blindMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "How far from you wild bees answer, in blocks.", impact = "Higher values call bees from farther away.")
    double beeReach = 10D;
    @ConfigDoc(value = "How far from your feet a plant can raise bees, in blocks.", impact = "Higher values find a plant in sparser ground.")
    double plantReach = 3D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 11_000L, 8000L};
    }
  }
}
