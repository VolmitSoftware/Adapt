package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.bukkit.platform.entity.BukkitAnimalOps;
import art.arcane.adapt.bukkit.platform.entity.BukkitLivingRef;
import art.arcane.adapt.bukkit.platform.entity.BukkitMobRef;
import art.arcane.adapt.bukkit.platform.entity.BukkitPlayerRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import com.destroystokyo.paper.entity.villager.Reputation;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Panda;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitNewPortsTest {
  private static EntityRef ref(Object handle) {
    EntityRef ref = mock(EntityRef.class);
    when(ref.unwrap()).thenReturn(handle);
    return ref;
  }

  private static ItemRef item(ItemStack stack) {
    ItemRef ref = mock(ItemRef.class);
    when(ref.unwrap()).thenReturn(stack);
    when(ref.isEmpty()).thenReturn(false);
    return ref;
  }

  @Test
  void cloudReadsAndWritesGoThroughTheAreaEffectCloud() {
    AreaEffectCloud cloud = mock(AreaEffectCloud.class);
    when(cloud.getRadius()).thenReturn(2.5F);
    when(cloud.getDuration()).thenReturn(120);
    when(cloud.getCustomEffects()).thenReturn(List.<PotionEffect>of());
    BukkitCloudPort clouds = new BukkitCloudPort();
    EntityRef handle = ref(cloud);

    clouds.setRadius(handle, -4.0D);
    clouds.setRadiusPerTick(handle, -0.01D);
    clouds.setDurationTicks(handle, -5);

    assertThat(clouds.radius(handle)).isEqualTo(2.5D);
    assertThat(clouds.durationTicks(handle)).isEqualTo(120);
    assertThat(clouds.contents(handle).customEffects()).isEmpty();
    verify(cloud).setRadius(0.0F);
    verify(cloud).setRadiusPerTick(-0.01F);
    verify(cloud).setDuration(0);
  }

  @Test
  void cloudReadsAreNeutralForOtherEntities() {
    BukkitCloudPort clouds = new BukkitCloudPort();
    EntityRef pig = ref(mock(Pig.class));

    assertThat(clouds.radius(pig)).isZero();
    assertThat(clouds.durationTicks(pig)).isZero();
    assertThat(clouds.contents(pig)).isSameAs(PotionContents.EMPTY);
    assertThat(clouds.spawnCloud(null, PotionContents.EMPTY, 3.0D, 100, null)).isNull();
  }

  @Test
  void useRemainingNeedsAnActiveItem() {
    Player player = mock(Player.class);
    PlayerRef ref = mock(PlayerRef.class);
    when(ref.unwrap()).thenReturn(player);
    when(ref.isOnline()).thenReturn(true);
    BukkitUseTimePort uses = new BukkitUseTimePort();

    assertThat(uses.setUseRemaining(ref, 10)).isFalse();
    when(player.hasActiveItem()).thenReturn(true);
    assertThat(uses.setUseRemaining(ref, 0)).isTrue();
    verify(player).setActiveItemRemainingTime(1);
    assertThat(uses.available()).isFalse();
  }

  @Test
  void villagersRestockAndTradersResetTheirRecipes() {
    BukkitMerchantPort merchants = new BukkitMerchantPort();
    Villager villager = mock(Villager.class);
    WanderingTrader trader = mock(WanderingTrader.class);
    MerchantRecipe recipe = mock(MerchantRecipe.class);
    when(trader.getRecipes()).thenReturn(List.of(recipe));

    assertThat(merchants.restock(ref(villager))).isTrue();
    assertThat(merchants.restock(ref(trader))).isTrue();
    assertThat(merchants.restock(ref(mock(Pig.class)))).isFalse();
    verify(villager).restock();
    verify(recipe).setUses(0);
    verify(trader).setRecipes(anyList());
  }

  @Test
  void openingAVillagersTradesRunsThePriceHooks() {
    BukkitMerchantPort merchants = new BukkitMerchantPort();
    ItemStack price = mock(ItemStack.class);
    when(price.getAmount()).thenReturn(22);
    MerchantRecipe recipe = mock(MerchantRecipe.class);
    when(recipe.getIngredients()).thenReturn(List.of(price));
    when(recipe.getSpecialPrice()).thenReturn(-1);
    when(recipe.getResult()).thenReturn(mock(ItemStack.class));
    Villager villager = mock(Villager.class);
    when(villager.getUniqueId()).thenReturn(UUID.randomUUID());
    when(villager.getRecipes()).thenReturn(List.of(recipe));
    MerchantInventory window = mock(MerchantInventory.class);
    when(window.getMerchant()).thenReturn(villager);
    Player player = mock(Player.class);
    when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    InventoryView view = mock(InventoryView.class);
    when(view.getPlayer()).thenReturn(player);
    when(view.getTopInventory()).thenReturn(window);

    Subscription hook = merchants.onPrices((PlayerRef trader, EntityRef merchant, ItemRef result, int cost, int special) ->
        special - (cost / 2));
    merchants.on(new InventoryOpenEvent(view));
    hook.cancel();
    merchants.on(new InventoryOpenEvent(view));

    assertThat(merchants.available()).isTrue();
    verify(recipe).setSpecialPrice(-12);
  }

  @Test
  void forgettingGossipReplacesTheReputation() {
    BukkitMerchantPort merchants = new BukkitMerchantPort();
    Villager villager = mock(Villager.class);
    UUID player = UUID.randomUUID();

    assertThat(merchants.forgetGossip(ref(villager), player)).isTrue();
    assertThat(merchants.forgetGossip(ref(villager), null)).isFalse();
    verify(villager).setReputation(eq(player), any(Reputation.class));
  }

  @Test
  void crossbowChargesReadAndWriteThroughTheMeta() {
    ItemStack crossbow = mock(ItemStack.class);
    CrossbowMeta meta = mock(CrossbowMeta.class);
    ItemStack arrow = mock(ItemStack.class);
    when(arrow.clone()).thenReturn(arrow);
    when(crossbow.getItemMeta()).thenReturn(meta);
    when(meta.getChargedProjectiles()).thenReturn(List.of(arrow));
    BukkitItemComponentPort components = new BukkitItemComponentPort();

    assertThat(components.chargedProjectiles(item(crossbow))).hasSize(1);
    assertThat(components.setChargedProjectiles(item(crossbow), List.of(item(arrow)))).isTrue();
    verify(meta).setChargedProjectiles(List.of(arrow));
    verify(crossbow).setItemMeta(meta);
  }

  @Test
  void chargesAreRefusedForItemsWithoutCrossbowMeta() {
    ItemStack stick = mock(ItemStack.class);
    when(stick.getItemMeta()).thenReturn(mock(ItemMeta.class));
    BukkitItemComponentPort components = new BukkitItemComponentPort();

    assertThat(components.chargedProjectiles(item(stick))).isEmpty();
    assertThat(components.setChargedProjectiles(item(stick), List.of())).isFalse();
  }

  @Test
  void harvestHooksDecideOnlyWhileSubscribed() {
    BukkitDestroySpeedPort port = new BukkitDestroySpeedPort();
    assertThat(port.available()).isFalse();
    assertThat(port.onHarvestCheck(null)).isNotNull();
    Player player = mock(Player.class);
    org.bukkit.block.Block block = mock(org.bukkit.block.Block.class);
    assertThat(BukkitDestroySpeedPort.allows(player, block)).isFalse();
  }

  @Test
  void snapshotsSkipPlayers() {
    EntitySnapshotPort snapshots = new BukkitEntitySnapshotPort();
    LivingRef player = mock(LivingRef.class);
    when(player.unwrap()).thenReturn(mock(Player.class));

    assertThat(snapshots.capture(player, true)).isNull();
    assertThat(snapshots.spawn(new byte[0], null, false)).isNull();
  }

  @Test
  void attackStrengthReadsTheCooldownButCannotBeSet() {
    Player player = mock(Player.class);
    when(player.getAttackCooldown()).thenReturn(0.4F);
    BukkitPlayerRef ref = new BukkitPlayerRef(player);

    assertThat(ref.attackStrength()).isEqualTo(0.4F);
    assertThat(ref.setAttackStrength(1.0F)).isFalse();
  }

  @Test
  void creeperFuseControlsOnlyApplyToCreepers() {
    Creeper creeper = mock(Creeper.class);
    when(creeper.getType()).thenReturn(EntityType.CREEPER);
    when(creeper.getUniqueId()).thenReturn(UUID.randomUUID());
    when(creeper.getFuseTicks()).thenReturn(20);
    BukkitMobRef mob = new BukkitMobRef(creeper);

    assertThat(mob.fuse()).isEqualTo(20);
    assertThat(mob.resetFuse()).isTrue();
    assertThat(mob.setMaxFuse(0)).isTrue();
    assertThat(mob.delayAttack(25)).isTrue();
    assertThat(mob.delaySpecial(10)).isFalse();
    verify(creeper).setMaxFuseTicks(1);
    verify(creeper, org.mockito.Mockito.times(2)).setFuseTicks(0);
  }

  @Test
  void collidableReachesTheLivingEntity() {
    LivingEntity living = mock(LivingEntity.class);
    when(living.getType()).thenReturn(EntityType.ZOMBIE);
    when(living.getUniqueId()).thenReturn(UUID.randomUUID());
    new BukkitLivingRef(living).setCollidable(false);

    verify(living).setCollidable(false);
  }

  @Test
  void animalStateSettersMatchTheirEntities() {
    BukkitAnimalOps animals = new BukkitAnimalOps();
    Panda panda = mock(Panda.class);
    Bee bee = mock(Bee.class);
    Hoglin hoglin = mock(Hoglin.class);

    animals.setPandaGenes(ref(panda), Id.minecraft("lazy"), Id.minecraft("nonsense"));
    animals.setHasStung(ref(bee), true);
    animals.setImmuneToZombification(ref(hoglin), true);
    animals.setHasStung(ref(panda), true);

    verify(panda).setMainGene(Panda.Gene.LAZY);
    verify(panda, never()).setHiddenGene(any());
    verify(bee).setHasStung(true);
    verify(hoglin).setImmuneToZombification(true);
  }
}
