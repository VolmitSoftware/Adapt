package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * TragOul leading Swords, first ability: while you hold a sword, a kill fires a Corpse Lance that carries your Bloody
 * Blade bleed and Poisoned Blade poison, and from level 2 a lance kill banks an Heirloom Edge kill on the sword.
 */
public final class BloodLance extends LanceAbility<BloodLance.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final Rgb LANCE_TINT = new Rgb(128, 40, 36);
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef player, double dealt) -> {
  });

  public BloodLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().lengthByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().heirloomLevel), 2);
  }

  @Override
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return ItemKinds.isSword(player.inventory().mainHand());
  }

  @Override
  protected LayerSpec stuck(PlayerRef player, int level) {
    return LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE).tint(LANCE_TINT);
  }

  @Override
  protected void flight(PlayerRef player, int level, Bolt lance, LivingRef target) {
    Fx.attach(this, lance.entity(), FxCue.of(TragOulDeclarations.CUE_BLOOD_LANCE), FxKind.AESTHETIC, player);
  }

  @Override
  protected void landed(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, boolean killed) {
    if (!killed) {
      TragoulCues.play(this, target, TragOulDeclarations.CUE_BLEED_DRIPS,
          FxArgs.builder().number("h", target.height() * 0.6D).build(), FxPriority.COMBAT, player,
          (FxEmitter ignored) -> {
          });
    }
    double length = byLevel(getConfig().lengthByLevel, level);
    SwordsBloodyBlade bloody = PairAbility.owned(SwordsBloodyBlade.ID, SwordsBloodyBlade.class);
    int bloodyLevel = LanceShots.level(player, SwordsBloodyBlade.ID);
    if (!killed && bloody != null && bloodyLevel > 0) {
      long millis = (long) (bloody.getDurationOfEffect(bloodyLevel) * length);
      bleed.start(target, player, getConfig().bleedPerPulse, SwordBleed.procCount(millis));
    }
    SwordsPoisonedBlade poisoned = PairAbility.owned(SwordsPoisonedBlade.ID, SwordsPoisonedBlade.class);
    int poisonLevel = LanceShots.level(player, SwordsPoisonedBlade.ID);
    if (!killed && poisoned != null && poisonLevel > 0) {
      int ticks = (int) Math.max(1L, (long) (poisoned.getDurationOfEffect(poisonLevel) * length) / 50L);
      target.addEffect(EffectInstance.of(POISON, ticks, getConfig().poisonAmplifier));
    }
    SwordsHeirloomEdge heirloom = PairAbility.owned(SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class);
    if (killed && level >= getConfig().heirloomLevel && heirloom != null && heirloom.isEnabled()) {
      heirloom.bankKill(player);
    }
  }

  @ConfigDescription("A kill while holding a sword fires a lance carrying your sword's bleed and poison.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the bleed and poison the lance carries, as a share of your sword's own, at levels 1, 2 and 3.", impact = "Higher values make the lance's bleed and poison last longer.")
    double[] lengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage each bleed pulse of the lance deals.", impact = "Higher values make the lance's bleed hurt more.")
    double bleedPerPulse = 0.5D;
    @ConfigDoc(value = "Amplifier of the poison the lance carries; 0 is Poison I.", impact = "Higher values make the poison stronger.")
    int poisonAmplifier = 1;
    @ConfigDoc(value = "Lowest level at which a lance kill banks an extra Heirloom Edge kill on your held sword.", impact = "Lower values bring the heirloom credit sooner.")
    int heirloomLevel = 2;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
