package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Rift leading TragOul, second ability: with no bones in the inventory, Marrow Armor (or Deathless, which fuses it)
 * spends a bone from the ender chest and absorbs a share of its usual part of the hit. It runs before both, so a bone
 * in the inventory is always spent first by the parent.
 */
public final class VoidOssuary extends PairAbility<VoidOssuary.Config> {
  private static final Id BONE = Id.minecraft("bone");

  public VoidOssuary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.finalDamage() < getConfig().minDamage
        || getActiveLevel(player) <= 0 || player.inventory().contains(BONE, 1) || !player.enderChest().contains(BONE, 1)
        || parentShare(player) <= 0D) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    double share = parentShare(player) * byLevel(getConfig().shareByLevel, use.level());
    if (e == null || share <= 0D || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    ItemRef bone = RiftEnderStash.takeOne(player, (ItemRef item) -> BONE.equals(item.type()));
    if (bone == null) {
      return Outcome.MISSED;
    }
    e.setDamage(Math.max(0D, e.damage() * (1D - share)));
    RiftFidelity.toPlayer(this, player, bone, player.eyeLocation().add(0D, 0.6D, 0D));
    TragoulMarrowArmor.shieldFx(this, player, TragoulDrain.resolveAttacker(e));
    return Outcome.INSTANT;
  }

  /** The part of a hit the player's bone armor absorbs: Deathless when held, Marrow Armor otherwise, 0 without. */
  private static double parentShare(PlayerRef player) {
    Deathless deathless = PairAbility.owned(Deathless.ID, Deathless.class);
    int deathlessLevel = deathless == null ? 0 : deathless.getActiveLevel(player);
    if (deathlessLevel > 0) {
      return deathless.getAbsorbPercent(deathlessLevel);
    }
    TragoulMarrowArmor marrow = PairAbility.owned(TragoulMarrowArmor.ID, TragoulMarrowArmor.class);
    int marrowLevel = marrow == null ? 0 : marrow.getActiveLevel(player);
    return marrowLevel > 0 ? marrow.getAbsorbPercent(marrowLevel) : 0D;
  }

  @ConfigDescription("With no bones in your inventory, Marrow Armor spends one from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Marrow Armor's usual absorbed part a bone from the ender chest absorbs, at levels 1, 2 and 3.", impact = "Higher values absorb more; 1 matches a bone from the inventory.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Smallest hit, after armor, that spends a bone from the ender chest.", impact = "Higher values keep bones for heavy hits.")
    double minDamage = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{2500L, 2000L, 1500L};
    }
  }
}
