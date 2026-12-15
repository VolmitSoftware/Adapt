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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Herbalism leading Stealth, first ability: while you hold a flower, the bees around you swarm a mob that targets you,
 * blinding it so it loses you.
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
    if (!(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob) || getActiveLevel(player) <= 0
        || HerbalismBeeShepherd.isBee(mob) || !HerbalismParts.holdsFlower(player)) {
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
    int wanted = byLevel(getConfig().beesByLevel, use.level());
    int sent = 0;
    double reach = getConfig().beeReach;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (sent >= wanted) {
        break;
      }
      if (entity instanceof MobRef bee && HerbalismBeeShepherd.isBee(bee) && bee.isValid() && !bee.isDead()) {
        BeeFlight.fly(bee, mob::location, 1.4D, 1D, SWARM_TICKS);
        sent++;
      }
    }
    if (sent <= 0) {
      return Outcome.MISSED;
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

  @ConfigDescription("Holding a flower, nearby bees swarm a mob that targets you and blind it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bees sent at levels 1, 2 and 3.", impact = "Higher values send a thicker swarm.")
    int[] beesByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long the mob stays blind at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it lost longer.")
    long[] blindMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "How far from you bees answer, in blocks.", impact = "Higher values call bees from farther away.")
    double beeReach = 10D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
