package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RunningFramesTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAgility.class;
  }

  @Override
  String partner() {
    return "agility";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  private static final Id MODIFIER = Id.adapt("running-frames");

  @Test
  void followingGolemsRunWithYouWhileYouSprintAndSlowWhenYouStop() {
    learn(1);
    RunningFrames running = handler(RunningFrames.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    bench.player.setSprinting(true);

    running.pulse(bench.player);
    bench.advance(2);
    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNotNull();

    bench.player.setSprinting(false);
    running.pulse(bench.player);
    bench.advance(2);
    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNull();
  }

  @Test
  void quittingMidSprintSlowsTheGolemsAgain() {
    learn(1);
    RunningFrames running = handler(RunningFrames.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    bench.player.setSprinting(true);
    running.pulse(bench.player);
    bench.advance(2);
    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNotNull();

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);

    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNull();
  }

  @Test
  void unlearningMidSprintSlowsTheGolemsAgain() {
    learn(1);
    RunningFrames running = handler(RunningFrames.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    bench.player.setSprinting(true);
    running.pulse(bench.player);
    bench.advance(2);

    running.onLevelChanged(bench.player, 0);
    bench.advance(2);

    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNull();
  }

  @Test
  void workingGolemsStayAtTheirPace() {
    learn(3);
    RunningFrames running = handler(RunningFrames.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 0.5D);
    bench.player.setSprinting(true);

    running.pulse(bench.player);
    bench.advance(2);

    assertThat(golem.mob().modifier(Attributes.MOVEMENT_SPEED, MODIFIER)).isNull();
  }
}
