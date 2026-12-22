package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Swords, first ability: Drilled Golems carry your sword effects onto golem hits while you hold a sword. */
class DrilledGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSwords.class;
  }

  @Override
  String partner() {
    return "swords";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void anEmptyHandedIronGolemPoisonsAndSlowsWhileYouHoldASword() {
    learn(1);
    assertThat(handler(DrilledGolems.class)).isNotNull();
    rig.learn("swords", Witherblade.class, 1);
    rig.learn("swords", SwordsHamstring.class, 2);
    bench.player.holding(FakeItem.of("iron_sword"));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aBoneGolemStillCarriesYourSwordSkills() {
    learn(1);
    rig.learn("swords", Witherblade.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    GolemRig.Golem golem = rig.golem(GolemBody.BONE, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isTrue();
  }

  @Test
  void holdingAnAxeCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    bench.player.holding(FakeItem.of("iron_axe"));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.effects()).isEmpty();
  }

  @Test
  void anEmptyHandCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.effects()).isEmpty();
  }

  @Test
  void anOwnerBeyondSixteenBlocksCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    bench.player.moveTo(new Loc(bench.world, 24.5D, SignatureBench.Y, 0.5D));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.effects()).isEmpty();
  }

  @Test
  void withoutSwordAdaptationsNothingIsCarried() {
    learn(3);
    ((AdaptationConfig) rig.learn("swords", SwordsBloodyBlade.class, 0).getConfig()).enabled = false;
    ((AdaptationConfig) rig.learn("swords", SwordsPoisonedBlade.class, 0).getConfig()).enabled = false;
    ((AdaptationConfig) rig.learn("swords", SwordsHamstring.class, 0).getConfig()).enabled = false;
    bench.player.holding(FakeItem.of("iron_sword"));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.effects()).isEmpty();
  }

  @Test
  void aSecondHitInsideTheWaitCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving first = mob("zombie", 4.5D, 0.5D);
    FakeLiving second = mob("zombie", 4.5D, 1.5D);

    rig.hit(first, golem.mob(), 4D);
    rig.hit(second, golem.mob(), 4D);

    assertThat(first.hasEffect(Id.minecraft("poison"))).isTrue();
    assertThat(second.effects()).isEmpty();
  }

  @Test
  void oneHitShowsOneNickCarryingEveryBladeSkillItApplied() {
    learn(1);
    rig.learn("swords", Witherblade.class, 1);
    rig.learn("swords", SwordsHamstring.class, 2);
    bench.player.holding(FakeItem.of("iron_sword"));
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(named(cues, GolemancyDeclarations.CUE_BLADE_TRAIL)).singleElement().satisfies((AdaptEffectEvent nick) -> {
      assertThat(nick.args().flag("poison")).isTrue();
      assertThat(nick.args().flag("slow")).isTrue();
      assertThat(nick.location().y()).isCloseTo(zombie.location().y() + zombie.height() * 0.6D, within(1.0E-6D));
    });
  }
}
