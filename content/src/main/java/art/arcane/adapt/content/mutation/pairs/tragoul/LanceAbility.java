package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * A pair lance: a kill by a player who has Corpse Lances fires one lance of this ability from the corpse. It flies to
 * the target {@link #pick} chooses and lands {@link #DELAY_TICKS} later for {@link #damage}; {@link #landed} adds the
 * ability's effect. {@link #run} reads the kill through {@code context(EntityDeathEvent.class)}.
 */
abstract class LanceAbility<C extends PairAbility.Config> extends PairAbility<C> {
  static final int DELAY_TICKS = 10;

  protected LanceAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onKill(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || getActiveLevel(killer) <= 0 || LanceShots.lanceLevel(killer) <= 0
        || GolemKillCredit.isGolemKill(e.entity()) || !accepts(killer, e)) {
      return;
    }
    fire(killer, null, e.entity().location(), paysOut() && Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef corpse = death.entity();
    double base = LanceShots.damage(player, death);
    if (base <= 0D) {
      return Outcome.MISSED;
    }
    Loc from = corpse.location().add(0D, corpse.height() * 0.5D, 0D);
    double range = LanceShots.range(LanceShots.lanceLevel(player));
    LivingRef target = pick(player, use.level(), corpse, from, range);
    if (target == null) {
      return Outcome.MISSED;
    }
    double damage = damage(player, use.level(), death, base);
    if (damage <= 0D) {
      return Outcome.MISSED;
    }
    launch(player, use.level(), death, from, target, damage);
    return Outcome.INSTANT;
  }

  /** Whether this kill fires the lance at all; true by default. */
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return true;
  }

  /** The lance's target; the nearest mob by default. */
  protected @Nullable LivingRef pick(PlayerRef player, int level, LivingRef corpse, Loc from, double range) {
    return LanceShots.nearest(this, player, corpse, from, range, (LivingRef living) -> true);
  }

  /** The lance's damage; Corpse Lances' own by default. */
  protected double damage(PlayerRef player, int level, EntityDeathEvent death, double base) {
    return base;
  }

  /** Runs on the target's thread after the lance hurt it. */
  protected void landed(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, boolean killed) {
  }

  /** Sends the lance at {@code target}: it lands after the flight and calls {@link #landed} when it hurt. */
  protected void launch(PlayerRef player, int level, EntityDeathEvent death, Loc from, LivingRef target, double damage) {
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.SCULK_SOUL, 6, 0.3D)
        .line(Particles.END_ROD, to.x() - from.x(), to.y() - from.y(), to.z() - from.z(), 12)
        .sound(Sounds.ENTITY_WITHER_SHOOT, 0.3F, 1.8F);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health() + target.absorption();
      target.setNoDamageTicks(0);
      AbilityDamage.deal(target, damage, player);
      boolean killed = target.isDead();
      if (killed || target.health() + target.absorption() < before) {
        fx(target.location().add(0D, target.height() * 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .burst(Particles.CRIT, 8, 0.4D)
            .sound(Sounds.ITEM_TRIDENT_HIT, 0.7F, 1.0F);
        landed(player, level, death, target, killed);
      }
    }, DELAY_TICKS);
  }

  /** Corpse Lances' chain spacing, the default cooldown of every pair lance. */
  static long[] chainSpacing() {
    return new long[]{5_000L, 5_000L, 5_000L};
  }
}
