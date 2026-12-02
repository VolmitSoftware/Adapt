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
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryBetterMending;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRelicAppraiser;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBurrow;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationOmniTool;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSpelunker;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.adaptation.golemancy.GolemNodeWeaving;
import art.arcane.adapt.content.adaptation.golemancy.GolemOverseer;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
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
      "discovery", DiscoveryDeclarations::declare,
      "excavation", ExcavationDeclarations::declare,
      "golemancy", GolemancyDeclarations::declare,
      "herbalism", HerbalismDeclarations::declare);

  @Test
  void everyBindingSitsInItsSkillWithANameAndAUniqueId() throws IOException {
    Set<Id> seen = new HashSet<>();
    for (Map.Entry<String, Consumer<Declarations>> skill : SKILLS.entrySet()) {
      Recorder recorder = new Recorder();
      skill.getValue().accept(recorder);
      String lang = Files.readString(LANG.resolve(skill.getKey() + ".json"));
      assertTrue(recorder.bindings.size() >= 4, skill.getKey());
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
    assertEquals(VanillaAction.ATTACK, DiscoveryDeclarations.BETTER_MENDING.follows());
    assertEquals(VanillaAction.ATTACK, DiscoveryDeclarations.SEEKERS_EYE.follows());
    assertEquals(VanillaAction.USE, DiscoveryDeclarations.CARTOGRAPHER_PULSE.follows());
    assertEquals(VanillaAction.USE, DiscoveryDeclarations.APPRAISE.follows());
    assertEquals(VanillaAction.USE, DiscoveryDeclarations.FIRST_SIGHT_RETURN.follows());
    assertEquals(VanillaAction.USE, DiscoveryDeclarations.STALLED_SPAWNER.follows());
    assertEquals(VanillaAction.USE, ExcavationDeclarations.BURROW.follows());
    assertEquals(VanillaAction.USE, ExcavationDeclarations.EARTH_MOVER.follows());
    assertEquals(VanillaAction.JUMP, ExcavationDeclarations.SHAFT_SPRING.follows());
    assertEquals(VanillaAction.SNEAK, ExcavationDeclarations.ENDER_RISE.follows());
    assertEquals(VanillaAction.DROP, ExcavationDeclarations.OMNI_SPLIT.follows());
    assertEquals(VanillaAction.SNEAK, ExcavationDeclarations.SPELUNKER.follows());
    assertEquals(VanillaAction.ATTACK, GolemancyDeclarations.OVERSEER_SIGNAL.follows());
    assertEquals(VanillaAction.ATTACK, GolemancyDeclarations.OVERSEER_CYCLE.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.ROSTER.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.ANIMUS_BINDING.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.NODE_WEAVING.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.REBUILD.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.DEMOLITION.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.BREWED_RUNE.follows());
    assertEquals(VanillaAction.USE, GolemancyDeclarations.BOOKBOUND_RUNES.follows());
    assertEquals(VanillaAction.SNEAK, HerbalismDeclarations.DRIFT.follows());
    assertEquals(VanillaAction.USE, HerbalismDeclarations.COMPOST_CASCADE.follows());
    assertEquals(VanillaAction.USE, HerbalismDeclarations.SEED_SOWER.follows());
    assertEquals(VanillaAction.USE, HerbalismDeclarations.NYLIUM_BLOOM.follows());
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
    assertTrue(DiscoveryDeclarations.BETTER_MENDING.ownedBy(DiscoveryBetterMending.ID));
    assertTrue(DiscoveryDeclarations.BETTER_MENDING.ownedBy(UnityPrime.ID));
    assertTrue(DiscoveryDeclarations.CARTOGRAPHER_PULSE.ownedBy(DiscoveryCartographerPulse.ID));
    assertTrue(DiscoveryDeclarations.APPRAISE.ownedBy(DiscoveryRelicAppraiser.ID));
    assertTrue(DiscoveryDeclarations.APPRAISE.ownedBy(ExplorersLuck.ID));
    assertTrue(ExcavationDeclarations.EARTH_MOVER.ownedBy(ExcavationEarthMover.ID));
    assertTrue(ExcavationDeclarations.EARTH_MOVER.ownedBy(Landshaper.ID));
    assertTrue(ExcavationDeclarations.EARTH_MOVER.ownedBy(
        Signature.id(new MutationSlot(new SkillPair(Id.adapt("excavation"), Id.adapt("stealth")), AbilitySlot.THIRD))));
    assertTrue(ExcavationDeclarations.BURROW.ownedBy(ExcavationBurrow.ID));
    assertTrue(ExcavationDeclarations.OMNI_SPLIT.ownedBy(ExcavationOmniTool.ID));
    assertTrue(ExcavationDeclarations.SPELUNKER.ownedBy(ExcavationSpelunker.ID));
    assertTrue(GolemancyDeclarations.ANIMUS_BINDING.ownedBy(GolemAnimusBinding.ID));
    assertTrue(GolemancyDeclarations.NODE_WEAVING.ownedBy(GolemNodeWeaving.ID));
    assertTrue(GolemancyDeclarations.REBUILD.ownedBy(GolemMending.ID));
    assertTrue(GolemancyDeclarations.OVERSEER_SIGNAL.ownedBy(GolemOverseer.ID));
    assertTrue(HerbalismDeclarations.COMPOST_CASCADE.ownedBy(HerbalismCompostCascade.ID));
    assertTrue(HerbalismDeclarations.SEED_SOWER.ownedBy(HerbalismSeedSower.ID));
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
