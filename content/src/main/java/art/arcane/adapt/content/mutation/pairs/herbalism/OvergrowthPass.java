package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Architect, first ability: a Spore Bloom also weathers the blocks you placed nearby, turning stone
 * and cobble mossy and hanging vines under them. Only your own placements change.
 */
public final class OvergrowthPass extends PairAbility<OvergrowthPass.Config> {
  private static final Id VINE = Id.minecraft("vine");
  private static final Map<Id, Id> MOSSY = Map.of(
      Id.minecraft("cobblestone"), Id.minecraft("mossy_cobblestone"),
      Id.minecraft("stone_bricks"), Id.minecraft("mossy_stone_bricks"),
      Id.minecraft("cobblestone_wall"), Id.minecraft("mossy_cobblestone_wall"),
      Id.minecraft("stone_brick_wall"), Id.minecraft("mossy_stone_brick_wall"));
  private static final int TRACKED_PLACEMENTS = 512;
  private final PlayerPlacements placements = new PlayerPlacements("overgrowth-placements", TRACKED_PLACEMENTS);

  public OvergrowthPass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mossy_cobblestone"));
    requires(HerbalismSporeBloom.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().vineChanceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void placed(BlockPlaceEvent e) {
    if (MOSSY.containsKey(e.block().type()) && getActiveLevel(e.player()) > 0) {
      placements.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0) {
      HerbalismBlooms.whenBloomed(e, (BlockRef floor) -> fire(player, null, floor.center(), false, floor));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placements.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef floor = context(BlockRef.class);
    PlayerRef player = use.player();
    if (floor == null) {
      return Outcome.MISSED;
    }
    double vineChance = byLevel(getConfig().vineChanceByLevel, use.level());
    List<BlockRef> owned = placements.near(player, floor.world(), floor.pos(), byLevel(getConfig().radiusByLevel, use.level()),
        (BlockRef block) -> MOSSY.containsKey(block.type()));
    int weathered = 0;
    for (BlockRef block : owned) {
      if (weathered >= getConfig().maxBlocks || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
        continue;
      }
      Id mossy = MOSSY.get(block.type());
      block.setType(mossy, true);
      HerbalismSporeBloom.creep(this, player, block, mossy);
      weathered++;
      BlockRef below = block.relative(0, -1, 0);
      if (below.isAir() && ThreadLocalRandom.current().nextDouble() < vineChance
          && HerbalismGrowthPulses.mayGrow(this, player, below)) {
        below.setType(VINE, false);
        below.setState(below.state().with("up", "true"), false);
      }
      cue(block.center(), new FxCue(Id.adapt("herbalism/moss_creep"), FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
              .particle(Particles.SPORE_BLOSSOM_AIR, 3, 0, 0.3D, 0, 0.3D, 0.01D));
    }
    if (weathered <= 0) {
      return Outcome.MISSED;
    }
    fx(floor.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.6F, 0.8F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Spore Bloom turns the stone and cobble you placed nearby mossy and hangs vines under it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the weathering around the bloom at levels 1, 2 and 3, in blocks.", impact = "Higher values weather more of a build at once.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Chance a weathered block with air under it grows a hanging vine at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values hang more vines.")
    double[] vineChanceByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most blocks one bloom weathers.", impact = "Lower values keep each bloom's work small.")
    int maxBlocks = 128;
  }
}
