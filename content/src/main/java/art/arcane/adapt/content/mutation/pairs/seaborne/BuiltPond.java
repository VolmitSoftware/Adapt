package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneCatches;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Architect, third ability: fishing in a pond you built rolls bonus catches more often. */
public final class BuiltPond extends PairAbility<BuiltPond.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final List<BlockFace> WALLS = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
      BlockFace.DOWN, BlockFace.UP);

  public BuiltPond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().minimumWaterByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (SeaborneKit.caught(e) == null || level <= 0) {
      return;
    }
    BlockRef water = e.hook().world().blockAt(e.hook().location());
    if (!WATER.equals(water.type())) {
      water = water.relative(BlockFace.DOWN);
    }
    int size = pond(water);
    if (size >= byLevel(getConfig().minimumWaterByLevel, level)) {
      fire(player, null, water.center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double chance = getConfig().baseChance + byLevel(getConfig().bonusByLevel, use.level());
    if (ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    SeaborneCatches.award(player, getConfig().vanillaXp);
    cue(player.location().add(0D, 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.POND_RIPPLE, FxArgs.EMPTY),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 6, 0D, 0.3D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Water blocks of the pond around {@code start} when blocks you placed close it in on every side; 0 otherwise. */
  int pond(BlockRef start) {
    if (!WATER.equals(start.type())) {
      return 0;
    }
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    seen.add(start.pos());
    open.add(start);
    while (!open.isEmpty()) {
      BlockRef water = open.poll();
      for (BlockFace face : WALLS) {
        BlockRef next = water.relative(face);
        if (WATER.equals(next.type())) {
          if (seen.add(next.pos())) {
            if (seen.size() > getConfig().maximumWater) {
              return 0;
            }
            open.add(next);
          }
        } else if (face != BlockFace.UP && !Mutations.farmed(next)) {
          return 0;
        }
      }
    }
    return seen.size();
  }

  @ConfigDescription("Fishing in water closed in on all sides by blocks you placed rolls bonus catches more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus catch chance per catch outside the boost.", impact = "Higher values give more bonus catches in any built pond.")
    double baseChance = 0.1D;
    @ConfigDoc(value = "Points of bonus catch chance a built pond adds at levels 1, 2 and 3.", impact = "Higher values give more bonus catches.")
    double[] bonusByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Fewest water blocks a pond needs at levels 1, 2 and 3.", impact = "Lower values let smaller ponds count.")
    int[] minimumWaterByLevel = {25, 16, 9};
    @ConfigDoc(value = "Most water blocks checked; a bigger body of water is open water, not a pond.", impact = "Higher values let bigger ponds count but cost more to check.")
    int maximumWater = 128;
    @ConfigDoc(value = "Vanilla XP dropped with each bonus catch.", impact = "Higher values give more XP.")
    int vanillaXp = 2;
  }
}
