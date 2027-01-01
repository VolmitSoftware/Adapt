package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Herbalism leading Swords, first ability: a sword hit on a mob among plants raises bees that guard that spot. They
 * hover over the plant and sting the struck mob, then any monster that comes close, with your Poisoned Blade poison.
 * They never chase past the patch, and conjured bees fade when the swarm ends.
 */
public final class SwarmBlade extends PairAbility<SwarmBlade.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final ParticleSpec FALLING_SPORE = ParticleSpec.of(Id.minecraft("falling_spore_blossom"));
  private static final int STING_TICKS = 10;
  private static final double STING_REACH = 1.8D;
  /** Rounds in a row with nothing to sting before the swarm breaks up. */
  private static final int IDLE_ROUNDS = 2;

  public SwarmBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bee_nest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().poisonShareByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || e.isCancelled() || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || getActiveLevel(player) <= 0
        || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    BlockRef plant = HerbalismParts.plantNear(target.location(), getConfig().plantReach, player);
    if (plant == null) {
      return Outcome.MISSED;
    }
    int stings = (int) Math.max(1L, getConfig().swarmMillis / (STING_TICKS * 50L));
    int life = stings * STING_TICKS + 20;
    List<MobRef> bees = SummonedBees.muster(player, plant, getConfig().gatherRadius,
        byLevel(getConfig().beesByLevel, use.level()), life);
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    HerbalismBees.rise(this, player, plant, bees, false, life);
    patchFx(player, plant);
    sting(player, target, plant.center(), bees, poison(player, use.level()), stings, 0);
    return Outcome.lasting(target, stings * STING_TICKS);
  }

  private void sting(PlayerRef player, LivingRef struck, Loc patch, List<MobRef> bees, @Nullable EffectInstance poison,
                     int left, int idle) {
    if (left <= 0 || idle >= IDLE_ROUNDS || !player.isOnline()) {
      fade(player, bees);
      return;
    }
    LivingRef victim = victim(player, struck, patch);
    double guard = getConfig().swarmReach;
    for (MobRef bee : bees) {
      if (bee.isDead() || !bee.isValid() || !bee.location().sameWorld(patch)) {
        continue;
      }
      if (victim == null || bee.location().distance(victim.location()) > STING_REACH) {
        if (victim != null) {
          BeeFlight.fly(bee, victim::location, 1.2D, STING_REACH * 0.8D, STING_TICKS);
        } else if (bee.location().distance(patch) > guard) {
          BeeFlight.fly(bee, () -> patch, 1.2D, guard * 0.5D, STING_TICKS);
        }
        continue;
      }
      AbilityDamage.repeat(victim, getConfig().stingDamage, player);
      if (poison != null) {
        victim.addEffect(poison);
      }
      LivingRef stung = victim;
      cue(stung.location().add(0D, stung.height() * 0.6D, 0D), new FxCue(Id.adapt("herbalism/sting"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
              .particle(Particles.CRIT, 3, 0, 0.2D, 0, 0.2D, 0.02D)
              .sound(Sounds.ENTITY_BEE_STING, 0.5F, 1.2F));
    }
    int nextIdle = victim == null ? idle + 1 : 0;
    AdaptApi.scheduler().runAt(patch, () -> sting(player, struck, patch, bees, poison, left - 1, nextIdle), STING_TICKS);
  }

  /** The struck mob while it stays in the patch, else the nearest monster in it that the player may hurt. */
  private @Nullable LivingRef victim(PlayerRef player, LivingRef struck, Loc patch) {
    double guard = getConfig().swarmReach;
    if (inPatch(struck, patch, guard)) {
      return struck;
    }
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : patch.world().nearbyEntities(patch.position(), guard, guard, guard)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && living.has(EntityTrait.MONSTER)
          && inPatch(living, patch, guard) && canDamageTarget(player, living)) {
        double distance = living.location().distance(patch);
        if (distance < best) {
          best = distance;
          nearest = living;
        }
      }
    }
    return nearest;
  }

  private static boolean inPatch(LivingRef living, Loc patch, double guard) {
    return !living.isDead() && living.isValid() && living.location().sameWorld(patch)
        && living.location().distance(patch) <= guard;
  }

  /** Pollen spreads over the patch the swarm guards. */
  private void patchFx(PlayerRef player, BlockRef plant) {
    double reach = getConfig().swarmReach;
    HerbalismFidelity.cue(this, HerbalismBees.ground(plant), "swarm_patch",
        FxArgs.builder().number("radius", reach).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.ring(FALLING_SPORE, reach, 8, 0.1D));
  }

  private void fade(PlayerRef player, List<MobRef> bees) {
    for (MobRef bee : bees) {
      if (bee.isValid() && SummonedBees.isSummoned(bee)) {
        HerbalismBees.settle(this, player, bee);
        bee.remove();
      }
    }
  }

  private @Nullable EffectInstance poison(PlayerRef player, int level) {
    SwordsPoisonedBlade blade = PairAbility.owned(SwordsPoisonedBlade.ID, SwordsPoisonedBlade.class);
    int bladeLevel = HerbalismParts.level(SwordsPoisonedBlade.ID, player);
    if (blade == null || bladeLevel <= 0) {
      return null;
    }
    int ticks = (int) Math.max(20L, Math.round(blade.getDurationOfEffect(bladeLevel) / 50D
        * byLevel(getConfig().poisonShareByLevel, level)));
    return EffectInstance.of(POISON, ticks, getConfig().poisonAmplifier);
  }

  @ConfigDescription("A sword hit near plants raises bees that guard the spot and sting with your Poisoned Blade poison.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bees that join the attack at levels 1, 2 and 3.", impact = "Higher values sting the target more often.")
    int[] beesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of Poisoned Blade's poison time a sting carries at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values poison stung targets longer.")
    double[] poisonShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far from you wild bees are called in, in blocks.", impact = "Higher values gather bees from further off.")
    double gatherRadius = 10D;
    @ConfigDoc(value = "How far from the struck mob a plant can raise bees, in blocks.", impact = "Higher values find a plant in sparser ground.")
    double plantReach = 3D;
    @ConfigDoc(value = "How far from their plant the bees guard and sting, in blocks.", impact = "Higher values guard a wider patch.")
    double swarmReach = 4D;
    @ConfigDoc(value = "How long the bees guard the patch, in milliseconds.", impact = "Higher values keep the swarm there longer.")
    long swarmMillis = 5_000L;
    @ConfigDoc(value = "Damage one sting deals.", impact = "Higher values make the swarm hurt more.")
    double stingDamage = 1D;
    @ConfigDoc(value = "Poison amplifier a sting gives, 0 for Poison I.", impact = "Higher values poison harder.")
    int poisonAmplifier = 0;

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 5_000L, 5_000L};
    }
  }
}
