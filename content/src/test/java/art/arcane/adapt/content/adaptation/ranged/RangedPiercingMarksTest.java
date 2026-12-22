package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Piercing marks every body the arrow goes through and joins each to the one before it. */
class RangedPiercingMarksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<AdaptEffectEvent> marks = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (RangedFidelity.CUE_PIERCING.equals(event.cue())) {
        marks.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void eachPiercedBodyIsMarkedInAndOutAndJoinedToTheOneBefore() {
    learn(3);
    FakeProjectile arrow = piercingArrow();

    hit(creeper(3D), arrow);
    hit(creeper(6D), arrow);

    assertThat(marks).hasSize(2);
    FxArgs first = marks.get(0).args();
    FxArgs second = marks.get(1).args();
    assertThat(first.has("from")).isFalse();
    assertThat(marks.get(0).location().x()).isLessThan(3D);
    assertThat(first.vector("exit", Vec3.ZERO).x()).isGreaterThan(3D).isLessThan(3.5D);
    assertThat(second.vector("from", Vec3.ZERO)).isEqualTo(first.vector("exit", Vec3.ZERO));
    assertThat(marks.get(1).location().x()).isLessThan(6D).isGreaterThan(5.5D);
  }

  @Test
  void anArrowWithoutPiercingLeavesNoMark() {
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 2D, 61.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));

    hit(creeper(3D), arrow);

    assertThat(marks).isEmpty();
  }

  private FakeProjectile piercingArrow() {
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 2D, 61.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    arrow.setPierceLevel(3);
    RangedPiercing.applyPiercingState(arrow, true, 0);
    return arrow;
  }

  private FakeLiving creeper(double x) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, 0.5D)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private void hit(FakeLiving target, FakeProjectile arrow) {
    adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false,
        FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    Adaptation<?> piercing = registry.getSkill("ranged").getAdaptations().stream().filter(RangedPiercing.class::isInstance)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("ranged").setAdaptation(piercing, level);
  }
}
