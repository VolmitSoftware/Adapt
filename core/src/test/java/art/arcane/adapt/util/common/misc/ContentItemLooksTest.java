package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.command.CommandTargets;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.DormantGolem;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MergedItems;
import art.arcane.adapt.engine.item.AdaptItems;
import art.arcane.adapt.engine.item.ExperienceOrb;
import art.arcane.adapt.engine.item.KnowledgeOrb;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.RecordedLooks;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every custom item built-in content makes carries its own registered look, drawn over the stack's own material.
 * The rift taglocks and tragoul globes are built by package-private factories and are checked by tests in their
 * packages. Not covered on purpose:
 * <ul>
 *   <li>Multi-items (Omni Tool, Multi Armor): they keep the look of the item they currently are.</li>
 *   <li>The Phalanx Crafter netherite shield: a vanilla shield drawn by the built-in shield renderer.</li>
 *   <li>The Witch's Shelf mixed splash: a splash potion drawn in the colour of the mix it holds.</li>
 * </ul>
 */
class ContentItemLooksTest {
  /**
   * Definitions that only recognise stacks built elsewhere: golem and chalk items are checked one variant at a time
   * below, merged items keep the look of the item they currently are.
   */
  private static final Set<Id> UMBRELLA_DEFINITIONS = Set.of(GolemItems.ITEM.id(), ArchitectChalkLine.ITEM.id(),
      MergedItems.OMNI_TOOL.id(), MergedItems.MULTI_ARMOR.id());
  /** Definitions drawn by the vanilla look of their material on purpose. */
  private static final Set<Id> VANILLA_LOOK = Set.of(Id.adapt("mixed_splash"));

  @TempDir
  Path dataFolder;

  @Test
  void everyContentItemCarriesItsOwnLookOnItsMaterial() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    Map<String, ItemRef> items = new LinkedHashMap<>();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      RecordedLooks looks = RecordedLooks.install();
      golemItems(items);
      for (CustomItem.Definition<?> definition : AdaptItems.items()) {
        if (!UMBRELLA_DEFINITIONS.contains(definition.id()) && !VANILLA_LOOK.contains(definition.id())) {
          items.put(definition.id().toString(), definition.create(1));
        }
      }
      items.put("chalk wand", ChalkWandItem.create(ChalkWandItem.Mode.LINE));
      items.put("measuring tape", ChalkWandItem.createTape());
      // The orbs and the snare line are built by their own factories, which replace the bare definition stacks.
      items.put(KnowledgeOrb.ITEM.id().toString(), KnowledgeOrb.with("agility", 1));
      items.put(ExperienceOrb.ITEM.id().toString(), ExperienceOrb.with("agility", 1D));
      items.put(HunterSnareLine.ITEM.id().toString(), HunterSnares.buildSnareItem(1));
      ArchitectElevator elevator = (ArchitectElevator) CommandTargets.findAdaptation(ArchitectElevator.ID);
      items.put("elevator", elevator.getElevatorItem());

      List<String> wrong = new ArrayList<>();
      Map<Integer, String> owners = new LinkedHashMap<>();
      for (Map.Entry<String, ItemRef> entry : items.entrySet()) {
        ItemLook look = looks.look(entry.getValue());
        if (look == null) {
          wrong.add(entry.getKey() + " has no look");
          continue;
        }
        if (!look.material().equals(entry.getValue().type())) {
          wrong.add(entry.getKey() + " is " + entry.getValue().type() + " but its look " + look.id().path() + " is drawn over " + look.material());
        }
        String other = owners.putIfAbsent(looks.number(entry.getValue()), entry.getKey());
        if (other != null) {
          wrong.add(entry.getKey() + " shares look " + look.id().path() + " with " + other);
        }
      }
      assertThat(wrong).as("content items without their own look").isEmpty();
    }
  }

  private static void golemItems(Map<String, ItemRef> items) {
    PackedGolem packed = new PackedGolem(new UUID(1L, 1L), new UUID(1L, 2L), "{}");
    for (GolemItemKind kind : GolemItemKind.values()) {
      items.putAll(variants(kind, packed));
    }
  }

  private static Map<String, ItemRef> variants(GolemItemKind kind, PackedGolem packed) {
    Map<String, ItemRef> variants = new LinkedHashMap<>();
    switch (kind) {
      case CROOK -> variants.put("crook", GolemItems.crook());
      case BLANK_CORE -> variants.put("blank core", GolemItems.blankCore());
      case CORE -> {
        for (GolemCoreType role : GolemCoreType.values()) {
          if (role != GolemCoreType.BLANK) {
            variants.put("core " + role.id(), GolemItems.core(role));
          }
        }
      }
      case BLANK_NODE -> variants.put("blank node", GolemItems.blankNode());
      case NODE -> {
        for (NodeType type : NodeType.values()) {
          variants.put("node " + type.id(), GolemItems.node(type));
        }
      }
      case BLANK_RUNE -> variants.put("blank rune", GolemItems.blankRune());
      case RUNE -> {
        for (GolemRuneType aspect : GolemRuneType.values()) {
          for (int tier = GolemRuneType.MIN_TIER; tier <= GolemRuneType.MAX_TIER; tier++) {
            variants.put("rune " + aspect.id() + " " + tier, GolemItems.rune(new GolemRune(aspect, tier)));
          }
        }
      }
      case DORMANT_GOLEM -> {
        for (GolemBody body : GolemBody.values()) {
          for (Id block : bodyBlocks(body)) {
            variants.put("dormant " + block, GolemItems.dormantGolem(new DormantGolem(packed, block, List.of(), List.of(), 20D, 20D)));
          }
        }
      }
      case SHATTERED_CORE -> variants.put("shattered core", GolemItems.shatteredCore(packed, GolemBody.IRON));
      case MASTERWORK_HEART -> variants.put("masterwork heart", GolemItems.masterworkHeart());
      default -> throw new AssertionError("No variants listed for golem item " + kind.id());
    }
    return variants;
  }

  private static List<Id> bodyBlocks(GolemBody body) {
    if (body != GolemBody.COPPER) {
      return List.of(GolemItems.dormantBlock(body, 0, false));
    }
    List<Id> blocks = new ArrayList<>();
    for (int stage = 0; stage < 4; stage++) {
      blocks.add(GolemItems.copperBlock(stage, false));
      blocks.add(GolemItems.copperBlock(stage, true));
    }
    return blocks;
  }
}
