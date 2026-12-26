package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.adaptation.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Ranged, first ability: Hive Mark outlines the mob you shot and sends your bees to hunt it. */
class HiveMarkTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRanged.class));
    bench.world.spawns(BEE, (Loc at) -> new HerbalismG3Mob(BEE, at));
    zombie = MutationKit.zombie(bench.world, 12.5D, Y, 0.5D);
    zombie.setHealth(20D);
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void beesFromThePlayersPatchFlyOutAndStingTheShotMob() {
    learn(1);
    grassAtFeet();

    shoot(zombie);

    List<EntityRef> bees = summoned();
    assertThat(bees).hasSize(2);
    assertThat(bees).allSatisfy((EntityRef bee) -> assertThat(bee.velocity().x()).as("flying out toward x 12.5").isPositive());
    arrive(bees.get(0), zombie);
    bench.advance(11);
    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void theMarkStaysOutlinedWhileNoBeeIsStinging() {
    learn(1);
    grassAtFeet();
    List<long[]> outlines = new ArrayList<>();
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                            int durationTicks) {
        outlines.add(new long[]{AdaptApi.platform().host().currentTick(), durationTicks});
        return true;
      }
    });
    try {
      shoot(zombie);
      bench.advance(40);
    } finally {
      AdaptPorts.uninstall(MarkPort.class);
    }

    long now = AdaptApi.platform().host().currentTick();
    assertThat(zombie.health()).as("no bee has reached it yet").isEqualTo(20D);
    assertThat(outlines).anySatisfy((long[] outline) -> assertThat(outline[0] + outline[1]).isGreaterThan(now));
  }

  @Test
  void theMarkGlowsForTheWholeChaseWithoutTheMod() {
    learn(1);
    grassAtFeet();

    shoot(zombie);
    bench.advance(2);
    assertThat(bench.glows(zombie)).as("while the bees fly out").isTrue();
    arrive(summoned().get(0), zombie);
    bench.advance(100);
    assertThat(bench.glows(zombie)).as("while they sting").isTrue();
    bench.advance(120);

    assertThat(bench.glows(zombie)).as("after the chase").isFalse();
  }

  @Test
  void theBeesFollowTheMarkAroundACorner() {
    learn(3);
    grassAtFeet();
    shoot(zombie);
    EntityRef bee = summoned().get(0);
    arrive(bee, zombie);
    bench.advance(11);
    double afterFirst = zombie.health();
    assertThat(afterFirst).isLessThan(20D);

    zombie.teleport(new Loc(bench.world, 12.5D, Y, 8.5D), null);
    bench.advance(11);
    assertThat(bee.velocity().z()).as("chasing the mark to z 8.5").isPositive();
    arrive(bee, zombie);
    bench.advance(11);

    assertThat(zombie.health()).isLessThan(afterFirst);
  }

  @Test
  void aStingDoesNotCountAsAMeleeHit() {
    learn(1);
    List<Boolean> dealing = new ArrayList<>();
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 6.5D, Y, 0.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        dealing.add(AbilityDamage.dealing());
        super.damage(amount, source);
      }
    });
    mob.trait(EntityTrait.MONSTER);
    mob.setHealth(20D);
    HerbalismG3Mob.animal(bench.platform, BEE, 6.5D, 1.5D);

    shoot(mob);
    bench.advance(1);

    assertThat(dealing).isNotEmpty().containsOnly(true);
  }

  @Test
  void beesComeBackWhenTheChaseEnds() {
    learn(1);
    HerbalismG3Mob bee = HerbalismG3Mob.animal(bench.platform, BEE, 3.5D, 0.5D);

    shoot(zombie);
    arrive(bee, zombie);
    bench.advance(140);

    assertThat(bee.isValid()).isTrue();
    assertThat(bee.velocity().x()).as("pushed back toward the player at x 0.5").isNegative();
  }

  @Test
  void summonedBeesFadeWhenTheChaseEnds() {
    learn(1);
    grassAtFeet();
    shoot(zombie);
    List<EntityRef> bees = summoned();
    arrive(bees.get(0), zombie);

    bench.advance(140);

    assertThat(bees).noneMatch(EntityRef::isValid);
  }

  @Test
  void anArcherOnBareStoneWithNoBeesCallsNone() {
    learn(3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");

    shoot(zombie);
    bench.advance(20);

    assertThat(summoned()).isEmpty();
    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aMobBeyondMarkRangeIsNotMarked() {
    learn(3);
    grassAtFeet();
    FakeLiving far = MutationKit.zombie(bench.world, 40.5D, Y, 0.5D);
    HerbalismG3Mob wild = HerbalismG3Mob.animal(bench.platform, BEE, 2.5D, 0.5D);

    shoot(far);

    assertThat(summoned()).isEmpty();
    assertThat(wild.velocity().lengthSquared()).isZero();
  }

  @Test
  void aPlayerShotCallsNoBees() {
    learn(3);
    grassAtFeet();
    FakePlayer rival = bench.platform.player("Rival", 6.5D, Y, 0.5D);

    shoot(rival);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void aSecondShotDuringTheCooldownCallsNoMoreBees() {
    learn(1);
    grassAtFeet();
    shoot(zombie);
    assertThat(summoned()).hasSize(2);

    shoot(zombie);

    assertThat(summoned()).hasSize(2);
  }

  @Test
  void aCancelledHitCallsNoBees() {
    learn(3);
    grassAtFeet();

    EntityDamageByEntityEvent hit = arrowHit(zombie);
    hit.setCancelled(true);
    bench.adapt.post(hit);

    assertThat(summoned()).isEmpty();
  }

  private void learn(int level) {
    bench.ability("herbalism", "ranged", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "ranged", AbilitySlot.FIRST, HiveMark.class).getRequired()).isEmpty();
  }

  @Test
  void aMarkWithSummonedBeesSendsOneSoundPerMuster() {
    learn(1);
    grassAtFeet();

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      shoot(zombie);

      List<HerbalismCueSpy.Sent> rises = spy.named("bees_rise");
      assertThat(rises).hasSize(2);
      assertThat(rises).filteredOn((HerbalismCueSpy.Sent sent) -> sent.args().flag("sound")).hasSize(1);
    }
  }

  private void grassAtFeet() {
    bench.world.set(0, SignatureBench.Y - 1, 0, "grass_block");
  }

  private List<EntityRef> summoned() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.isValid() && SummonedBees.isSummoned(entity))
        .toList();
  }

  private static void arrive(EntityRef bee, LivingRef target) {
    bee.teleport(target.location().add(0D, 1D, 0.5D), null);
  }

  private void shoot(LivingRef target) {
    bench.adapt.post(arrowHit(target));
  }

  private EntityDamageByEntityEvent arrowHit(LivingRef target) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        target.location().add(-0.5D, 1D, 0D)));
    arrow.setShooter(bench.player);
    return new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY);
  }
}
