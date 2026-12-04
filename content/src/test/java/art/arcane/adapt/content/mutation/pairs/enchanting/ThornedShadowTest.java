package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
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
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Stealth, third ability: Thorned Shadow punishes whoever finds you hidden. */
class ThornedShadowTest {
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
  @AfterEach
  void unmeld() throws Exception {
    melded().remove(bench.player.uuid());
  }

  @Test
  void aFinderTakesDoubleThornsAndGoesBlindAtTheFirstLevel() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "stealth", AbilitySlot.THIRD, ThornedShadow.class)).isNotNull();
    TestMob zombie = hidden(true);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void theTopLevelQuadruplesThorns() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    TestMob zombie = hidden(true);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void umbralFormsVeilCountsAsMelded() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    TestMob zombie = hidden(false);
    veiled();

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aHitThatBreaksUmbralFormsVeilStillLands() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("thorns", 2));
    UmbralForm umbral = bench.upgrade("stealth", UmbralForm.class, 3);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    umbral.onTick();
    bench.advance(1);
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void inTheOpenNothingHappens() throws Exception {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    TestMob zombie = hidden(false);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isZero();
  }

  private TestMob hidden(boolean meld) throws Exception {
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("thorns", 2));
    if (meld) {
      Moves.shadowmeld(bench);
      melded().add(bench.player.uuid());
    }
    return TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
  }

  @SuppressWarnings("unchecked")
  private static Set<UUID> melded() throws Exception {
    Field field = StealthShadowmeld.class.getDeclaredField("MELDED");
    field.setAccessible(true);
    return (Set<UUID>) field.get(null);
  }

  private void veiled() {
    bench.upgrade("stealth", UmbralForm.class, 3);
    bench.player.setSneaking(true);
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 200, 0));
  }
}
