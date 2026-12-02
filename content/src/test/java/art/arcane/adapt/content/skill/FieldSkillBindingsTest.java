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
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.content.adaptation.excavation.ExcavationOmniTool;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSpelunker;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldSkillBindingsTest {
  private static final Path LANG = Path.of("..", "adapters", "tools", "assetgen", "lang");

  private static final Map<String, Consumer<Declarations>> SKILLS = Map.of(
      "excavation", ExcavationDeclarations::declare,
      "herbalism", HerbalismDeclarations::declare);

  @Test
  void everyBindingSitsInItsSkillWithANameAndAUniqueId() throws IOException {
    Set<Id> seen = new HashSet<>();
    for (Map.Entry<String, Consumer<Declarations>> skill : SKILLS.entrySet()) {
      Recorder recorder = new Recorder();
      skill.getValue().accept(recorder);
      String lang = Files.readString(LANG.resolve(skill.getKey() + ".json"));
      for (Binding binding : recorder.bindings) {
        assertEquals(Id.adapt(skill.getKey()), binding.category(), binding.id().toString());
        assertTrue(binding.id().path().startsWith(skill.getKey() + "/"), binding.id().toString());
        assertTrue(seen.add(binding.id()), "declared twice: " + binding.id());
        assertTrue(lang.contains("\"" + binding.nameKey() + "\""), "no name for " + binding.nameKey());
      }
    }
  }

  @Test
  void activationsDefaultToTheVanillaKeyTheyUseToday() {
    assertEquals(VanillaAction.SNEAK, ExcavationDeclarations.ENDER_RISE.follows());
    assertEquals(VanillaAction.DROP, ExcavationDeclarations.OMNI_SPLIT.follows());
    assertEquals(VanillaAction.SNEAK, ExcavationDeclarations.SPELUNKER.follows());
    assertEquals(VanillaAction.SNEAK, HerbalismDeclarations.DRIFT.follows());
  }

  @Test
  void golemancyAbilitiesTriggerFromTheirVanillaActionWithoutAKey() {
    Recorder recorder = new Recorder();
    GolemancyDeclarations.declare(recorder);
    assertTrue(recorder.bindings.isEmpty(), recorder.bindings.toString());
  }

  @Test
  void everyBindingNamesTheAbilitiesItActivates() {
    for (Map.Entry<String, Consumer<Declarations>> skill : SKILLS.entrySet()) {
      Recorder recorder = new Recorder();
      skill.getValue().accept(recorder);
      for (Binding binding : recorder.bindings) {
        assertFalse(binding.owners().isEmpty(), "no owner for " + binding.id());
      }
    }
  }

  @Test
  void sharedBindingsListTheAdaptationAndThePairsRidingIt() {
    assertTrue(ExcavationDeclarations.OMNI_SPLIT.ownedBy(ExcavationOmniTool.ID));
    assertTrue(ExcavationDeclarations.SPELUNKER.ownedBy(ExcavationSpelunker.ID));
  }

  private static final class Recorder implements Declarations {
    private final List<Binding> bindings = new ArrayList<>();

    @Override
    public String namespace() {
      return Id.ADAPT;
    }

    @Override
    public void item(CustomItem.Definition<?> item) {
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
    }

    @Override
    public void binding(Binding binding) {
      bindings.add(binding);
    }

    @Override
    public void motion(Id id, MotionAbility kernel) {
    }

    @Override
    public void menu(CustomMenu menu) {
    }
  }
}
