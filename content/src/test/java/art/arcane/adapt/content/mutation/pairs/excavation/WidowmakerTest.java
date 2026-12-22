package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Axes, second ability: Widowmaker drops a whole tree the way the player faces. */
class WidowmakerTest {
  private static final int Y = SignatureBench.Y;
  private static final int TREE_Z = 2;
  private static final int LOGS = 6;
  /** Lean and fall take 20 ticks; the knockdown lasts 30 after that. */
  private static final int LANDED = 26;
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -6; x <= 6; x++) {
      for (int z = -3; z <= 14; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
    cues = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.cue() != null && event.cue().path().endsWith("widowmaker")) {
        cues.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private Widowmaker learn(int level) {
    Ground.setUp(bench, "axes", AbilitySlot.SECOND, level, Map.of());
    return bench.handler("excavation", "axes", AbilitySlot.SECOND, Widowmaker.class);
  }

  private BlockRef tree(int x) {
    for (int y = Y; y < Y + LOGS; y++) {
      bench.world.set(x, y, TREE_Z, "oak_log");
    }
    return bench.world.blockAt(x, Y, TREE_Z);
  }

  private boolean fell(BlockRef base) {
    bench.player.setSneaking(true);
    PlayerInteractEvent event = bench.adapt.post(new PlayerInteractEvent(bench.player,
        InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, bench.player.inventory().mainHand(), base, BlockFace.NORTH,
        null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(LANDED);
    return event.isCancelled();
  }

  private FakeLiving zombie(double x, double z) {
    return DigMob.hostile(bench.platform, Id.minecraft("zombie"), x, Y, z);
  }

  private SunderingCleave cleave() {
    return bench.registry.getSkill("axes").getUpgrades().stream().filter(SunderingCleave.class::isInstance)
        .map(SunderingCleave.class::cast).findFirst().orElseThrow();
  }

  private int logsStanding() {
    int standing = 0;
    for (int y = Y; y < Y + LOGS; y++) {
      standing += OAK_LOG.equals(bench.world.blockAt(0, y, TREE_Z).type()) ? 1 : 0;
    }
    return standing;
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  @Test
  void aSneakUseOnTheStumpDropsTheTreeOnTheCreatureAhead() {
    learn(1);
    FakeLiving zombie = zombie(0.5D, 6.5D);

    assertThat(fell(tree(0))).as("cancelled").isTrue();

    assertThat(logsStanding()).isZero();
    assertThat(zombie.damageTaken()).isCloseTo(9D, within(1.0E-9D));
    assertThat(zombie.hasEffect(SLOWNESS)).as("slowed").isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(Roots.dazed(zombie)).as("dazed").isTrue();
    assertThat(cleave().stacks(bench.player, zombie)).isEqualTo(2);
    assertThat(carried(OAK_LOG)).isEqualTo(LOGS);
    assertThat(cues).hasSize(2);
  }

  @Test
  void theLevelRaisesTheDamagePerLogUpToTheCap() {
    Widowmaker widowmaker = learn(3);
    FakeLiving zombie = zombie(0.5D, 6.5D);

    fell(tree(0));

    assertThat(zombie.damageTaken()).isCloseTo(15D, within(1.0E-9D));
    assertThat(Widowmaker.crush(widowmaker.getConfig(), 1, 24)).isEqualTo(12D);
    assertThat(Widowmaker.crush(widowmaker.getConfig(), 3, 24)).isEqualTo(24D);
    assertThat(widowmaker.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(widowmaker.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void aCreatureBesideTheLineIsMissed() {
    learn(3);
    FakeLiving zombie = zombie(3.5D, 6.5D);

    assertThat(fell(tree(0))).isTrue();

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aWallTwoHighShortensTheLine() {
    learn(1);
    bench.world.set(0, Y, 5, "stone");
    bench.world.set(0, Y + 1, 5, "stone");
    FakeLiving near = zombie(0.5D, 3.5D);
    FakeLiving behind = zombie(0.5D, 6.5D);

    fell(tree(0));

    assertThat(near.damageTaken()).isGreaterThan(0D);
    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aPlayerOnTheLineTakesAtMostSixAndIsOnlySlowed() {
    learn(3);
    zombie(0.5D, 8.5D);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, Y, 5.5D);

    fell(tree(0));

    assertThat(rival.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
    assertThat(Roots.dazed(rival)).isFalse();
  }

  @Test
  void aPlacedTreeNeverFalls() {
    learn(3);
    FakeLiving zombie = zombie(0.5D, 6.5D);
    BlockRef base = tree(0);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(base, bench.player);

      assertThat(fell(base)).isFalse();
    } finally {
      store.uninstall();
    }
    assertThat(logsStanding()).isEqualTo(LOGS);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aProtectedTreeNeverFalls() {
    learn(3);
    FakeLiving zombie = zombie(0.5D, 6.5D);
    BlockRef base = tree(0);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      assertThat(fell(base)).isFalse();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(logsStanding()).isEqualTo(LOGS);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void withoutSneakingTheClickDoesNothing() {
    learn(3);
    BlockRef base = tree(0);
    bench.player.setSneaking(false);
    PlayerInteractEvent event = bench.adapt.post(new PlayerInteractEvent(bench.player,
        InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, bench.player.inventory().mainHand(), base, BlockFace.NORTH,
        null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(60);

    assertThat(event.isCancelled()).isFalse();
    assertThat(logsStanding()).isEqualTo(LOGS);
  }

  @Test
  void theCooldownHoldsTheSecondTree() {
    learn(1);
    fell(tree(0));
    BlockRef second = tree(0);

    assertThat(fell(second)).isFalse();
    assertThat(logsStanding()).isEqualTo(LOGS);
  }

  @Test
  void theFallLineStopsAtTheTreeHeight() {
    learn(1);
    FakeLiving far = zombie(0.5D, 11.5D);

    fell(tree(0));

    assertThat(far.damageTaken()).isZero();
  }

  /** Refuses every block break in the world, as a claim the player cannot build in does. */
  private record Claim() implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
