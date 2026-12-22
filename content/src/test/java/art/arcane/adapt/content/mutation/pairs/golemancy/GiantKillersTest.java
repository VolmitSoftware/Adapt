package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Hunter, third ability: Giant Killers lends golems your Big Game Hunter bonus. */
class GiantKillersTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillHunter.class;
  }

  @Override
  String partner() {
    return "hunter";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGolemHitsBigGameWithThreeQuartersOfYourBonusAtTheFirstLevel() {
    learn(1);
    assertThat(handler(GiantKillers.class)).isNotNull();
    rig.learn("hunter", ApexPredator.class, 1);
    HunterBigGameHunter hunter = rig.learn("hunter", HunterBigGameHunter.class, 0);
    int lent = Golems.level(hunter, bench.player);
    assertThat(lent).isPositive();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving ravager = mob("ravager", 4.5D, 0.5D);

    EntityDamageByEntityEvent hit = rig.hit(ravager, golem.mob(), 10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D + hunter.getBonusDamage(lent) * 0.75D), within(1.0E-9D));
  }

  @Test
  void smallMobsAndOwnersWithoutBigGameHunterGetNoBonus() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving ravager = mob("ravager", 4.5D, 0.5D);
    assertThat(rig.hit(ravager, golem.mob(), 10D).damage()).isEqualTo(10D);

    rig.learn("hunter", ApexPredator.class, 1);
    FakeLiving zombie = mob("zombie", 4.5D, 1.5D);
    assertThat(rig.hit(zombie, golem.mob(), 10D).damage()).isEqualTo(10D);
  }
}
