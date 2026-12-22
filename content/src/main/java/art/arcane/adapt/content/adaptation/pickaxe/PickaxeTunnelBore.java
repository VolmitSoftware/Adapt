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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

public class PickaxeTunnelBore extends SimpleAdaptation<PickaxeTunnelBore.Config> {
  public static final Id ID = Id.adapt("pickaxe/tunnel_bore");
  private static final String PREVIEW = "pickaxe/tunnel_bore";
  private static final Rgb PREVIEW_TINT = new Rgb(190, 190, 200);
  private static final Vec3 ONE = new Vec3(1D, 1D, 1D);
  private static final int PREVIEW_TICKS = 30;
  private static final List<BoreListener> BORE_LISTENERS = new CopyOnWriteArrayList<>();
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

    List<BlockRef> struck = new ArrayList<>(targets.size());
    List<Id> was = new ArrayList<>(targets.size());
    int broken = PickaxeBore.breakTargets(this, player, targets,
        (Id type) -> boreable(player, type, ores) && preference(player, PickaxePreferences.MATERIALS).accepts(type),
        getConfig().durabilityPerBonusBlock, (BlockRef target, int index) -> {
          struck.add(target);
          was.add(target.type());
          if ((index & 1) == 0) {
            cue(target.center(), new FxCue(PickaxesDeclarations.CUE_BORE_CRUMB, FxArgs.builder().id("block", target.type())
                    .vector("direction", facing).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
                (FxEmitter fallback) -> fallback
                .particle(Particles.blockCrack(target.state()), 3, 0, 0, 0, 0.2, 0.0));
          }
        }, (int done) -> bored(player, origin, boreWidth, boreHeight, struck, was));
    if (broken > 0) {
      addStat(player, "pickaxe.tunnel-bore.blocks-bored", broken);
    }
  }

  private static void bored(PlayerRef player, BlockRef origin, int width, int height, List<BlockRef> struck, List<Id> was) {
    List<BlockRef> gone = new ArrayList<>(struck.size());
    for (int i = 0; i < struck.size(); i++) {
      if (!struck.get(i).type().equals(was.get(i))) {
        gone.add(struck.get(i));
      }
    }
    if (gone.isEmpty()) {
      return;
    }
    BlockFace face = PickaxeBore.travel(player.location());
    for (BoreListener listener : BORE_LISTENERS) {
      listener.bored(player, origin, face, width, height);
    }
    PickaxeBores.fire(player, gone);
  }

  /**
   * Bores a tunnel for {@code player} with {@code pickaxe} wherever it sits: {@code length} steps from {@code start}
   * along {@code direction}, one cross-section a tick starting next tick, each {@code width} wide (at most 3) and at
   * least 2 high, rising or falling with the direction's slope; a mostly vertical direction bores a {@code width} by
   * {@code width} shaft. Only stone and deepslate break, each through the region, farmed and protection rules, with
   * Tunnel Bore's durability per block off {@code pickaxe} and its drops left in the world; other cells are passed over.
   * The tunnel ends at the first cell {@code stop} accepts, before the pickaxe would wear out, or when the player
   * leaves the world. Gives no skill XP and reaches no bore listener. False when it cannot start.
   */
  public boolean bore(PlayerRef player, ItemRef pickaxe, Loc start, Vec3 direction, int width, int length,
                      Predicate<BlockRef> stop) {
    if (!player.isOnline() || !ItemKinds.isPickaxe(pickaxe) || length <= 0 || width <= 0 || !direction.isFinite()
        || direction.lengthSquared() <= 0D || !start.world().uid().equals(player.world().uid())) {
      return false;
    }
    List<List<BlockRef>> sections = tunnel(start, direction, Math.min(3, width), length);
    AdaptApi.scheduler().runEntity(player, () -> boreSection(player, pickaxe, start, sections, 0, stop), 1);
    return true;
  }

  /** The tunnel's cross-sections in order, each a list of its cells. */
  static List<List<BlockRef>> tunnel(Loc start, Vec3 direction, int width, int length) {
    double flat = Math.sqrt((direction.x() * direction.x()) + (direction.z() * direction.z()));
    boolean vertical = Math.abs(direction.y()) > flat;
    BlockRef origin = start.world().blockAt(start);
    int low = -((width - 1) / 2);
    int high = width / 2;
    List<List<BlockRef>> sections = new ArrayList<>(length);
    for (int step = 0; step < length; step++) {
      List<BlockRef> section = new ArrayList<>();
      if (vertical) {
        int dy = direction.y() > 0D ? step : -step;
        for (int a = low; a <= high; a++) {
          for (int b = low; b <= high; b++) {
            section.add(origin.relative(a, dy, b));
          }
        }
      } else {
        boolean alongX = Math.abs(direction.x()) > Math.abs(direction.z());
        int forward = alongX ? (direction.x() > 0D ? 1 : -1) : (direction.z() > 0D ? 1 : -1);
        int dy = (int) Math.round(step * direction.y() / flat);
        for (int h = 0; h < Math.max(2, width); h++) {
          for (int w = low; w <= high; w++) {
            section.add(alongX ? origin.relative(step * forward, dy + h, w) : origin.relative(w, dy + h, step * forward));
          }
        }
      }
      sections.add(section);
    }
    return sections;
  }

  private void boreSection(PlayerRef player, ItemRef pickaxe, Loc start, List<List<BlockRef>> sections, int index,
                           Predicate<BlockRef> stop) {
    if (index >= sections.size() || !player.isOnline() || !start.world().uid().equals(player.world().uid())) {
      return;
    }
    int cost = getConfig().durabilityPerBonusBlock;
    for (BlockRef cell : sections.get(index)) {
      Loc location = cell.location();
      if (stop.test(cell) || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(location))) {
        return;
      }
      Id type = cell.type();
      if ((!PickaxeBore.STONE.contains(type) && !PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type))
          || Mutations.farmed(cell) || !canBlockBreak(player, location)) {
        continue;
      }
      if (!BonusBreaks.canCharge(pickaxe, cost)) {
        return;
      }
      BonusBreaks.breakBlockWith(player, cell, pickaxe, cost, BonusBreaks.Drops.WORLD);
    }
    AdaptApi.scheduler().runEntity(player, () -> boreSection(player, pickaxe, start, sections, index + 1, stop), 1);
  }

  /** Hears every Tunnel Bore plane that broke, with its origin, travel direction and size. */
  public static Subscription onBore(BoreListener listener) {
    BORE_LISTENERS.add(listener);
    return () -> BORE_LISTENERS.remove(listener);
  }

  /** Sees a Tunnel Bore plane that broke at least one block. */
  @FunctionalInterface
  public interface BoreListener {
    void bored(PlayerRef player, BlockRef origin, BlockFace face, int width, int height);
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
