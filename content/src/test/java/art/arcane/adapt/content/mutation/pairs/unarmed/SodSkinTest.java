package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Excavation, third ability: Sod Skin spends stored Earth to soften hits. */
class SodSkinTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedCueSpy cues;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    cues = new UnarmedCueSpy();
  }

  @AfterEach
  void stop() {
    cues.close();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.THIRD, level);
    bench.handler("unarmed", "excavation", AbilitySlot.FIRST, EarthClap.class);
    bench.handler("unarmed", "excavation", AbilitySlot.THIRD, SodSkin.class);
  }

  private EntityDamageEvent hit(DamageCause cause, double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, cause, Id.minecraft("generic"), damage, FinalDamage.IDENTITY));
  }

  private int earth() {
    return EarthStore.get(bench.player);
  }

  @Test
  void aThirteenDamageHitAtTheTopLevelLandsAsSixAndAHalfAndCostsThreeEarth() {
    learn(3);
    EarthStore.add(bench.player, 60, 128);

    EntityDamageEvent e = hit(DamageCause.ENTITY_ATTACK, 13D);

    assertThat(e.damage()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(earth()).isEqualTo(57);
    assertThat(cues.sent("sod_skin")).isTrue();
  }

  @Test
  void theFirstLevelCutsAThirdOfATenDamageHitAndCostsOne() {
    learn(1);
    EarthStore.add(bench.player, 60, 64);

    EntityDamageEvent e = hit(DamageCause.ENTITY_ATTACK, 10D);

    assertThat(e.damage()).isCloseTo(7D, within(1.0E-9D));
    assertThat(earth()).isEqualTo(59);
  }

  @Test
  void aHitBeforeTheSpacingEndsIsNotSoftened() {
    learn(3);
    EarthStore.add(bench.player, 60, 128);

    hit(DamageCause.ENTITY_ATTACK, 10D);
    EntityDamageEvent second = hit(DamageCause.ENTITY_ATTACK, 10D);

    assertThat(second.damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(earth()).isEqualTo(58);
  }

  @Test
  void fallVoidStarvationAndDrowningAreNotSoftened() {
    learn(3);
    EarthStore.add(bench.player, 60, 128);

    for (DamageCause cause : List.of(DamageCause.FALL, DamageCause.VOID, DamageCause.STARVATION, DamageCause.DROWNING)) {
      assertThat(hit(cause, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
    }
    assertThat(earth()).isEqualTo(60);
  }

  @Test
  void withoutEarthTheHitLandsInFull() {
    learn(3);

    EntityDamageEvent e = hit(DamageCause.ENTITY_ATTACK, 10D);

    assertThat(e.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aHitUnderTwoDamageIsLeftAlone() {
    learn(3);
    EarthStore.add(bench.player, 60, 128);

    EntityDamageEvent e = hit(DamageCause.ENTITY_ATTACK, 1.5D);

    assertThat(e.damage()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(earth()).isEqualTo(60);
  }

  @Test
  void lastEarthOnlyCoversWhatItPaysFor() {
    learn(3);
    EarthStore.add(bench.player, 1, 128);

    EntityDamageEvent e = hit(DamageCause.ENTITY_ATTACK, 13D);

    assertThat(e.damage()).isCloseTo(11D, within(1.0E-9D));
    assertThat(earth()).isZero();
  }
}
