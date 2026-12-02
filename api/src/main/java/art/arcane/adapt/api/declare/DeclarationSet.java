package art.arcane.adapt.api.declare;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;

/** Everything declared so far, by id, in declaration order. Read-only. */
@ApiStatus.Experimental
@ApiStatus.NonExtendable
public interface DeclarationSet {
  Map<Id, CustomItem.Definition<?>> items();

  Map<Id, CustomBlock.Definition<?>> blocks();

  Map<Id, EntityStyle> entityStyles();

  Map<Id, CustomEffect.Definition> effects();

  Map<Id, CustomPotion.Definition> potions();

  Map<Id, ItemComponent.Definition<?>> components();

  Map<Id, ParticleDefinition> particles();

  Map<Id, SkillPalette> palettes();

  Map<Id, SoundDefinition> sounds();

  Map<Id, CueSource> cues();

  Map<Id, Binding> bindings();

  Map<Id, MotionAbility> motions();

  Map<Id, CustomMenu> menus();

  /**
   * A hex digest of every declared id by kind, the same on client and server when both hold the same declarations.
   * The handshake compares it.
   */
  String fingerprint();
}
