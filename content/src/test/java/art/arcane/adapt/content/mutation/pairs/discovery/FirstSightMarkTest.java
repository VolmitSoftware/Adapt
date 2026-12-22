package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Chronos, first ability: First Sight Mark marks structure doors and a clock click returns you there and back. */
class FirstSightMarkTest {
  private static final long SECOND = 1_000L;
  private static final long MINUTE = 60_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    for (int x = -1; x <= 101; x++) {
      bench.world.set(new BlockPos(x, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    }
    bench.player.setOnGround(true);
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void walkingIntoAStructureSetsAMarkAtTheDoor() {
    FirstSightMark mark = learn(1);
    structure(Id.minecraft("mineshaft"), 0, -10D, 10D);

    tick(mark);

    assertThat(mark.marks.get(bench.player.uuid())).hasSize(1);
    assertThat(mark.marks.get(bench.player.uuid()).get(0).x()).isEqualTo(0.5D);
  }

  @Test
  void openGroundMarksNothing() {
    FirstSightMark mark = learn(1);

    tick(mark);

    assertThat(mark.marks.get(bench.player.uuid())).isNullOrEmpty();
  }

  @Test
  void walkingBackInsideFiveMinutesDoesNotMarkAgainButLaterDoes() {
    FirstSightMark mark = learn(3);
    structure(Id.minecraft("mineshaft"), 0, -10D, 10D);
    tick(mark);

    clock.advance(MINUTE);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    tick(mark);
    clock.advance(MINUTE);
    bench.player.moveTo(new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D));
    tick(mark);
    assertThat(mark.marks.get(bench.player.uuid())).hasSize(1);

    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    clock.advance(6 * MINUTE);
    tick(mark);
    bench.player.moveTo(new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D));
    tick(mark);
    assertThat(mark.marks.get(bench.player.uuid())).hasSize(2);
  }

  @Test
  void aClockClickAndAStandStillReturnsYouToTheMark() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    PlayerInteractEvent click = DiscoveryBench.use(bench);
    assertThat(bench.player.location().blockX()).isEqualTo(60);
    channel(mark);

    assertThat(bench.player.location().blockX()).isZero();
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void aMarkOutOfReachIsRefusedWithoutTheCooldown() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 300.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(300);
    assertThat(bench.ready(mark)).isTrue();
  }

  @Test
  void theTopLevelReturnsFromFarther() {
    FirstSightMark mark = marked(3);
    bench.player.moveTo(new Loc(bench.world, 900.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isZero();
  }

  @Test
  void theSameClickWithinAMinuteTakesYouBackToWhereYouRecalledFrom() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    DiscoveryBench.use(bench);
    channel(mark);
    assertThat(bench.player.location().blockX()).isZero();

    clock.advance(30 * SECOND);
    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(60);
    assertThat(mark.backs).isEmpty();
  }

  @Test
  void theTripBackClosesAfterAMinute() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    DiscoveryBench.use(bench);
    channel(mark);

    clock.advance(61 * SECOND);
    mark.onTick();
    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isZero();
  }

  @Test
  void damageCancelsTheStandStill() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    DiscoveryBench.use(bench);

    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 1D,
        FinalDamage.IDENTITY));
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(60);
  }

  @Test
  void movingCancelsTheStandStill() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    DiscoveryBench.use(bench);

    bench.player.moveTo(new Loc(bench.world, 62.5D, SignatureBench.Y, 0.5D));
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(62);
  }

  @Test
  void aProtectedDestinationIsRefusedWithoutTheCooldown() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    Protector deny = new DenyWestOf(30D);
    AdaptApi.protection().register(deny);
    try {
      DiscoveryBench.use(bench);
      channel(mark);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.player.location().blockX()).isEqualTo(60);
    assertThat(bench.ready(mark)).isTrue();
  }

  @Test
  void marksSurviveARelog() {
    FirstSightMark mark = marked(1);
    mark.marks.clear();
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isZero();
  }

  @Test
  void aSneakingClickPicksTheOlderMark() {
    FirstSightMark mark = learn(2);
    structure(Id.minecraft("mineshaft"), 0, -10D, 10D);
    structure(Id.minecraft("trail_ruins"), 2, 32D, 47D);
    tick(mark);
    clock.advance(SECOND);
    bench.player.moveTo(new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D));
    tick(mark);
    bench.player.moveTo(new Loc(bench.world, 100.5D, SignatureBench.Y, 0.5D));

    bench.player.setSneaking(true);
    PlayerInteractEvent pick = DiscoveryBench.use(bench);
    bench.player.setSneaking(false);
    assertThat(pick.useItem()).isEqualTo(UseResult.DENY);
    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isZero();
  }

  @Test
  void theNewestMarkIsTheDefault() {
    FirstSightMark mark = learn(2);
    structure(Id.minecraft("mineshaft"), 0, -10D, 10D);
    structure(Id.minecraft("trail_ruins"), 2, 32D, 47D);
    tick(mark);
    clock.advance(SECOND);
    bench.player.moveTo(new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D));
    tick(mark);
    bench.player.moveTo(new Loc(bench.world, 100.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(40);
  }

  @Test
  void aMarkExpiresAfterItsLevelsTime() {
    FirstSightMark mark = marked(1);
    clock.advance(11 * MINUTE);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    PlayerInteractEvent click = DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.player.location().blockX()).isEqualTo(60);
    assertThat(click.useItem()).isEqualTo(UseResult.DEFAULT);
  }

  @Test
  void theLevelScalesReachMarksLifeAndCooldown() {
    FirstSightMark mark = learn(1);

    assertThat(mark.reach(1)).isEqualTo(256);
    assertThat(mark.reach(2)).isEqualTo(512);
    assertThat(mark.reach(3)).isEqualTo(1024);
    assertThat(mark.marksKept(1)).isEqualTo(1);
    assertThat(mark.marksKept(3)).isEqualTo(3);
    assertThat(mark.markMillis(1)).isEqualTo(10 * MINUTE);
    assertThat(mark.markMillis(3)).isEqualTo(30 * MINUTE);
    assertThat(mark.cooldownMillis(1)).isEqualTo(60_000L);
    assertThat(mark.cooldownMillis(3)).isEqualTo(30_000L);
  }

  @Test
  void aLandedRecallStartsTheCooldown() {
    FirstSightMark mark = marked(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);
    channel(mark);

    assertThat(bench.ready(mark)).isFalse();
  }

  private FirstSightMark learn(int level) {
    bench.ability("discovery", "chronos", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "chronos", AbilitySlot.FIRST, FirstSightMark.class);
  }

  /** A mark at x 0 set by walking into a structure there, the player left standing wherever the test moves them. */
  private FirstSightMark marked(int level) {
    FirstSightMark mark = learn(level);
    structure(Id.minecraft("mineshaft"), 0, -10D, 10D);
    tick(mark);
    return mark;
  }

  private void structure(Id type, int chunkX, double minX, double maxX) {
    bench.world.structuresAt(new ChunkPos(chunkX, 0), List.of(new GeneratedStructure(type, type,
        new Box(minX, 0D, -10D, maxX, 120D, 10D))));
  }

  private void tick(FirstSightMark mark) {
    clock.advance(600L);
    mark.onTick();
    bench.advance(2);
  }

  /** Lets the stand-still run out and the recall happen. */
  private void channel(FirstSightMark mark) {
    mark.onTick();
    clock.advance(1_100L);
    mark.onTick();
    bench.advance(2);
  }

  private record DenyWestOf(double x) implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.x() >= x;
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
