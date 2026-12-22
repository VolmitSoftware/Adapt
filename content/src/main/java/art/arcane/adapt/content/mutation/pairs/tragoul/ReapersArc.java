package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * TragOul leading Axes, third ability: every badly wounded mob in an axe swing's arc dies outright and counts as your
 * kill, so its nova, lance and globe roll fire; creatures too big to execute take extra damage from that swing instead.
 */
public final class ReapersArc extends PairAbility<ReapersArc.Config> {
  private Subscription cleaveHook = Subscription.NONE;

  public ReapersArc(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().thresholdByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    cleaveHook = SunderingCleave.onCleave((PlayerRef player, SunderingCleave.Cleave cleave) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, cleave.primary(), cleave.primary().location(), false, cleave);
      }
    });
  }

  @Override
  public void unregister() {
    cleaveHook.cancel();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    SunderingCleave.Cleave swing = context(SunderingCleave.Cleave.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double threshold = byLevel(getConfig().thresholdByLevel, level);
    double bonus = byLevel(getConfig().bonusByLevel, level);
    List<LivingRef> victims = new ArrayList<>();
    victims.add(swing.primary());
    victims.addAll(swing.arcTargets());
    List<LivingRef> executed = new ArrayList<>();
    int boosted = 0;
    for (LivingRef victim : victims) {
      if (victim.isDead() || !victim.isValid() || victim.uuid().equals(player.uuid())
          || (!(victim instanceof PlayerRef) && TargetRules.claimed(victim)) || !wounded(victim, threshold)
          || !TargetRules.harmable(this, player, victim)) {
        continue;
      }
      double struck = victim.uuid().equals(swing.primary().uuid()) ? swing.hit().damage() : swing.arcDamage();
      if (executable(victim)) {
        if (executed.size() < getConfig().maxPerSwing) {
          executed.add(victim);
          execute(player, victim);
        }
      } else if (bonus > 0D && struck > 0D) {
        boosted++;
        strike(player, victim, struck * bonus);
      }
    }
    if (executed.isEmpty() && boosted == 0) {
      return Outcome.MISSED;
    }
    for (LivingRef victim : executed) {
      cue(player, victim);
    }
    addStat(player, "tragoul.reapers-arc.executed", executed.size());
    return Outcome.QUIET;
  }

  private boolean wounded(LivingRef victim, double threshold) {
    double most = victim.attributeValue(Attributes.MAX_HEALTH);
    double max = Double.isNaN(most) ? 20D : most;
    return victim.health() <= max * threshold;
  }

  private boolean executable(LivingRef victim) {
    double most = victim.attributeValue(Attributes.MAX_HEALTH);
    double max = Double.isNaN(most) ? 20D : most;
    return !(victim instanceof PlayerRef) && max <= getConfig().maxHealthCap
        && !TargetRules.isBoss(victim, getConfig().maxHealthCap);
  }

  private void execute(PlayerRef player, LivingRef victim) {
    AdaptApi.scheduler().runEntity(victim, () -> {
      if (victim.isValid() && !victim.isDead() && AdaptationDamageTargets.allows(victim, false)) {
        AbilityDamage.deal(victim, victim.health() + victim.absorption(), player);
      }
    });
  }

  private void strike(PlayerRef player, LivingRef victim, double damage) {
    AdaptApi.scheduler().runEntity(victim, () -> {
      if (victim.isValid() && !victim.isDead() && AdaptationDamageTargets.allows(victim, false)
          && canDamageTarget(player, victim)) {
        AbilityDamage.deal(victim, damage, player);
      }
    });
  }

  private void cue(PlayerRef player, LivingRef victim) {
    Loc at = victim.location().add(0D, victim.height() * 0.5D, 0D);
    TragoulCues.play(this, at, TragOulDeclarations.CUE_REAPERS_ARC,
        FxArgs.builder().number("yaw", player.location().yaw()).number("height", victim.height()).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .burst(Particles.SWEEP_ATTACK, 1, 0.1D)
            .burst(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.9F), 6, 0.4D)
            .burst(Particles.WHITE_ASH, 4, 0.3D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 0.8F, Sounds.ENTITY_SKELETON_DEATH, 0.5F, 0.6F));
  }

  @ConfigDescription("An axe swing kills every badly wounded mob in its arc outright and counts as your kill; larger creatures take extra damage instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of maximum health at or below which a mob in the arc is executed, at levels 1, 2 and 3.", impact = "Higher values execute mobs earlier in a fight.")
    double[] thresholdByLevel = {0.20D, 0.25D, 0.30D};
    @ConfigDoc(value = "Extra damage a wounded creature too big to execute takes from the swing, as a share, at levels 1, 2 and 3.", impact = "Higher values hit wounded large creatures and players harder.")
    double[] bonusByLevel = {0.30D, 0.40D, 0.50D};
    @ConfigDoc(value = "Most maximum health a mob can have and still be executed.", impact = "Higher values let the swing execute larger mobs.")
    double maxHealthCap = 60D;
    @ConfigDoc(value = "Most mobs one swing executes.", impact = "Higher values clear bigger crowds in one swing.")
    int maxPerSwing = 8;
  }
}
