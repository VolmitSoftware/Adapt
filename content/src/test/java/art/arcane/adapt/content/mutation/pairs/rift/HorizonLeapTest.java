package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Discovery, second ability: Horizon Leap carries a sneaking Phase Step along the heading. */
class HorizonLeapTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final int Y = SignatureBench.Y;
  private static final float EAST = -90F;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillDiscovery.class));
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D, EAST, 0F));
    bench.player.setSneaking(true);
    bench.player.inventory().setItem(10, new FakeItem(PEARL, 5));
    ground(0, 0, 60);
  }

  @AfterEach
  void stop() {
    ReportedJumps.reporting(bench.player.uuid(), false);
    bench.close();
  }

  @Test
  void aLevelOneLeapLandsOneHundredNinetyTwoBlocksOutAndChargesThreePearls() {
    HorizonLeap leap = learn(1);
    ground(192, 0, 60);

    doubleJump();

    assertThat(bench.player.location().x()).isBetween(191D, 194D);
    assertThat(bench.player.location().blockY()).isEqualTo(Y);
    assertThat(pearls()).isEqualTo(2);
    assertThat(bench.ready(leap)).as("own cooldown running").isFalse();
  }

  @Test
  void theLandingIsDrawnAFewTicksAfterTheArrival() {
    learn(1);
    ground(192, 0, 60);
    List<AdaptEffectEvent> landings = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (Id.adapt("rift/horizon_leap").equals(event.cue()) && !event.args().flag("depart")) {
        landings.add(event);
      }
    });

    pressTwice();
    for (int tick = 0; tick < 20 && bench.player.location().x() < 100D; tick++) {
      bench.advance(1);
    }
    assertThat(bench.player.location().x()).isGreaterThan(100D);
    bench.advance(3);
    assertThat(landings).isEmpty();

    bench.advance(5);
    assertThat(landings).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.location().x()).isBetween(191D, 194D));
  }

  @Test
  void theTopLevelLeapsFiveHundredTwelveBlocks() {
    learn(3);
    ground(512, 0, 60);

    doubleJump();

    assertThat(bench.player.location().x()).isBetween(511D, 514D);
  }

  @Test
  void theCooldownShrinksWithTheLevelAndRangeGrows() {
    HorizonLeap leap = learn(1);

    assertThat(leap.cooldownMillis(1)).isEqualTo(45_000L);
    assertThat(leap.cooldownMillis(2)).isEqualTo(30_000L);
    assertThat(leap.cooldownMillis(3)).isEqualTo(20_000L);
    assertThat(HorizonLeap.byLevel(new double[]{192D, 320D, 512D}, 2)).isEqualTo(320D);
  }

  @Test
  void theLeapLandsOnTheHighestStandableBlockOfTheColumn() {
    learn(1);
    ground(192, 0, 60);
    bench.world.set(192, 70, 0, "stone");

    doubleJump();

    assertThat(bench.player.location().blockY()).isEqualTo(71);
  }

  @Test
  void aPhaseStepBlinkRightAfterTheLeapStillWorks() {
    learn(1);
    ground(192, 0, 60);
    doubleJump();
    double landed = bench.player.location().x();
    bench.player.setSneaking(false);
    bench.player.moveTo(new Loc(bench.world, landed, Y, 0.5D, EAST, 0F));

    doubleJump();

    assertThat(bench.player.location().x()).as("a plain blink, Phase Step recharge untouched").isGreaterThan(landed + 4D);
  }

  @Test
  void aSecondLeapWaitsForItsOwnCooldown() {
    learn(1);
    ground(192, 0, 60);
    ground(384, 0, 60);
    doubleJump();
    double landed = bench.player.location().x();
    bench.advance(200);

    doubleJump();

    assertThat(bench.player.location().x()).as("the normal blink stays available during the leap recharge")
        .isBetween(landed + 1D, landed + 40D);
    assertThat(pearls()).as("one pearl for Phase Step after three for the leap").isEqualTo(1);
  }

  @Test
  void aColumnWithNoGroundCostsNothingAndStartsNoCooldown() {
    HorizonLeap leap = learn(1);

    doubleJump();

    assertThat(bench.player.location().x()).isLessThan(2D);
    assertThat(pearls()).isEqualTo(5);
    assertThat(bench.ready(leap)).isTrue();
  }

  @Test
  void aClaimThatRefusesTheLandingCostsNothing() {
    HorizonLeap leap = learn(1);
    ground(192, 0, 60);

    try (ClaimPast claim = ClaimPast.open(100D, ProtectionCheck.REGION)) {
      doubleJump();
    }

    assertThat(bench.player.location().x()).isLessThan(2D);
    assertThat(pearls()).isEqualTo(5);
    assertThat(bench.ready(leap)).isTrue();
  }

  @Test
  void withoutThreePearlsThePressIsAPlainPhaseStep() {
    learn(1);
    ground(192, 0, 60);
    bench.player.inventory().setItem(10, new FakeItem(PEARL, 2));

    doubleJump();

    assertThat(bench.player.location().x()).as("a plain blink reaches at most Phase Step's own range").isLessThan(60D);
  }

  @Test
  void aTiltedViewDoesNotLeap() {
    learn(1);
    ground(192, 0, 60);
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D, EAST, -60F));

    doubleJump();

    assertThat(bench.player.location().x()).as("an ordinary Phase Step").isBetween(1D, 60D);
    assertThat(pearls()).as("one pearl for the ordinary blink").isEqualTo(4);
  }

  @Test
  void sneakingShowsTheBiomeAndTheNearestStructureWithTheAtlasState() {
    learn(1);
    ground(192, 0, 60);
    bench.world.generated(new ChunkPos(12, 0), CompletableFuture.completedFuture(new ChunkStructures(List.of(
        new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"),
            new Box(200D, 50D, -8D, 216D, 80D, 8D))), List.of())));

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(4);

    assertThat(bench.player.actionBars()).anyMatch((String line) -> line.contains("Village Plains") && line.contains("not yet found"));
  }

  @Test
  void aPlayerWithoutTheMutationBlinksAsUsual() {
    bench.kit.mutate("rift", "discovery");
    bench.upgrade("rift", PhaseStep.class, 1);
    ground(192, 0, 60);

    doubleJump();

    assertThat(bench.player.location().x()).as("an ordinary Phase Step").isBetween(1D, 60D);
    assertThat(pearls()).as("one pearl for the ordinary blink").isEqualTo(4);
  }

  private HorizonLeap learn(int level) {
    bench.ability("rift", "discovery", AbilitySlot.SECOND, level);
    bench.upgrade("rift", PhaseStep.class, 1);
    HorizonLeap leap = bench.handler("rift", "discovery", AbilitySlot.SECOND, HorizonLeap.class);
    assertThat(leap).isNotNull();
    return leap;
  }

  /** A patch of stone floor round {@code x} so the column has ground to land on. */
  private void ground(int x, int z, int y) {
    for (int dx = -5; dx <= 5; dx++) {
      for (int dz = -5; dz <= 5; dz++) {
        bench.world.set(x + dx, y, z + dz, "stone");
      }
    }
  }

  private int pearls() {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(PEARL)) {
        count += item.amount();
      }
    }
    return count;
  }

  private void doubleJump() {
    pressTwice();
    bench.advance(6);
  }

  private void pressTwice() {
    ReportedJumps.reporting(bench.player.uuid(), true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    press();
    press();
  }

  private void press() {
    ReportedJumps.report(bench.player.uuid(), true);
    ReportedJumps.report(bench.player.uuid(), false);
    move();
  }

  private void move() {
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
  }
}
