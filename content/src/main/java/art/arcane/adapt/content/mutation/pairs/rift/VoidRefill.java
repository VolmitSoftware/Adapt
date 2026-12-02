package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Rift leading Brewing, second ability: when a potion effect runs out, a drinkable potion in your ender chest that
 * carries the same effect is drunk, leaving its glass bottle there. The drink waits one tick so the expiring effect is
 * gone before the new one lands.
 */
public final class VoidRefill extends PairAbility<VoidRefill.Config> {
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");

  public VoidRefill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, 1, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || e.action() != EntityPotionEffectEvent.Action.REMOVED
        || e.cause() != EntityPotionEffectEvent.Cause.EXPIRATION || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    Id effect = e.modifiedType();
    AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false, effect), 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    Id effect = context(Id.class);
    PlayerRef player = use.player();
    if (effect == null || player.hasEffect(effect)) {
      return Outcome.MISSED;
    }
    InventoryRef chest = player.enderChest();
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef stack = chest.item(slot);
      if (stack == null || stack.isEmpty() || !POTION.equals(stack.type())) {
        continue;
      }
      List<EffectInstance> effects = effects(stack);
      if (effects.stream().noneMatch((EffectInstance carried) -> effect.equals(carried.type()))) {
        continue;
      }
      ItemRef bottle = AdaptApi.platform().host().items().create(GLASS_BOTTLE);
      chest.setItem(slot, stack.amount() <= 1 ? bottle.copy() : stack.copyWithAmount(stack.amount() - 1));
      if (stack.amount() > 1 && !RiftEnderStash.store(player, bottle)) {
        player.inventory().addItem(bottle);
      }
      for (EffectInstance drunk : effects) {
        player.addEffect(drunk);
      }
      if (RiftFidelity.outOfTear(this, player, stack.copyWithAmount(1))) {
        RiftFidelity.fromPlayer(this, player, bottle, RiftFidelity.hand(player));
      }
      RiftVoidMagnet.pullFx(this, player, 1);
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>();
    if (contents.get().potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.get().potion()));
    }
    effects.addAll(contents.get().customEffects());
    return effects;
  }

  @ConfigDescription("An effect that runs out is renewed from a matching potion in your ender chest.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
