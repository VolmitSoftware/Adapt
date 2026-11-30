package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.value.Id;

/** Bone Harvest globes as items on the ground: which are globes and which hold blood. */
final class GlobePickups {
  private static final Id BLOOD = Id.minecraft("magma_cream");

  private GlobePickups() {
  }

  static boolean isGlobe(ItemEntityRef item) {
    return item.data().has(TragoulBoneHarvest.GLOBE_KEY);
  }

  static boolean isBlood(ItemEntityRef item) {
    return BLOOD.equals(item.item().type());
  }
}
