package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ranged leading Herbalism, first ability: an arrow that sticks in grass, dirt or farmland plants a sweet berry bush
 * there, as Seed Sower plants, using one sweet berry from your inventory.
 */
public final class BrambleArrow extends PairAbility<BrambleArrow.Config> {
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Set<String> SOIL = Set.of("grass_block", "dirt", "farmland", "coarse_dirt", "rooted_dirt", "podzol");

  public BrambleArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bushAgeByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || e.hitFace() != BlockFace.UP || !SOIL.contains(e.hitBlock().type().path())
        || !e.hitBlock().relative(BlockFace.UP).isAir() || getActiveLevel(player) <= 0
        || (player.gameMode() != GameMode.CREATIVE && !player.inventory().contains(BERRIES, 1))) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef spot = e.hitBlock().relative(BlockFace.UP);
    BlockStateRef bush = AdaptApi.platform().host().items().blockState(BUSH);
    if (bush == null || !spot.isAir() || !canBlockPlace(player, spot.location())) {
      return Outcome.MISSED;
    }
    if (player.gameMode() != GameMode.CREATIVE && player.inventory().removeItem(BERRIES, 1) < 1) {
      return Outcome.MISSED;
    }
    if (e.hitBlock().type().path().equals("farmland")) {
      e.hitBlock().setType(Id.minecraft("dirt"), false);
    }
    spot.setState(bush.with("age", Integer.toString(byLevel(getConfig().bushAgeByLevel, use.level()))), true);
    cue(spot.center(), FxCue.of(RangedPairCues.BRAMBLE_ARROW), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow stuck in grass, dirt or farmland plants a sweet berry bush there from your berries.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Age the bush is planted at, at levels 1, 2 and 3.", impact = "Higher values plant thornier, fruiting bushes.")
    int[] bushAgeByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
