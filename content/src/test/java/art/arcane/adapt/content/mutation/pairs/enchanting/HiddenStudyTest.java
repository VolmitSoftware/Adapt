package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Stealth, second ability: Hidden Study charges the book from experience while melded. */
class HiddenStudyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @AfterEach
  void unmeld() throws Exception {
    melded().remove(bench.player.uuid());
  }

  @Test
  void sixPickupsWhileMeldedRaiseTheBookAtTheFirstLevel() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "stealth", AbilitySlot.SECOND, HiddenStudy.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    Moves.shadowmeld(bench);
    melded().add(bench.player.uuid());

    collect(5);
    assertThat(level()).isEqualTo(1);
    collect(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsThree() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    Moves.shadowmeld(bench);
    melded().add(bench.player.uuid());

    collect(3);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void umbralFormsVeilCountsAsMelded() {
    bench.ability("enchanting", "stealth", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    veiled();

    collect(3);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void inTheOpenNothingCharges() {
    bench.ability("enchanting", "stealth", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    collect(10);

    assertThat(level()).isEqualTo(1);
  }

  @SuppressWarnings("unchecked")
  private static Set<UUID> melded() throws Exception {
    Field field = StealthShadowmeld.class.getDeclaredField("MELDED");
    field.setAccessible(true);
    return (Set<UUID>) field.get(null);
  }

  private void collect(int times) {
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new PlayerExpChangeEvent(bench.player, 10));
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }

  private void veiled() {
    bench.upgrade("stealth", UmbralForm.class, 3);
    bench.player.setSneaking(true);
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 200, 0));
  }
}
