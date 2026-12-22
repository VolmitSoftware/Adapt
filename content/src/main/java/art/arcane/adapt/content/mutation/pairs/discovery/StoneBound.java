package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Pickaxe, third ability: while you carry Stone Skin stacks, World Armor's bonus from the rock
 * around you goes up. In a mutated Pickaxe line the stacks are Eternal Pick's, which stands in for Stone Skin.
 */
public final class StoneBound extends WorldArmorBonus<StoneBound.Config> {
  public StoneBound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(perStack(level), 0), 1);
  }

  @Override
  protected Rgb moteTint() {
    return new Rgb(125, 125, 130);
  }

  @Override
  protected Id moteFlake() {
    return AdaptParticles.ROCK_CHIP.type();
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    return PairFinds.worldArmor(player) * perStack(level) * Math.min(getConfig().maxStacks, stacks(player));
  }

  /** The Stone Skin stacks the player carries now. */
  static int stacks(PlayerRef player) {
    EternalPick pick = PairAbility.owned(EternalPick.ID, EternalPick.class);
    PickaxeHardening.StackState state = pick == null ? null : pick.hardening.stacks.get(player.uuid());
    return state == null || state.expiresAt() < System.currentTimeMillis() ? 0 : state.stacks();
  }

  double perStack(int level) {
    return Math.max(0D, byLevel(getConfig().perStackByLevel, level));
  }

  @ConfigDescription("Stone Skin stacks raise World Armor's bonus from the rock around you.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "World Armor raised per Stone Skin stack at levels 1, 2 and 3, as a share.", impact = "Higher values give more armor per stack.")
    double[] perStackByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Most Stone Skin stacks counted.", impact = "Higher values let long mining runs raise the armor further.")
    int maxStacks = 5;

    public Config() {
      updateMillis = 1000L;
    }
  }
}
