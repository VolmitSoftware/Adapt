package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClods;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, second ability: Grit Blind turns a Clod Hurler clod into a blinding opener. */
class GritBlindTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private GritBlind blind;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
    hunter.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    cues = hunter.cues(HunterPairCues.GRIT_BLIND);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.parent("excavation", ExcavationClodHurler.ID, ExcavationClodHurler.class, 5);
    hunter.learn(AbilitySlot.SECOND, level);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    hunter.bench.upgrade("hunter", art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail.class, 1);
    blind = hunter.bench.handler("hunter", "excavation", AbilitySlot.SECOND, GritBlind.class);
  }

  private List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : hunter.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  /** Digs a block of dirt, which Clod Hurler throws at the zombie in sight, and lands the clod. */
  private void clodAt(HunterMob target) {
    int before = balls().size();
    hunter.bench.world.set(0, 60, 1, "dirt");
    hunter.bench.platform.protection().attemptBreak(hunter.bench.player, hunter.bench.world.blockAt(0, 60, 1));
    List<ProjectileRef> thrown = balls();
    assertThat(thrown).hasSize(before + 1);
    hunter.bench.adapt.post(new ProjectileHitEvent(thrown.get(thrown.size() - 1), target, null, null));
    hunter.bench.advance(20);
  }

  private ExcavationClods.Strike strike(HunterMob target) {
    return new ExcavationClods.Strike(hunter.bench.player, target, Id.minecraft("dirt"),
        new Loc(hunter.bench.world, 0.5D, 61D, 4.5D), null);
  }

  private int stacks(HunterMob mob) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private int opener(int level, double share) {
    int cap = apex.getRampCap(apex.getActiveLevel(hunter.bench.player));
    return Math.max(1, (int) Math.round(cap * share));
  }

  @Test
  void aClodHitBlindsDropsTheTargetAndOpensTheRampWithAnUnseenHitAtLevelOne() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);
    zombie.setTarget(hunter.bench.player);

    clodAt(zombie);

    assertThat(MobGoals.blinded(zombie)).isTrue();
    assertThat(zombie.target()).isNull();
    assertThat(cues).hasSize(1);
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();

    hunter.hit(zombie, 4D);
    assertThat(stacks(zombie)).isGreaterThanOrEqualTo(opener(1, 0.3D));
    EntityDeathEvent killed = hunter.kill(zombie);
    assertThat(HunterTrophies.precision(killed, hunter.bench.player, 100D).precise()).isTrue();
  }

  @Test
  void theLevelLengthensTheBlindnessAndRaisesTheOpeningShare() {
    learn(3);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);

    blind.struck(strike(zombie));
    hunter.bench.advance(60);
    assertThat(MobGoals.blinded(zombie)).isTrue();
    hunter.bench.advance(25);
    assertThat(MobGoals.blinded(zombie)).isFalse();
    assertThat(blind.getConfig().rampShareByLevel[2]).isEqualTo(0.5D);

    blind.struck(strike(hunter.zombie(1.5D, 9.5D)));
    HunterMob other = hunter.zombie(2.5D, 9.5D);
    blind.struck(strike(other));
    hunter.hit(other, 4D);
    assertThat(stacks(other)).isGreaterThanOrEqualTo(opener(3, 0.5D));
  }

  @Test
  void theWindowEndsWithTheBlindness() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);

    blind.struck(strike(zombie));
    hunter.bench.advance(45);
    hunter.hit(zombie, 4D);

    assertThat(stacks(zombie)).isLessThan(opener(1, 0.3D));
  }

  @Test
  void onlyTheFirstHitOpensTheRamp() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);
    blind.struck(strike(zombie));

    hunter.hit(zombie, 4D);
    int first = stacks(zombie);
    hunter.hit(zombie, 4D);

    assertThat(stacks(zombie)).isLessThan(first + opener(1, 0.3D));
  }

  @Test
  void aCreatureIsBlindedOnceEveryEightSeconds() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);

    blind.struck(strike(zombie));
    hunter.bench.advance(45);
    assertThat(MobGoals.blinded(zombie)).isFalse();
    blind.struck(strike(zombie));

    assertThat(MobGoals.blinded(zombie)).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void bossesAreImmune() {
    learn(1);
    HunterMob warden = hunter.mob("warden", 0.5D, 9.5D);

    blind.struck(strike(warden));

    assertThat(MobGoals.blinded(warden)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void aPlayerGetsOneSecondOfBlindnessAndAtMostTwoStacks() {
    learn(1);
    art.arcane.adapt.testkit.FakePlayer victim = new art.arcane.adapt.testkit.FakePlayer(
        "Victim", new Loc(hunter.bench.world, 0.5D, 61D, 9.5D));
    hunter.bench.world.add(victim);
    hunter.bench.platform.host().track(victim);

    blind.struck(new ExcavationClods.Strike(hunter.bench.player, victim, Id.minecraft("dirt"),
        new Loc(hunter.bench.world, 0.5D, 61D, 4.5D), null));

    assertThat(victim.effect(BLINDNESS)).isNotNull();
    assertThat(victim.effect(BLINDNESS).durationTicks()).isEqualTo(20);

    hunter.hit(victim, 4D);
    int stacks = apex.ramps.stacks(hunter.bench.player.uuid(), victim.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    assertThat(stacks).isBetween(blind.getConfig().playerStackCap, blind.getConfig().playerStackCap + 1);
  }

  @Test
  void theNeededParentsGateTheAbility() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 9.5D);
    hunter.parent("excavation", ExcavationClodHurler.ID, ExcavationClodHurler.class, 0);
    hunter.bench.upgrade("hunter", ApexPredator.class, 0);

    blind.struck(strike(zombie));

    assertThat(MobGoals.blinded(zombie)).isFalse();
  }
}
