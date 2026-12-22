package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Excavation, first ability: Sapper's Throw bores a tunnel through soft ground and erupts under the nearest enemy. */
class SappersThrowTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final int BANK_START = 3;

  @TempDir
  Path data;

  private AxesBench axes;
  private Worldsplitter splitter;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    for (int x = -8; x <= 8; x++) {
      for (int z = -2; z <= 30; z++) {
        axes.bench.world.set(x, 60, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowIntoABankBoresAWideTwoTallTunnelAtTheFirstLevel() {
    ability(1);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(20);

    assertThat(dug(BANK_START, 30)).isEqualTo(8);
    assertThat(axes.bench.world.blockAt(0, 62, BANK_START + 7).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 61, BANK_START + 8).type()).isEqualTo(DIRT);
  }

  @Test
  void theTopLevelBoresSixteenBlocks() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(dug(BANK_START, 30)).isEqualTo(16);
  }

  @Test
  void aSecondLevelBoresTwelveBlocks() {
    ability(2);
    bank(BANK_START, 30, "sand", true);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(dug(BANK_START, 30)).isEqualTo(12);
  }

  @Test
  void theTunnelStopsAtTheFirstBlockThatIsNotSoft() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);
    axes.bench.world.set(0, 61, 7, "stone");

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(dug(BANK_START, 6)).isEqualTo(4);
    assertThat(axes.bench.world.blockAt(0, 61, 7).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(axes.bench.world.blockAt(0, 61, 8).type()).isEqualTo(DIRT);
    assertThat(axes.bench.world.blockAt(0, 62, 8).type()).isEqualTo(DIRT);
  }

  @Test
  void aPlacedBlockStopsTheTunnel() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(axes.bench.world.blockAt(0, 61, 6), axes.bench.player);
      throwInto(BANK_START);
      axes.bench.advance(30);
    } finally {
      store.uninstall();
    }

    assertThat(dug(BANK_START, 5)).isEqualTo(3);
    assertThat(axes.bench.world.blockAt(0, 61, 6).type()).isEqualTo(DIRT);
    assertThat(axes.bench.world.blockAt(0, 61, 7).type()).isEqualTo(DIRT);
  }

  @Test
  void aProtectedBlockStopsTheTunnel() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);
    Protector claim = refusingBreaks(axes.bench.world.blockAt(0, 62, 6));
    AdaptApi.protection().register(claim);
    try {
      throwInto(BANK_START);
      axes.bench.advance(30);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(dug(BANK_START, 5)).isEqualTo(3);
    assertThat(axes.bench.world.blockAt(0, 62, 6).type()).isEqualTo(DIRT);
    assertThat(axes.bench.world.blockAt(0, 61, 7).type()).isEqualTo(DIRT);
  }

  @Test
  void aPlacedBlockTheAxeLandsOnStartsNoTunnel() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(axes.bench.world.blockAt(0, 61, BANK_START), axes.bench.player);
      throwInto(BANK_START);
      axes.bench.advance(30);
    } finally {
      store.uninstall();
    }

    assertThat(dug(BANK_START, 30)).isZero();
  }

  @Test
  void aThrowIntoStoneStartsNoTunnel() {
    ability(3);
    bank(BANK_START, 30, "stone", true);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(axes.bench.world.blockAt(0, 61, BANK_START).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(axes.bench.count(DIRT)).isZero();
  }

  @Test
  void theBlockUnderAStandingCreatureIsNeverDug() {
    ability(3);
    bank(BANK_START, 30, "dirt", false);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 62D, 5.5D);
    zombie.setOnGround(true);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(axes.bench.world.blockAt(0, 61, 5).type()).isEqualTo(DIRT);
    assertThat(axes.bench.world.blockAt(0, 61, 4).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 61, 6).isAir()).isTrue();
  }

  @Test
  void dropsEqualTheBlocksDug() {
    ability(1);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(20);

    assertThat(axes.bench.count(DIRT)).isEqualTo(16);
    assertThat(axes.bench.world.items()).isEmpty();
  }

  @Test
  void theAxeWearsOnePointForEveryFourBlocksDug() {
    assertThat(SappersThrow.durabilityFor(32, 4)).isEqualTo(8);
    assertThat(SappersThrow.durabilityFor(3, 4)).isZero();
    ability(3);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(40);

    assertThat(axes.bench.count(IRON_AXE)).isEqualTo(1);
  }

  @Test
  void theEruptionStrikesTheNearestEnemyWithinThreeBlocksOfTheEnd() {
    ability(1);
    bank(BANK_START, 10, "dirt", true);
    FakeLiving near = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 12.5D);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 16.5D);
    FakeLiving behind = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 13.5D);

    throwInto(BANK_START);
    axes.bench.advance(30);

    double smash = splitter.getSmashDamage(1) * 1.5D;
    assertThat(near.damageTaken()).isEqualTo(smash);
    assertThat(near.velocity().y()).isPositive();
    assertThat(AxesKit.sunderStacks(axes.bench.player, near)).isEqualTo(AxesKit.sunderCap(axes.bench.player));
    assertThat(behind.damageTaken()).isEqualTo(3D);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelEruptsHarderAndThrowsMoreClods() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);
    FakeLiving target = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 20.5D);
    FakeLiving other = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 21.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SAPPERS_THROW);

    throwInto(BANK_START);
    axes.bench.advance(40);

    assertThat(target.damageTaken()).isEqualTo(splitter.getSmashDamage(1) * 2D);
    assertThat(other.damageTaken()).isEqualTo(5D);
    assertThat(cues.stream().anyMatch((AdaptEffectEvent event) -> event.args().integer("clods", 0) == 7)).isTrue();
  }

  @Test
  void aStruckPlayerIsThrownOneBlockNotTwo() {
    ability(1);
    bank(BANK_START, 10, "dirt", true);
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, 61D, 12.5D)));
    axes.bench.platform.host().track(rival);
    FakeLiving mob = MutationKit.zombie(axes.bench.world, 2.5D, 61D, 11.5D);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(rival.velocity().y()).isEqualTo(HangingMoment.launchSpeed(1D));
    assertThat(HangingMoment.launchSpeed(1D)).isLessThan(HangingMoment.launchSpeed(2D));
    assertThat(mob.damageTaken()).isEqualTo(3D);
  }

  @Test
  void coverBetweenTheTunnelEndAndTheCreatureBlocksTheEruption() {
    ability(1);
    bank(BANK_START, 10, "dirt", true);
    for (int y = 61; y <= 63; y++) {
      axes.bench.world.set(0, y, 11, "stone");
    }
    FakeLiving walled = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 12.5D);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(walled.damageTaken()).isZero();
  }

  @Test
  void noEruptionWithoutATargetButTheAxeStillComesHome() {
    ability(1);
    bank(BANK_START, 30, "dirt", true);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SAPPERS_THROW);

    throwInto(BANK_START);
    axes.bench.advance(40);

    assertThat(cues.stream().filter((AdaptEffectEvent event) -> event.args().integer("clods", -1) == 0)).hasSize(1);
    assertThat(cues.stream().filter((AdaptEffectEvent event) -> event.args().integer("clods", 0) > 0)).isEmpty();
    assertThat(axes.bench.count(IRON_AXE)).isEqualTo(1);
  }

  @Test
  void theAxeIsHeldDuringTheBoreAndReturnsAfterTheEruption() {
    ability(3);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(2);
    assertThat(axes.bench.count(IRON_AXE)).isZero();

    axes.bench.advance(40);
    assertThat(axes.bench.count(IRON_AXE)).isEqualTo(1);
  }

  @Test
  void theCooldownIsSevenSecondsAtTheFirstLevel() {
    SappersThrow sapper = handler(1);

    assertThat(sapper.cooldownMillis(1)).isEqualTo(7_000L);
    assertThat(sapper.cooldownMillis(2)).isEqualTo(6_000L);
    assertThat(sapper.cooldownMillis(3)).isEqualTo(5_000L);
  }

  @Test
  void theCooldownHoldsTheSecondThrowBackUntilItRuns() throws ReflectiveOperationException {
    ability(1);
    bank(BANK_START, 30, "dirt", true);
    throwInto(BANK_START);
    axes.bench.advance(40);
    int first = dug(BANK_START, 30);
    for (int z = BANK_START; z <= 30; z++) {
      axes.bench.world.set(0, 61, z, "dirt");
      axes.bench.world.set(0, 62, z, "dirt");
    }
    axes.bench.advance(5);

    throwInto(BANK_START);
    axes.bench.advance(30);
    assertThat(dug(BANK_START, 30)).isZero();

    ThrownWallTest.clearCooldowns(axes.bench.player);
    throwInto(BANK_START);
    axes.bench.advance(30);
    assertThat(first).isEqualTo(8);
    assertThat(dug(BANK_START, 30)).isEqualTo(8);
  }

  @Test
  void withoutTheAbilityTheThrowDigsNothing() {
    axes.bench.kit.mutate("axes", "excavation");
    splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    bank(BANK_START, 30, "dirt", true);

    throwInto(BANK_START);
    axes.bench.advance(30);

    assertThat(dug(BANK_START, 30)).isZero();
  }

  @Test
  void theBorePlaysItsOwnCue() {
    ability(1);
    bank(BANK_START, 30, "dirt", true);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SAPPERS_THROW);

    throwInto(BANK_START);
    axes.bench.advance(1);

    assertThat(cues).isNotEmpty();
    assertThat(cues.get(0).args().integer("length", 0)).isEqualTo(8);
  }

  private void ability(int level) {
    axes.bench.ability("axes", "excavation", AbilitySlot.FIRST, level);
    splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  /** A bank {@code from} to {@code to} blocks ahead of the player, one block wide; {@code tall} makes it two high. */
  private void bank(int from, int to, String block, boolean tall) {
    for (int z = from; z <= to; z++) {
      axes.bench.world.set(0, 61, z, block);
      axes.bench.world.set(0, 62, z, tall ? block : "air");
    }
  }

  private SappersThrow handler(int level) {
    ability(level);
    return axes.bench.handler("axes", "excavation", AbilitySlot.FIRST, SappersThrow.class);
  }

  private ProjectileRef throwBall() {
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    splitter.clearCooldown(axes.bench.player);
    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    return ball;
  }

  private void land(ProjectileRef ball, int z) {
    ball.teleport(new Loc(axes.bench.world, 0.5D, 61.5D, z - 0.2D, 0F, 0F), null);
    axes.land(ball, axes.bench.world.blockAt(0, 61, z));
  }

  private void throwInto(int z) {
    land(throwBall(), z);
  }

  /** Columns of the bank whose floor block is gone. */
  private int dug(int from, int to) {
    int count = 0;
    for (int z = from; z <= to; z++) {
      count += axes.bench.world.blockAt(0, 61, z).isAir() ? 1 : 0;
    }
    return count;
  }

  private static Protector refusingBreaks(art.arcane.adapt.platform.world.BlockRef at) {
    return new Protector() {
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
