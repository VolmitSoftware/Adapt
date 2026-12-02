package art.arcane.adapt.content.declare;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.api.declare.CustomMenu;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedDeclarationsTest {
  @Test
  void declaresEveryAdaptParticleWithAVanillaFallback() throws IllegalAccessException {
    Recorder recorder = new Recorder();
    SharedDeclarations.declare(recorder);
    Set<Id> constants = new HashSet<>();
    for (Field field : AdaptParticles.class.getFields()) {
      if (Modifier.isStatic(field.getModifiers()) && field.getType() == ParticleSpec.class) {
        constants.add(((ParticleSpec) field.get(null)).type());
      }
    }
    assertEquals(constants, recorder.particles.keySet());
    for (ParticleDefinition definition : recorder.particles.values()) {
      assertTrue(definition.fallback().type().isMinecraft(), definition.id().toString());
    }
  }

  @Test
  void declaresThePlainStyleOfEveryEntityKind() {
    Recorder recorder = new Recorder();
    SharedDeclarations.declare(recorder);
    for (EntityKind kind : EntityKind.values()) {
      EntityStyle style = recorder.styles.get(kind.id());
      assertNotNull(style, kind.name());
      assertEquals(kind, style.kind());
    }
  }

  private static final class Recorder implements Declarations {
    private final Map<Id, ParticleDefinition> particles = new HashMap<>();
    private final Map<Id, EntityStyle> styles = new HashMap<>();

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
      styles.put(style.id(), style);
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
      particles.put(particle.id(), particle);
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
    }

    @Override
    public void motion(Id id, MotionAbility kernel) {
    }

    @Override
    public void menu(CustomMenu menu) {
    }
  }
}
