package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Mastery of Alpha's Command, Beast Recall, Fetch and Battle Bond: Beast Recall brings several pets, each with
 * Battle Bond's buffs.
 */
public final class WhistleCall {
  public static final Id ID = Id.adapt("taming/whistle_call");
  public static final List<Id> MEMBERS = List.of(TamingAlphasCommand.ID, TamingBeastRecall.ID, TamingFetch.ID, TamingBattleBond.ID);

  private WhistleCall() {
  }

  /** How many pets one recall of {@code owner} brings: the Mastery's count, or {@code plain} without it. */
  static int pets(Adaptation<?> recall, PlayerRef owner, int plain) {
    return recall.mastery(owner, ID) && recall.getSkill() instanceof SkillTaming taming ? Math.max(1, taming.whistleCallPets()) : plain;
  }

  /** What a recall of {@code owner} does to each pet it brings: Battle Bond's buffs with the Mastery, nothing without. */
  static Consumer<LivingRef> onPet(Adaptation<?> recall, PlayerRef owner) {
    if (!recall.mastery(owner, ID) || !(recall.getSkill() instanceof SkillTaming taming)
        || !(AdaptApi.content().adaptation(TamingBattleBond.ID).orElse(null) instanceof TamingBattleBond bond)) {
      return (LivingRef pet) -> {
      };
    }
    int ticks = taming.whistleCallBondTicks();
    return (LivingRef pet) -> bond.bondPet(owner, pet, ticks);
  }
}
