package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ArmorMatch;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGlassCannon;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Modded armor worn in the armor slots counts as armor for every adaptation that asks, through {@link Armor}: a set
 * that is armor only by its attribute modifiers, with no vanilla name and no tag, is as armored as a vanilla one.
 */
class ArmorDetectionRuntimeTest {
  private static final double TOLERANCE = 1.0E-9D;
  private static final double NAKED_PUNCH = (1D * 3.05D) + 1.75D;
  private static final Map<EquipmentSlot, Id> PLATE = Map.of(
      EquipmentSlot.HEAD, Id.parse("tconstruct:plate_helmet"),
      EquipmentSlot.CHEST, Id.parse("tconstruct:plate_chestplate"),
      EquipmentSlot.LEGS, Id.parse("tconstruct:plate_leggings"),
      EquipmentSlot.FEET, Id.parse("tconstruct:plate_boots"));
  private static final Map<EquipmentSlot, Double> PLATE_POINTS = Map.of(EquipmentSlot.HEAD, 3D, EquipmentSlot.CHEST, 8D,
      EquipmentSlot.LEGS, 6D, EquipmentSlot.FEET, 3D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
    player.setAttributeBase(Attributes.ARMOR, 0D);
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);
    UnarmedGlassCannon glass = glassCannon();
    profile.getData().getSkillLine("unarmed").setAdaptation(glass, glass.getMaxLevel());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aModdedSetKnownOnlyByItsArmorValueStopsGlassCannonsNakedBonus() {
    assertThat(punch()).isCloseTo(NAKED_PUNCH, within(TOLERANCE));

    wearPlate();

    assertThat(glassCannon().getArmorValue(player)).isCloseTo(0.8D, within(TOLERANCE));
    assertThat(punch()).isCloseTo(Math.max(1D, 1D - 0.8D + 1.75D), within(TOLERANCE));
    assertThat(Armor.isArmored(player)).isTrue();
    assertThat(Armor.points(player)).isEqualTo(20D);
  }

  @Test
  void oneModdedPieceCutsTheFistByItsOwnArmorPoints() {
    player.setEquipment(EquipmentSlot.CHEST, plate(EquipmentSlot.CHEST));

    assertThat(glassCannon().getArmorValue(player)).isCloseTo(8D * 0.04D, within(TOLERANCE));
    assertThat(punch()).isCloseTo(1D - 0.32D + 1.75D, within(TOLERANCE));
  }

  @Test
  void removingTheSetBringsTheNakedBonusBack() {
    wearPlate();
    assertThat(punch()).isLessThan(NAKED_PUNCH);

    for (EquipmentSlot slot : PLATE.keySet()) {
      player.setEquipment(slot, null);
    }

    assertThat(Armor.isArmored(player)).isFalse();
    assertThat(punch()).isCloseTo(NAKED_PUNCH, within(TOLERANCE));
  }

  @Test
  void elytraPumpkinsAndHeadsLeaveThePlayerUnarmoredForGlassCannonAndCorpseLance() {
    player.setEquipment(EquipmentSlot.CHEST, FakeItem.of("elytra"));
    player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("carved_pumpkin"));

    assertThat(Armor.isArmored(player)).isFalse();
    assertThat(punch()).isCloseTo(NAKED_PUNCH, within(TOLERANCE));

