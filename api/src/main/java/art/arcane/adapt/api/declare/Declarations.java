package art.arcane.adapt.api.declare;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * What an addon declares before any registry freezes: every id it wants registered, each with the vanilla stand-in a
 * platform without registered content uses. Ids must be in the addon's namespace. Declaring an id twice with an equal
 * definition does nothing; a different definition throws {@link IllegalStateException}.
 */
@ApiStatus.Experimental
@ApiStatus.NonExtendable
public interface Declarations {
  /** Whether declarations are registered game content on the running platform; false on Bukkit and with no core. */
  static boolean registered() {
    return DeclaredContent.current().registered();
  }

  /** The namespace every declared id must have. */
  String namespace();

  void item(CustomItem.Definition<?> item);

  void block(CustomBlock.Definition<?> block);

  void entityStyle(EntityStyle style);

  void effect(CustomEffect.Definition effect);

  void potion(CustomPotion.Definition potion);

  void component(ItemComponent.Definition<?> component);

  void particle(ParticleDefinition particle);

  void palette(SkillPalette palette);

  void sound(SoundDefinition sound);

  void cue(Id id, CueSource source);

  void binding(Binding binding);

  /** A movement kernel, run on the client for prediction and on the server for validation. */
  void motion(Id id, MotionAbility kernel);

  /** A menu type whose slots are stored on an item. */
  void menu(CustomMenu menu);
}
