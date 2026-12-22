package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Unarmed leading Rift, second ability: what Disarm knocks out of a mob's hand drops into your ender chest. */
public final class PocketDisarm extends DisarmAbility<PocketDisarm.Config> {
  public PocketDisarm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().anyItemLevel ? 3 : level >= getConfig().shieldLevel ? 2 : 1, 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (dropped != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), dropped);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef dropped = context(ItemEntityRef.class);
    if (dropped == null || !dropped.isValid() || !accepts(dropped.item(), use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int amount = dropped.item().amount();
    List<ItemRef> left = player.enderChest().addItem(dropped.item().copy());
    if (!left.isEmpty()) {
      left = player.inventory().addItem(left.getFirst().copy());
    }
    if (!left.isEmpty() && left.getFirst().amount() >= amount) {
      return Outcome.MISSED;
    }
    cue(dropped.location(), FxCue.of(UnarmedDeclarations.cue("pocket_rift")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.REVERSE_PORTAL, 14, 0.2D, 0.2D, 0.2D, 0.05D, 0D)
        .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.6F, 1.4F));
    if (left.isEmpty()) {
      dropped.remove();
    } else {
      dropped.setItem(left.get(0));
    }
    return Outcome.INSTANT;
  }

  private boolean accepts(ItemRef item, int level) {
    return level >= getConfig().anyItemLevel || ItemKinds.isTool(item) || ItemKinds.isRanged(item)
        || (level >= getConfig().shieldLevel && BlockingShields.isShield(item));
  }

  @ConfigDescription("Disarm sends eligible drops to your ender chest. If it is full, they go in your pack. Anything that will not fit stays on the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which shields go to the ender chest as well as weapons.", impact = "Lower values route shields sooner.")
    int shieldLevel = 2;
    @ConfigDoc(value = "Level from which any held item goes to the ender chest.", impact = "Lower values route everything sooner.")
    int anyItemLevel = 3;
  }
}
