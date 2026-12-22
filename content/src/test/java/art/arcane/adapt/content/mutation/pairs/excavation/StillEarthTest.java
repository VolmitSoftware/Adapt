package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Chronos, second ability: Still Earth freezes what a slam hits and hangs the shots on its line. */
class StillEarthTest {
  private static final int Y = SignatureBench.Y;
  private static final double WALK = 0.25D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillChronos.class));
    bench.player.holding(Ground.shovel());
    for (int x = -4; x <= 4; x++) {
      for (int z = -3; z <= 16; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "chronos", AbilitySlot.SECOND, level, Map.of());
    landshaper = Ground.landshaper(bench);
    assertThat(bench.handler("excavation", "chronos", AbilitySlot.SECOND, StillEarth.class)).isNotNull();
  }

  private PlayerInteractEvent slam() {
    PlayerInteractEvent use = Ground.sneakUse(bench, bench.world.blockAt(0, Y - 1, 0));
    bench.advance(1);
    return use;
  }

  private FakeLiving zombie(double z) {
    return walker(Ground.hostile(bench, landshaper, 0.5D, Y, z));
  }

  private static FakeLiving walker(FakeLiving mob) {
    mob.setAttributeBase(Attributes.MOVEMENT_SPEED, WALK);
    return mob;
  }

  private static boolean frozen(LivingRef mob) {
    return mob.attributeValue(Attributes.MOVEMENT_SPEED) < WALK / 2D;
  }

  @Test
  void aSlamFreezesTheCreatureItHitsForTheLevelsTime() {
    learn(1);
    FakeLiving zombie = zombie(3.5D);

    slam();
    boolean during = frozen(zombie);
    bench.advance(25);
    boolean late = frozen(zombie);
    bench.advance(10);

    assertThat(zombie.damageTaken()).as("a frozen mob still takes the slam").isPositive();
    assertThat(during).isTrue();
    assertThat(late).as("1.5 seconds is 30 ticks").isTrue();
    assertThat(frozen(zombie)).isFalse();
  }

  @Test
  void theLevelLengthensTheFreeze() {
    learn(3);
    FakeLiving zombie = zombie(3.5D);

    slam();
    bench.advance(45);
    boolean late = frozen(zombie);
    bench.advance(10);

    assertThat(late).as("2.5 seconds is 50 ticks").isTrue();
    assertThat(frozen(zombie)).isFalse();
  }

  @Test
  void aBossIsHeldForHalfAsLong() {
    learn(3);
    FakeLiving boss = zombie(3.5D);
    boss.trait(EntityTrait.BOSS);

    slam();

    EffectInstance hold = boss.effect(Id.minecraft("slowness"));
    assertThat(hold.amplifier()).isEqualTo(6);
    assertThat(hold.durationTicks()).as("half of 50 ticks").isEqualTo(25);
  }

  @Test
  void aPlayerIsOnlySlowedAndNeverFrozen() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, Y, 3.5D);
    rival.setAttributeBase(Attributes.MOVEMENT_SPEED, WALK);
    FakeLiving zombie = zombie(5.5D);

    slam();

    assertThat(frozen(zombie)).isTrue();
    assertThat(frozen(rival)).isFalse();
    assertThat(TemporalFreezeRegistry.isFrozen(rival)).isFalse();
  }

  @Test
  void shotsCrossingTheLineHangInTheAir() {
    learn(1);
    zombie(3.5D);
    FakeLiving skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"),
        new art.arcane.adapt.platform.value.Loc(bench.world, 9.5D, Y, 14.5D)));
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, Y + 0.5D, 5.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1D));

    slam();

    assertThat(TemporalFreezeRegistry.isFrozen(arrow)).isTrue();
  }

  @Test
  void withoutTheAbilityTheMobIsNotFrozen() {
    bench.kit.mutate("excavation", "chronos");
    landshaper = Ground.landshaper(bench);
    FakeLiving zombie = zombie(3.5D);

    slam();

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(frozen(zombie)).isFalse();
  }
}
