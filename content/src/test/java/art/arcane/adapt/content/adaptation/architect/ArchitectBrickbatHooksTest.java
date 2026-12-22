package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectBrickbatHooksTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SNOWBALL = Id.minecraft("snowball");

  @TempDir
  Path data;
  private SignatureBench bench;
  private ArchitectBrickbat brickbat;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectBrickbat found) {
        brickbat = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 3);
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void heftAndThrowableAreReadableFromOtherPackages() {
    assertThat(ArchitectBrickbat.heft(Id.minecraft("obsidian"))).isNotNegative().isFinite();
    assertThat(ArchitectBrickbat.throwable(FakeItem.of("stone"))).isTrue();
    assertThat(ArchitectBrickbat.throwable(FakeItem.of("chest"))).isFalse();
    assertThat(ArchitectBrickbat.throwable(FakeItem.empty())).isFalse();
  }

  @Test
  void aSpentLaunchTakesOneBlockAndFlies() {
    LivingRef zombie = zombie(4.5D);
    FakeItem held = FakeItem.of("stone");
    held.setAmount(3);
    bench.player.holding(held);

    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), zombie, 4D, true)).isTrue();

    assertThat(bench.count(STONE)).isEqualTo(2);
    assertThat(balls()).hasSize(1);
  }

  @Test
  void aSpentLaunchWithNothingToSpendDoesNotFly() {
    LivingRef zombie = zombie(4.5D);

    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), zombie, 4D, true)).isFalse();
    assertThat(balls()).isEmpty();
  }

  @Test
  void aLaunchNeverTargetsTheThrower() {
    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), bench.player, 4D, false)).isFalse();
  }

  @Test
  void hitListenersHearALandedThrowUntilCancelled() {
    LivingRef zombie = zombie(4.5D);
    List<LivingRef> heard = new ArrayList<>();
    Subscription listening = ArchitectBrickbat.onHit((PlayerRef thrower, LivingRef target) -> heard.add(target));
    try {
      assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), zombie, 4D, false)).isTrue();
      land(zombie);
      assertThat(heard).extracting(LivingRef::uuid).containsExactly(zombie.uuid());
    } finally {
      listening.cancel();
    }
    heard.clear();
    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), zombie, 4D, false)).isTrue();
    land(zombie);
    assertThat(heard).isEmpty();
  }

  @Test
  void aRangeBonusRaisesTheThrowRangeOnlyWhenLarger() {
    double own = brickbat.range(bench.player, 0D);
    Subscription bonus = ArchitectBrickbat.rangeBonus(Id.adapt("test/range"), (PlayerRef player) -> own + 10D);
    assertThat(brickbat.range(bench.player, 0D)).isEqualTo(own + 10D);
    bonus.cancel();
    Subscription small = ArchitectBrickbat.rangeBonus(Id.adapt("test/range"), (PlayerRef player) -> 1D);
    assertThat(brickbat.range(bench.player, 0D)).isEqualTo(own);
    small.cancel();
  }

  @Test
  void returnBrickHandsTheLandedItemBack() {
    Loc impact = new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeItemEntity drop = (FakeItemEntity) bench.world.dropItem(impact.position(), FakeItem.of("stone"));
    BrickbatHits.Throw hit = new BrickbatHits.Throw(bench.player, STONE, null, impact, drop);

    assertThat(brickbat.returnBrick(bench.player, hit)).isTrue();

    assertThat(drop.isValid()).isFalse();
    assertThat(held(STONE)).isEqualTo(1);
  }

  @Test
  void returnBrickCollectsADropThatLandsAMomentLaterOnce() {
    Loc impact = new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    BrickbatHits.Throw hit = new BrickbatHits.Throw(bench.player, STONE, null, impact, bench.player);

    assertThat(brickbat.returnBrick(bench.player, hit)).isTrue();
    bench.world.dropItem(impact.position(), FakeItem.of("stone"));
    bench.world.dropItem(impact.position().add(new Vec3(0.2D, 0D, 0D)), FakeItem.of("stone"));
    bench.advance(6);

    assertThat(held(STONE)).isEqualTo(1);
  }

  @Test
  void glassLeavesNothingToReturn() {
    Loc impact = new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    BrickbatHits.Throw hit = new BrickbatHits.Throw(bench.player, Id.minecraft("glass"), null, impact, bench.player);

    assertThat(brickbat.returnBrick(bench.player, hit)).isFalse();
  }

  private int held(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private LivingRef zombie(double x) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, brickbat, Id.minecraft("zombie"),
        new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.world.add(zombie);
    bench.platform.host().track(zombie);
    return zombie;
  }

  private void land(LivingRef target) {
    for (ProjectileRef ball : balls()) {
      bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
    }
    bench.advance(20);
  }

  private List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }
}
