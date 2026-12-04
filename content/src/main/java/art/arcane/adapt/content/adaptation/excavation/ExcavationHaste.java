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

package art.arcane.adapt.content.adaptation.excavation;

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
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ExcavationHaste extends SimpleAdaptation<ExcavationHaste.Config> {
  private static final Rgb TIER_GOLD = new Rgb(250, 214, 90);
  public static final Id ID = Id.adapt("excavation/haste");
  public static final PlayerPreference<CommonPreferences.Scale> TIER = CommonPreferences.scale("tier", Text.key("adapt.excavation.preferences.excavationhaste.tier"));

  private final ExcavationHasteBoost haste = new ExcavationHasteBoost(this, playerState(), playerState());
  private final Map<UUID, Streak> streaks = playerState();

  /** A masterworked player's unbroken dig: blocks dug in a row and when the last one broke. */
  private record Streak(int blocks, long last) {
  }

  public ExcavationHaste() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
    registerConfiguration(ExcavationHaste.Config.class);
    setIcon(Id.minecraft("golden_pickaxe"));
    setInterval(4388);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_shovel"))
        .key("challenge_excavation_haste_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_shovel"))
            .key("challenge_excavation_haste_50k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_excavation_haste_5k", "excavation.haste.blocks-while-hasted", 5000, 400);
    registerMilestone("challenge_excavation_haste_50k", "excavation.haste.blocks-while-hasted", 50000, 1500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }


  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    streaks.remove(player.uuid());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TIER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.excavation.haste.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", level, 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    BlockActionContext context = resolveInteractContext(p, e.block().location());
    if (context == null) {
      return;
    }

    int level = Math.max(1, (int) Math.floor(context.level() * preference(p, TIER).multiplier()));
    if (masterworked(p)) {
      level += streakSteps(p.uuid(), System.currentTimeMillis());
    }
    haste.apply(p, e.block(), level, getHasteDurationTicks());
    chips(this, p, e.block());
    addStat(p, "excavation.haste.blocks-while-hasted", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    if (e.protectionProbe() || !ItemKinds.isShovel(p.inventory().mainHand())
        || !ExcavationBlocks.isShovelable(e.block().type()) || !masterworked(p)) {
      return;
    }
    long now = System.currentTimeMillis();
    Streak streak = streaks.get(p.uuid());
    int blocks = streak != null && now - streak.last() <= getConfig().masterworkPauseMillis ? streak.blocks() + 1 : 1;
    streaks.put(p.uuid(), new Streak(blocks, now));
  }

  /** Tiers the unbroken dig adds: one per block dug in a row after the first, up to the cap; none after a pause. */
  private int streakSteps(UUID player, long now) {
    Streak streak = streaks.get(player);
    if (streak == null || now - streak.last() > getConfig().masterworkPauseMillis) {
      return 0;
    }
    return Math.max(0, Math.min(getConfig().masterworkMaxStreakTiers, streak.blocks() - 1));
  }

  private int getHasteDurationTicks() {
    return Math.max(40, Math.min(20 * 30, getConfig().hasteDurationTicks));
  }

  static void onsetFx(Adaptation<?> owner, Loc eye, PlayerRef cause) {
    ExcavationFidelity.cue(owner, eye, "haste_onset", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> {
          Looks.gatherRig(owner, eye.add(0D, -1.6D, 0D), 0.6D, 1.4D, 8, fx.color(), FxKind.AESTHETIC, cause);
          fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, 1.6f);
        });
  }

  static void tierUpFx(Adaptation<?> owner, Loc center, PlayerRef cause) {
    ExcavationFidelity.cue(owner, center, "haste_tier", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter emitter) -> {
          TradeLooks.pingRig(owner, center, 0.3D, 0.9D, 10, TIER_GOLD, FxKind.AESTHETIC, cause);
          emitter.chord(Sounds.BLOCK_NOTE_BLOCK_BELL, 0.4f, 1.2f, Sounds.BLOCK_NOTE_BLOCK_BELL, 0.4f, 1.5f);
        });
  }

  /** Soil chips in the dug block's colour spray off the face the shovel works, where clients play the cue. */
  static void chips(Adaptation<?> owner, PlayerRef p, BlockRef block) {
    Loc center = block.center();
    Loc eye = p.eyeLocation();
    Vec3 toward = eye.position().subtract(center.position());
    Vec3 face = toward.lengthSquared() < 1.0E-6 ? new Vec3(0D, 0.5D, 0D) : toward.normalize().multiply(0.55D);
    ExcavationFidelity.cue(owner, center.add(face), "haste_chips",
        FxArgs.builder().color("tint", ExcavationFidelity.soilTint(block.type())).vector("direction", face.normalize()).build(),
        FxPriority.AMBIENT,
        FxKind.AESTHETIC, p, (FxEmitter ignored) -> {
        });
  }

  @ConfigDescription("Gain Haste while excavating blocks.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Duration in ticks that Hasty Excavator remains active after mining begins.", impact = "Longer durations prevent mining progress from repeatedly changing speed during slow block breaks and are clamped between 40 and 600 ticks.")
    int hasteDurationTicks = 100;
    @ConfigDoc(value = "Most extra haste tiers a masterworked unbroken dig adds, one per block dug in a row.", impact = "Higher values let long digs get faster.")
    int masterworkMaxStreakTiers = 4;
    @ConfigDoc(value = "Milliseconds without a dug block that end a masterworked dig streak.", impact = "Higher values forgive longer pauses.")
    long masterworkPauseMillis = 1500L;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
