package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What the Excavation ability tests share: learning a parent, hostiles that report hits, digs, clods and shafts. */
final class Ground {
  static final Id SNOWBALL = Id.minecraft("snowball");

  private Ground() {
  }

  /** Learns the Excavation adaptation of {@code type} at {@code level}. */
  static <A extends Adaptation<?>> A learn(SignatureBench bench, String skill, Class<A> type, int level) {
    A adaptation = bench.registry.getSkill(skill).getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  static <A extends Adaptation<?>> A learn(SignatureBench bench, Class<A> type, int level) {
    return learn(bench, "excavation", type, level);
  }

  /** Sets a parent's config field, for parents whose config the test kit cannot reach, such as tool costs. */
  static void configure(Adaptation<?> adaptation, String field, Object value) {
    try {
      Object config = adaptation.getConfig();
      Class<?> type = config.getClass();
      while (type != null) {
        try {
          Field found = type.getDeclaredField(field);
          found.setAccessible(true);
          found.set(config, value);
          return;
        } catch (NoSuchFieldException missing) {
          type = type.getSuperclass();
        }
      }
      throw new AssertionError("No config field " + field);
    } catch (IllegalAccessException error) {
      throw new AssertionError(error);
    }
  }

  /** The registered Excavation adaptation of {@code type}. */
  static <A extends Adaptation<?>> A find(SignatureBench bench, Class<A> type) {
    return bench.registry.getSkill("excavation").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
  }

  /**
   * Learns {@code parents} at their levels, mutates the pair, learns the ability, then frees Clod Hurler from its
   * cooldown. A mutation unlearns the parents' originals down to their free level and reloads their configs, so they
   * are learned before it and tuned after it.
   */
  static void setUp(SignatureBench bench, String partner, AbilitySlot slot, int level, Map<Class<? extends Adaptation<?>>, Integer> parents) {
    for (Map.Entry<Class<? extends Adaptation<?>>, Integer> parent : parents.entrySet()) {
      learn(bench, parent.getKey(), parent.getValue());
    }
    if (level > 0) {
      bench.ability("excavation", partner, slot, level);
    } else {
      bench.kit.mutate("excavation", partner);
    }
  }

  /**
   * Gives the mutated player Landshaper, which carries Burrow, Tunneler and Hasty Excavator inside a mutation, free of
   * shovel wear and of its shaft cooldown, since the test kit gives shovels no durability.
   */
  static Landshaper landshaper(SignatureBench bench) {
    Landshaper landshaper = bench.upgrade("excavation", Landshaper.class, 1);
    configure(landshaper, "durabilityCostPerBlock", 0);
    configure(landshaper, "shaftCooldownMillis", 0D);
    return landshaper;
  }

  /** Sneak-digs the block at (0, 60, 0) with the held shovel, sinking Landshaper's shaft, and waits it out. */
  static void sink(SignatureBench bench) {
    bench.player.setSneaking(true);
    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, 60, 0));
    bench.advance(Burrows.SETTLE_TICKS + 20);
  }

  /** Sets up the pair with Clod Hurler at the top level and returns a zombie in its range. */
  static FakeLiving clods(SignatureBench bench, String partner, AbilitySlot slot, int level) {
    setUp(bench, partner, slot, level, Map.of(ExcavationClodHurler.class, 5));
    return hostile(bench, find(bench, ExcavationClodHurler.class), 0.5D, 61D, 9.5D);
  }

  /** Digs {@code block} at (0, 60, 1) and lands the clod it throws on {@code target}, then lets the hit resolve. */
  static void clodAt(SignatureBench bench, FakeLiving target, String block) {
    int before = balls(bench).size();
    dig(bench, 0, 60, 1, block);
    List<ProjectileRef> thrown = balls(bench);
    assertThat(thrown).hasSize(before + 1);
    bench.adapt.post(new ProjectileHitEvent(thrown.get(thrown.size() - 1), target, null, null));
    bench.advance(20);
  }

  /** A zombie that fires player-attack damage events through Adapt when the player hurts it, as a server does. */
  static FakeLiving hostile(SignatureBench bench, Adaptation<?> probe, double x, double y, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, probe, Id.minecraft("zombie"),
        new Loc(bench.world, x, y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    return bench.world.add(zombie);
  }

  static FakeItem shovel() {
    return FakeItem.tool("iron_shovel", 250);
  }

  /** Sets {@code type} at the block and breaks it as the player, through the protection check like a server. */
  static BlockRef dig(SignatureBench bench, int x, int y, int z, String type) {
    BlockRef block = bench.world.set(x, y, z, type).blockAt(x, y, z);
    bench.platform.protection().attemptBreak(bench.player, block);
    return block;
  }

  static List<ProjectileRef> balls(SignatureBench bench) {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  static ProjectileRef onlyBall(SignatureBench bench) {
    List<ProjectileRef> found = balls(bench);
    assertThat(found).hasSize(1);
    return found.get(0);
  }

  /** A column of {@code type} from {@code top} down to {@code bottom}, walled with stone, on a stone floor. */
  static void column(SignatureBench bench, int x, int z, int top, int bottom, String type) {
    for (int y = bottom - 1; y <= top; y++) {
      bench.world.set(x, y, z, y < bottom ? "stone" : type);
      for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
        bench.world.set(x + face.dx(), y, z + face.dz(), "stone");
      }
    }
  }

  /** The player sneak right-clicks the top of {@code block} with the held item. */
  static PlayerInteractEvent sneakUse(SignatureBench bench, BlockRef block) {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** The player sneak right-clicks the air with the held item. */
  static PlayerInteractEvent sneakUseAir(SignatureBench bench) {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** The player sneak right-clicks the air as Paper posts it when its ray ends on a block: that block's use denied. */
  static PlayerInteractEvent sneakUseDeniedBlock(SignatureBench bench, UseResult useItem) {
    bench.player.setSneaking(true);
    return bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, useItem));
  }
}
