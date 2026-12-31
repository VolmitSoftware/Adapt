package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pickaxes leading Discovery, third ability: breaking into a cave reads its shape for you. The exposed ore, lava
 * pools, water pools and the lips of long drops are outlined, nearest first, from the break outward.
 */
public final class CaveMap extends PairAbility<CaveMap.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id WATER = Id.minecraft("water");
  private static final Id WHITE_GLASS = Id.minecraft("white_stained_glass");
  private static final Id BLUE_GLASS = Id.minecraft("blue_stained_glass");
  private static final Id STEP = Id.minecraft("block.amethyst_cluster.step");
  private static final int MAX_SCAN_SAMPLES = 2048;
  private static final int[][] NEIGHBOURS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
  private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

  public CaveMap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level)), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || getActiveLevel(player) <= 0) {
      return;
    }
    PickaxeSignals.clearShown(this, e);
    if (!PickaxeSignals.ownNaturalBreak(e) || !opensCave(e.block())) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  /** Whether the broken block touches at least the configured number of connected cave air blocks. */
  private boolean opensCave(BlockRef broken) {
    Config config = getConfig();
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    seen.add(broken);
    queue.add(broken);
    int found = 0;
    int checks = 0;
    while (!queue.isEmpty() && checks < config.connectChecks) {
      BlockRef from = queue.poll();
      for (int[] side : NEIGHBOURS) {
        BlockRef next = from.relative(side[0], side[1], side[2]);
        if (checks >= config.connectChecks || !seen.add(next)) {
          continue;
        }
        checks++;
        if (caveAir(next.type())) {
          if (++found >= config.minCaveAir) {
            return true;
          }
          queue.add(next);
        }
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent event = context(BlockBreakEvent.class);
    Loc at = use.at();
    if (event == null || at == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config config = getConfig();
    int level = use.level();
    int radius = byLevel(config.radiusByLevel, level);
    int ticks = byLevel(config.ticksByLevel, level);
    BlockScan.around(at)
        .radius(radius)
        .denseRadius(Math.min(config.denseRadius, radius))
        .maxSamples(Math.min(MAX_SCAN_SAMPLES, Math.max(1, config.maxBlockChecks)))
        .maxResults(Math.max(1, config.markers))
        .matchingBlocks(this::marks)
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isOnline() && player.world().uid().equals(result.world().uid())) {
            outline(player, result.world(), result.matches(), radius, ticks);
          }
        }))
        .build()
        .submit(this, player.uuid());
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(at, new FxCue(PickaxesDeclarations.CUE_CAVE_MAP, FxArgs.builder().number("radius", radius)
            .integer("fade", config.fadeTicks).build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, 14, 0, 0.5D, 0, 0.6D, 0.2D)
            .sound(STEP, 0.7F, 1.2F));
    return Outcome.QUIET;
  }

  private boolean caveAir(Id type) {
    for (String kind : getConfig().caveAirKinds) {
      if (type.path().equals(kind)) {
        return true;
      }
    }
    return false;
  }

  /** Whether a sampled block is worth a marker: exposed ore, a lava or water pool surface, or the lip of a drop. */
  private boolean marks(BlockRef block) {
    Id type = block.type();
    if (PickaxeVein.isOre(type)) {
      return exposed(block);
    }
    if (type.equals(LAVA) || type.equals(WATER)) {
      return block.relative(0, 1, 0).isAir();
    }
    return type.isAir() && lip(block);
  }

  private static boolean exposed(BlockRef ore) {
    return ore.relative(0, 1, 0).isAir() || ore.relative(0, -1, 0).isAir() || ore.relative(1, 0, 0).isAir()
        || ore.relative(-1, 0, 0).isAir() || ore.relative(0, 0, 1).isAir() || ore.relative(0, 0, -1).isAir();
  }

  /** Open air with a ledge beside it and nothing under it for more than the drop depth. */
  private boolean lip(BlockRef air) {
    if (!air.relative(0, -1, 0).isAir() || !ledgeBeside(air)) {
      return false;
    }
    for (int depth = 2; depth <= getConfig().dropDepth + 1; depth++) {
      if (!air.relative(0, -depth, 0).isAir()) {
        return false;
      }
    }
    return true;
  }

  private static boolean ledgeBeside(BlockRef air) {
    for (int[] side : SIDES) {
      BlockRef next = air.relative(side[0], 0, side[2]);
      if (next.isAir() && !next.relative(0, -1, 0).isAir()) {
        return true;
      }
    }
    return false;
  }

  private void outline(PlayerRef player, WorldRef world, List<BlockScan.Match> matches, int radius, int ticks) {
    for (BlockScan.Match match : matches) {
      if (!match.supplied() && !world.blockAt(match.x(), match.y(), match.z()).type().equals(match.block())) {
        continue;
      }
      Loc spot = new Loc(world, match.x(), match.y(), match.z());
      Runnable show = () -> {
        if (player.isOnline()) {
          PickaxeQuarrySense.showOre(this, player, spot, display(match.block()), color(match.block()), ticks);
        }
      };
      int delay = (int) Math.round(Math.min(1D, Math.sqrt(match.distanceSquared()) / radius) * getConfig().fadeTicks);
      if (delay > 0) {
        AdaptApi.scheduler().runAt(spot, show, delay);
      } else {
        AdaptApi.scheduler().runAt(spot, show);
      }
    }
  }

  /** The block a marker is drawn as: ore and lava as themselves, a drop lip white, water blue. */
  static Id display(Id block) {
    if (block.isAir()) {
      return WHITE_GLASS;
    }
    return block.equals(WATER) ? BLUE_GLASS : block;
  }

  static Rgb color(Id block) {
    if (block.isAir()) {
      return SkillMaterial.UNARMED_WARM_WHITE;
    }
    if (block.equals(LAVA)) {
      return SkillMaterial.TRAGOUL_BLOOD;
    }
    if (block.equals(WATER)) {
      return SkillMaterial.SEABORNE_WATER;
    }
    return PickaxeQuarrySense.oreColor(block);
  }

  @ConfigDescription("Breaking into a cave outlines its exposed ore, lava, deep drops and water for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the break that are read, at levels 1, 2 and 3.", impact = "Higher values map more of the cave.")
    int[] radiusByLevel = {16, 24, 32};
    @ConfigDoc(value = "Ticks the outlines stay shown, at levels 1, 2 and 3.", impact = "Higher values keep the map lit longer.")
    int[] ticksByLevel = {160, 240, 320};
    @ConfigDoc(value = "Most markers one map shows, nearest first.", impact = "Higher values show more of the cave at once.")
    int markers = 48;
    @ConfigDoc(value = "Block names, vanilla or modded, that count as cave air when a break is checked for a cave.", impact = "Adding a block lets a cave made of it count; removing cave_air stops carved caves counting.")
    String[] caveAirKinds = {"cave_air"};
    @ConfigDoc(value = "Connected cave air blocks a broken block must touch to count as a breakthrough.", impact = "Higher values ignore small pockets.")
    int minCaveAir = 8;
    @ConfigDoc(value = "Blocks read while counting the connected cave air.", impact = "Higher values count larger caves but read more blocks.")
    int connectChecks = 32;
    @ConfigDoc(value = "Blocks of air under a ledge before it counts as a drop.", impact = "Higher values mark only deeper drops.")
    int dropDepth = 6;
    @ConfigDoc(value = "World blocks the map reads, matching Quarry Sense's own budget.", impact = "Higher values find more but cost more; capped at 2048.")
    int maxBlockChecks = 2048;
    @ConfigDoc(value = "Radius around the break read block by block before the rest of the budget is spread out.", impact = "Higher values favor what is close.")
    int denseRadius = 6;
    @ConfigDoc(value = "Ticks the outlines take to spread from the break to the edge of the map.", impact = "Higher values spread the map more slowly.")
    int fadeTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
