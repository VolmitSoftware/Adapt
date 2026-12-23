package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Hunter, first ability: Brought to Bay. */
class BroughtToBayTest {
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private KineticsBench k;
  private BroughtToBay bay;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashOnTrailedPreyHurlsItFourBlocksAlongTheSwingAtLevelOne() {
    bay = k.learn(AbilitySlot.FIRST, 1, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      smash(prey);

      assertThat(horizontal(prey)).isCloseTo(bay.launchSpeed(4D), within(1.0E-9D));
      assertThat(prey.velocity().z()).isPositive();
      assertThat(spy.named("brought_to_bay")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 0);
    }
  }

  @Test
  void theThrowGrowsWithTheLevel() {
    bay = k.learn(AbilitySlot.FIRST, 3, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    smash(prey);

    assertThat(horizontal(prey)).isCloseTo(bay.launchSpeed(8D), within(1.0E-9D));
  }

  @Test
  void preyOnAKeptBloodTrailIsThrownToo() {
    bay = k.learn(AbilitySlot.FIRST, 1, BroughtToBay.class);
    k.bench.upgrade("hunter", StalkersTrail.class, 1);
    FakeLiving prey = k.zombie(0.5D, 2.5D);
    PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class).wounds.mark(k.bench.player, prey, 400L, 64D, 64);
    smash(prey);

    assertThat(horizontal(prey)).isCloseTo(bay.launchSpeed(4D), within(1.0E-9D));
  }

  @Test
  void onlyBloodTrailPreyIsThrown() {
    k.learn(AbilitySlot.FIRST, 3, BroughtToBay.class);
    FakeLiving fresh = k.zombie(0.5D, 2.5D);
    smash(fresh);

    assertThat(horizontal(fresh)).isZero();
  }

  @Test
  void aRunningSpearHitThrowsToo() {
    bay = k.learn(AbilitySlot.FIRST, 1, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    k.holdSpear();
    run();
    k.bench.kit.hit(k.bench.player, prey, HIT, false);
    k.bench.advance(1);

    assertThat(horizontal(prey)).isCloseTo(bay.launchSpeed(4D), within(1.0E-9D));
  }

  @Test
  void aWallTakesAShareOfTheHitAndPinsIt() {
    k.learn(AbilitySlot.FIRST, 2, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    k.bench.world.set(0, SignatureBench.Y, 3, "stone");
    double before = prey.health();
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      smash(prey);
      k.bench.advance(3);

      assertThat(before - prey.health()).isCloseTo(HIT * 0.6D, within(1.0E-6D));
      assertThat(prey.effects()).isNotEmpty();
      assertThat(spy.named("brought_to_bay")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 1
          && sent.args().flag("wall"));
    }
  }

  @Test
  void aPackmateStruckTakesHalfIsKnockedDownAndIsNeverThrownInTurn() {
    k.learn(AbilitySlot.FIRST, 1, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    FakeLiving packmate = trailed(FakeMob.at(k.bench.world, Id.minecraft("zombie"), 0.5D, SignatureBench.Y, 3.3D));
    double preyBefore = prey.health();
    double mateBefore = packmate.health();
    smash(prey);
    k.bench.advance(3);

    assertThat(preyBefore - prey.health()).isCloseTo(HIT * 0.4D, within(1.0E-6D));
    assertThat(mateBefore - packmate.health()).isCloseTo(HIT * 0.2D, within(1.0E-6D));
    assertThat(Roots.dazed(packmate)).isTrue();
    assertThat(horizontal(packmate)).isZero();
  }

  @Test
  void bossesMoveTwoBlocksAndIgnoreCreaturesInTheWay() {
    bay = k.learn(AbilitySlot.FIRST, 3, BroughtToBay.class);
    FakeLiving boss = trailed(FakeMob.at(k.bench.world, Id.minecraft("warden"), 0.5D, SignatureBench.Y, 2.5D));
    FakeLiving mate = k.zombie(0.5D, 3.3D);
    double before = mate.health();
    smash(boss);
    k.bench.advance(3);

    assertThat(horizontal(boss)).isCloseTo(bay.launchSpeed(2D), within(1.0E-9D));
    assertThat(mate.health()).isEqualTo(before);
  }

  @Test
  void playersAreThrownThreeBlocksTakeAtMostSixAndAreNeverPinned() {
    bay = k.learn(AbilitySlot.FIRST, 3, BroughtToBay.class);
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    trailed(rival);
    k.bench.world.set(0, SignatureBench.Y, 3, "stone");
    double before = rival.health();
    k.holdMace();
    k.bench.adapt.post(new EntityDamageByEntityEvent(rival, k.bench.player, k.bench.player,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, Id.minecraft("mace_smash"), 20D, false,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
    k.bench.advance(3);

    assertThat(horizontal(rival)).isCloseTo(bay.launchSpeed(3D), within(1.0E-9D));
    assertThat(before - rival.health()).isCloseTo(6D, within(1.0E-6D));
    assertThat(rival.effects()).isEmpty();
  }

  @Test
  void theSameTargetWaitsSixSeconds() {
    k.learn(AbilitySlot.FIRST, 1, BroughtToBay.class);
    FakeLiving prey = trailed(k.zombie(0.5D, 2.5D));
    smash(prey);
    prey.setVelocity(Vec3.ZERO);
    smash(prey);

    assertThat(horizontal(prey)).isZero();
  }

  @Test
  void petsAndNamedCreaturesAreNeverThrown() {
    k.learn(AbilitySlot.FIRST, 3, BroughtToBay.class);
    FakeLiving pet = trailed(k.zombie(0.5D, 2.5D));
    pet.setTameOwner(k.bench.player.uuid());
    FakeLiving named = trailed(k.zombie(1.5D, 2.5D));
    named.setCustomName("Rex", true);
    smash(pet);
    smash(named);

    assertThat(horizontal(pet)).isZero();
    assertThat(horizontal(named)).isZero();
  }

  private <T extends LivingRef> T trailed(T target) {
    assertThat(k.bench.upgrade("hunter", StalkersTrail.class, 1).refresh(k.bench.player, target)).isTrue();
    return target;
  }

  private void smash(FakeLiving target) {
    k.holdMace();
    k.bench.adapt.post(k.damage(target, "mace_smash", HIT));
    k.bench.advance(1);
  }

  private void run() {
    Loc from = k.bench.player.location();
    Loc to = from.add(0D, 0D, 0.3D);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, to));
  }

  private static double horizontal(LivingRef entity) {
    return entity.velocity().withY(0D).length();
  }
}
