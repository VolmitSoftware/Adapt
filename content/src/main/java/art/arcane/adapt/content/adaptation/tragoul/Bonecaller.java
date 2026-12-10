package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Skeletal Servant, Bone Harvest, Death Sense and Last Rites: servants hunt the wounded mobs Death Sense shows. */
public final class Bonecaller {
  public static final Id ID = Id.adapt("tragoul/bonecaller");
  public static final List<Id> MEMBERS = List.of(TragoulSkeletalServant.ID, TragoulBoneHarvest.ID, TragoulDeathSense.ID,
      TragoulLastRites.ID);

  private Bonecaller() {
  }

  /** Sends {@code owner}'s servants after a wounded monster {@code sense} just showed them. */
  static void hunt(Adaptation<?> sense, PlayerRef owner, LivingRef wounded) {
    if (sense.mastery(owner, ID) && wounded.has(EntityTrait.MONSTER)
        && AdaptApi.content().adaptation(TragoulSkeletalServant.ID).orElse(null) instanceof TragoulSkeletalServant pack) {
      pack.hunt(owner, wounded);
    }
  }
}