    player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("player_head"));
    assertThat(Armor.isArmored(player)).isFalse();
  }

  @Test
  void adaptsOwnArmorBonusesOnThePlayerDoNotMakeANakedPlayerArmored() {
    player.setModifier(Attributes.ARMOR, new AttributeMod(Id.adapt("armor-up"), 10D, AttributeOperation.ADD_VALUE));
    player.setModifier(Attributes.ARMOR, new AttributeMod(Id.adapt("discovery-armor"), 4D,
        AttributeOperation.ADD_VALUE));

    assertThat(Armor.points(player)).isZero();
    assertThat(Armor.isArmored(player)).isFalse();
    assertThat(punch()).isCloseTo(NAKED_PUNCH, within(TOLERANCE));
  }

  @Test
  void vanillaArmorKeepsItsGlassCannonFractions() {
    player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("leather_helmet"));
    assertThat(glassCannon().getArmorValue(player)).isCloseTo(0.04D, within(TOLERANCE));
    player.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate"));
    player.setEquipment(EquipmentSlot.LEGS, FakeItem.of("iron_leggings"));
    player.setEquipment(EquipmentSlot.FEET, FakeItem.of("copper_boots"));

    assertThat(glassCannon().getArmorValue(player)).isCloseTo((1D + 8D + 5D + 1D) * 0.04D, within(TOLERANCE));
  }

  @Test
  void moddedPiecesAreHelmetsChestplatesAndGolemArmorByTheirSlot() {
    platform.host().tagItems(Id.parse("forge:armors/chestplates"), Id.parse("mekanismtools:osmium_chestplate"));
    FakeItem osmium = FakeItem.tool(Id.parse("mekanismtools:osmium_chestplate"), 400);
    FakeItem helmet = plate(EquipmentSlot.HEAD);

    assertThat(Armor.match(osmium)).isEqualTo(ArmorMatch.TAG);
    assertThat(ItemKinds.isChestplate(osmium)).isTrue();
    assertThat(ItemKinds.isHelmet(helmet)).isTrue();
    assertThat(ItemKinds.isBoots(helmet)).isFalse();
    assertThat(GolemEquipmentSlot.HELMET.accepts(helmet)).isTrue();
    assertThat(GolemEquipmentSlot.CHESTPLATE.accepts(helmet)).isFalse();
    assertThat(GolemEquipmentSlot.CHESTPLATE.accepts(osmium)).isTrue();
  }

  @Test
  void theMainConfigListsAddAndExcludeArmorAndReloadInPlace() throws IOException {
    wearPlate();
    Id robe = Id.parse("wizards:robe_top");
    platform.host().tagItems(Id.parse("wizards:robes"), robe);

    config("[armor]\nextraArmor = [\"#wizards:robes\"]\nexcludedArmor = [\"tconstruct:plate_chestplate\", "
        + "\"tconstruct:plate_helmet\", \"tconstruct:plate_leggings\", \"tconstruct:plate_boots\"]\n");

    assertThat(Armor.match(plate(EquipmentSlot.CHEST))).isEqualTo(ArmorMatch.EXCLUDED);
    assertThat(Armor.points(player)).isZero();
    assertThat(punch()).isCloseTo(NAKED_PUNCH, within(TOLERANCE));
    assertThat(Armor.match(FakeItem.of("stick"))).isEqualTo(ArmorMatch.NONE);
    assertThat(Armor.match(new FakeItem(robe, 1))).isEqualTo(ArmorMatch.OPERATOR);

    config("[armor]\nextraArmor = []\nexcludedArmor = []\n");

    assertThat(Armor.match(new FakeItem(robe, 1))).isEqualTo(ArmorMatch.NONE);
    assertThat(Armor.points(player)).isEqualTo(20D);
  }

  private void config(String toml) throws IOException {
    Files.writeString(data.resolve("adapt.toml"), toml);
    assertThat(AdaptConfig.reload()).isTrue();
  }

  private void wearPlate() {
    for (EquipmentSlot slot : PLATE.keySet()) {
      player.setEquipment(slot, plate(slot));
    }
  }

  private static FakeItem plate(EquipmentSlot slot) {
    return FakeItem.tool(PLATE.get(slot), 500).armor(slot, PLATE_POINTS.get(slot), 2D);
  }

  private double punch() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
    return adapt.post(hit).damage();
  }

  private UnarmedGlassCannon glassCannon() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof UnarmedGlassCannon glass) {
        return glass;
      }
    }
    throw new AssertionError("No Glass Cannon");
  }
}
