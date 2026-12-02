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
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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
        || player.health() / player.maxHealth() >= getConfig().woundedShare || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(WEAKNESS, byLevel(getConfig().weaknessTicksByLevel, use.level()),
        getConfig().weaknessAmplifier));
    if (!ArrowShots.layer(target, RangedFidelity.LAYER_FRAILTY, 0, byLevel(getConfig().weaknessTicksByLevel, use.level()))) {
      fx(target, FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.SMOKE, 6, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you are under half health, your arrows weaken what they hit.")
  public static class Config extends PairAbility.Config {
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
