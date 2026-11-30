package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Ranged, second ability: Pinning Snow puts your Pinning Shot slow on frost golem snowballs. */
class PinningSnowTest extends GolemAbilityTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRanged.class;
  }

  @Override
  String partner() {
    return "ranged";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aFrostGolemSnowballSlowsAtHalfYourPinningShot() {
    learn(1);
    assertThat(handler(PinningSnow.class)).isNotNull();
    rig.learn("ranged", HuntersWeb.class, 1);
    RangedPinningShot pinning = rig.learn("ranged", RangedPinningShot.class, 0);
    int lent = Golems.level(pinning, bench.player);
    GolemRig.Golem golem = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);

    rig.shot(zombie, golem.mob(), "snowball", 0D);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo((int) Math.round(pinning.getDurationTicks(lent) * 0.5D));
  }

  @Test
  void withoutPinningShotOrFromAnotherProjectileNothingSlows() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);
    rig.shot(zombie, golem.mob(), "snowball", 0D);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    rig.learn("ranged", HuntersWeb.class, 1);
    rig.shot(zombie, golem.mob(), "arrow", 2D);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }
}
