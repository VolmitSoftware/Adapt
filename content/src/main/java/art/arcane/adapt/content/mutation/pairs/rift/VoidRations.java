package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftInflatedPocketDimension;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TameRegeneration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Rift leading Taming, second ability: sneak right-click one of your hurt pets with an empty hand and Inflated Pocket
 * Dimension pulls a food it likes out of your ender chest and feeds it, healing it as Tame Regeneration does.
 */
public final class VoidRations extends PairAbility<VoidRations.Config> {
  private static final List<String> MEAT = List.of("cooked_beef", "cooked_porkchop", "cooked_mutton", "cooked_chicken",
      "cooked_rabbit", "beef", "porkchop", "mutton", "chicken", "rabbit", "rotten_flesh");
  private static final List<String> FISH = List.of("cod", "salmon");
  private static final List<String> HAY = List.of("wheat", "hay_block", "apple", "sugar", "golden_carrot");
  private static final Map<String, List<String>> FOODS = Map.of(
      "wolf", MEAT,
      "cat", FISH, "ocelot", FISH,
      "horse", HAY, "donkey", HAY, "mule", HAY, "llama", HAY, "trader_llama", HAY,
      "camel", List.of("cactus"),
      "fox", List.of("sweet_berries", "glow_berries"));

  public VoidRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (e.isCancelled() || e.protectionProbe() || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || (hand != null && !hand.isEmpty()) || !(e.clicked() instanceof LivingRef pet)
        || !TamePets.isOwnedPet(pet, player.uuid()) || pet.health() >= pet.maxHealth() || getActiveLevel(player) <= 0) {
      return;
    }
    RiftInflatedPocketDimension pocket = owned(RiftInflatedPocketDimension.ID, RiftInflatedPocketDimension.class);
    if (pocket == null || !pocket.isEnabled()
        || Mutations.level(pocket, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player)) <= 0) {
      return;
    }
    if (fire(player, null, pet.location(), false, pet)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    PlayerRef owner = use.player();
    Id food = pet == null ? null : food(owner.enderChest(), pet.type());
    if (food == null || owner.enderChest().removeItem(food, 1) <= 0) {
      return Outcome.MISSED;
    }
    double amount = byLevel(getConfig().healByLevel, use.level());
    AdaptApi.scheduler().runEntity(pet, () -> TameRegeneration.heal(this, owner, pet, amount));
    fx(pet.location().add(0D, 0.8D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner)
        .burst(Particles.REVERSE_PORTAL, 10, 0.4D)
        .burst(Particles.HEART, 2, 0.3D)
        .sound(Sounds.ENTITY_GENERIC_EAT, 0.6F, 1.1F);
    return Outcome.INSTANT;
  }

  /** The first food in {@code chest} a pet of {@code kind} eats, in the order the pet prefers them; null for none. */
  static @Nullable Id food(InventoryRef chest, Id kind) {
    List<String> foods = kind.isMinecraft() ? FOODS.get(kind.path()) : null;
    if (foods == null) {
      return null;
    }
    for (String path : foods) {
      Id food = Id.minecraft(path);
      if (chest.contains(food, 1)) {
        return food;
      }
    }
    return null;
  }

  @ConfigDescription("Sneak right-click your hurt pet with an empty hand to feed it from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health one bite heals at levels 1, 2 and 3.", impact = "Higher values heal pets faster per food.")
    double[] healByLevel = {4D, 6D, 8D};
  }
}
