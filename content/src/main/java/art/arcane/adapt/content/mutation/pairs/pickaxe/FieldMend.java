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
    requires(PickaxeSignals.UNBREAKABLE_PACT);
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

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    Id material = e == null ? null : material(e.item().type());
    PlayerRef player = use.player();
    if (material == null || player.inventory().removeItem(material, 1) <= 0) {
      return Outcome.MISSED;
    }
    ItemRef pickaxe = e.item();
    pickaxe.setDamage(Math.max(0, pickaxe.damage() - byLevel(getConfig().repairByLevel, use.level())));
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

  @ConfigDescription("When Unbreakable Pact stops your pickaxe, it patches itself with an ingot or gem of its material.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability restored per ingot or gem at levels 1, 2 and 3.", impact = "Higher values get more from each patch.")
    int[] repairByLevel = {25, 40, 60};
  }
}
