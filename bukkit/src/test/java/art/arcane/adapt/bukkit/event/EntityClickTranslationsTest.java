package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * The positioned entity click keeps its own handler list on Spigot 26.1 and older APIs; the Paper API on the test
 * classpath shares one list, so the separate case is modelled by a positioned event class that owns its list.
 */
class EntityClickTranslationsTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private final List<PlayerInteractEntityEvent> seen = new ArrayList<>();
  private final AtomicLong tick = new AtomicLong(100L);
  private final Player player = mock(Player.class);
  private final ArmorStand stand = mock(ArmorStand.class);
  private FakeRefs refs;
  private Plugin adapt;
  private BukkitEventBridge bridge;
  private boolean deny;

  @BeforeEach
  void setUp() {
    refs = new FakeRefs();
    adapt = mock(Plugin.class);
    lenient().when(adapt.isEnabled()).thenReturn(true);
    lenient().when(adapt.getName()).thenReturn("Adapt");
    lenient().when(stand.getUniqueId()).thenReturn(UUID.randomUUID());
    bus.register(this, PlayerInteractEntityEvent.class, EventPriority.NORMAL, false, (PlayerInteractEntityEvent core) -> {
      seen.add(core);
      if (deny) {
        core.setCancelled(true);
      }
    });
  }

  @AfterEach
  void tearDown() {
    if (bridge != null) {
      bridge.stop();
    }
    HandlerList.unregisterAll(adapt);
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void anArmorStandClickWithItsOwnListReachesAdaptOnceAndADenyCancelsIt() {
    start(SeparatePositionedClick.class);
    deny = true;
    SeparatePositionedClick click = new SeparatePositionedClick(player, stand, EquipmentSlot.HAND);

    fire(click);

    assertThat(seen).hasSize(1);
    assertThat(seen.getFirst().clickedPosition()).isNotNull();
    assertThat(click.isCancelled()).isTrue();
  }

  @Test
  void thePlainPacketOfTheSameClickIsNotPostedAgainAndTakesTheDeny() {
    start(SeparatePositionedClick.class);
    deny = true;
    SeparatePositionedClick positioned = new SeparatePositionedClick(player, stand, EquipmentSlot.HAND);
    org.bukkit.event.player.PlayerInteractEntityEvent plain =
        new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.HAND);

    fire(positioned);
    tick.incrementAndGet();
    fire(plain);

    assertThat(seen).hasSize(1);
    assertThat(positioned.isCancelled()).isTrue();
    assertThat(plain.isCancelled()).isTrue();
  }

  @Test
  void aPlainClickThatCompletesNoPositionedOneIsPosted() {
    start(SeparatePositionedClick.class);
    fire(new SeparatePositionedClick(player, stand, EquipmentSlot.HAND));
    fire(new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.HAND));
    tick.addAndGet(10L);

    fire(new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.HAND));
    fire(new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.OFF_HAND));

    assertThat(seen).hasSize(3);
    assertThat(seen.get(1).clickedPosition()).isNull();
  }

  @Test
  void aPositionedClickNobodyDeniedLeavesAnotherPluginsCancelOfThePlainOneAlone() {
    start(SeparatePositionedClick.class);
    fire(new SeparatePositionedClick(player, stand, EquipmentSlot.HAND));
    org.bukkit.event.player.PlayerInteractEntityEvent plain =
        new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.HAND);
    plain.setCancelled(true);

    fire(plain);

    assertThat(plain.isCancelled()).isTrue();
    assertThat(seen).hasSize(1);
  }

  @Test
  void aSharedListKeepsTheSingleEntityTranslation() {
    assertThat(PlayerInteractAtEntityEvent.getHandlerList())
        .isSameAs(org.bukkit.event.player.PlayerInteractEntityEvent.getHandlerList());

    assertThat(EntityClickTranslations.of(PlayerInteractAtEntityEvent.class, tick::get))
        .containsExactly(PlayerTranslations.INTERACT_ENTITY);
  }

  @Test
  void aSharedListPostsEachEntityEventAsBefore() {
    start(PlayerInteractAtEntityEvent.class);
    deny = true;
    PlayerInteractAtEntityEvent positioned = new PlayerInteractAtEntityEvent(player, stand, new Vector(0D, 1D, 0D),
        EquipmentSlot.HAND);

    fire(positioned);
    fire(new org.bukkit.event.player.PlayerInteractEntityEvent(player, stand, EquipmentSlot.HAND));

    assertThat(seen).hasSize(2);
    assertThat(positioned.isCancelled()).isTrue();
  }

  private void start(Class<? extends PlayerInteractAtEntityEvent> positioned) {
    bridge = new BukkitEventBridge(adapt, bus, EntityClickTranslations.of(positioned, tick::get));
    bridge.start();
  }

  private void fire(Event event) {
    for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
      try {
        listener.callEvent(event);
      } catch (Exception failure) {
        throw new IllegalStateException(failure);
      }
    }
  }

  /** The positioned click as Spigot 26.1 and the 1.20.1 to 1.21.11 APIs declare it: with a handler list of its own. */
  static final class SeparatePositionedClick extends PlayerInteractAtEntityEvent {
    private static final HandlerList HANDLERS = new HandlerList();

    SeparatePositionedClick(Player player, Entity clicked, EquipmentSlot hand) {
      super(player, clicked, new Vector(0D, 1D, 0D), hand);
    }

    @Override
    public HandlerList getHandlers() {
      return HANDLERS;
    }

    public static HandlerList getHandlerList() {
      return HANDLERS;
    }
  }
}
