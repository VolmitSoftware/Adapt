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

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.mutation.pairs.pickaxe.EndStoneRush;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Set;

public class PickaxeObsidianRush extends SimpleAdaptation<PickaxeObsidianRush.Config> {
  private static final Rgb CRYING_TINT = Rgb.of(0x8A2BE2);
  public static final Id ID = Id.adapt("pickaxe/obsidian_rush");
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Set<String> RUSH_PICKAXES = Set.of("diamond_pickaxe", "netherite_pickaxe");
  private static final Id CRYING_OBSIDIAN = Id.minecraft("crying_obsidian");

  private final PickaxeMiningBoost rush = new PickaxeMiningBoost(this, "rush", Attributes.BLOCK_BREAK_SPEED, playerState());

  public PickaxeObsidianRush() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
    registerConfiguration(PickaxeObsidianRush.Config.class);
    setIcon(CRYING_OBSIDIAN);
    setInterval(6233);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(OBSIDIAN)
        .key("challenge_pickaxe_obsidianrush_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_obsidianrush_1k", "pickaxe.obsidian-rush.obsidian-mined", 1000, 500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (getActiveLevel(player.player()) <= 0) {
      AdaptAttributeService.get().removeAll(player.player(), getId().toString());
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.pickaxe.obsidian_rush.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", getAmplifier(level) + 1, 2);
    v.addLore(TextFormat.ITALIC + Text.key("adapt.pickaxe.obsidian_rush.lore3").resolve());
  }

  static int rushAmplifier(int amplifierBase, int maxAmplifier, int level) {
    return Math.min(maxAmplifier, amplifierBase + level);
  }

  static double rushSpeedBonus(int amplifier) {
    return 0.2D * (amplifier + 1);
  }

  private int getAmplifier(int level) {
    return rushAmplifier(getConfig().amplifierBase, getConfig().maxAmplifier, level);
  }

  public static boolean isRushTarget(Id type) {
    return OBSIDIAN.equals(type) || CRYING_OBSIDIAN.equals(type);
  }

  /** A diamond or netherite pickaxe, or a modded pickaxe that mines obsidian. */
  public static boolean isRushPickaxe(ItemRef is) {
    return PickaxeTiers.reaches(is, RUSH_PICKAXES, OBSIDIAN);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    if (!isRushTarget(e.block().type())
        && (!EndStoneRush.END_BLOCKS.contains(e.block().type()) || !masterworked(p))) {
      rush.end(p);
      return;
    }

    if (!isRushPickaxe(p.inventory().mainHand())) {
      return;
    }

    Adaptation.BlockActionContext context = resolveInteractContext(p, e.block().location());
    if (context == null) {
      return;
    }

    int durationTicks = getConfig().durationTicks;
    if (durationTicks <= 0) {
      return;
    }

    if (rush.surge(p, rushSpeedBonus(getAmplifier(context.level())), Borer.duration(this, p, durationTicks))) {
      BlockRef struck = e.block();
      BlockStateRef state = struck.state();
      Vec3 direction = p.location().direction();
      Vec3 face = direction.multiply(-0.5D);
      cue(struck.center(), new FxCue(PickaxesDeclarations.CUE_FRACTURE, FxArgs.builder().flag("surge", true)
              .id("block", struck.type()).vector("direction", direction).build()), FxPriority.TRANSITION,
          FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
              .particle(Particles.blockCrack(state), 4, face.x(), face.y(), face.z(), 0.15D, 0.05D)
              .sound(Id.minecraft("block.glass.hit"), 0.45f, 0.6f));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    BlockRef b = e.block();
    if (!isRushTarget(b.type())) {
      return;
    }

    PlayerRef p = e.player();
    if (!isRushPickaxe(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }

    addStat(p, "pickaxe.obsidian-rush.obsidian-mined", 1);
    boolean crying = CRYING_OBSIDIAN.equals(b.type());
    cue(b.center(), new FxCue(PickaxesDeclarations.CUE_FRACTURE, FxArgs.builder().id("block", b.type())
            .vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.blockCrack(b.state()), 8, 0, 0, 0, 0.2, 0.0);
          if (crying) {
            fallback.dustBurst(CRYING_TINT, 4, 0.2, 1.2f);
          }
          fallback.sound(Sounds.BLOCK_GLASS_BREAK, 0.35f, 0.55f);
        });
  }

  @ConfigDescription("Gain a strong mining speed burst while mining obsidian with a diamond or netherite pickaxe.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Haste-equivalent amplifier added on top of the adaptation level while mining obsidian; each amplifier step adds 20% block break speed.", impact = "Higher values make obsidian mine faster at every level.")
    int amplifierBase = 3;
    @ConfigDoc(value = "Maximum haste-equivalent amplifier this adaptation can grant.", impact = "Higher values allow stronger mining speed at high levels.")
    int maxAmplifier = 7;
    @ConfigDoc(value = "Duration in ticks of the mining speed burst applied when damaging obsidian.", impact = "Higher values keep the burst active longer between swings.")
    int durationTicks = 120;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
