package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Unarmed, second ability: Swinging Decoy punches hunters that strike your decoy. */
class SwingingDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHunterStrikingTheDecoyTakesAQuarterOfYourFistDamage() {
    bench.ability("stealth", "unarmed", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "unarmed", AbilitySlot.SECOND, SwingingDecoy.class)).isNotNull();
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void itPunchesOnceEveryTwoSeconds() {
    bench.ability("stealth", "unarmed", AbilitySlot.SECOND, 3);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);
    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void withAToolInHandTheDecoyDoesNotPunch() {
    bench.ability("stealth", "unarmed", AbilitySlot.SECOND, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_pickaxe")));
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void theCounterLandsOnTheHuntersSideFacingTheDecoyWithoutASweep() {
    bench.ability("stealth", "unarmed", AbilitySlot.SECOND, 1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);
    List<AdaptEffectEvent> fists = StealthCueLog.cues(bench, "decoy_fist");
    List<AdaptEffectEvent> counters = StealthCueLog.cues(bench, "decoy_counter");

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(fists).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.location().x()).isBetween(decoy.location().x(), mob.location().x());
      assertThat(event.location().y()).isCloseTo(mob.location().y() + mob.height() * 0.6D, within(1.0E-9D));
      assertThat(event.args().vector("dir", Vec3.ZERO).x()).isPositive();
    });
    assertThat(counters).isEmpty();
    assertThat(bench.player.heardSounds()).doesNotContain(Id.minecraft("entity.player.attack.sweep"));
  }
}
