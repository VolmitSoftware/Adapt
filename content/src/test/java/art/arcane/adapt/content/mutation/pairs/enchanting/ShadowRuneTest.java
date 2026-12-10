package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Stealth, first ability: Shadow Rune offers Swift Sneak and speeds sneaking. */
class ShadowRuneTest {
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
  private static final Id SWIFT_SNEAK = Id.minecraft("swift_sneak");

  @Test
  void sneakingAtTheTableAlwaysOffersSwiftSneak() {
    bench.ability("enchanting", "stealth", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "stealth", AbilitySlot.FIRST, ShadowRune.class)).isNotNull();
    bench.player.setSneaking(true);

    PrepareItemEnchantEvent offers = prepare();
    EnchantItemEvent taken = Moves.enchant(bench, FakeItem.tool("iron_leggings", 225), 2, 30, new HashMap<>(Map.of(Id.minecraft("protection"), 3)));

    assertThat(offers.offers().get(2).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(taken.enchantsToAdd()).containsKey(SWIFT_SNEAK);
  }

  @Test
  void theEnchantStartsTheCooldownAndThePreparesDoNot() {
    bench.ability("enchanting", "stealth", AbilitySlot.FIRST, 1);
    ShadowRune rune = bench.handler("enchanting", "stealth", AbilitySlot.FIRST, ShadowRune.class);
    PairCooldowns.set(rune, 60_000L);
    bench.player.setSneaking(true);

    assertThat(prepare().offers().get(2).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(prepare().offers().get(2).enchantment()).isEqualTo(SWIFT_SNEAK);
    assertThat(bench.ready(rune)).isTrue();
    Moves.enchant(bench, FakeItem.tool("iron_leggings", 225), 2, 30, new HashMap<>(Map.of(Id.minecraft("protection"), 3)));
    assertThat(bench.ready(rune)).isFalse();
  }

  @Test
  void twoWornSwiftSneakLevelsDoubleSneakSpeedAtTheTop() {
    bench.ability("enchanting", "stealth", AbilitySlot.FIRST, 3);
    bench.player.setEquipment(EquipmentSlot.LEGS, FakeItem.tool("iron_leggings", 225).enchant("swift_sneak", 2));

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.modifier(Attributes.SNEAKING_SPEED, Id.adapt("enchanting_shadow_rune_sneak")).amount()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void standingAtTheTableKeepsTheOffers() {
    bench.ability("enchanting", "stealth", AbilitySlot.FIRST, 3);

    assertThat(prepare().offers().get(2).enchantment()).isEqualTo(Id.minecraft("protection"));
  }

  private PrepareItemEnchantEvent prepare() {
    return Moves.prepare(bench, FakeItem.tool("iron_leggings", 225), new EnchantOffer(Id.minecraft("protection"), 1, 5),
        new EnchantOffer(Id.minecraft("protection"), 2, 15), new EnchantOffer(Id.minecraft("protection"), 3, 30));
  }
}
