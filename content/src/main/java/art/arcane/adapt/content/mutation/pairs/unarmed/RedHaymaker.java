package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Unarmed leading Tragoul, first ability: Unbroken Combo's finisher spends your stored blood for more damage, and the
 * target bleeds the same again.
 */
public final class RedHaymaker extends PairAbility<RedHaymaker.Config> {
  private static final Id DRIP = LayerLook.declare(Id.adapt("unarmed/bleed_drip"), LayerLook.NONE);
  public RedHaymaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(UnbrokenCombo.ID, CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerHeartByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().heartsByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || getActiveLevel(player) <= 0) {
      return;
    }
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (combo != null && combo.finished(player, e) && tide(player) != null) {
      fire(player, victim, victim.location(), false);
    }
  }

  static @Nullable CrimsonTide tide(PlayerRef player) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    return tide != null && tide.isEnabled() && tide.getActiveLevel(player) > 0 ? tide : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef victim = use.target();
    CrimsonTide tide = tide(player);
    if (victim == null || tide == null) {
      return Outcome.MISSED;
    }
    double wanted = Math.min(tide.blood(player), byLevel(getConfig().heartsByLevel, use.level()) * 2D);
    double hearts = tide.draw(player, wanted) / 2D;
    if (hearts <= 0D) {
      return Outcome.MISSED;
    }
    double bonus = hearts * byLevel(getConfig().damagePerHeartByLevel, use.level());
    AbilityDamage.deal(victim, bonus, player);
    int seconds = Math.max(1, getConfig().bleedSeconds);
    double perSecond = bonus / seconds;
    UnarmedFx.layer(victim, DRIP, 1, null, seconds * 20, null);
    UnarmedFx.effect(victim, AdaptIds.Effects.BLEED, seconds * 20, 0);
    for (int second = 1; second <= seconds; second++) {
      AdaptApi.scheduler().runEntity(victim, () -> {
        if (victim.isValid() && !victim.isDead()) {
          PeriodicDamage.repeat(victim, perSecond, player);
        }
      }, second * 20L);
    }
    Loc fist = player.location().add(0D, 1.2D, 0D);
    Loc hit = victim.location().add(0D, 1D, 0D);
    cue(hit, new FxCue(UnarmedDeclarations.cue("haymaker"), FxArgs.builder().number("dx", fist.x() - hit.x())
            .number("dy", fist.y() - hit.y()).number("dz", fist.z() - hit.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.DAMAGE_INDICATOR, 8, 0.2D, 0.3D, 0.2D, 0.1D, 0D));
    return Outcome.lasting(victim, seconds * 20);
  }

  @ConfigDescription("Unbroken Combo's finisher spends your stored blood for damage, and the target bleeds as much again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage each spent heart adds at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damagePerHeartByLevel = {0.5D, 1D, 1.5D};
    @ConfigDoc(value = "Most hearts one finisher spends at levels 1, 2 and 3.", impact = "Higher values spend more blood at once.")
    double[] heartsByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Seconds the bleed lasts; the same damage again is split over them.", impact = "Higher values spread the bleed thinner.")
    int bleedSeconds = 4;
  }
}
