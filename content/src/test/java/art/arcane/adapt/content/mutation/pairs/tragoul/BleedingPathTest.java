package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.adaptation.AbilityDamage;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Agility, second ability: Bleeding Path leaves a blood trail that bleeds and slows what stands on it. */
class BleedingPathTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Slipstream stream;
  private CrimsonTide tide;
  private OverflowHealMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAgility.class));
    bench.kit.mutate("tragoul", "agility");
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    stream = bench.upgrade("agility", Slipstream.class, 1);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    zombie = OverflowHealBench.hunter(bench, 0.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobOnTheTrailBleedsTwoPerSecondAtTheFirstLevel() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);

    pulse(path);

    assertThat(zombie.health()).isEqualTo(19D);
  }

  @Test
  void theTopLevelBleedsFourPerSecond() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);

    pulse(path);

    assertThat(zombie.health()).isEqualTo(18D);
  }

  @Test
  void theTrailSlowsWhatStandsOnIt() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);

    pulse(path);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aMobOffTheTrailTakesNothingAndIsNotSlowed() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);
    OverflowHealMob far = OverflowHealBench.hunter(bench, 0.5D, 9.5D);

    pulse(path);

    assertThat(far.health()).isEqualTo(20D);
    assertThat(far.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void walkingLeavesNoTrail() {
    BleedingPath path = learn(3);

    pulse(path);

    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aSprintBelowTheMinimumRunBonusLeavesNoTrail() {
    BleedingPath path = learn(3);
    path.getConfig().minimumRunBonus = 0.15D;
    bench.player.setSprinting(true);

    pulse(path);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aFullRunLeavesTheTrail() {
    BleedingPath path = learn(1);
    path.getConfig().minimumRunBonus = 0.15D;
    bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }

    pulse(path);

    assertThat(stream.bonus(bench.player)).isGreaterThanOrEqualTo(0.15D);
    assertThat(zombie.health()).isEqualTo(19D);
  }

  @Test
  void aCrowdIsHeldToTenCreatures() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);
    List<OverflowHealMob> crowd = new ArrayList<>();
    crowd.add(zombie);
    for (int index = 0; index < 11; index++) {
      crowd.add(OverflowHealBench.hunter(bench, 0.5D, 0.5D));
    }

    pulse(path);

    assertThat(crowd.stream().filter((OverflowHealMob mob) -> mob.health() < 20D).count()).isEqualTo(10L);
  }

  @Test
  void aPlayerOnTheTrailTakesHalf() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);
    PlayerRef rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 0.5D);
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    zombie.setHealth(20D);

    pulse(path);

    assertThat(rival.health()).isCloseTo(19.5D, within(1.0E-9D));
    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void anOwnPetOnTheTrailIsLeftAlone() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);
    OverflowHealMob wolf = OverflowHealMob.pet(bench.platform, bench.player, 0.5D, 0.5D);
    wolf.trait(EntityTrait.MONSTER);
    wolf.trait(EntityTrait.ENEMY);

    pulse(path);

    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(wolf.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void crimsonTideSiphonsAShareOfWhatTheTrailTook() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);
    bench.player.setHealth(10D);

    pulse(path);

    assertThat(bench.player.health()).isCloseTo(10D + (2D * tide.getHealPercent(1)), within(1.0E-9D));
  }

  @Test
  void aFarmedMobFillsNoReservoirAndHealsNothing() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);
    bench.player.setHealth(10D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    pulse(path);

    assertThat(zombie.health()).isEqualTo(18D);
    assertThat(bench.player.health()).isEqualTo(10D);
  }

  @Test
  void theBleedIsAbilityDamageSoMeleeUpgradesSkipIt() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);
    List<Boolean> dealing = new ArrayList<>();
    FakeLiving mob = bench.platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.platform.world(), 0.5D, 61D, 0.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        dealing.add(AbilityDamage.dealing());
        super.damage(amount, source);
      }
    });
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);

    pulse(path);

    assertThat(dealing).isNotEmpty().containsOnly(true);
  }

  @Test
  void eachNewBlockOfTheTrailStepsOnceWithTheHeading() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      path.step(bench.player, System.currentTimeMillis());
      path.step(bench.player, System.currentTimeMillis());

      assertThat(spy.named("trail_step")).hasSize(1);
      assertThat(spy.named("trail_step").get(0).args().has("yaw")).isTrue();
    }
  }

  private BleedingPath learn(int level) {
    bench.kit.learn("tragoul", "agility", AbilitySlot.SECOND, level);
    BleedingPath path = bench.handler("tragoul", "agility", AbilitySlot.SECOND, BleedingPath.class);
    path.getConfig().minimumRunBonus = 0D;
    return path;
  }

  private void pulse(BleedingPath path) {
    path.step(bench.player, System.currentTimeMillis());
    bench.advance(2);
  }
}
