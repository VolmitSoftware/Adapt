package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Axes, third ability: Ring Count banks felled logs as grain and spends it on raised swings. */
class RingCountTest {
  private static final double SWING = 5D;
  private static final int TREE_LOGS = 6;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PlacedBlocks placed;
  private RingCount ring;
  private int nextTree;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAxes.class));
    placed = PlacedBlocks.install();
  }

  @AfterEach
  void stop() {
    placed.uninstall();
    bench.close();
  }

  @Test
  void naturalLogsTimberfallFellsAreBankedAndPlacedLogsAreNot() {
    learn(1);

    fell((BlockRef log) -> {
    });

    assertThat(ring.grain(bench.player)).isEqualTo(TREE_LOGS - 1);

    fell((BlockRef log) -> XpProvenance.recordPlacement(log, bench.player));

    assertThat(ring.grain(bench.player)).isEqualTo(TREE_LOGS - 1);
  }

  @Test
  void aBoneMealedTreeBanksNothing() {
    learn(1);

    fell(XpProvenance::recordBonemeal);

    assertThat(ring.grain(bench.player)).isZero();
  }

  @Test
  void theBankHoldsTheLevelsCap() {
    learn(1);
    for (int tree = 0; tree < 13; tree++) {
      fell((BlockRef log) -> {
      });
    }

    assertThat(ring.grain(bench.player)).isEqualTo(64);
  }

  @Test
  void aGrainSwingAddsOneSharpnessLevelAndSpendsOneGrain() {
    learn(1);
    fell((BlockRef log) -> {
    });
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));

    EntityDamageByEntityEvent hit = swing(zombie());

    assertThat(hit.damage()).isCloseTo(SWING + 0.5D, within(1.0E-9D));
    assertThat(ring.grain(bench.player)).isEqualTo(TREE_LOGS - 2);
  }

  @Test
  void theTopLevelAddsTwoLevelsHeldAtTheCaps() {
    learn(3);
    fell((BlockRef log) -> {
    });
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5).enchant("fire_aspect", 3));
    FakeLiving zombie = zombie();

    assertThat(swing(zombie).damage()).isCloseTo(SWING + 1D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isEqualTo(4 * 80);

    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 7));

    assertThat(swing(zombie()).damage()).isCloseTo(SWING, within(1.0E-9D));
  }

  @Test
  void oneGrainPaysForTheWholeSwing() {
    learn(1);
    fell((BlockRef log) -> {
    });
    bench.upgrade("axes", SunderingCleave.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));
    FakeLiving side = MutationKit.zombie(bench.world, 1.2D, 61D, 2.8D);

    swing(zombie());

    assertThat(side.damageTaken()).isPositive();
    assertThat(ring.grain(bench.player)).isEqualTo(TREE_LOGS - 2);
  }

  @Test
  void aGrainSwingCostsNoDurability() {
    learn(1);
    ItemRef axe = FakeItem.tool("iron_axe", 250).enchant("sharpness", 5);
    bench.player.holding(axe);

    swing(zombie());

    assertThat(bench.adapt.post(new PlayerItemDamageEvent(bench.player, axe, 1, 1)).isCancelled()).isFalse();

    fell((BlockRef log) -> {
    });
    bench.player.holding(axe);
    swing(zombie());

    assertThat(bench.adapt.post(new PlayerItemDamageEvent(bench.player, axe, 1, 1)).isCancelled()).isTrue();
  }

  @Test
  void aPlayerHitSpendsNothingAndGetsNoBonus() {
    learn(3);
    fell((BlockRef log) -> {
    });
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    assertThat(swing(rival).damage()).isCloseTo(SWING, within(1.0E-9D));
    assertThat(ring.grain(bench.player)).isEqualTo(TREE_LOGS - 1);
  }

  @Test
  void raisedLootingAddsDropsOnlyOnNaturalKills() {
    learn(1);
    fell((BlockRef log) -> {
    });
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("looting", 1));
    FakeLiving natural = zombie();
    swing(natural);

    assertThat(dropsAfterDeath(natural)).isGreaterThan(20);

    FakeLiving caged = zombie();
    MobOrigin.record(caged, CreatureSpawnEvent.Reason.SPAWNER);
    swing(caged);

    assertThat(dropsAfterDeath(caged)).isEqualTo(20);
  }

  private void learn(int level) {
    bench.ability("enchanting", "axes", AbilitySlot.THIRD, level);
    bench.upgrade("axes", Timberfall.class, 1);
    ring = bench.handler("enchanting", "axes", AbilitySlot.THIRD, RingCount.class);
  }

  /** Plants a six-log oak, marks each log with {@code mark}, and fells it with a sneaking Timberfall swing. */
  private void fell(Consumer<BlockRef> mark) {
    int x = 8 + 8 * nextTree++;
    for (int y = 61; y < 61 + TREE_LOGS; y++) {
      bench.world.set(x, y, 3, "oak_log");
      mark.accept(bench.world.blockAt(x, y, 3));
    }
    ItemRef held = bench.player.inventory().mainHand();
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setSneaking(true);
    bench.breakBlock(bench.world.blockAt(x, 61, 3));
    bench.world.set(x, 61, 3, "air");
    bench.advance(10);
    bench.player.setSneaking(false);
    bench.player.holding(held);
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  private EntityDamageByEntityEvent swing(FakeLiving target) {
    return bench.kit.hit(bench.player, target, SWING, false);
  }

  private int dropsAfterDeath(FakeLiving victim) {
    List<ItemRef> drops = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      drops.add(FakeItem.of("rotten_flesh"));
    }
    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, drops, 0));
    return death.drops().stream().mapToInt(ItemRef::amount).sum();
  }
}
