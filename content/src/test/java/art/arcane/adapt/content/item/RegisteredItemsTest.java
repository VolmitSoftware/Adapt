package art.arcane.adapt.content.item;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.crafting.upgraded.ArtisansLedger;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersAtlas;
import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Scarecrow;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.TrackersCompass;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Quiver;
import art.arcane.adapt.content.adaptation.ranged.upgraded.RicochetArrow;
import art.arcane.adapt.content.adaptation.ranged.upgraded.SnareArrow;
import art.arcane.adapt.content.adaptation.rift.upgraded.RiftAnchor;
import art.arcane.adapt.content.adaptation.rift.upgraded.RiftEye;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.TideShrine;
import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.content.adaptation.sword.upgraded.Whetstone;
import art.arcane.adapt.content.adaptation.taming.upgraded.BeastmastersWhistle;
import art.arcane.adapt.content.declare.SharedDeclarations;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;
import art.arcane.adapt.content.mutation.signature.RunedReforge;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RegisteredItemsTest {
  @TempDir
  Path dataDirectory;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(dataDirectory).build(), List.of());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void baseOrRegisteredAcceptsTheVanillaBaseAndTheRegisteredIdOnly() {
    CustomItem.Definition<CustomItem.Plain> globe = CustomItem.builder(Id.adapt("test_globe"), Id.minecraft("magma_cream")).build();

    assertThat(RegisteredItems.baseOrRegistered(FakeItem.of("magma_cream"), globe)).isTrue();
    assertThat(RegisteredItems.baseOrRegistered(new FakeItem(Id.adapt("test_globe"), 1), globe)).isTrue();
    assertThat(RegisteredItems.baseOrRegistered(FakeItem.of("snowball"), globe)).isFalse();
    assertThat(RegisteredItems.baseOrRegistered(FakeItem.empty(), globe)).isFalse();
    assertThat(RegisteredItems.baseOrRegistered(null, globe)).isFalse();
  }

  @Test
  void globesAreRecognisedAsVanillaStacksAndAsRegisteredItems() {
    assertThat(TragOulDeclarations.isBloodGlobe(FakeItem.of("magma_cream"))).isTrue();
    assertThat(TragOulDeclarations.isBloodGlobe(new FakeItem(AdaptIds.Items.BLOOD_GLOBE, 1))).isTrue();
    assertThat(TragOulDeclarations.isBloodGlobe(new FakeItem(AdaptIds.Items.BONE_GLOBE, 1))).isFalse();
    assertThat(TragOulDeclarations.isBoneGlobe(FakeItem.of("snowball"))).isTrue();
    assertThat(TragOulDeclarations.isBoneGlobe(new FakeItem(AdaptIds.Items.BONE_GLOBE, 1))).isTrue();
    assertThat(TragOulDeclarations.isBoneGlobe(FakeItem.of("magma_cream"))).isFalse();
  }

  @Test
  void registeredShieldsCountAsShields() {
    assertThat(BlockingShields.isShield(FakeItem.of("shield"))).isTrue();
    assertThat(BlockingShields.isShield(new FakeItem(AdaptIds.Items.FIELD_SHIELD, 1))).isTrue();
    assertThat(BlockingShields.isShield(new FakeItem(AdaptIds.Items.NETHERITE_SHIELD, 1))).isTrue();
    assertThat(BlockingShields.isShield(FakeItem.of("iron_sword"))).isFalse();
    assertThat(BlockingShields.isShield(FakeItem.empty())).isFalse();
  }

  @Test
  void registeredTimeBombIsBindableLikeTheMarkedLingeringPotion() {
    ItemRef registered = new FakeItem(ChronoTimeBombItem.ITEM.id(), 1);
    ItemRef plainPotion = FakeItem.of("lingering_potion");

    assertThat(ChronoTimeBombItem.isBindableItem(registered)).isTrue();
    assertThat(ChronoTimeBombItem.isBindableItem(plainPotion)).isFalse();
    assertThat(ChronoTimeBombItem.isBindableItem(ChronoTimeBombItem.withData())).isTrue();
  }

  @Test
  void backpackIdentitySlotFindsARegisteredBackpack() {
    ItemRef backpack = new FakeItem(BackpackItem.ITEM.id(), 1);
    BackpackItem.ITEM.replace(backpack, new BackpackItem.Data("pack-1", BackpackItem.Mode.SLOTS.name(), 9, 0));
    ItemRef[] contents = {FakeItem.of("bundle"), FakeItem.empty(), backpack};

    assertThat(BackpackItem.identitySlot(contents, "pack-1")).isEqualTo(2);
  }

  @Test
  void everyItemAdaptMakesIsDeclaredForRegistration() {
    DeclarationLog.declare(new BuiltinAddon());
    Set<Id> declared = DeclarationLog.snapshot().items().keySet();
    List<CustomItem.Definition<?>> expected = new ArrayList<>(List.of(GrapplingLine.ITEM, MasonsTemplate.ITEM,
        AlchemistsBandolier.ITEM, PrefabCrate.Crate.ITEM, ArtisansLedger.ITEM, ExplorersAtlas.ITEM, RunedReforge.RunedBook.ITEM,
        GradingStakes.ITEM, Scarecrow.ITEM, TrackersCompass.ITEM, ProspectorsCharge.ITEM, Quiver.ITEM, SnareArrow.ITEM,
        RicochetArrow.ITEM, RiftAnchor.ITEM, RiftEye.ITEM, TideShrine.ITEM, SmokePellet.ITEM, Whetstone.ITEM,
        BeastmastersWhistle.ITEM, HunterSnareLine.ITEM, BoundSnowBall.ITEM, BoundRedstoneTorch.ITEM, BoundEnderPearl.ITEM,
        BoundEyeOfEnder.ITEM, ChronoTimeBottle.ITEM, ChronoTimeBombItem.ITEM, BackpackItem.ITEM, RiftDeclarations.CONDUIT_TAGLOCK,
        SharedDeclarations.EXPERIENCE_ORB, SharedDeclarations.KNOWLEDGE_ORB));
    expected.addAll(ChalkWandItem.items());
    expected.addAll(GolemItems.items());

    for (CustomItem.Definition<?> item : expected) {
      assertThat(declared).as(item.id().toString()).contains(item.id());
    }
    assertThat(RunedReforge.RunedBook.ITEM.id())
        .isEqualTo(new SkillPair(Id.adapt("enchanting"), Id.adapt("crafting")).child("tool/runed_book"));
  }

  @Test
  void everyGolemancyItemButTheDormantGolemHasARegisteredItem() {
    Set<Id> registered = new HashSet<>();
    for (CustomItem.Definition<CustomItem.Plain> item : GolemItems.items()) {
      registered.add(item.id());
    }

    assertThat(registered).contains(Id.adapt("golemancy/crook"), Id.adapt("golemancy/blank_core"),
        Id.adapt("golemancy/shattered_core"), Id.adapt("golemancy/blank_node"), Id.adapt("golemancy/blank_rune"),
        Id.adapt("golemancy/masterwork_heart"));
    for (GolemCoreType role : GolemCoreType.values()) {
      if (role != GolemCoreType.BLANK) {
        assertThat(registered).contains(Id.adapt("golemancy/core/" + role.id()));
      }
    }
    for (NodeType type : NodeType.values()) {
      assertThat(registered).contains(Id.adapt("golemancy/node/" + type.id()));
    }
    for (GolemRuneType aspect : GolemRuneType.values()) {
      for (int tier = GolemRuneType.MIN_TIER; tier <= GolemRuneType.MAX_TIER; tier++) {
        assertThat(registered).contains(Id.adapt("golemancy/rune/" + aspect.id() + "/" + tier));
      }
    }
    assertThat(registered).hasSize(6 + GolemCoreType.values().length - 1 + NodeType.values().length
        + GolemRuneType.values().length * GolemRuneType.MAX_TIER);
  }

  @Test
  void registeredGolemancyStacksAreRecognisedWithoutTheirData() {
    assertThat(GolemItems.kindOf(new FakeItem(Id.adapt("golemancy/crook"), 1))).contains(GolemItemKind.CROOK);
    assertThat(GolemItems.coreOf(new FakeItem(Id.adapt("golemancy/core/guardian"), 1))).contains(GolemCoreType.GUARDIAN);
    assertThat(GolemItems.coreOf(new FakeItem(Id.adapt("golemancy/blank_core"), 1))).contains(GolemCoreType.BLANK);
    assertThat(GolemItems.nodeTypeOf(new FakeItem(Id.adapt("golemancy/node/fishing"), 1))).contains(NodeType.FISHING);
    assertThat(GolemItems.runeOf(new FakeItem(Id.adapt("golemancy/rune/ember/2"), 1)))
        .contains(new GolemRune(GolemRuneType.EMBER, 2));
    assertThat(GolemItems.kindOf(new FakeItem(Id.adapt("golemancy/masterwork_heart"), 1))).contains(GolemItemKind.MASTERWORK_HEART);
    assertThat(GolemItems.kindOf(FakeItem.of("firework_star"))).isEmpty();
    assertThat(GolemItems.kindOf(new FakeItem(Id.adapt("golemancy/rune/ember/4"), 1))).isEmpty();
  }

  @Test
  void registeredChalkItemsReadAsTheWandTheTapeOrARetiredWandInItsMode() {
    ChalkWandItem.WandData wand = ChalkWandItem.read(new FakeItem(Id.adapt("chalk/wand"), 1));
    ChalkWandItem.WandData retired = ChalkWandItem.read(new FakeItem(Id.adapt("chalk/arc_bow"), 1));

    assertThat(wand.mode()).isEqualTo(ChalkWandItem.Mode.LINE);
    assertThat(wand.legacy()).isFalse();
    assertThat(retired.mode()).isEqualTo(ChalkWandItem.Mode.ARC);
    assertThat(retired.legacy()).isTrue();
    assertThat(ChalkWandItem.isTape(new FakeItem(Id.adapt("chalk/measuring_tape"), 1))).isTrue();
    assertThat(ChalkWandItem.read(new FakeItem(Id.adapt("chalk/measuring_tape"), 1))).isNull();
    assertThat(ChalkWandItem.read(FakeItem.of("stick"))).isNull();
  }

  @Test
  void registeredSnareLineIsASnareItem() {
    assertThat(HunterSnares.isSnareItem(new FakeItem(HunterSnareLine.ITEM.id(), 1))).isTrue();
    assertThat(HunterSnares.isSnareItem(FakeItem.of("tripwire_hook"))).isFalse();
  }
}
