package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.nether.NetherCrimsonFeast;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Nether ability that runs when Crimson Feast lets the player eat a Nether plant: the click on the plant raised
 * their hunger bar.
 */
abstract class FeastAbility<C extends PairAbility.Config> extends PairAbility<C> {
  static final Set<Id> FLORA = Set.of(Id.minecraft("crimson_fungus"), Id.minecraft("warped_fungus"),
      Id.minecraft("crimson_roots"), Id.minecraft("warped_roots"), Id.minecraft("nether_sprouts"),
      Id.minecraft("weeping_vines"), Id.minecraft("twisting_vines"));
  private final Map<UUID, Bite> bites = new ConcurrentHashMap<>();

  protected FeastAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    NetherCrimsonFeast.onFeast(getClass().getName(), (PlayerRef player, Id plant) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false, new Bite(plant, player.foodLevel(), player.saturation()));
      }
    });
  }

  /** The plant the current run's meal was, or null outside a run. */
  protected static @Nullable Id eaten() {
    Bite bite = context(Bite.class);
    return bite == null ? null : bite.plant();
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void before(PlayerInteractEvent e) {
    ItemRef item = e.item();
    if (e.hand() != Hand.MAIN_HAND || item == null || item.isEmpty() || !FLORA.contains(item.type())
        || getActiveLevel(e.player()) <= 0) {
      return;
    }
    bites.put(e.player().uuid(), new Bite(item.type(), e.player().foodLevel(), e.player().saturation()));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Bite bite = bites.isEmpty() ? null : bites.remove(player.uuid());
    if (bite != null && (player.foodLevel() > bite.food() || player.saturation() > bite.saturation())) {
      fire(player, null, player.location(), false, bite);
    }
  }

  record Bite(Id plant, int food, float saturation) {
  }
}
