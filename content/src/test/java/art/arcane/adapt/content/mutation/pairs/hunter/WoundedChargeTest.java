package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Kinetics, first ability: Wounded Charge turns a hit into a charged spear hit. */
class WoundedChargeTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "kinetics", SkillKinetics.class);
    hunter.mutateOnly();
    Lancer lancer = hunter.bench.upgrade("kinetics", Lancer.class, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    FakeItem spear = FakeItem.of("iron_spear");
    hunter.bench.player.holding(lancer.isLance(spear) ? spear : FakeItem.of("trident"));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSpearHitSoonAfterBeingStruckLandsHarder() {
    double plain = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
    hunter.relearn(AbilitySlot.FIRST, 1);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage()).isGreaterThan(plain);
  }

  @Test
  void theChargeIsSpentOnTheFirstHit() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    double charged = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();

    assertThat(hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage()).isLessThan(charged);
  }

  @Test
  void aHigherLevelGivesALargerShareOfLancersBonus() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    double low = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage()).isGreaterThan(low);
  }

  @Test
  void aHitWithoutASpearInHandSpendsNothing() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.bench.player.holding(FakeItem.of("iron_sword"));
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage()).isEqualTo(10D);
  }

  @Test
  void withoutBeingStruckTheHitStaysPlain() {
    double plain = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
    hunter.relearn(AbilitySlot.FIRST, 3);

    assertThat(hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage()).isEqualTo(plain);
  }
}
