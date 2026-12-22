package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Architect, third ability: Beat the Bounds wards a chalk guide against hostile mobs. */
class BeatTheBoundsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double OUTSIDE = 8.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ArchitectChalkLine chalk;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    for (int x = -30; x <= 30; x++) {
      for (int z = -30; z <= 30; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void raisingNeedsAFinishedCircleSphereOrBoxGuide() {
    learn(1);
    ItemRef wand = ChalkWandItem.create(Mode.CIRCLE);
    bench.player.holding(wand);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);

    assertThat(swap().isCancelled()).as("the wand stays in hand").isTrue();
    bench.advance(20);
    assertThat(zombie.location().x()).as("no guide").isEqualTo(3.5D);

    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(8, Y, 0)));
    swap();
    bench.advance(20);
    assertThat(zombie.location().x()).as("line guide").isEqualTo(3.5D);
  }

  @Test
  void aHostileMobInsideIsSetDownOutsideFacingAwayAndSlowed() {
    learn(1);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);

    raise(8);
    bench.advance(12);

    Loc at = zombie.location();
    assertThat(Math.hypot(at.x() - 0.5D, at.z() - 0.5D)).isGreaterThan(OUTSIDE + 2D);
    assertThat(at.yaw()).isCloseTo(-90F, within(1F));
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(60);
  }

  @Test
  void aMobThatSpawnsInsideIsMovedATickLater() {
    learn(1);
    raise(8);
    FakeMob zombie = mob("zombie", 2.5D, 2.5D);

    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.NATURAL));
    bench.advance(2);

    assertThat(Math.hypot(zombie.location().x() - 0.5D, zombie.location().z() - 0.5D)).isGreaterThan(OUTSIDE);
  }

  @Test
  void aHissingCreeperInsideIsMovedInsteadOfExploding() {
    learn(1);
    raise(8);
    FakeMob creeper = mob("creeper", -3.5D, 0.5D);

    ExplosionPrimeEvent prime = bench.adapt.post(new ExplosionPrimeEvent(creeper, 3F, false));

    assertThat(prime.isCancelled()).isTrue();
    assertThat(creeper.location().x()).isLessThan(-OUTSIDE);
  }

  @Test
  void atMostTheLevelsMovesGoEachSecond() {
    learn(1);
    List<FakeMob> zombies = List.of(mob("zombie", 2.5D, 0.5D), mob("zombie", -2.5D, 0.5D), mob("zombie", 0.5D, 3.5D),
        mob("zombie", 0.5D, -2.5D), mob("zombie", 3.5D, 3.5D));
    raise(8);

    bench.advance(12);
    assertThat(moved(zombies)).as("first second").isEqualTo(2);
    bench.advance(10);
    assertThat(moved(zombies)).as("same second").isEqualTo(2);
    clock.advance(1_000L);
    bench.advance(10);
    assertThat(moved(zombies)).as("next second").isEqualTo(4);
  }

  @Test
  void playersPetsVillagersBossesAndRavagersAreLeftAlone() {
    learn(3);
    FakePlayer other = bench.platform.player("Builder", 2.5D, Y, 0.5D);
    FakeMob pet = mob("zombie", -2.5D, 0.5D);
    pet.setTameOwner(bench.player.uuid());
    FakeMob villager = new FakeMob(Id.minecraft("villager"), new Loc(bench.world, 0.5D, Y, 3.5D));
    villager.trait(EntityTrait.VILLAGER);
    bench.world.add(villager);
    FakeMob warden = mob("warden", 0.5D, -2.5D);
    FakeMob ravager = mob("ravager", 3.5D, 3.5D);

    raise(8);
    bench.advance(30);

    assertThat(other.location().x()).isEqualTo(2.5D);
    assertThat(pet.location().x()).isEqualTo(-2.5D);
    assertThat(villager.location().z()).isEqualTo(3.5D);
    assertThat(warden.location().z()).isEqualTo(-2.5D);
    assertThat(ravager.location().x()).isEqualTo(3.5D);
  }

  @Test
  void goingMoreThanSixtyFourBlocksAwayEndsTheBounds() {
    learn(1);
    raise(8);
    bench.player.moveTo(new Loc(bench.world, 70.5D, Y, 0.5D));
    bench.advance(12);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);

    bench.advance(20);

    assertThat(zombie.location().x()).isEqualTo(3.5D);
  }

  @Test
  void aClaimThatRefusesEveryOutsideSpotGetsAPushBackInstead() {
    learn(1);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);

    try (ClaimPast ignored = ClaimPast.open(9D, ProtectionCheck.REGION)) {
      raise(8);
      bench.advance(12);
    }

    assertThat(zombie.location().x()).isEqualTo(3.5D);
    assertThat(zombie.velocity().x()).isGreaterThan(0.5D);
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
  }

  @Test
  void theBoundsLastTheLevelsTimeThenWaitAMinuteBeforeTheNext() {
    learn(1);
    raise(8);
    clock.advance(600_001L);
    bench.advance(12);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);

    swap();
    bench.advance(12);
    assertThat(zombie.location().x()).as("recast delay").isEqualTo(3.5D);

    clock.advance(60_000L);
    swap();
    bench.advance(12);
    assertThat(zombie.location().x()).as("raised again").isGreaterThan(OUTSIDE);
  }

  @Test
  void aBoxGuideWiderThanTheLevelsRadiusIsCutAndTheSecondSwapLowersIt() {
    learn(1);
    FakeMob far = mob("zombie", 17.5D, 0.5D);
    FakeMob near = mob("zombie", 3.5D, 0.5D);
    bench.player.holding(ChalkWandItem.create(Mode.CUBE));
    assertThat(chalk.setGuide(bench.player, Mode.CUBE, List.of(new BlockPos(-17, Y, 0), new BlockPos(17, Y, 1))))
        .isTrue();
    assertThat(swap().isCancelled()).isTrue();
    bench.advance(12);
    assertThat(far.location().x()).as("past half width 16").isEqualTo(17.5D);
    assertThat(Math.abs(near.location().z() - 0.5D) + Math.abs(near.location().x() - 3.5D)).as("inside")
        .isGreaterThan(1D);

    swap();
    FakeMob zombie = mob("zombie", -3.5D, 0.5D);
    bench.advance(20);
    assertThat(zombie.location().x()).as("lowered").isEqualTo(-3.5D);
  }

  @Test
  void withoutTheAbilityTheSwapStepsTheWandAsUsual() {
    bench.kit.mutate("rift", "architect");
    chalkLine();
    bench.upgrade("architect", MasterBuilder.class, 1);
    FakeMob zombie = mob("zombie", 3.5D, 0.5D);
    bench.player.holding(ChalkWandItem.create(Mode.CIRCLE));
    chalk.setGuide(bench.player, Mode.CIRCLE, List.of(new BlockPos(0, Y, 0), new BlockPos(8, Y, 0)));

    swap();
    bench.advance(20);

    assertThat(zombie.location().x()).isEqualTo(3.5D);
  }

  private void learn(int level) {
    bench.ability("rift", "architect", AbilitySlot.THIRD, level);
    assertThat(bench.handler("rift", "architect", AbilitySlot.THIRD, BeatTheBounds.class)).isNotNull();
    chalkLine();
    bench.upgrade("architect", MasterBuilder.class, 1);
  }

  private void chalkLine() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectChalkLine found) {
        chalk = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 2);
      }
    }
  }

  private void raise(int radius) {
    bench.player.holding(ChalkWandItem.create(Mode.CIRCLE));
    assertThat(chalk.setGuide(bench.player, Mode.CIRCLE, List.of(new BlockPos(0, Y, 0), new BlockPos(radius, Y, 0))))
        .isTrue();
    assertThat(swap().isCancelled()).isTrue();
  }

  private PlayerSwapHandItemsEvent swap() {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        FakeItem.empty()));
  }

  private FakeMob mob(String type, double x, double z) {
    FakeMob mob = new FakeMob(Id.minecraft(type), new Loc(bench.world, x, Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    bench.world.add(mob);
    return mob;
  }

  private static int moved(List<FakeMob> mobs) {
    int moved = 0;
    for (FakeMob mob : mobs) {
      Loc at = mob.location();
      moved += Math.hypot(at.x() - 0.5D, at.z() - 0.5D) > OUTSIDE ? 1 : 0;
    }
    return moved;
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
