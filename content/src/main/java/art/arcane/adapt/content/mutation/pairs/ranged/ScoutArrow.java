package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ranged leading Discovery, first ability: an arrow that sticks in a block outlines the chests and spawners around it
 * for you, as Keen Eye shows them, and at the top level ores as well.
 */
public final class ScoutArrow extends PairAbility<ScoutArrow.Config> {
  private static final Set<String> CONTAINERS = Set.of("chest", "trapped_chest", "barrel", "spawner", "trial_spawner",
      "ender_chest", "vault");
  private static final Rgb CONTAINER_GOLD = new Rgb(255, 200, 60);

  public ScoutArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().outlineTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef center = e.hitBlock();
    WorldRef world = center.world();
    int radius = byLevel(getConfig().radiusByLevel, use.level());
    int ticks = byLevel(getConfig().outlineTicksByLevel, use.level());
    boolean ores = use.level() >= getConfig().oreLevel;
    int shown = 0;
    for (int dx = -radius; dx <= radius && shown < getConfig().maxOutlines; dx++) {
      for (int dy = -radius; dy <= radius && shown < getConfig().maxOutlines; dy++) {
        for (int dz = -radius; dz <= radius && shown < getConfig().maxOutlines; dz++) {
          BlockRef block = world.blockAt(center.x() + dx, center.y() + dy, center.z() + dz);
          Id type = block.type();
          boolean container = CONTAINERS.contains(type.path());
          if (container || (ores && type.path().endsWith("_ore"))) {
            PickaxeQuarrySense.showOre(this, player, block.location(), type,
                container ? CONTAINER_GOLD : PickaxeQuarrySense.oreColor(type), ticks);
            shown++;
          }
        }
      }
    }
    return shown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("An arrow stuck in a block outlines the chests and spawners near it, and ores at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks around the arrow searched at levels 1, 2 and 3.", impact = "Higher values reveal more but search more blocks.")
    int[] radiusByLevel = {3, 5, 6};
    @ConfigDoc(value = "Ticks the outlines stay at levels 1, 2 and 3.", impact = "Higher values keep the outlines up longer.")
    int[] outlineTicksByLevel = {100, 160, 200};
    @ConfigDoc(value = "Level from which ores are outlined too.", impact = "Lower values show ores sooner.")
    int oreLevel = 3;
    @ConfigDoc(value = "Most outlines one arrow shows.", impact = "Higher values show more of a rich area.")
    int maxOutlines = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_500L, 1_500L};
    }
  }
}
