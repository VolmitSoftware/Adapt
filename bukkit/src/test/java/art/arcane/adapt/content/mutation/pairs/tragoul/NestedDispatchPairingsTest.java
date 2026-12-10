package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.bukkit.event.DamageBridgeKit;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.engine.adaptation.AbilityDamage;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.MemoryData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Handler pairs that match a LOWEST reading to its MONITOR outcome by dispatch id, run through the real Bukkit bridge
 * while a HIGHEST handler spawns more entities than one dispatch used to keep track of, as a death save's fallback
 * effect does.
 */
class NestedDispatchPairingsTest {
  private static final int SPAWNS = 40;

  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private DamageBridgeKit kit;
  private PlayerRef player;

  @BeforeEach
  void setUp() {
    kit = new DamageBridgeKit(bus);
    player = kit.player();
    bus.register(this, EntityWorldEvent.class, EventPriority.NORMAL, event -> {
    });
  }

  @AfterEach
  void tearDown() {
    kit.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void ritesSaveIsSeenAtMonitorAfterTheSaveEffectSpawnsFortyEntities() {
    MemoryData data = new MemoryData();
    lenient().when(player.data()).thenReturn(data);
    lenient().when(player.health()).thenReturn(1D);
    RitesSaves rites = new RitesSaves();
    AtomicReference<RitesSaves.Save> saved = new AtomicReference<>();
    bus.register(this, EntityDamageEvent.class, EventPriority.LOWEST, e -> rites.before(e, player));
    bus.register(this, EntityDamageEvent.class, EventPriority.HIGHEST, e -> {
      e.setCancelled(true);
      data.set(TragoulLastRites.DEATH_SAVE.deadlineKey(), 60_000L);
      kit.spawnEntities(SPAWNS);
    });
    bus.register(this, EntityDamageEvent.class, EventPriority.MONITOR, false, e -> saved.set(rites.saved(e, player)));

    kit.hitPlayer(20D);

    assertThat(saved.get()).isNotNull();
  }

  @Test
  void marrowSpendIsSeenAtMonitorAfterFortySpawnsInsideTheHit() {
    AtomicInteger bones = new AtomicInteger(5);
    ItemRef bone = mock(ItemRef.class);
    lenient().when(bone.type()).thenReturn(MarrowSpends.BONE);
    lenient().when(bone.amount()).thenAnswer(call -> bones.get());
    PlayerInventoryRef inventory = mock(PlayerInventoryRef.class);
    lenient().when(inventory.contents()).thenReturn(List.of(bone));
    lenient().when(player.inventory()).thenReturn(inventory);
    MarrowSpends marrow = new MarrowSpends();
    AtomicReference<Double> absorbed = new AtomicReference<>();
    bus.register(this, EntityDamageEvent.class, EventPriority.LOWEST, e -> marrow.before(player, e));
    bus.register(this, EntityDamageEvent.class, EventPriority.HIGHEST, e -> {
      e.setDamage(6D);
      bones.decrementAndGet();
      kit.spawnEntities(SPAWNS);
    });
    bus.register(this, EntityDamageEvent.class, EventPriority.MONITOR, e -> absorbed.set(marrow.after(player, e)));

    kit.hitPlayer(10D);

    assertThat(absorbed.get()).isCloseTo(4D, within(1.0e-9));
  }

  @Test
  void fixedHitStaysFixedAtMonitorAfterFortySpawnsInsideTheHit() {
    AtomicBoolean fixedAtMonitor = new AtomicBoolean();
    bus.register(this, EntityDamageEvent.class, EventPriority.LOWEST, e -> AbilityDamage.fix(e.dispatchId()));
    bus.register(this, EntityDamageEvent.class, EventPriority.HIGHEST, e -> kit.spawnEntities(SPAWNS));
    bus.register(this, EntityDamageEvent.class, EventPriority.MONITOR,
        e -> fixedAtMonitor.set(AbilityDamage.fixed(e.dispatchId())));

    kit.hitPlayer(10D);

    assertThat(fixedAtMonitor).isTrue();
  }
}
