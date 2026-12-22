package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Agility, third ability: Bone Rebuke sends a sidestepped arrow back as a thorns shard. */
class BoneRebukeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CrimsonTide tide;
  private Untouchable untouchable;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAgility.class));
    bench.kit.mutate("tragoul", "agility");
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    untouchable = bench.upgrade("agility", Untouchable.class, 1);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSidesteppedArrowComesBackAsThornsTimesOneAndAHalf() {
    BoneRebuke rebuke = learn(1);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    double thorns = tide.getReflectDamage(1);
    assertThat(shooter.health()).isCloseTo(20D - (thorns * 1.5D) - tide.getDrainDamage(1), within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsHarder() {
    BoneRebuke rebuke = learn(3);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    assertThat(shooter.health()).isCloseTo(20D - (tide.getReflectDamage(1) * 2.5D) - tide.getDrainDamage(1),
        within(1.0E-9D));
  }

  @Test
  void theDrainHealsThePlayer() {
    BoneRebuke rebuke = learn(1);
    bench.player.setHealth(10D);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    assertThat(bench.player.health()).isCloseTo(10D + tide.getDrainDamage(1), within(1.0E-9D));
  }

  @Test
  void aWalkingPlayerGetsNoShard() {
    BoneRebuke rebuke = learn(3);
    bench.player.setSprinting(false);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    assertThat(shooter.health()).isEqualTo(20D);
  }

  @Test
  void aDispenserArrowMakesNoShard() {
    BoneRebuke rebuke = learn(3);
    OverflowHealMob bystander = OverflowHealBench.hunter(bench, 0.5D, 5.5D);

    rebuke.sidestepped(bench.player, arrow(null));
    bench.advance(2);

    assertThat(bystander.health()).isEqualTo(20D);
  }

  @Test
  void oneShardPerShooterPerSecond() {
    BoneRebuke rebuke = learn(1);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);
    double once = shooter.health();
    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    assertThat(shooter.health()).isEqualTo(once);
  }

  @Test
  void aShooterBeyondFortyEightBlocksGetsNothing() {
    BoneRebuke rebuke = learn(3);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 60.5D);

    rebuke.sidestepped(bench.player, arrow(shooter));
    bench.advance(2);

    assertThat(shooter.health()).isEqualTo(20D);
  }

  @Test
  void aPlayerShooterTakesThornsTimesOne() {
    BoneRebuke rebuke = learn(3);
    PlayerRef rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 20.5D);
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);

    rebuke.sidestepped(bench.player, arrow(rival));
    bench.advance(2);

    assertThat(rival.health()).isCloseTo(20D - tide.getReflectDamage(1) - tide.getDrainDamage(1), within(1.0E-9D));
  }

  @Test
  void anOwnPetShooterIsLeftAlone() {
    BoneRebuke rebuke = learn(3);
    OverflowHealMob wolf = OverflowHealMob.pet(bench.platform, bench.player, 0.5D, 10.5D);

    rebuke.sidestepped(bench.player, arrow(wolf));
    bench.advance(2);

    assertThat(wolf.health()).isEqualTo(20D);
  }

  @Test
  void aRealDodgeSendsTheShardBack() {
    learn(3);
    alwaysDodge();
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);
    FakeProjectile arrow = arrow(shooter);

    EntityDamageByEntityEvent shot = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY));
    bench.advance(2);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(shooter.health()).isLessThan(20D);
  }

  @Test
  void theBurstAndTheLandingEachCueOnce() {
    BoneRebuke rebuke = learn(1);
    OverflowHealMob shooter = OverflowHealBench.hunter(bench, 0.5D, 20.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      rebuke.sidestepped(bench.player, arrow(shooter));
      bench.advance(2);

      assertThat(spy.named("bone_rebuke")).hasSize(2);
      assertThat(spy.named("bone_rebuke").get(0).args().has("dx")).isTrue();
    }
  }

  private BoneRebuke learn(int level) {
    bench.kit.learn("tragoul", "agility", AbilitySlot.THIRD, level);
    return bench.handler("tragoul", "agility", AbilitySlot.THIRD, BoneRebuke.class);
  }

  private FakeProjectile arrow(EntityRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 6.5D)));
    arrow.setShooter(shooter);
    bench.platform.host().track(arrow);
    return arrow;
  }

  private void alwaysDodge() {
    try {
      Object config = untouchable.getConfig();
      Field base = config.getClass().getDeclaredField("dodgeChanceBase");
      Field perLevel = config.getClass().getDeclaredField("dodgeChancePerLevel");
      base.setAccessible(true);
      perLevel.setAccessible(true);
      base.set(config, 1D);
      perLevel.set(config, 0D);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }
}
