package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.excavation.ExcavationDropToInventory;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Excavation, second ability: a donkey, mule or llama of yours near you catches what Shovel Drop to
 * Inventory cannot fit and carries it in its saddlebag; sneak-click it with an empty hand to take it all.
 */
public final class PackMule extends PairAbility<PackMule.Config> {
  private static final Set<Id> MULES = Set.of(Id.minecraft("donkey"), Id.minecraft("mule"), Id.minecraft("llama"),
      Id.minecraft("trader_llama"));
  private final Map<UUID, Dig> digs = new ConcurrentHashMap<>();

  public PackMule(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
    requires(ExcavationDropToInventory.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    digs.clear();
    super.unregister();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    digs.remove(e.player().uuid());
  }

  @Handle
  public void on(EntityDeathEvent e) {
    PetSaddlebags.spill(e);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && ItemKinds.isShovel(player.inventory().mainHand()) && getActiveLevel(player) > 0
        && PetEvents.level(ExcavationDropToInventory.ID, player) > 0) {
      digs.put(player.uuid(), new Dig(player, e.block().location(), System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ItemSpawnEvent e) {
    if (e.isCancelled() || digs.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Dig dig : digs.values()) {
      if (now - dig.at <= getConfig().digMillis && dig.block.sameWorld(e.location())
          && dig.block.distanceSquared(e.location()) <= 9D) {
        fire(dig.player, null, e.location(), false, e);
        return;
      }
    }
  }

  /** Sneak-clicking your pet with an empty hand hands you what its bag holds. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef pet = e.clicked();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !player.inventory().mainHand().isEmpty()
        || !PetEvents.ownedBy(pet, player) || getActiveLevel(player) <= 0) {
      return;
    }
    List<ItemRef> held = PetSaddlebags.empty(pet);
    if (held.isEmpty()) {
      return;
    }
    e.setCancelled(true);
    for (ItemRef stack : held) {
      for (ItemRef left : player.inventory().addItem(stack)) {
        WolfErrands.drop(player.location(), player.uuid(), left);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemSpawnEvent e = context(ItemSpawnEvent.class);
    PlayerRef player = use.player();
    MobRef mule = e == null ? null : mule(player, byLevel(getConfig().reachByLevel, use.level()));
    if (mule == null) {
      return Outcome.MISSED;
    }
    ItemRef stack = e.item().item();
    ItemRef left = PetSaddlebags.add(mule, stack, getConfig().slots);
    if (left != null && left.amount() == stack.amount()) {
      return Outcome.MISSED;
    }
    if (left == null) {
      e.setCancelled(true);
    } else {
      e.item().setItem(left);
    }
    GuardFx.flyIn(stack, e.item().location(), mule);
    cue(mule.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_MULE_STOW, FxArgs.EMPTY),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.HAPPY_VILLAGER, 2, 0.3D));
    return Outcome.INSTANT;
  }

  private static @Nullable MobRef mule(PlayerRef player, double reach) {
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof MobRef mule && MULES.contains(entity.type()) && PetEvents.ownedBy(entity, player)) {
        return mule;
      }
    }
    return null;
  }

  private record Dig(PlayerRef player, Loc block, long at) {
  }

  @ConfigDescription("A pack animal near you carries what Shovel Drop to Inventory cannot fit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the pack animal can be from you at levels 1, 2 and 3, in blocks.", impact = "Higher values let it trail farther behind.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Slots in the pack animal's saddlebag.", impact = "Higher values carry more.")
    int slots = 15;
    @ConfigDoc(value = "How long after a shovel break its spilled drops are caught, in milliseconds.", impact = "Higher values catch late drops too.")
    long digMillis = 1_000L;
  }
}
