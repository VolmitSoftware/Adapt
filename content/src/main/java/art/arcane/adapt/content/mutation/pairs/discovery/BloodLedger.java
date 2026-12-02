package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Trag'oul, first ability: Experimental Resistance pays a save from your Crimson Tide blood first,
 * then from level 2 with bones, before any vanilla levels.
 */
public final class BloodLedger extends ResistPayingAbility<BloodLedger.Config> {
  private static final Id BONE = Id.minecraft("bone");
  private static final Rgb BLOOD = new Rgb(150, 10, 20);

  public BloodLedger(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().bloodPerLevel / 2D, 1), 1);
    statLore(v, bonesPerLevel(level) <= 0 ? "-" : String.valueOf(bonesPerLevel(level)), 2);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    Bill bill = bill(player, level, levels);
    return bill.levels() < levels && player.level() >= bill.levels();
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    Bill bill = bill(player, level, levels);
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (bill.levels() >= levels || !ResistCost.spendLevels(player, bill.levels())) {
      return false;
    }
    if (bill.blood() > 0D && tide != null) {
      tide.draw(player, bill.blood());
    }
    if (bill.bones() > 0) {
      player.inventory().removeItem(BONE, bill.bones());
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(DiscoveryDeclarations.CUE_XP_SHIELD, FxArgs.builder().color("tint", BLOOD).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .dustBurst(BLOOD, 14, 0.5D, 1.1F)
        .burst(Particles.CRIT, 4, 0.3D));
    return true;
  }

  /** What a save priced at {@code levels} takes: blood first, then bones, then the vanilla levels left. */
  Bill bill(PlayerRef player, int level, int levels) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    double perLevel = Math.max(0.1D, getConfig().bloodPerLevel);
    double held = tide == null || !tide.isEnabled() ? 0D : tide.blood(player);
    int byBlood = Math.min(levels, (int) Math.floor(held / perLevel));
    int left = levels - byBlood;
    int bonesEach = bonesPerLevel(level);
    int byBones = 0;
    if (bonesEach > 0 && left > 0) {
      int bones = 0;
      while (byBones < left && player.inventory().contains(BONE, bones + bonesEach)) {
        bones += bonesEach;
        byBones++;
      }
    }
    return new Bill(byBlood * perLevel, byBones * bonesEach, left - byBones);
  }

  int bonesPerLevel(int level) {
    return level < getConfig().bonesFromLevel ? 0 : Math.max(1, byLevel(getConfig().bonesPerLevelByLevel, level));
  }

  /** Blood, bones and vanilla levels one save takes. */
  record Bill(double blood, int bones, int levels) {
  }

  @ConfigDescription("Experimental Resistance pays a save from your Crimson Tide blood first, then bones, before levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crimson Tide blood, in health points, that pays one level of a save.", impact = "Lower values make blood pay more of the price.")
    double bloodPerLevel = 2D;
    @ConfigDoc(value = "The ability level from which bones also pay.", impact = "Higher values hold bone payments back to higher levels.")
    int bonesFromLevel = 2;
    @ConfigDoc(value = "Bones that pay one level of a save, at levels 1, 2 and 3.", impact = "Lower values make bone payments cheaper.")
    int[] bonesPerLevelByLevel = {2, 2, 1};
  }
}
