package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Architect, third ability: Site Watch guards what you placed in the last half hour while you are near it. */
class SiteWatchTest {
  private static final int Y = SignatureBench.Y;
  private static final long MINUTE = 60_000L;

  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterBench.Clock clock;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "architect", SkillArchitect.class);
    clock = hunter.clock();
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCreeperByTheSiteCannotLightAndARunningFuseStartsOver() {
    learn(1);
    place(0, 3);
    FakeMob near = creeper(2.5D, 5.5D);
    FakeMob far = creeper(0.5D, 12.5D);
    near.swell(20);
    far.swell(20);

    scan();
    ExplosionPrimeEvent nearPrime = hunter.bench.adapt.post(new ExplosionPrimeEvent(near, 3F, false));
    ExplosionPrimeEvent farPrime = hunter.bench.adapt.post(new ExplosionPrimeEvent(far, 3F, false));

    assertThat(near.swell()).isZero();
    assertThat(far.swell()).isEqualTo(20);
    assertThat(nearPrime.isCancelled()).isTrue();
    assertThat(farPrime.isCancelled()).isFalse();
  }

  @Test
  void theTopLevelGuardsCreepersFurtherOut() {
    learn(3);
    place(0, 3);
    FakeMob far = creeper(0.5D, 12.5D);
    far.swell(20);

    scan();

    assertThat(far.swell()).isZero();
  }

  @Test
  void aMobBlastLeavesRecentPlacementsAndBreaksEverythingElse() {
    learn(1);
    BlockRef placed = place(0, 3);
    BlockRef natural = hunter.bench.world.blockAt(1, Y, 3);
    hunter.bench.world.set(1, Y, 3, "dirt");
    scan();

    EntityExplodeEvent blast = blast(creeper(2.5D, 3.5D), placed, natural);

    assertThat(blast.blocks()).containsExactly(natural);
  }

  @Test
  void tntWitherAndPlayerReturnedFireballsAreNotFiltered() {
    learn(1);
    BlockRef placed = place(0, 3);
    scan();
    FakeEntity tnt = hunter.bench.world.add(new FakeEntity(Id.minecraft("tnt"), new Loc(hunter.bench.world, 2.5D, Y, 3.5D)));
    HunterMob wither = hunter.mob("wither", 2.5D, 6.5D, EntityTrait.MONSTER, EntityTrait.BOSS, EntityTrait.UNDEAD);
    FakeProjectile returned = hunter.bench.world.add(new FakeProjectile(Id.minecraft("fireball"),
        new Loc(hunter.bench.world, 2.5D, Y, 3.5D)));
    returned.setShooter(hunter.bench.player);
    FakeProjectile ghast = hunter.bench.world.add(new FakeProjectile(Id.minecraft("fireball"),
        new Loc(hunter.bench.world, 2.5D, Y, 3.5D)));
    ghast.setShooter(hunter.mob("ghast", 2.5D, 20.5D, EntityTrait.MONSTER));

    assertThat(blast(tnt, placed).blocks()).containsExactly(placed);
    assertThat(blast(wither, placed).blocks()).containsExactly(placed);
    assertThat(blast(returned, placed).blocks()).containsExactly(placed);
    assertThat(blast(ghast, placed).blocks()).isEmpty();
  }

  @Test
  void aHostileNearTheSiteIsSnaredAndTrailedThenNotAgainForThirtySeconds() {
    learn(1);
    place(0, 3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    scan();
    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();

    Roots.release(zombie);
    clock.advance(10_000L);
    scan();
    assertThat(Roots.rooted(zombie)).isFalse();

    clock.advance(21_000L);
    scan();
    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void hitsOnASnaredMobAddAnExtraApexStack() {
    SiteWatch watch = learn(1);
    ApexPredator apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));
    place(0, 3);
    HunterMob snared = hunter.zombie(0.5D, 6.5D);
    HunterMob loose = hunter.zombie(12.5D, -12.5D);
    scan();

    int looseStep = steps(apex, loose);
    int snaredStep = steps(apex, snared);
    FakePlayer rival = hunter.bench.platform.player("Rival", 0.5D, Y, 5.5D);

    assertThat(snaredStep).isEqualTo(looseStep + 1);
    assertThat(watch.extraStacks(hunter.bench.player, snared)).isEqualTo(1);
    assertThat(watch.extraStacks(hunter.bench.player, rival)).isZero();
  }

  @Test
  void nothingIsGuardedWhileTheOwnerIsFarAway() {
    learn(3);
    place(0, 3);
    FakeMob creeper = creeper(2.5D, 5.5D);
    creeper.swell(20);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    hunter.bench.player.teleport(new Loc(hunter.bench.world, 40.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);

    scan();

    assertThat(creeper.swell()).isEqualTo(20);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void nothingIsGuardedAfterTwoIdleMinutes() {
    learn(1);
    BlockRef placed = place(0, 3);
    scan();
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    Roots.release(zombie);

    clock.advance(2 * MINUTE + 1_000L);
    hunter.bench.advance(1);
    scan();

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(blast(creeper(2.5D, 3.5D), placed).blocks()).containsExactly(placed);
  }

  @Test
  void playersAreNeverSnared() {
    learn(3);
    place(0, 3);
    FakePlayer rival = hunter.bench.platform.player("Rival", 0.5D, Y, 5.5D);

    scan();

    assertThat(Roots.rooted(rival)).isFalse();
  }

  @Test
  void placementsOlderThanHalfAnHourAreNotGuarded() {
    learn(1);
    BlockRef placed = place(0, 3);
    clock.advance(31 * MINUTE);
    hunter.bench.player.teleport(new Loc(hunter.bench.world, 1.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    scan();

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(blast(creeper(2.5D, 3.5D), placed).blocks()).containsExactly(placed);
  }

  @Test
  void withoutMasterBuilderNothingIsGuarded() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    place(0, 3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    scan();

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  private SiteWatch learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.upgrade("architect", MasterBuilder.class, 1);
    return hunter.bench.handler("hunter", "architect", AbilitySlot.THIRD, SiteWatch.class);
  }

  /** The bench player places stone at {@code x}, {@code z} on the bench floor. */
  private BlockRef place(int x, int z) {
    BlockRef block = hunter.bench.world.blockAt(x, Y, z);
    hunter.bench.world.set(x, Y, z, "stone");
    hunter.bench.adapt.post(new BlockPlaceEvent(hunter.bench.player, block, FakeBlockState.of("air"),
        block.relative(BlockFace.DOWN), FakeItem.of("stone"), Hand.MAIN_HAND));
    return block;
  }

  private void scan() {
    hunter.tick(AbilitySlot.THIRD);
  }

  private FakeMob creeper(double x, double z) {
    FakeMob creeper = FakeMob.at(hunter.bench.world, Id.minecraft("creeper"), x, Y, z);
    creeper.trait(EntityTrait.MONSTER);
    hunter.bench.platform.host().track(creeper);
    return creeper;
  }

  private EntityExplodeEvent blast(EntityRef source, BlockRef... blocks) {
    return hunter.bench.adapt.post(new EntityExplodeEvent(source, source.location(), List.of(blocks), 1F));
  }

  /** Stacks two hits on {@code mob} add after the first. */
  private int steps(ApexPredator apex, HunterMob mob) {
    hunter.hit(mob, 1D);
    int first = apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    hunter.hit(mob, 1D);
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis()) - first;
  }
}
