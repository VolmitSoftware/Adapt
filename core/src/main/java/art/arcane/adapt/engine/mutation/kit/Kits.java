package art.arcane.adapt.engine.mutation.kit;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Optional;

/** The mutation kits skills registered, and the rules they set on which skills merge. */
public final class Kits {
  private Kits() {
  }

  /**
   * The kit the skill registered.
   *
   * @throws IllegalStateException when the skill registered none
   */
  public static MutationKit of(Skill<?> skill) {
    return skill.getMutationKit()
        .orElseThrow(() -> new IllegalStateException(skill.getId() + " registers no mutation kit"));
  }

  /** The colour the skill gives mutation art: its kit's tint, else the skill's own colour. */
  public static Rgb tint(Skill<?> skill) {
    return skill.getMutationKit().flatMap(MutationKit::tint).orElse(skill.getColor());
  }

  /** Whether the skill can be either side of a mutation on this server: enabled, with adaptations, not mutated itself. */
  public static boolean mergeable(Skill<?> skill) {
    return !(skill instanceof MutatedSkill) && skill.isEnabled() && !skill.getAdaptations().isEmpty();
  }

  /** Whether both skills registered a kit and each kit accepts the other skill. */
  public static boolean compatible(Skill<?> lead, Skill<?> partner) {
    Optional<MutationKit> leadKit = lead.getMutationKit();
    Optional<MutationKit> partnerKit = partner.getMutationKit();
    return leadKit.isPresent() && partnerKit.isPresent()
        && leadKit.get().accepts(partner.getId()) && partnerKit.get().accepts(lead.getId());
  }
}
