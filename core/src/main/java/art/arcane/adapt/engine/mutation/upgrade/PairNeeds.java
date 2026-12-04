package art.arcane.adapt.engine.mutation.upgrade;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * The adaptations a mutation ability's signature {@linkplain Signature#requires requires}, named as the player has to
 * learn them: the upgrade that replaces an original on their line, otherwise the adaptation itself.
 */
public final class PairNeeds {
  private PairNeeds() {
  }

  /** One requirement: the name to learn and whether it already works for the player. */
  public record Need(String name, boolean met) {
  }

  /** The requirements of {@code adaptation} when it is a mutation ability, in declaration order; none otherwise. */
  public static List<Need> of(Adaptation<?> adaptation, PlayerRef player, PlayerData data) {
    if (!(adaptation instanceof MutationAdaptation mutated)) {
      return List.of();
    }
    List<Need> needs = new ArrayList<>(2);
    for (Id id : mutated.getSignature().getRequired()) {
      Adaptation<?> required = AdaptApi.content().adaptation(id).orElse(null);
      if (required != null) {
        needs.add(new Need(Lending.learnableName(required, data), Signature.works(id, player)));
      }
    }
    return needs;
  }

  /** {@link #of} as lore lines, green when met and red when not, as learn requirements show. */
  public static List<String> lore(Adaptation<?> adaptation, PlayerRef player, PlayerData data) {
    List<Need> needs = of(adaptation, player, data);
    List<String> lines = new ArrayList<>(needs.size());
    for (Need need : needs) {
      lines.add((need.met() ? C.GREEN : C.RED) + AdaptLanguage.text(GuiMessages.REQUIRES,
          trusted("requirement", need.name())));
    }
    return lines;
  }
}
