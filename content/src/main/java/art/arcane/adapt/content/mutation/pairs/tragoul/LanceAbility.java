package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.tragoul.CorpseLanceBolts;
import art.arcane.adapt.content.adaptation.tragoul.PairLanceChain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * A pair lance: a kill by a player who has Corpse Lances fires one lance of this ability from the corpse. It flies to
 * the target {@link #pick} chooses and lands {@link #DELAY_TICKS} later for {@link #damage}; {@link #landed} adds the
 * ability's effect. {@link #run} reads the kill through {@code context(EntityDeathEvent.class)}. Public so a pair led by
 * another skill can extend it for {@link #fireFrom}; such a pair returns false from {@link #accepts} when it fires no
 * corpse lances.
 */
public abstract class LanceAbility<C extends PairAbility.Config> extends PairAbility<C> {
  static final int DELAY_TICKS = 10;
  private static final Id WHITE_WOOL = Id.minecraft("white_wool");

  protected LanceAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(TragoulLance.ID);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onKill(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || getActiveLevel(killer) <= 0 || LanceShots.lanceLevel(killer) <= 0
        || GolemKillCredit.isGolemKill(e.entity()) || !PairLanceChain.mayFollowUp(e.entity()) || !accepts(killer, e)) {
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
    Runnable strike = () -> strike(player, level, death, target, damage);
    Optional<Bolt> lance = CorpseLanceBolts.lance(this, stuck(player, level), player, from, target, strike, () -> {
    });
    if (lance.isPresent()) {
      fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_WITHER_SHOOT, 0.3F, 1.8F);
      flight(player, level, lance.get(), target);
      return;
    }
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    Looks.tether(this, from, to, 6, new Rgb(232, 224, 204), FxKind.AESTHETIC, player);
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.SCULK_SOUL, 6, 0.3D)
        .sound(
Sounds.ENTITY_WITHER_SHOOT, 0.3F, 1.8F);
    AdaptApi.scheduler().runEntity(target, strike, DELAY_TICKS);
  }

  /** How the lance looks once stuck in its target; the plain stuck lance by default. */
  protected LayerSpec stuck(PlayerRef player, int level) {
    return LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE);
  }

  /** Whether the lance flies wrapped in linen, landing as a fist; false by default. */
  protected boolean wrapped() {
    return false;
  }

  /** Runs once a real lance bolt is in flight; nothing by default. */
  protected void flight(PlayerRef player, int level, Bolt lance, LivingRef target) {
  }

  /**
   * Fires this ability's lance from {@code from}, a block or any spot, at {@code target} for {@code damage}, with no
   * corpse behind it. A kill it makes carries {@code generation} and the top chain generation, so it fires no lance of
   * Corpse Lances or of any pair. {@link #landed} is not called, there being no death to read. False when nothing was
   * sent. Call on the player's thread.
   */
  protected boolean fireFrom(PlayerRef player, Loc from, LivingRef target, double damage, Id generation) {
    int level = getActiveLevel(player);
    if (level <= 0 || !(damage > 0D) || !Double.isFinite(damage) || player.uuid().equals(target.uuid())
        || !target.isValid() || target.isDead()) {
      return false;
    }
    Runnable strike = () -> strikeFrom(player, target, damage, generation);
    Optional<Bolt> lance = CorpseLanceBolts.lance(this, stuck(player, level), player, from, target, strike, () -> {
    });
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_WITHER_SHOOT, 0.3F, 1.8F);
    if (lance.isPresent()) {
      flight(player, level, lance.get(), target);
      return true;
    }
    Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
    Looks.tether(this, from, to, 6, new Rgb(232, 224, 204), FxKind.AESTHETIC, player);
    return AdaptApi.scheduler().runEntity(target, strike, DELAY_TICKS);
  }

  private void strikeFrom(PlayerRef player, LivingRef target, double damage, Id generation) {
    if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
      return;
    }
    double before = target.health() + target.absorption();
    PairLanceChain.stamp(target, PairLanceChain.MAX_GENERATION, generation);
    AbilityDamage.deal(target, damage, player);
    if (!target.isDead()) {
      PairLanceChain.stamp(target, 0);
    }
    if (target.isDead() || target.health() + target.absorption() < before) {
      hitFx(player, target);
    }
  }

  /** Runs on the target's thread when the lance arrives: deals the damage and calls {@link #landed} when it hurt. */
  protected final void strike(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, double damage) {
    if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
      return;
    }
    double before = target.health() + target.absorption();
    AbilityDamage.deal(target, damage, player);
    boolean killed = target.isDead();
    if (killed || target.health() + target.absorption() < before) {
      hitFx(player, target);
      landed(player, level, death, target, killed);
    }
  }

  private void hitFx(PlayerRef player, LivingRef target) {
    boolean wrapped = wrapped();
    TragoulCues.play(this, target.location().add(0D, target.height() * 0.5D, 0D), TragOulDeclarations.CUE_LANCE_HIT,
        FxArgs.builder().number("pitch", 1D).flag("fist", wrapped).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> {
          fx.burst(Particles.CRIT, 8, 0.4D).sound(Sounds.ITEM_TRIDENT_HIT, 0.7F, 1.0F);
          if (wrapped) {
            fx.burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(WHITE_WOOL)), 3, 0.3D);
          }
        });
  }

  /** Corpse Lances' chain spacing, the default cooldown of every pair lance. */
  static long[] chainSpacing() {
    return new long[]{5_000L, 5_000L, 5_000L};
  }
}
