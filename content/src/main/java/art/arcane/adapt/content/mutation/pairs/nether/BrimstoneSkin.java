package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Nether leading Pickaxe, third ability: breaking Nether stone builds Stone Skin's stacking resistance.
 * Mutating Pickaxe hands Stone Skin over to Eternal Pick, so the ability keeps its own stacks with Stone Skin's code.
 */
public final class BrimstoneSkin extends MasonAbility<BrimstoneSkin.Config> {
  private final PickaxeHardening hardening = new PickaxeHardening(this, playerState());

  public BrimstoneSkin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blackstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerStackByLevel, level), 1);
    statLore(v, byLevel(getConfig().tierCapByLevel, level), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PickaxeHardening.Step step = hardening.harden(player, byLevel(getConfig().tierCapByLevel, use.level()),
        byLevel(getConfig().blocksPerStackByLevel, use.level()),
        getConfig().stackDurationMillis, getConfig().effectDurationTicks);
    if (!step.gained()) {
      return Outcome.MISSED;
    }
    NetherKit.layer(player, NetherDeclarations.Layers.BRIMSTONE_CRUST, step.tier(),
        (int) (getConfig().stackDurationMillis / 50L));
    if (step.rose()) {
      int tier = step.tier();
      Loc chest = player.location().add(0D, 1D, 0D);
      cue(chest, new FxCue(NetherDeclarations.Cues.BRIMSTONE_HARDEN, FxArgs.builder().integer("tier", tier).build()),
          FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
          (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_NETHERRACK_BREAK, 0.5F, 0.8F + ((tier - 1) * 0.2F)));
      if (!LayerPort.current().available()) {
        Looks.shell(this, chest, 1.2D, false, 10, new Rgb(150, 60, 30), FxKind.FUNCTIONAL, player);
      }
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Breaking Nether stone builds stacking resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Nether stone breaks per stack, at levels 1, 2 and 3.", impact = "Lower values harden you faster.")
    int[] blocksPerStackByLevel = {4, 3, 2};
    @ConfigDoc(value = "Most Resistance tiers, at levels 1, 2 and 3; Stone Skin reaches 4 at its top level.", impact = "Higher values harden you further on a long dig.")
    int[] tierCapByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long stacks last after the last break, in milliseconds.", impact = "Higher values keep stacks through pauses.")
    long stackDurationMillis = 6000L;
    @ConfigDoc(value = "Resistance length each break refreshes, in ticks.", impact = "Higher values keep the resistance up longer.")
    int effectDurationTicks = 80;
  }
}
