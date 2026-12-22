package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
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

/** Stealth leading Chronos, third ability: Felt Before reduces hits of the kind that broke your Ghost's Armor. */
class FeltBeforeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void hitsOfTheKindThatBrokeTheLayerAreReduced() {
    bench.ability("stealth", "chronos", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "chronos", AbilitySlot.THIRD, FeltBefore.class)).isNotNull();
    PairTests.meld(bench);
    PairTests.ghostArmor(bench, 4D);

    breakLayer();

    double whole = hurt("magic", 10D);
    assertThat(hurt("arrow", 10D)).isCloseTo(whole * 0.7D, within(1.0E-9D));
    assertThat(hurt("arrow", 10D)).isCloseTo(whole * 0.7D, within(1.0E-9D));
    assertThat(hurt("arrow", 10D)).isCloseTo(whole * 0.7D, within(1.0E-9D));
    assertThat(hurt("arrow", 10D)).as("three hits at level 1").isCloseTo(whole, within(1.0E-9D));
  }

  @Test
  void otherKindsOfDamageAreWhole() {
    bench.ability("stealth", "chronos", AbilitySlot.THIRD, 3);
    PairTests.meld(bench);
    PairTests.ghostArmor(bench, 4D);

    breakLayer();

    assertThat(hurt("fall", 10D)).isCloseTo(hurt("magic", 10D), within(1.0E-9D));
  }

  /**
   * An arrow hit against the layer, and the layer gone after it, as Umbral Form breaks it. The player stands up first so
   * Umbral Form's pulse does not build a new layer before the ability checks.
   */
  private void breakLayer() {
    hurt("arrow", 10D);
    bench.player.setSneaking(false);
    AdaptAttributeService.get().remove(bench.player, UmbralForm.ID.toString(), "armor", Attributes.ARMOR);
    bench.advance(2);
  }

  private double hurt(String type, double damage) {
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageEvent(bench.player, DamageCause.CUSTOM,
        Id.minecraft(type), damage, FinalDamage.IDENTITY)).damage();
  }
}
