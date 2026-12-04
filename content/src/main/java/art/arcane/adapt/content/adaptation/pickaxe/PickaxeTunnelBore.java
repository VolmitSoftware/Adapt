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
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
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
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;

public class PickaxeTunnelBore extends SimpleAdaptation<PickaxeTunnelBore.Config> {
  public static final Id ID = Id.adapt("pickaxe/tunnel_bore");
  private static final String PREVIEW = "pickaxe/tunnel_bore";
  private static final Rgb PREVIEW_TINT = new Rgb(190, 190, 200);
  private static final Vec3 ONE = new Vec3(1D, 1D, 1D);
  private static final int PREVIEW_TICKS = 30;
  public PickaxeTunnelBore() {
    super(ID);
    registerConfiguration(PickaxeTunnelBore.Config.class);
    setIcon(Id.minecraft("cobblestone"));
    setInterval(8123);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_pickaxe"))
        .key("challenge_pickaxe_tunnelbore_10k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_tunnelbore_10k", "pickaxe.tunnel-bore.blocks-bored", 10000, 500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PickaxePreferences.TRIGGER, PickaxePreferences.MATERIALS, PickaxePreferences.SIZE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.GREEN, "", getBoreWidth(level) + "x" + getBoreHeight(level), 2);
    statLore(v, TextFormat.RED, "- ", getConfig().durabilityPerBonusBlock, 3);
  }

  private int getBoreWidth(int level) {
    return level >= 2 ? 3 : 1;
  }

  private int getBoreHeight(int level) {
    return level >= 3 ? 3 : 2;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.block();
    MarkPort marks = MarkPort.current();
    if (!p.isSneaking() || !marks.renders(p) || !PickaxeBore.STONE.contains(block.type())
        || !preference(p, PickaxePreferences.TRIGGER).accepts(true)
        || !preference(p, PickaxePreferences.MATERIALS).accepts(block.type())
        || !ItemKinds.isPickaxe(p.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    PickaxePreferences.Size size = preference(p, PickaxePreferences.SIZE);
    boolean ores = masterworked(p);
    List<BlockRef> targets = PickaxeBore.plane(this, p, block, size.width(getBoreWidth(level)),
        size.height(getBoreHeight(level)), (Id type) -> boreable(p, type, ores));
    marks.clearViewer(PREVIEW, p.uuid());
    MarkStyle style = MarkStyle.outline(PREVIEW_TINT);
    marks.box(PREVIEW, "origin", p, block.location(), ONE, style, PREVIEW_TICKS);
    for (BlockRef target : targets) {
      marks.box(PREVIEW, target.x() + "," + target.y() + "," + target.z(), p, target.location(), ONE, style,
          PREVIEW_TICKS);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    MarkPort.current().clearViewer(PREVIEW, e.player().uuid());
    if (BonusBreaks.isActive(e.player())) {
      return;
    }
    BlockRef block = e.block();
    Id originType = block.type();
    if (!PickaxeBore.STONE.contains(originType)) {
      return;
    }

    PlayerRef p = e.player();
    if (!preference(p, PickaxePreferences.TRIGGER).accepts(p.isSneaking())
        || !preference(p, PickaxePreferences.MATERIALS).accepts(originType)
        || !ItemKinds.isPickaxe(p.inventory().mainHand())) {
      return;
    }

    Adaptation.BlockActionContext context = resolveBlockBreakContext(p, block.location());
    if (context == null) {
      return;
    }

    PickaxePreferences.Size size = preference(p, PickaxePreferences.SIZE);
    int boreWidth = size.width(getBoreWidth(context.level()));
    int boreHeight = size.height(getBoreHeight(context.level()));
    boolean ores = masterworked(p);
    List<BlockRef> targets = PickaxeBore.plane(this, p, block, boreWidth, boreHeight,
        (Id type) -> boreable(p, type, ores));
    if (targets.isEmpty()) {
      return;
    }

    AdaptApi.scheduler().runEntity(
        p,
        () -> breakBorePlane(p, block, originType, boreWidth, boreHeight, targets, ores),
        1
    );
  }

  private void breakBorePlane(PlayerRef player, BlockRef origin, Id originType, int boreWidth,
                              int boreHeight, List<BlockRef> targets, boolean ores) {
    if (!PickaxeBore.ready(this, player, origin, originType)) {
      return;
    }

    Loc center = origin.center();
    Vec3 facing = player.location().direction();
    cue(center, new FxCue(PickaxesDeclarations.CUE_BORE_START, FxArgs.builder().vector("direction", facing)
            .number("radius", 0.9D).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          TradeLooks.fractureRig(this, center.add(facing.multiply(-0.5D)), facing.multiply(-1D), 0.9D, originType, 5, 12,
              FxKind.AESTHETIC, player);
          fallback.sound(Sounds.BLOCK_STONE_BREAK, 0.5f, 0.7f);
        });
    if (boreWidth * boreHeight >= 9) {
      cue(center, new FxCue(PickaxesDeclarations.CUE_BORE_HEAVE, FxArgs.builder().vector("direction", facing).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .particle(Particles.CLOUD, 12, 0, 0.3, 0, 0.5, 0.02)
          .chord(Sounds.BLOCK_GRAVEL_BREAK, 0.6f, 0.5f, Sounds.ENTITY_RAVAGER_STEP, 0.4f, 0.6f));
    }

    int broken = PickaxeBore.breakTargets(this, player, targets,
        (Id type) -> boreable(player, type, ores) && preference(player, PickaxePreferences.MATERIALS).accepts(type),
        getConfig().durabilityPerBonusBlock, (BlockRef target, int index) -> {
          if ((index & 1) == 0) {
            cue(target.center(), new FxCue(PickaxesDeclarations.CUE_BORE_CRUMB, FxArgs.builder().id("block", target.type())
                    .vector("direction", facing).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
                (FxEmitter fallback) -> fallback
                .particle(Particles.blockCrack(target.state()), 3, 0, 0, 0, 0.2, 0.0));
          }
        });
    if (broken > 0) {
      addStat(player, "pickaxe.tunnel-bore.blocks-bored", broken);
    }
  }

  /**
   * Stone always bores; with {@code ores}, a masterworked bore, so does an ore the held pickaxe can harvest, broken
   * through the same bonus break as the stone around it.
   */
  private static boolean boreable(PlayerRef player, Id type, boolean ores) {
    if (PickaxeBore.STONE.contains(type)) {
      return true;
    }
    if (!ores || !PickaxeVein.isOre(type)) {
      return false;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    return state != null && state.isCorrectTool(player.inventory().mainHand());
  }

  @ConfigDescription("Sneak-mine stone-type blocks to bore a tunnel plane oriented by your facing.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Extra pickaxe durability damage taken per bonus block bored.", impact = "Higher values wear the pickaxe out faster while tunnel boring.")
    int durabilityPerBonusBlock = 1;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 3;
    }
  }
}
