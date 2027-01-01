package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Pickaxes leading Crafting, third ability: when Unbreakable Pact stops your pickaxe at 1 durability, it patches
 * itself with one ingot or gem of its material from your inventory.
 */
public final class FieldMend extends PairAbility<FieldMend.Config> {
  public FieldMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("damaged_anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    Id material = material(e.item().type());
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.pactHeld(e) || material == null
        || !player.inventory().contains(material, 1)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void tend(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (PickaxeSignals.tendPick(event) && getActiveLevel(player) > 0
        && player.inventory().mainHand().damage() > 0
        && fire(player, null, player.location(), false, event)) {
      event.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    PlayerRef player = use.player();
    ItemRef pickaxe = e == null ? player.inventory().mainHand() : e.item();
    Id material = material(pickaxe.type());
    int repair = byLevel(getConfig().repairByLevel, use.level());
    if (e == null) {
      ItemRef off = player.inventory().offHand();
      if (material == null || !material.equals(off.type()) || off.isEmpty()) {
        return Outcome.MISSED;
      }
      double share = Math.clamp(byLevel(getConfig().manualShareByLevel, use.level()), 0D, 1D);
      repair = Math.max(repair, (int) Math.ceil(pickaxe.maxDamage() * share));
      if (repair <= 0 || pickaxe.damage() <= 0) {
        return Outcome.MISSED;
      }
      ItemRef remaining = off.copy();
      remaining.setAmount(off.amount() - 1);
      player.inventory().setOffHand(remaining);
    } else if (repair <= 0 || material == null || player.inventory().removeItem(material, 1) <= 0) {
      return Outcome.MISSED;
    }
    pickaxe.setDamage(Math.max(0, pickaxe.damage() - repair));
    if (e == null) {
      player.inventory().setMainHand(pickaxe);
    }
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_INGOT_PATCH, FxArgs.EMPTY, FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.WAX_ON, 8, 0, 0.3D, 0, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_ANVIL_USE, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The ingot, gem or block a pickaxe of this kind is repaired with, or null. */
  static @Nullable Id material(Id pickaxe) {
    return switch (pickaxe.path()) {
      case "wooden_pickaxe" -> Id.minecraft("oak_planks");
      case "stone_pickaxe" -> Id.minecraft("cobblestone");
      case "copper_pickaxe" -> Id.minecraft("copper_ingot");
      case "iron_pickaxe" -> Id.minecraft("iron_ingot");
      case "golden_pickaxe" -> Id.minecraft("gold_ingot");
      case "diamond_pickaxe" -> Id.minecraft("diamond");
      case "netherite_pickaxe" -> Id.minecraft("netherite_ingot");
      default -> null;
    };
  }

  @ConfigDescription("Put one matching repair material in your off hand. Sneak and right-click air for a major repair. Unbreakable Pact still uses a smaller emergency patch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fraction of maximum durability restored with one matching material in the off hand.", impact = "Higher values give more wear back for planned repairs.")
    double[] manualShareByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Durability restored per ingot or gem at levels 1, 2 and 3.", impact = "Higher values get more from each patch.")
    int[] repairByLevel = {25, 40, 60};
  }
}
