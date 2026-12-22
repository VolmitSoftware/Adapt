package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Trag'Oul, third ability: while you are under half health, your arrows lay Curse of Frailty's weakness
 * on what they hit.
 */
public final class FrailShot extends PairAbility<FrailShot.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");

  public FrailShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().weaknessTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || player.maxHealth() <= 0D
        || getActiveLevel(player) <= 0 || !TargetRules.harmable(this, player, target)
        || (player.health() / player.maxHealth() >= getConfig().woundedShare && !CHARGED.has(e.damager()))) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  private static final ProjectileMemo<Boolean> CHARGED = ProjectileMemo.create();

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void rememberDraw(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      CHARGED.set(ArrowShots.arrow(e), true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().weaknessTicksByLevel, use.level());
    boolean spread = target.hasEffect(WEAKNESS) || use.player().health() < use.player().maxHealth() * getConfig().woundedShare;
    target.addEffect(EffectInstance.of(WEAKNESS, ticks, getConfig().weaknessAmplifier));
    if (spread && !(target instanceof PlayerRef)) {
      for (LivingRef near : TargetRules.hostiles(this, use.player(), target.location(), getConfig().spreadRadius,
          byLevel(getConfig().spreadLimitByLevel, use.level()) + 1)) {
        if (!near.uuid().equals(target.uuid())) {
          near.addEffect(EffectInstance.of(WEAKNESS, ticks, getConfig().weaknessAmplifier + 1));
          ArrowShots.layer(near, RangedFidelity.LAYER_FRAILTY, 0, ticks);
        }
      }
    }
    if (!ArrowShots.layer(target, RangedFidelity.LAYER_FRAILTY, 0, byLevel(getConfig().weaknessTicksByLevel, use.level()))) {
      fx(target, FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.SMOKE, 6, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A full draw weakens its target. Shoot it again to spread a stronger curse to nearby monsters. Below half health even a quick shot spreads the curse immediately.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most nearby monsters infected by a second strike.", impact = "Higher values infect more monsters.")
    int[] spreadLimitByLevel = {3, 5, 8};
    @ConfigDoc(value = "Range of the spreading curse in blocks.", impact = "Higher values spread the curse farther.")
    double spreadRadius = 6D;
    @ConfigDoc(value = "Launchers whose shots can charge this ability.", impact = "Add compatible bows to enable them.")
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks of weakness each hit lays at levels 1, 2 and 3.", impact = "Higher values keep the target weak longer.")
    int[] weaknessTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Weakness amplifier, where 0 is Weakness I.", impact = "Higher values weaken harder.")
    int weaknessAmplifier = 0;
    @ConfigDoc(value = "Your health share below which the curse rides your arrows.", impact = "Higher values let it work at more of your health.")
    double woundedShare = 0.5D;
  }
}
