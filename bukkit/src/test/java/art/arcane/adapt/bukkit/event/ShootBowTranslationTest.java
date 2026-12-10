package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShootBowTranslationTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private GapRefs refs;
  private Player player;
  private PlayerInventory inventory;
  private ItemStack refunded;

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
    player = mock(Player.class);
    inventory = mock(PlayerInventory.class);
    refunded = mock(ItemStack.class);
    when(player.getInventory()).thenReturn(inventory);
    when(inventory.addItem(any(ItemStack[].class))).thenReturn(new HashMap<>());
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void aShotCancelledByAHandlerGivesTheDrawnArrowBack() {
    bus.register(this, EntityShootBowEvent.class, EventPriority.HIGH, (EntityShootBowEvent core) -> core.setCancelled(true));

    org.bukkit.event.entity.EntityShootBowEvent shot = shot(true);
    EntityTranslations.SHOOT_BOW.bridge(shot, core -> bus.post(core, EventPriority.HIGH));

    assertThat(shot.isCancelled()).isTrue();
    verify(refunded).setAmount(1);
    verify(inventory).addItem(refunded);
  }

  @Test
  void aShotThatKeepsItsArrowGetsNothingBack() {
    bus.register(this, EntityShootBowEvent.class, EventPriority.HIGH, (EntityShootBowEvent core) -> core.setCancelled(true));

    EntityTranslations.SHOOT_BOW.bridge(shot(false), core -> bus.post(core, EventPriority.HIGH));

    verify(inventory, never()).addItem(any(ItemStack[].class));
  }

  @Test
  void aCancelledShotTheBowTookNoArrowForGetsNothingBack() {
    bus.register(this, EntityShootBowEvent.class, EventPriority.HIGH, (EntityShootBowEvent core) -> core.setCancelled(true));
    Arrow intangible = mock(Arrow.class);
    when(intangible.getPickupStatus()).thenReturn(AbstractArrow.PickupStatus.CREATIVE_ONLY);

    org.bukkit.event.entity.EntityShootBowEvent shot = shot(true, intangible);
    EntityTranslations.SHOOT_BOW.bridge(shot, core -> bus.post(core, EventPriority.HIGH));

    assertThat(shot.isCancelled()).isTrue();
    verify(inventory, never()).addItem(any(ItemStack[].class));
  }

  @Test
  void anUncancelledShotGetsNothingBack() {
    EntityTranslations.SHOOT_BOW.bridge(shot(true), core -> bus.post(core, EventPriority.HIGH));

    verify(inventory, never()).addItem(any(ItemStack[].class));
  }

  private org.bukkit.event.entity.EntityShootBowEvent shot(boolean consume) {
    Arrow drawn = mock(Arrow.class);
    when(drawn.getPickupStatus()).thenReturn(AbstractArrow.PickupStatus.ALLOWED);
    return shot(consume, drawn);
  }

  private org.bukkit.event.entity.EntityShootBowEvent shot(boolean consume, Arrow projectile) {
    ItemStack bow = mock(ItemStack.class);
    when(bow.getType()).thenReturn(Material.BOW);
    ItemStack arrow = mock(ItemStack.class);
    when(arrow.getType()).thenReturn(Material.ARROW);
    when(arrow.getAmount()).thenReturn(1);
    when(arrow.clone()).thenReturn(refunded);
    return new org.bukkit.event.entity.EntityShootBowEvent(player, bow, arrow, projectile, EquipmentSlot.HAND, 1F,
        consume);
  }
}
