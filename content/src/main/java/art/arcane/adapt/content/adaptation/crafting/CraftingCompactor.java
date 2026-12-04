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

package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;

public class CraftingCompactor extends SimpleAdaptation<CraftingCompactor.Config> {
  public static final Id ID = Id.adapt("crafting/compactor");
  public static final PlayerPreference<CraftingPreferences.Category> MATERIALS = CraftingPreferences.categories("materials", Text.key("adapt.crafting.preferences.craftingcompactor.materials"));
  public static final PlayerPreference<CommonPreferences.Scale> BATCH = CommonPreferences.scale("batch-limit", Text.key("adapt.crafting.preferences.craftingcompactor.batch-limit"));
  public static final PlayerPreference<CraftingPreferences.Reserve> RESERVE = CraftingPreferences.reserve("loose-reserve", Text.key("adapt.crafting.preferences.craftingcompactor.loose-reserve"));

  private static final int COMPACTOR_LEVELS = 1;
  private static final Id AIR = Id.minecraft("air");
  private static final Id CRAFTING_TABLE = Id.minecraft("crafting_table");

  private final Compaction compaction = new Compaction(this);
  private Subscription compactKey = Subscription.NONE;

  public CraftingCompactor() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_block"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_block"))
        .key("challenge_crafting_compactor_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_block"))
            .key("challenge_crafting_compactor_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_crafting_compactor_1k", "crafting.compactor.blocks-compacted", 1000, 400);
    registerMilestone("challenge_crafting_compactor_10k", "crafting.compactor.blocks-compacted", 10000, 1500);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MATERIALS, BATCH, RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + TextFormat.GRAY + Text.key("adapt.crafting.compactor.lore1").resolve());
    statLore(v, Compaction.materialsCovered(), 2);
    v.addLore(TextFormat.YELLOW + "* " + TextFormat.GRAY + Text.key("adapt.crafting.compactor.lore3").resolve());
  }


  @Override
  protected void onRuntimeActivated() {
    compactKey = BindingRoute.on(this, CraftingDeclarations.BIND_COMPACT, (PlayerRef p) -> pressed(p, false));
  }

  @Override
  public void unregister() {
    compactKey.cancel();
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerSwapHandItemsEvent e) {
    if (!BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_COMPACT)) {
      return;
    }
    if (pressed(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean pressed(PlayerRef p, boolean gesture) {
    int level = getActiveLevel(p);
    BlockRef targetBlock = p.targetBlock(5);
    Id targetType = targetBlock == null ? AIR : targetBlock.type();
    boolean defaultInventoryView = !p.hasOpenContainer();
    boolean sneaking = !gesture || p.isSneaking();
    if (!isActivation(sneaking, level, defaultInventoryView, targetType)) {
      return masterworked(p) && isActivation(sneaking, level, defaultInventoryView, CRAFTING_TABLE) && compactInHand(p);
    }

    int blocks = compaction.compact(p);
    if (blocks > 0) {
      addStat(p, "crafting.compactor.blocks-compacted", blocks);
      Loc chest = p.location().add(0, 1, 0);
      Vec3 table = targetBlock.location().add(0.5D, 1D, 0.5D).position().subtract(chest.position());
      cue(chest, new FxCue(CraftingDeclarations.CUE_COMPACT, FxArgs.builder().integer("blocks", blocks).vector("table", table)
              .build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
          (FxEmitter fx) -> fx
              .particle(Particles.CRIT, Math.min(12, 3 + blocks), 0, 0.2D, 0, 0.25D, 0.15D)
              .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
    } else {
      CraftingRefusals.refuse(this, p, CraftingRefusals.NOTHING_TO_COMPACT);
    }
    return true;
  }

  /**
   * Masterwork: compacts with no Crafting Table in sight. True only when something compacted, so an empty press away
   * from a table leaves the vanilla hand swap alone.
   */
  private boolean compactInHand(PlayerRef p) {
    int blocks = compaction.compact(p);
    if (blocks <= 0) {
      return false;
    }
    addStat(p, "crafting.compactor.blocks-compacted", blocks);
    cue(p.location().add(0, 1, 0), new FxCue(CraftingDeclarations.CUE_COMPACT, FxArgs.builder().integer("blocks", blocks)
            .vector("direction", p.location().direction()).flag("hand", true).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, Math.min(12, 3 + blocks), 0, 0.2D, 0, 0.25D, 0.15D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
    return true;
  }

  static boolean isActivation(boolean sneaking, int activeLevel, boolean defaultInventoryView, Id targetType) {
    return sneaking
        && activeLevel > 0
        && defaultInventoryView
        && CRAFTING_TABLE.equals(targetType);
  }

  @ConfigDescription("Sneak and swap hands while aiming at a Crafting Table to compact full stacks of ingots, gems, and raw ores into blocks.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      baseCost = 1;
      costFactor = 1;
      maxLevel = COMPACTOR_LEVELS;
      initialCost = 1;
    }
  }
}
