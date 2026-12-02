package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ranged leading Herbalism, second ability: an arrow fired with a flower in the off hand bursts in pollen where it
 * lands, as Bee Shepherd's pulse does, growing the crops around it a stage.
 */
public final class PollenArrow extends PairAbility<PollenArrow.Config> {
  private static final ProjectileMemo<Boolean> POLLEN = ProjectileMemo.create();
  private static final Set<String> FLOWERS = Set.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet",
      "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley",
      "torchflower", "sunflower", "lilac", "rose_bush", "peony", "wither_rose", "pitcher_plant", "open_eyeblossom",
      "closed_eyeblossom");
  private static final Set<String> CROPS = Set.of("wheat", "carrots", "potatoes", "beetroots", "nether_wart", "melon_stem",
      "pumpkin_stem", "sweet_berry_bush", "cocoa", "torchflower_crop", "pitcher_crop");

  public PollenArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dandelion"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    ItemRef off = player == null ? null : player.inventory().offHand();
    if (off != null && !off.isEmpty() && FLOWERS.contains(off.type().path()) && getActiveLevel(player) > 0) {
      POLLEN.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = POLLEN.has(e.projectile()) && !e.isCancelled() ? ArrowShots.owner(e.projectile(), getConfig().projectiles) : null;
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    POLLEN.remove(e.projectile());
    fire(player, null, e.projectile().location(), false, e.projectile().location());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null) {
      return Outcome.MISSED;
    }
    WorldRef world = at.world();
    int radius = byLevel(getConfig().radiusByLevel, use.level());
    int grown = 0;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          BlockStateRef state = block.state();
          if (CROPS.contains(block.type().path()) && state.age() < state.maxAge() && canBlockPlace(use.player(), block.location())) {
            block.setState(state.with("age", Integer.toString(Math.min(state.maxAge(), state.age() + getConfig().stages))), true);
            grown++;
            cue(block.center(), FxCue.of(RangedPairCues.POLLEN_GROW), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
                (FxEmitter emitter) -> {
                });
          }
        }
      }
    }
    if (grown <= 0) {
      return Outcome.MISSED;
    }
    int puffs = 10 + grown;
    cue(at, new FxCue(RangedFidelity.CUE_POLLEN_ARROW, FxArgs.builder().number("radius", radius).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.SPORE_BLOSSOM_AIR, puffs, radius * 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow fired with a flower in the off hand bursts in pollen, growing the crops around where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks around the landing that crops grow in at levels 1, 2 and 3.", impact = "Higher values grow wider fields.")
    int[] radiusByLevel = {3, 4, 5};
    @ConfigDoc(value = "Growth stages each crop gains.", impact = "Higher values ripen crops faster.")
    int stages = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
