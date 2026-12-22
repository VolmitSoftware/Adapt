package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Stealth, second ability: Smoking Frame blinds attackers and hides you after a heavy hit. */
class SmokingFrameTest extends GolemAbilityTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillStealth.class;
  }

  @Override
  String partner() {
    return "stealth";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aHeavyHitBlindsTheAttackerAndHidesYouClose() {
    learn(1);
    assertThat(handler(SmokingFrame.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);

    rig.hit(golem.mob(), zombie, 20D);

    assertThat(zombie.hasEffect(BLINDNESS)).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
  }

  @Test
  void aLightHitMakesNoSmoke() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);

    rig.hit(golem.mob(), zombie, 2D);

    assertThat(zombie.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aHeavyHitVentsTheFrameOnceTowardTheAttacker() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    rig.hit(golem.mob(), zombie, 20D);

    assertThat(named(cues, GolemancyDeclarations.CUE_FRAME_VENT)).singleElement().satisfies((AdaptEffectEvent vent) -> {
      assertThat(vent.args().text("body", "")).isEqualTo("COPPER");
      assertThat(vent.args().vector("from", null).x()).isGreaterThan(0.9D);
    });
  }
}
