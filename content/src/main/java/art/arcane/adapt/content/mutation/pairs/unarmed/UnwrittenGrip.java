package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Unarmed leading Enchanting, third ability: at a high combo, bare-hand punches deal extra damage for the experience
 * levels the player carries unspent.
 */
public final class UnwrittenGrip extends PairAbility<UnwrittenGrip.Config> {
  private static final int GLYPH_TICKS = 10;

  public UnwrittenGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerLevelByLevel, level), 2), 2);
    statLore(v, Format.f(byLevel(getConfig().maxBonusByLevel, level), 2), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef)
        || player.level() <= 0 || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)) {
      return;
    }
    if (UnarmedKit.stacks(player) >= byLevel(getConfig().stacksByLevel, getActiveLevel(player))) {
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    PlayerRef player = use.player();
    double bonus = Math.min(byLevel(getConfig().maxBonusByLevel, use.level()),
        player.level() * byLevel(getConfig().damagePerLevelByLevel, use.level()));
    if (e == null || victim == null || bonus <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + bonus);
    UnarmedFx.cue(this, player, UnarmedDeclarations.cue("grip_glyph"), FxArgs.builder().integer("ticks", GLYPH_TICKS)
        .entity("weapon", victim.uuid()).build(), player, (FxEmitter fx) -> {
        });
    Loc grip = victim.location().add(0D, 1D, 0D);
    cue(grip, new FxCue(UnarmedDeclarations.cue("unwritten"), UnarmedFx.offset(FxArgs.builder(), grip,
        player.location().add(0D, 1.2D, 0D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 14, 0.3D, 0.4D, 0.3D, 0.6D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("At a high combo, bare-hand punches deal extra damage for every experience level you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo stacks the combo must already hold at levels 1, 2 and 3.", impact = "Lower values add the damage sooner in a chain.")
    int[] stacksByLevel = {4, 3, 2};
    @ConfigDoc(value = "Damage each carried experience level adds at levels 1, 2 and 3.", impact = "Higher values hit harder per level.")
    double[] damagePerLevelByLevel = {0.03D, 0.04D, 0.05D};
    @ConfigDoc(value = "Most damage one punch gains at levels 1, 2 and 3.", impact = "Higher values let large level counts hit harder.")
    double[] maxBonusByLevel = {1D, 1.25D, 1.5D};
  }
}
