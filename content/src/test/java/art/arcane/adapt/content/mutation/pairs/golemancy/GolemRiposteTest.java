package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Swords, second ability: Golem Riposte opens your Riposte Window when a Guardian is hit. */
class GolemRiposteTest extends GolemAbilityTest {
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
    return AbilitySlot.SECOND;
  }

  @Test
  void aHitOnYourGuardianOpensTheWindowOnItsAttacker() {
    learn(1);
    assertThat(handler(GolemRiposte.class)).isNotNull();
    SwordsRiposteWindow riposte = rig.learn("swords", SwordsRiposteWindow.class, 1);
    int level = Golems.level(riposte, bench.player);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    bench.player.holding(FakeItem.of("iron_sword"));

    rig.hit(guardian.mob(), zombie, 4D);
    double dealt = bench.kit.hit(bench.player, zombie, 5D, false).damage();

    assertThat(dealt).isCloseTo(5D * (1D + riposte.getDamageBonus(level)), within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void aGolemWithoutAGuardianCoreOpensNothing() {
    learn(3);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    bench.player.holding(FakeItem.of("iron_sword"));

    rig.hit(guardian.mob(), zombie, 4D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void aGuardianFarFromYouOpensNothing() {
    learn(3);
    rig.learn("swords", SwordsRiposteWindow.class, 1);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 30.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    bench.player.holding(FakeItem.of("iron_sword"));

    rig.hit(guardian.mob(), zombie, 4D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }
}
