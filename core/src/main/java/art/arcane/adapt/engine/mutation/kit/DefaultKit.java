package art.arcane.adapt.engine.mutation.kit;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.platform.value.Id;

/**
 * The kit Adapt generates for a skill that registers none: a little hunger is its Fuel, its tint is the skill's
 * colour, its words the skill's name, and it has no upgrades.
 */
public final class DefaultKit {
  /** Sounds no built-in skill uses. */
  public static final SoundPalette SOUNDS = SoundPalette.of(Id.minecraft("entity.player.attack.nodamage"),
      Id.minecraft("block.tuff.hit"), Id.minecraft("entity.chicken.egg"), Id.minecraft("block.wooden_button.click_on"));

  private DefaultKit() {
  }

  static MutationKit of(Skill<?> skill) {
    Id id = skill.getId();
    return MutationKit.builder()
        .fuel(() -> new DefaultFuel(id))
        .sounds(SOUNDS)
        .build();
  }
}
