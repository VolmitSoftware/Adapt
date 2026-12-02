package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Stealth, first ability: Blur Sprint hides a top speed runner from far mobs. */
class BlurSprintTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void farMobsCannotStartTargetingATopSpeedRunner() {
    learn(1);
    AgilityParents.topSpeed(bench);
    AgilityMob far = AgilityMob.at(bench, "zombie", 0.5D, 25.5D);
    AgilityMob near = AgilityMob.at(bench, "zombie", 0.5D, 10.5D);

    assertThat(target(far).isCancelled()).isTrue();
    assertThat(target(near).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelHidesFromCloserMobs() {
    learn(3);
    AgilityParents.topSpeed(bench);

    assertThat(target(AgilityMob.at(bench, "zombie", 0.5D, 13.5D)).isCancelled()).isTrue();
  }

  @Test
  void aSidesteppedShotLosesItsShooter() {
    learn(1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    skeleton.setTarget(bench.player);
    bench.player.setSprinting(true);

    AgilityParents.shot(bench, skeleton);

    assertThat(skeleton.target()).isNull();
    assertThat(skeleton.goals().has(LostTargetGoal.KEY)).isTrue();
  }

  @Test
  void aWalkingPlayerStaysVisible() {
    learn(3);

    assertThat(target(AgilityMob.at(bench, "zombie", 0.5D, 25.5D)).isCancelled()).isFalse();
  }

  private EntityTargetEvent target(AgilityMob mob) {
    return bench.adapt.post(new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private void learn(int level) {
    bench.ability("agility", "stealth", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
