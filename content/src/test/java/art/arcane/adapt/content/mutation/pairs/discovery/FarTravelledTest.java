package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Enchanting, second ability: Far-Travelled turns first finds into renown that ascends worn gear. */
class FarTravelledTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FarTravelled travelled;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    EnchantingScripts.unhook();
    EnchantingAscension.unhook();
    bench.close();
  }

  private void learn(int level, int soulforged) {
    bench.ability("discovery", "enchanting", AbilitySlot.SECOND, level);
    travelled = bench.handler("discovery", "enchanting", AbilitySlot.SECOND, FarTravelled.class);
    Soulforged upgrade = SkillHost.of(bench.registry.getSkill("enchanting")).getUpgrades().stream()
        .filter(Soulforged.class::isInstance).map(Soulforged.class::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("enchanting").setAdaptation(upgrade, soulforged);
  }

  private void find(DiscoveryKind kind, int times) {
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new DiscoveryFindEvent(bench.player, bench.player.location(), kind));
    }
    bench.advance(2);
  }

  private FakeItem sword(String enchantment, int level) {
    FakeItem sword = FakeItem.tool("diamond_sword", 1561).enchant(enchantment, level);
    bench.player.setEquipment(EquipmentSlot.MAIN_HAND, sword);
    return sword;
  }

  private ItemRef held() {
    return bench.player.equipment(EquipmentSlot.MAIN_HAND);
  }

  @Test
  void aFirstBiomeVisitAddsOneRenownAndAChunkAddsNone() {
    learn(1, 1);

    find(DiscoveryKind.BIOME, 1);
    assertThat(travelled.renown(bench.player)).isCloseTo(1D, within(1.0E-6D));

    find(null, 1);
    assertThat(travelled.renown(bench.player)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aSecondVisitToTheSameBiomeAddsNothing() {
    learn(1, 1);
    SkillDiscovery discovery = (SkillDiscovery) bench.registry.getSkill("discovery");
    Id biome = Id.minecraft("cherry_grove");

    assertThat(discovery.seeBiome(bench.player, biome)).isTrue();
    assertThat(discovery.seeBiome(bench.player, biome)).isFalse();
    bench.advance(2);

    assertThat(travelled.renown(bench.player)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aFirstKillOfASpeciesAddsOneRenown() {
    learn(1, 1);

    SpeciesNotes.firstKill(bench.player, Id.minecraft("breeze"));
    bench.advance(2);

    assertThat(travelled.renown(bench.player)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void theThresholdAscendsAMaximumSharpnessToSix() {
    learn(1, 1);
    sword("sharpness", 5);

    find(DiscoveryKind.BIOME, 11);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(5);

    find(DiscoveryKind.BIOME, 1);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(6);
    assertThat(travelled.renown(bench.player)).isZero();
  }

  @Test
  void anAscensionChimesForItsOwnerOnly() {
    learn(3, 1);
    sword("sharpness", 5);
    bench.platform.fx().clear();

    find(DiscoveryKind.BIOME, 8);

    assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.enchantment_table.use"));
    assertThat(bench.platform.fx().particles()).isNotEmpty().allMatch((RecordingFx.Particle p) -> p.viewer() != null
        && p.viewer().uuid().equals(bench.player.uuid()));
  }

  @Test
  void aHigherLevelAscendsOnLessRenown() {
    learn(3, 1);
    sword("sharpness", 5);

    find(DiscoveryKind.BIOME, 8);

    assertThat(travelled.perAscension(3)).isLessThan(travelled.perAscension(1));
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(6);
  }

  @Test
  void aSecondChestOpenedCountsAQuarterOfARenown() {
    learn(1, 1);
    bench.world.set(4, 61, 4, "chest");

    bench.adapt.post(new PlayerLootGenerateEvent(bench.player, new Loc(bench.world, 4.5D, 61D, 4.5D)));
    bench.advance(2);

    assertThat(travelled.renown(bench.player)).isCloseTo(0.25D, within(1.0E-6D));
  }

  @Test
  void aBelowMaximumItemIsSkippedAndTheAscensionWaitsInReserve() {
    learn(3, 1);
    sword("sharpness", 4);

    find(DiscoveryKind.BIOME, 8);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(4);
    assertThat(travelled.reserve(bench.player)).isEqualTo(1);
  }

  @Test
  void theReserveHoldsThreeAndSpendsOnceGearIsEligible() {
    learn(3, 3);
    sword("sharpness", 4);

    find(DiscoveryKind.BIOME, 8 * 5);
    assertThat(travelled.reserve(bench.player)).isEqualTo(3);

    sword("sharpness", 5);
    travelled.onTick();
    bench.advance(2);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(6);
    assertThat(travelled.reserve(bench.player)).isEqualTo(2);
  }

  @Test
  void soulforgedsCapRefusesASecondAscensionOnOneItemAtLevelOne() {
    learn(3, 1);
    sword("sharpness", 5).enchant("smite", 5);

    find(DiscoveryKind.BIOME, 16);

    assertThat(held().enchantmentLevel(SHARPNESS) + held().enchantmentLevel(SMITE)).isEqualTo(11);
    assertThat(travelled.reserve(bench.player)).isEqualTo(1);
  }

  @Test
  void theMainHandAscendsBeforeTheChestplate() {
    learn(3, 1);
    sword("sharpness", 5);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("diamond_chestplate", 528).enchant("protection", 5));

    find(DiscoveryKind.BIOME, 8);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(6);
    assertThat(bench.player.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(5);

    find(DiscoveryKind.BIOME, 8);
    assertThat(bench.player.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(6);
  }

  @Test
  void anEnchantedBookInHandIsNeverChosen() {
    learn(3, 1);
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 5);
    bench.player.setEquipment(EquipmentSlot.MAIN_HAND, book);

    find(DiscoveryKind.BIOME, 8);

    assertThat(held().storedEnchantments()).containsEntry(SHARPNESS, 5);
    assertThat(travelled.reserve(bench.player)).isEqualTo(1);
  }

  @Test
  void withoutSoulforgedNothingAscends() {
    learn(3, 0);
    sword("sharpness", 5);

    find(DiscoveryKind.BIOME, 8);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(5);
  }

  @Test
  void withoutTheMutationNoRenownBuilds() {
    learn(3, 1);
    bench.kit.learn("discovery", "enchanting", AbilitySlot.SECOND, 0);

    find(DiscoveryKind.BIOME, 3);

    assertThat(travelled.renown(bench.player)).isZero();
  }
}
