package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Stealth, second ability: Shadow Dash shakes off hunters when dashing unseen. */
class ShadowDashTest {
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
  void anInvisibleDashLosesNearbyHunters() {
    learn(1);
    AgilityMob near = hunter(4.5D);
    AgilityMob far = hunter(12.5D);
    bench.player.setInvisible(true);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(near.target()).isNull();
    assertThat(far.target()).isNotNull();
  }

  @Test
  void onlyHuntersThatWereShakenOffLoseTheirNextAttemptToReacquire() {
    learn(3);
    AgilityMob hunter = hunter(4.5D);
    AgilityMob distant = hunter(15.5D);
    bench.player.setInvisible(true);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(reacquire(hunter)).as("hunter within the dash window").isTrue();
    assertThat(reacquire(distant)).as("out of range").isFalse();
    bench.player.setInvisible(false);
    assertThat(reacquire(hunter)).as("visible player").isFalse();
    bench.player.setInvisible(true);
    bench.platform.scheduler().advance(10);
    assertThat(reacquire(hunter)).as("window expired").isFalse();
  }

  private boolean reacquire(AgilityMob mob) {
    EntityTargetEvent event = new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    // Silent Step also rejects invisible targets. Isolate the shorter, hunter-specific dash window.
    bench.handler("agility", "stealth", AbilitySlot.SECOND, ShadowDash.class).on(event);
    return event.isCancelled();
  }

  @Test
  void theTopLevelReachesFarther() {
    learn(3);
    AgilityMob hunter = hunter(9.5D);
    bench.player.setInvisible(true);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(hunter.target()).isNull();
  }

  @Test
  void aVisibleDashKeepsTheHunters() {
    learn(3);
    AgilityMob hunter = hunter(4.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(hunter.target()).isNotNull();
  }

  @Test
  void theDashesComeBackWhenTheInvisibilityEnds() {
    learn(1);
    AgilityMob hunter = hunter(4.5D);
    EffectInstance invisibility = EffectInstance.of(Id.minecraft("invisibility"), 600, 0);
    bench.player.addEffect(invisibility);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    hunter.setTarget(bench.player);

    bench.player.removeEffect(invisibility.type());
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, invisibility.type(), invisibility, null,
        EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.EXPIRATION));
    bench.player.addEffect(invisibility);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(hunter.target()).isNull();
  }

  private AgilityMob hunter(double x) {
    AgilityMob mob = AgilityMob.at(bench, "zombie", x, 0.5D);
    mob.setTarget(bench.player);
    return mob;
  }

  private void learn(int level) {
    bench.ability("agility", "stealth", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
