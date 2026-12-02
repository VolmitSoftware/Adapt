package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Set;

/**
 * Pickaxes leading Taming, second ability: mining drops that do not fit your inventory are carried to your llama
 * nearby and kept there, safe from despawning, for you alone to pick up. The platform gives no way into a llama's
 * chest, so the llama holds them at its side.
 */
public final class PackLlama extends PairAbility<PackLlama.Config> {
  private static final Set<Id> LLAMAS = Set.of(Id.minecraft("llama"), Id.minecraft("trader_llama"));

  public PackLlama(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || e.items().isEmpty() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    EntityRef llama = llama(player, byLevel(getConfig().radiusByLevel, level));
    if (llama != null) {
      fire(player, llama, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    EntityRef llama = use.target();
    if (e == null || llama == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc side = llama.location().add(0, 0.5D, 0);
    int carried = 0;
    Iterator<ItemEntityRef> items = e.items().iterator();
    while (items.hasNext()) {
      ItemEntityRef item = items.next();
      if (player.inventory().remainingAfterAdd(item.item()) < item.item().amount()) {
        continue;
      }
      items.remove();
      if (FlyInPort.current().available()) {
        FlyInPort.current().fly(item.item().copy(), item.location(), llama, FlyInSpec.SINGLE);
      }
      ItemEntityRef moved = side.world().dropItem(side.position(), item.item().copy(), (ItemEntityRef prepared) -> {
        prepared.setOwner(player.uuid());
        prepared.setUnlimitedLifetime(true);
        prepared.setCanMobPickup(false);
      });
      item.remove();
      if (moved != null) {
        carried++;
      }
    }
    if (carried == 0) {
      return Outcome.MISSED;
    }
    cue(side, new FxCue(PickaxesDeclarations.CUE_LLAMA_PACK, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.HAPPY_VILLAGER, 4, 0, 0.3D, 0, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  private static @Nullable EntityRef llama(PlayerRef player, double radius) {
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (LLAMAS.contains(entity.type()) && player.uuid().equals(entity.tameOwner()) && entity.isValid()) {
        return entity;
      }
    }
    return null;
  }

  @ConfigDescription("Mining drops that do not fit your inventory are carried to your llama nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to your llama at levels 1, 2 and 3.", impact = "Higher values let the llama stand farther off.")
    int[] radiusByLevel = {8, 12, 16};
  }
}
