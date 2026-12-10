package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Ranged, third ability: Return Fire sends your next arrow after a dodged shooter. */
class ReturnFireTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theNextArrowSeeksTheMarkedShooter() {
    learn(1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 10.5D, 0.5D);
    AgilityParents.shot(bench, skeleton);

    FakeProjectile arrow = loose();

    assertThat(arrow.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void anArrowNotYetSpawnedAtTheShotStillSeeks() {
    learn(1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 10.5D, 0.5D);
    AgilityParents.shot(bench, skeleton);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    arrow.setValid(false);

    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    arrow.setValid(true);
    flight();

    assertThat(arrow.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void anArrowWithoutAMarkFliesStraight() {
    learn(3);
    AgilityMob.at(bench, "skeleton", 10.5D, 0.5D);

    FakeProjectile arrow = loose();

    assertThat(arrow.velocity().x()).isZero();
  }

  private FakeProjectile loose() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    flight();
    return arrow;
  }

  /** One tick of flight: the ability steers its seeking arrows. */
  private void flight() {
    bench.handler("agility", "ranged", AbilitySlot.THIRD, ReturnFire.class).onTick();
    bench.advance(1);
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
