package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPushedByEntityAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("removal")
class SpigotFallbackTranslationsTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private GapRefs refs;

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void unchangedOrPartiallyMovedGridsDoNotConfirmAnInferredCraft() {
    ItemStack stack = mock(ItemStack.class);
    when(stack.getType()).thenReturn(Material.SAND);
    when(stack.getAmount()).thenReturn(2);
    when(stack.isSimilar(stack)).thenReturn(true);
    ItemStack[] before = {stack, stack, stack, stack};

    assertThat(InferredCraft.gridSpent(before, before)).isFalse();
    assertThat(InferredCraft.gridSpent(before, new ItemStack[]{null, stack, stack, stack})).isFalse();
    assertThat(InferredCraft.gridSpent(before, new ItemStack[4])).isTrue();
    assertThat(InferredCraft.gridSpent(new ItemStack[4], new ItemStack[4])).isFalse();
  }

  @Test
  void clearingTheGridOnTheNextClickCannotConfirmTheFirstClick() {
    CraftItemEvent click = mock(CraftItemEvent.class);
    Player player = mock(Player.class);
    CraftingInventory inventory = mock(CraftingInventory.class);
    when(click.getWhoClicked()).thenReturn(player);
    when(click.getInventory()).thenReturn(inventory);
    ItemStack sand = mock(ItemStack.class);
    when(sand.getType()).thenReturn(Material.SAND);
    when(sand.getAmount()).thenReturn(1);
    when(sand.clone()).thenReturn(sand);
    when(sand.isSimilar(sand)).thenReturn(true);
    ItemStack[] grid = {sand};
    when(inventory.getMatrix()).thenReturn(grid);

    InferredCraft missed = InferredCraft.track(click);
    assertThat(InferredCraft.track(click)).isSameAs(missed);
    InferredCraft.finishBefore(player, new Object());
    InferredCraft paid = InferredCraft.track(click);
    grid[0] = null;
    assertThat(missed.getAsBoolean()).isFalse();
    assertThat(paid.getAsBoolean()).isTrue();
  }

  @Test
  void knockbackByEntityPostsPushAndWritesBackFinalKnockback() {
    Zombie victim = mock(Zombie.class);
    Player attacker = mock(Player.class);
    org.bukkit.event.entity.EntityKnockbackByEntityEvent event = new org.bukkit.event.entity.EntityKnockbackByEntityEvent(victim,
        attacker, org.bukkit.event.entity.EntityKnockbackEvent.KnockbackCause.ENTITY_ATTACK, 0.4D, new Vector(1, 0, 0),
        new Vector(1, 0, 0));
    AtomicReference<EntityKnockbackEvent> seen = new AtomicReference<>();
    bus.register(this, EntityKnockbackEvent.class, EventPriority.HIGHEST, core -> {
      seen.set(core);
      core.setKnockback(new Vec3(0, 2, 0));
    });

    assertThat(SpigotFallbackTranslations.KNOCKBACK.target(event)).isEqualTo(EntityPushedByEntityAttackEvent.class);
    SpigotFallbackTranslations.KNOCKBACK.bridge(event, core -> bus.post(core, EventPriority.HIGHEST));

    assertThat(((EntityPushedByEntityAttackEvent) seen.get()).pushedBy()).isSameAs(refs.wrap(attacker, PlayerRef.class));
    assertThat(seen.get().cause()).isEqualTo(EntityKnockbackEvent.Cause.ENTITY_ATTACK);
    assertThat(event.getFinalKnockback()).isEqualTo(new Vector(0, 2, 0));
  }

  @Test
  void jumpStatisticPostsJumpAndOtherStatisticsAreSkipped() {
    Player jumper = mock(Player.class);
    when(jumper.getLocation()).thenReturn(new Location(mock(World.class), 1, 64, 2));
    org.bukkit.event.player.PlayerStatisticIncrementEvent jump =
        new org.bukkit.event.player.PlayerStatisticIncrementEvent(jumper, Statistic.JUMP, 4, 5);
    org.bukkit.event.player.PlayerStatisticIncrementEvent walk =
        new org.bukkit.event.player.PlayerStatisticIncrementEvent(jumper, Statistic.LEAVE_GAME, 4, 5);
    AtomicReference<PlayerJumpEvent> seen = new AtomicReference<>();
    bus.register(this, PlayerJumpEvent.class, EventPriority.NORMAL, seen::set);

    assertThat(SpigotFallbackTranslations.JUMP.target(walk)).isNull();
    assertThat(SpigotFallbackTranslations.JUMP.target(jump)).isEqualTo(PlayerJumpEvent.class);
    SpigotFallbackTranslations.JUMP.bridge(jump, core -> bus.post(core, EventPriority.NORMAL));

    assertThat(seen.get().player()).isSameAs(refs.wrap(jumper, PlayerRef.class));
  }

  @Test
  void spawnPostsNothingWhileTheEntityIsNotYetInTheWorld() {
    Zombie spawned = mock(Zombie.class);
    when(spawned.isValid()).thenReturn(false);
    List<EntityWorldEvent> seen = new ArrayList<>();
    bus.register(this, EntityWorldEvent.class, EventPriority.NORMAL, seen::add);

    SpigotFallbackTranslations.ADD_ON_SPAWN.bridge(new org.bukkit.event.entity.EntitySpawnEvent(spawned),
        core -> bus.post(core, EventPriority.NORMAL));

    assertThat(seen).isEmpty();
  }

  @Test
  void spawnPostsTheAddATickLaterOnlyForAnEntityThatIsThenInTheWorld() {
    List<Runnable> nextTick = new ArrayList<>();
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runGlobal(any(Runnable.class), eq(1L))).thenAnswer(call -> nextTick.add(call.getArgument(0)));
    Translation<org.bukkit.event.entity.EntitySpawnEvent> translation = SpigotFallbackTranslations.addOnSpawn(() -> scheduler);
    Zombie joins = mock(Zombie.class);
    Zombie removedFirst = mock(Zombie.class);
    List<EntityWorldEvent> seen = new ArrayList<>();
    bus.register(this, EntityWorldEvent.class, EventPriority.NORMAL, seen::add);

    translation.bridge(new org.bukkit.event.entity.EntitySpawnEvent(joins), core -> bus.post(core, EventPriority.NORMAL));
    translation.bridge(new org.bukkit.event.entity.EntitySpawnEvent(removedFirst), core -> bus.post(core, EventPriority.NORMAL));
    assertThat(seen).isEmpty();

    when(joins.isValid()).thenReturn(true);
    nextTick.forEach(Runnable::run);

    assertThat(seen).hasSize(1);
    assertThat(seen.getFirst().entity()).isSameAs(refs.wrap(joins, EntityRef.class));
    assertThat(seen.getFirst().phase()).isEqualTo(EntityWorldEvent.Phase.ADD);
  }

  @Test
  void cancelledSpawnPostsNothing() {
    List<Runnable> nextTick = new ArrayList<>();
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runGlobal(any(Runnable.class), eq(1L))).thenAnswer(call -> nextTick.add(call.getArgument(0)));
    Zombie spawned = mock(Zombie.class);
    when(spawned.isValid()).thenReturn(true);
    org.bukkit.event.entity.EntitySpawnEvent event = new org.bukkit.event.entity.EntitySpawnEvent(spawned);
    event.setCancelled(true);
    List<EntityWorldEvent> seen = new ArrayList<>();
    bus.register(this, EntityWorldEvent.class, EventPriority.NORMAL, seen::add);

    SpigotFallbackTranslations.addOnSpawn(() -> scheduler).bridge(event, core -> bus.post(core, EventPriority.NORMAL));
    nextTick.forEach(Runnable::run);

    assertThat(seen).isEmpty();
  }
}
