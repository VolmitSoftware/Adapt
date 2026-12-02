package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.api.declare.CustomMenu;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AxesDeclarationsTest {
  private static final Path CUES = Path.of("..", "adapters", "client-common", "src", "main", "resources", "assets",
      "adapt", "adapt_fx", "cues");
  private static final Path CODED = Path.of("..", "adapters", "client-common", "src", "main", "java", "art", "arcane",
      "adapt", "client", "fx", "cues", "AxesCues.java");

  @Test
  void everyDeclaredAxesCueHasADefinition() throws IOException {
    Recorder recorder = new Recorder();
    AxesDeclarations.declare(recorder);
    assertTrue(recorder.cues.size() > 40);
    String coded = Files.readString(CODED) + Files.readString(CODED.resolveSibling("AxesHitCues.java"));
    for (Id cue : recorder.cues) {
      Path file = CUES.resolve(cue.path() + ".json");
      String name = cue.path().substring(cue.path().indexOf('/') + 1);
      assertTrue(Files.isRegularFile(file) || coded.contains("cues.cue(\"" + name + "\""),
          "missing cue definition " + cue);
    }
  }

  @Test
  void declaresTheSapBottleItem() {
    Recorder recorder = new Recorder();
    AxesDeclarations.declare(recorder);
    assertTrue(recorder.items.contains(AdaptIds.Items.SAP_BOTTLE));
  }

  @Test
  void borrowedEdgeHitCueFollowsTheEnchantment() {
    assertEquals(AxesDeclarations.CUE_EDGE_FIRE, AxesDeclarations.edgeHit(Id.minecraft("fire_aspect")));
    assertEquals(AxesDeclarations.CUE_EDGE_HOLY, AxesDeclarations.edgeHit(Id.minecraft("smite")));
    assertEquals(AxesDeclarations.CUE_EDGE_HOLY, AxesDeclarations.edgeHit(Id.minecraft("bane_of_arthropods")));
    assertEquals(AxesDeclarations.CUE_EDGE_LOOT, AxesDeclarations.edgeHit(Id.minecraft("looting")));
    assertEquals(AxesDeclarations.CUE_EDGE_SHARP, AxesDeclarations.edgeHit(Id.minecraft("sharpness")));
  }

  private static final class Recorder implements Declarations {
    private final List<Id> cues = new ArrayList<>();
    private final List<Id> items = new ArrayList<>();

    @Override
    public String namespace() {
      return Id.ADAPT;
    }

    @Override
    public void item(CustomItem.Definition<?> item) {
      items.add(item.id());
    }

    @Override
    public void block(CustomBlock.Definition<?> block) {
    }

    @Override
    public void entityStyle(EntityStyle style) {
    }

    @Override
    public void effect(CustomEffect.Definition effect) {
    }

    @Override
    public void potion(CustomPotion.Definition potion) {
    }

    @Override
    public void component(ItemComponent.Definition<?> component) {
    }

    @Override
    public void particle(ParticleDefinition particle) {
    }

    @Override
    public void palette(SkillPalette palette) {
    }

    @Override
    public void sound(SoundDefinition sound) {
    }

    @Override
    public void cue(Id id, CueSource source) {
      cues.add(id);
    }

    @Override
    public void binding(Binding binding) {
    }

    @Override
    public void motion(Id id, MotionAbility kernel) {
    }

    @Override
    public void menu(CustomMenu menu) {
    }
  }
}
