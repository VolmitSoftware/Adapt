package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.platform.entity.ItemEntityRef;

/** Bone Harvest globes as items on the ground: which are globes and which hold blood. */
final class GlobePickups {
  private GlobePickups() {
  }

  static boolean isGlobe(ItemEntityRef item) {
    return item.data().has(TragoulBoneHarvest.GLOBE_KEY);
  }

  static boolean isBlood(ItemEntityRef item) {
    return TragOulDeclarations.isBloodGlobe(item.item());
  }
}
