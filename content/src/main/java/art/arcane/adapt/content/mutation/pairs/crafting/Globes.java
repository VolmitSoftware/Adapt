package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

/** Bone Harvest globes kept as items, so the workbench can press and use them. */
final class Globes {
  private static final DataKey<Byte> KIND = DataKey.adapt("kept_globe", DataCodecs.BYTE);
  private static final byte BLOOD = 1;
  private static final byte BONE = 2;

  private Globes() {
  }

  /** A blood or bone globe that stays an item. */
  static ItemRef create(boolean blood) {
    ItemRef globe = TragoulBoneHarvest.globe(blood);
    if (!globe.isEmpty()) {
      globe.data().set(KIND, blood ? BLOOD : BONE);
    }
    return globe;
  }

  /** True for a kept blood globe, false for a bone globe, null for anything else. */
  static @Nullable Boolean blood(@Nullable ItemRef item) {
    Byte kind = item == null || item.isEmpty() ? null : item.data().get(KIND);
    return kind == null ? null : kind == BLOOD;
  }
}
