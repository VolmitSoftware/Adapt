/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

public class PickaxeStoneSkin extends SimpleAdaptation<PickaxeStoneSkin.Config> {
  private static final Rgb STONE = new Rgb(150, 146, 138);
  public static final Id ID = Id.adapt("pickaxe/stone_skin");
  private static final Set<Id> STONE_BLOCKS = Set.of(
      Id.minecraft("stone"), Id.minecraft("cobblestone"), Id.minecraft("mossy_cobblestone"),
      Id.minecraft("deepslate"), Id.minecraft("cobbled_deepslate"), Id.minecraft("tuff"),
      Id.minecraft("calcite"), Id.minecraft("andesite"), Id.minecraft("diorite"), Id.minecraft("granite"));
  private final PickaxeHardening hardening = new PickaxeHardening(this, playerState());

  public PickaxeStoneSkin() {
    super(ID);
    registerConfiguration(PickaxeStoneSkin.Config.class);
    setIcon(Id.minecraft("stone"));
    setInterval(5377);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("stone"))
        .key("challenge_pickaxe_stoneskin_10k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_stoneskin_10k", "pickaxe.stone-skin.stacks-gained", 10000, 500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.pickaxe.stone_skin.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", getTierCap(level), 2);
  }

  private int getTierCap(int level) {
    return Math.min(level, getConfig().maxAmplifier + 1);
  }

  /**
   * Adds {@code stacks} mined-block stacks that last {@code lifeMillis}, reaching at least tier {@code minTierCap} even
   * without Stone Skin learned, or Stone Skin's own cap when that is higher.
   */
  public void add(PlayerRef player, int stacks, int minTierCap, long lifeMillis) {
    int level = getActiveLevel(player);
    int cap = Math.max(minTierCap, level > 0 ? getTierCap(level) : 0);
    if (cap <= 0) {
      return;
    }
    for (int i = 0; i < stacks; i++) {
      hardening.harden(player, cap, getConfig().blocksPerStack, lifeMillis, getConfig().effectDurationTicks);
    }
  }

  /**
   * Adds {@code stacks} mined-block stacks up to Stone Skin's cap, or Eternal Pick's when only that carries Stone Skin;
   * returns the live stacks afterwards, 0 when neither is held.
   */
  public static int addStacks(PlayerRef player, int stacks) {
    PickaxeStoneSkin skin = registered();
    int level = skin == null ? 0 : skin.getActiveLevel(player);
    if (level > 0) {
      for (int i = 0; i < stacks; i++) {
        skin.hardening.harden(player, skin.getTierCap(level), skin.getConfig().blocksPerStack,
            skin.getConfig().stackDurationMs, skin.getConfig().effectDurationTicks);
      }
      return skin.hardening.stacks(player);
    }
    EternalPick eternal = eternal();
    return eternal == null ? 0 : eternal.addStacks(player, stacks);
  }

  /**
   * Empties the player's Stone Skin from both Stone Skin and Eternal Pick and takes off its Resistance; mining builds it
   * again. An Eternal Pick keep flag saves that upgrade's stacks and the Resistance once.
   */
  public static void spend(PlayerRef player) {
    PickaxeStoneSkin skin = registered();
    if (skin != null) {
      skin.hardening.clear(player);
    }
    EternalPick eternal = eternal();
    if (eternal == null || eternal.spend(player)) {
      PickaxeHardening.unresist(player);
    }
  }

  /** The player's live mined-block stacks, the higher of Stone Skin's and Eternal Pick's. */
  public static int stacks(PlayerRef player) {
    PickaxeStoneSkin skin = registered();
    EternalPick eternal = eternal();
    return Math.max(skin == null ? 0 : skin.hardening.stacks(player), eternal == null ? 0 : eternal.hardening.stacks(player));
  }

  /** The player's live Stone Skin tier, 0 to 4, from Stone Skin or Eternal Pick. */
  public static int tier(PlayerRef player) {
    PickaxeStoneSkin skin = registered();
    EternalPick eternal = eternal();
    return Math.max(skin == null ? 0 : skin.hardening.tier(player), eternal == null ? 0 : eternal.tier(player));
  }

  private static @Nullable PickaxeStoneSkin registered() {
    return AdaptApi.content().adaptation(ID).filter(PickaxeStoneSkin.class::isInstance).map(PickaxeStoneSkin.class::cast)
        .orElse(null);
  }

  private static @Nullable EternalPick eternal() {
    return AdaptApi.content().adaptation(EternalPick.ID).filter(EternalPick.class::isInstance).map(EternalPick.class::cast)
        .orElse(null);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    if (!STONE_BLOCKS.contains(block.type())) {
      return;
    }

    PlayerRef p = e.player();
    if (!ItemKinds.isPickaxe(p.inventory().mainHand())
        || (masterworked(p) ? Mutations.farmed(block) : PickaxeHardening.ignores(p, block))) {
      return;
    }

    Adaptation.BlockActionContext context = resolveBlockBreakContext(p, block.location());
    if (context == null) {
      return;
    }

    PickaxeHardening.Step step = hardening.harden(p, getTierCap(context.level()), getConfig().blocksPerStack,
        getConfig().stackDurationMs, getConfig().effectDurationTicks);
    if (step.gained()) {
      addStat(p, "pickaxe.stone-skin.stacks-gained", 1);
    }
    int tier = step.tier();
    if (tier > 0 && step.rose()) {
      cue(p.location().add(0, 1, 0), new FxCue(PickaxesDeclarations.CUE_SKIN_STACK, FxArgs.builder().integer("tier", tier)
              .build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> {
        Looks.shellRig(this, p.location(), 1.0D + (tier * 0.1D), true, 12, STONE, FxKind.FUNCTIONAL, p);
        fallback.sound(Sounds.BLOCK_STONE_PLACE, 0.5f, 0.8f + ((tier - 1) * 0.2f));
      });
      if (step.reachedCap()) {
        cue(p.location(), new FxCue(PickaxesDeclarations.CUE_SKIN_CAP, FxArgs.EMPTY), FxPriority.TRANSITION,
            FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> {
          Looks.waveRig(this, p.location(), 0.3D, 1.1D, 8, STONE, FxKind.FUNCTIONAL, p);
          fallback.sound(Sounds.BLOCK_ANCIENT_DEBRIS_PLACE, 0.4f, 0.9f);
        });
      }
    }
  }

  @ConfigDescription("Breaking stone-type blocks builds short-lived stacking damage resistance.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Stone blocks that must be broken to gain one resistance tier.", impact = "Higher values make resistance tiers slower to build.")
    int blocksPerStack = 4;
    @ConfigDoc(value = "Milliseconds before built stacks expire without mining.", impact = "Higher values keep stacks alive longer between breaks.")
    long stackDurationMs = 6000;
    @ConfigDoc(value = "Duration in ticks of the applied resistance effect.", impact = "Higher values keep the resistance active longer after each break.")
    int effectDurationTicks = 80;
    @ConfigDoc(value = "Maximum resistance amplifier this adaptation can reach.", impact = "Higher values allow stronger damage reduction at max stacks.")
    int maxAmplifier = 3;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
