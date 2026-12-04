package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Hunter leading Seaborne, first ability: a wounded mob leaving a blood trail in water draws the sea on it: nearby
 * dolphins and axolotls hunt it, and it can no longer outswim you.
 */
public final class BloodInTheWater extends PairAbility<BloodInTheWater.Config> {
  private static final Set<String> HUNTERS = Set.of("dolphin", "axolotl");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public BloodInTheWater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tropical_fish"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().huntersByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = e.damager() instanceof PlayerRef direct ? direct
        : e.damager() instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
    if (e.isCancelled() || player == null || !(e.entity() instanceof LivingRef prey) || prey instanceof PlayerRef
        || !prey.isInWater() || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(prey, () -> {
      if (HunterKit.trailed(player, prey)) {
        fire(player, prey, null, false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef prey = use.target();
    if (prey == null) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    int left = byLevel(getConfig().huntersByLevel, use.level());
    for (EntityRef entity : prey.nearbyEntities(reach, reach, reach)) {
      if (left <= 0) {
        break;
      }
      if (entity instanceof MobRef hunter && HUNTERS.contains(hunter.type().path()) && !hunter.isDead()) {
        AdaptApi.scheduler().runEntity(hunter, () -> hunter.setTarget(prey));
        left--;
      }
    }
    prey.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    cue(prey, new FxCue(HunterFidelity.CUE_BLOOD_IN_THE_WATER, FxArgs.builder().integer("ticks", getConfig().slowTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A trailed mob in water draws dolphins and axolotls on it and is slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dolphins and axolotls sent at levels 1, 2 and 3.", impact = "Higher values send a bigger hunting party.")
    int[] huntersByLevel = {1, 2, 4};
    @ConfigDoc(value = "How far the sea hunters answer at levels 1, 2 and 3, in blocks.", impact = "Higher values draw hunters from farther away.")
    double[] reachByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "How long the prey is slowed, in ticks.", impact = "Higher values keep it from outswimming you longer.")
    int slowTicks = 100;
    @ConfigDoc(value = "Amplifier of the prey's slowness.", impact = "Higher values slow it more.")
    int slowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
