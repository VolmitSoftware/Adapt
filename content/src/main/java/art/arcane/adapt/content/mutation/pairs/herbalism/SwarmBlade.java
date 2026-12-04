package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Swords, first ability: with a flower in the off hand, the bees around you follow your sword's
 * target and sting it, and the stings carry your Poisoned Blade poison. The bees keep their stingers.
 */
public final class SwarmBlade extends PairAbility<SwarmBlade.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final int STING_TICKS = 10;
  private static final double STING_REACH = 1.8D;

  public SwarmBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bee_nest"));
    requires(HerbalismBeeShepherd.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().poisonShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || getActiveLevel(player) <= 0 || !ItemKinds.isSword(player.inventory().mainHand())
        || !HerbalismParts.flower(player.inventory().offHand())
        || HerbalismParts.level(HerbalismBeeShepherd.ID, player) <= 0) {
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
    int most = byLevel(getConfig().beesByLevel, use.level());
    double reach = getConfig().gatherRadius;
    List<MobRef> bees = new ArrayList<>(most);
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (bees.size() >= most) {
        break;
      }
      if (HerbalismBeeShepherd.isBee(entity) && entity instanceof MobRef bee && !bee.isDead()) {
        bees.add(bee);
      }
    }
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    int stings = (int) Math.max(1L, getConfig().swarmMillis / (STING_TICKS * 50L));
    sting(player, target, bees, poison(player, use.level()), stings);
    return Outcome.lasting(target, stings * STING_TICKS);
  }

  private void sting(PlayerRef player, LivingRef target, List<MobRef> bees, EffectInstance poison, int left) {
    if (left <= 0 || target.isDead() || !target.isValid() || !player.isOnline()) {
      return;
    }
    for (MobRef bee : bees) {
      if (bee.isDead() || !bee.isValid() || !bee.location().sameWorld(target.location())) {
        continue;
      }
      if (bee.location().distance(target.location()) > STING_REACH) {
        BeeFlight.fly(bee, target::location, 1.2D, STING_REACH * 0.8D, STING_TICKS);
        continue;
      }
      target.damage(getConfig().stingDamage, player);
      if (poison != null) {
        target.addEffect(poison);
      }
      cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(Id.adapt("herbalism/sting"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
              .particle(Particles.CRIT, 3, 0, 0.2D, 0, 0.2D, 0.02D)
              .sound(Sounds.ENTITY_BEE_STING, 0.5F, 1.2F));
    }
    AdaptApi.scheduler().runEntity(target, () -> sting(player, target, bees, poison, left - 1), STING_TICKS);
  }

  private EffectInstance poison(PlayerRef player, int level) {
    SwordsPoisonedBlade blade = PairAbility.owned(SwordsPoisonedBlade.ID, SwordsPoisonedBlade.class);
    int bladeLevel = HerbalismParts.level(SwordsPoisonedBlade.ID, player);
    if (blade == null || bladeLevel <= 0) {
      return null;
    }
    int ticks = (int) Math.max(20L, Math.round(blade.getDurationOfEffect(bladeLevel) / 50D
        * byLevel(getConfig().poisonShareByLevel, level)));
    return EffectInstance.of(POISON, ticks, getConfig().poisonAmplifier);
  }

  @ConfigDescription("With a flower in the off hand, nearby bees sting your sword's target and carry your Poisoned Blade poison.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bees that join the attack at levels 1, 2 and 3.", impact = "Higher values sting the target more often.")
    int[] beesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of Poisoned Blade's poison time a sting carries at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values poison stung targets longer.")
    double[] poisonShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far from you bees are called in, in blocks.", impact = "Higher values gather bees from further off.")
    double gatherRadius = 10D;
    @ConfigDoc(value = "How long the bees keep attacking one target, in milliseconds.", impact = "Higher values keep the swarm on the target longer.")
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
