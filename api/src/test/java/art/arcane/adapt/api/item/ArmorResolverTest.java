package art.arcane.adapt.api.item;

import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ArmorStats;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ArmorResolverTest {
  private static final Id PLATE_CHEST = Id.parse("tconstruct:plate_chestplate");
  private static final Id ROBE = Id.parse("wizards:robe_top");
  private static final Id GLIDER = Id.parse("gliders:paraglider");

  private final Map<Id, Set<Id>> itemTags = new HashMap<>();
  private final Set<Id> registered = new HashSet<>();
  private final Map<Id, EquipmentSlot> worn = new HashMap<>();
  private final Map<Id, Map<EquipmentSlot, ArmorStats>> stats = new HashMap<>();
  private final List<String> warnings = new ArrayList<>();
  private ArmorRules rules = ArmorRules.AUTOMATIC;
  private RegistryLookup registries;
  private ArmorResolver resolver;

  @BeforeEach
  void setUp() {
    registries = TestStubs.stub(RegistryLookup.class, Map.of(
        "isTagged", (Object[] args) -> args[0] == RegistryKind.ITEM
            && itemTags.getOrDefault((Id) args[1], Set.of()).contains((Id) args[2]),
        "tagValues", (Object[] args) -> args[0] == RegistryKind.ITEM ? itemTags.getOrDefault((Id) args[1], Set.of())
            : Set.of(),
        "exists", (Object[] args) -> registered.contains((Id) args[1])));
    resolver = new ArmorResolver(new ArmorResolver.Port() {
      @Override
      public RegistryLookup registries() {
        return registries;
      }

      @Override
      public ArmorRules rules() {
        return rules;
      }

      @Override
      public EquipmentSlot armorSlot(ItemRef item) {
        return worn.get(item.type());
      }

      @Override
      public ArmorStats armorStats(ItemRef item, EquipmentSlot slot) {
        return stats.getOrDefault(item.type(), Map.of()).getOrDefault(slot, ArmorStats.NONE);
      }
    });
  }

  @Test
  void armorThatIsArmorOnlyByItsArmorValueCountsWhenWorn() {
    armor(ROBE, EquipmentSlot.CHEST, 6D, 1D);

    assertThat(resolver.match(item(ROBE))).isEqualTo(ArmorMatch.ATTRIBUTE);
    assertThat(resolver.slotOf(item(ROBE))).isEqualTo(EquipmentSlot.CHEST);
    assertThat(resolver.isWorn(item(ROBE), EquipmentSlot.CHEST)).isTrue();
    assertThat(resolver.points(entity(Map.of(EquipmentSlot.CHEST, item(ROBE))))).isEqualTo(6D);
    assertThat(resolver.isArmored(entity(Map.of(EquipmentSlot.CHEST, item(ROBE))))).isTrue();
  }

  @Test
  void everySlotTagSpellingCountsForItsSlot() {
    for (EquipmentSlot slot : ArmorResolver.SLOTS) {
      for (Id tag : Armor.slotTags(slot)) {
        itemTags.clear();
        itemTags.put(tag, Set.of(PLATE_CHEST));
        assertThat(resolver.match(item(PLATE_CHEST))).as(tag.toString()).isEqualTo(ArmorMatch.TAG);
        assertThat(resolver.slotOf(item(PLATE_CHEST))).as(tag.toString()).isEqualTo(slot);
      }
    }
    assertThat(Armor.slotTags(EquipmentSlot.HEAD)).extracting(Id::toString)
        .containsExactly("minecraft:head_armor", "forge:armors/helmets");
    assertThat(Armor.slotTags(EquipmentSlot.FEET)).extracting(Id::toString)
        .containsExactly("minecraft:foot_armor", "forge:armors/boots");
  }

  @Test
  void slotlessTagsCountOnlyForItemsWornInAnArmorSlot() {
    Id horseArmor = Id.parse("horses:mithril_horse_armor");
    for (Id tag : Armor.hintTags()) {
      itemTags.clear();
      itemTags.put(tag, Set.of(PLATE_CHEST, horseArmor));
      worn.put(PLATE_CHEST, EquipmentSlot.CHEST);
      worn.put(horseArmor, EquipmentSlot.BODY);
      assertThat(resolver.match(item(PLATE_CHEST))).as(tag.toString()).isEqualTo(ArmorMatch.TAG);
      assertThat(resolver.match(item(horseArmor))).as(tag.toString()).isEqualTo(ArmorMatch.NONE);
    }
    assertThat(Armor.hintTags()).extracting(Id::toString)
        .containsExactly("c:armors/humanoid", "c:armors", "forge:armors", "minecraft:trimmable_armor");
  }

  @Test
  void anEquippableItemCountsWhenItAddsArmorInItsOwnSlot() {
    worn.put(ROBE, EquipmentSlot.LEGS);
    armor(ROBE, EquipmentSlot.LEGS, 0D, 2D);

    assertThat(resolver.match(item(ROBE))).isEqualTo(ArmorMatch.EQUIPPABLE);
    assertThat(resolver.slotOf(item(ROBE))).isEqualTo(EquipmentSlot.LEGS);
  }

  @Test
  void vanillaPiecesCountByTheirNamesAlone() {
    assertThat(resolver.match(item(Id.minecraft("copper_boots")))).isEqualTo(ArmorMatch.VANILLA);
    assertThat(resolver.slotOf(item(Id.minecraft("turtle_helmet")))).isEqualTo(EquipmentSlot.HEAD);
    assertThat(resolver.slotOf(item(Id.minecraft("netherite_leggings")))).isEqualTo(EquipmentSlot.LEGS);
    assertThat(resolver.match(item(Id.parse("other:iron_chestplate")))).isEqualTo(ArmorMatch.NONE);
  }

  @Test
  void wearablesThatAddNoArmorAreNotArmor() {
    worn.put(Id.minecraft("elytra"), EquipmentSlot.CHEST);
    worn.put(Id.minecraft("carved_pumpkin"), EquipmentSlot.HEAD);
    worn.put(Id.minecraft("player_head"), EquipmentSlot.HEAD);
    worn.put(GLIDER, EquipmentSlot.CHEST);
    LivingRef glider = entity(Map.of(EquipmentSlot.CHEST, item(GLIDER), EquipmentSlot.HEAD,
        item(Id.minecraft("carved_pumpkin"))));

    for (Id wearable : worn.keySet()) {
      assertThat(resolver.match(item(wearable))).as(wearable.toString()).isEqualTo(ArmorMatch.NONE);
      assertThat(resolver.slotOf(item(wearable))).as(wearable.toString()).isNull();
    }
    assertThat(resolver.isArmored(glider)).isFalse();
    assertThat(resolver.points(glider)).isZero();
  }

  @Test
  void rulesAnswerInOrderOperatorTagEquippableAttributeVanilla() {
    Id piece = Id.minecraft("iron_chestplate");
    itemTags.put(Id.minecraft("chest_armor"), Set.of(piece));
    worn.put(piece, EquipmentSlot.CHEST);
    armor(piece, EquipmentSlot.CHEST, 6D, 0D);

    assertThat(resolver.match(item(piece))).isEqualTo(ArmorMatch.TAG);
    itemTags.clear();
    assertThat(resolver.match(item(piece))).isEqualTo(ArmorMatch.EQUIPPABLE);
    worn.clear();
    assertThat(resolver.match(item(piece))).isEqualTo(ArmorMatch.ATTRIBUTE);
    stats.clear();
    assertThat(resolver.match(item(piece))).isEqualTo(ArmorMatch.VANILLA);
    registered.add(piece);
    rules = ArmorRules.parse("adapt.toml armor", List.of("minecraft:iron_chestplate"), List.of(), registries,
        warnings::add);
    assertThat(resolver.match(item(piece))).isEqualTo(ArmorMatch.OPERATOR);
  }

  @Test
  void excludedBeatsExtraAndEveryAutomaticRuleAndDropsThePoints() {
    itemTags.put(Id.parse("forge:armors/chestplates"), Set.of(PLATE_CHEST));
    armor(PLATE_CHEST, EquipmentSlot.CHEST, 8D, 2D);
    itemTags.put(Id.parse("wizards:robes"), Set.of(ROBE));
    registered.add(PLATE_CHEST);
    rules = ArmorRules.parse("adapt.toml armor", List.of("tconstruct:plate_chestplate", "#wizards:robes"),
        List.of("tconstruct:plate_chestplate"), registries, warnings::add);
    LivingRef wearer = entity(Map.of(EquipmentSlot.CHEST, item(PLATE_CHEST)));

    assertThat(resolver.match(item(PLATE_CHEST))).isEqualTo(ArmorMatch.EXCLUDED);
    assertThat(resolver.slotOf(item(PLATE_CHEST))).isNull();
    assertThat(resolver.isArmored(wearer)).isFalse();
    assertThat(resolver.points(wearer)).isZero();
    assertThat(resolver.match(item(ROBE))).isEqualTo(ArmorMatch.OPERATOR);
    assertThat(resolver.isWorn(item(ROBE), EquipmentSlot.HEAD)).isTrue();
    assertThat(warnings).isEmpty();
  }

  @Test
  void pointsAddOnlyWhatEachStackGivesInTheSlotItIsWornIn() {
    armor(ROBE, EquipmentSlot.CHEST, 6D, 0D);
    armor(PLATE_CHEST, EquipmentSlot.CHEST, 8D, 2D);
    LivingRef wearer = entity(Map.of(EquipmentSlot.HEAD, item(ROBE), EquipmentSlot.CHEST, item(PLATE_CHEST)));

    assertThat(resolver.points(wearer)).isEqualTo(8D);
    assertThat(resolver.points(item(ROBE), EquipmentSlot.HEAD)).isZero();
    assertThat(resolver.points(entity(Map.of()))).isZero();
    assertThat(resolver.isArmored(entity(Map.of()))).isFalse();
  }

  @Test
  void badEntriesAreReportedOnceWithTheirKeyAndNeverThrown() {
    registered.add(Id.minecraft("bone"));
    ArmorRules parsed = ArmorRules.parse("adapt.toml armor", List.of("bone", "not an id", "ghost:robe"),
        List.of("#empty:tag"), registries, warnings::add);

    assertThat(parsed.operatorMatch(Id.minecraft("bone"))).isEqualTo(ArmorMatch.OPERATOR);
    assertThat(parsed.operatorMatch(Id.parse("ghost:robe"))).isEqualTo(ArmorMatch.OPERATOR);
    assertThat(warnings).containsExactlyInAnyOrder(
        "adapt.toml armor extraArmor: 'not an id' is not an item id or #tag; skipped",
        "adapt.toml armor extraArmor: ghost:robe is not a registered item on this server",
        "adapt.toml armor excludedArmor: tag #empty:tag has no items on this server");
  }

  private void armor(Id type, EquipmentSlot slot, double armor, double toughness) {
    stats.computeIfAbsent(type, (Id ignored) -> new EnumMap<>(EquipmentSlot.class))
        .put(slot, new ArmorStats(armor, toughness));
  }

  private static ItemRef item(Id type) {
    return TestStubs.stub(ItemRef.class, Map.of("type", (Object[] args) -> type, "isEmpty", (Object[] args) -> false));
  }

  private static LivingRef entity(Map<EquipmentSlot, ItemRef> equipment) {
    ItemRef empty = TestStubs.stub(ItemRef.class, Map.of("type", (Object[] args) -> Id.minecraft("air"),
        "isEmpty", (Object[] args) -> true));
    return TestStubs.stub(LivingRef.class, Map.of("equipment",
        (Object[] args) -> equipment.getOrDefault((EquipmentSlot) args[0], empty)));
  }
}
