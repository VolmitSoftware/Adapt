package art.arcane.adapt.platform.event;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockSpreadEvent;
import art.arcane.adapt.platform.event.block.BrewingStartEvent;
import art.arcane.adapt.platform.event.block.GenericGameEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityBreakDoorEvent;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityLoadCrossbowEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityPushedByEntityAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityResurrectEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.entity.ExperienceOrbSpawnEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.FireworkExplodeEvent;
import art.arcane.adapt.platform.event.entity.HangingBreakByEntityEvent;
import art.arcane.adapt.platform.event.entity.HangingPlaceEvent;
import art.arcane.adapt.platform.event.entity.VehicleMoveEvent;
import art.arcane.adapt.platform.event.entity.WardenAngerChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketFillEvent;
import art.arcane.adapt.platform.event.player.PlayerCommandEvent;
import art.arcane.adapt.platform.event.player.PlayerItemMendEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.player.PlayerPickupExperienceEvent;
import art.arcane.adapt.platform.event.player.PlayerPortalEvent;
import art.arcane.adapt.platform.event.player.PlayerRiptideEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.event.world.PortalCreateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewPlatformEventsTest {
  private static <T> T stub(Class<T> type) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
        (Object proxy, Method method, Object[] args) -> switch (method.getName()) {
          case "equals" -> proxy == args[0];
          case "hashCode" -> System.identityHashCode(proxy);
          case "toString" -> type.getSimpleName();
          default -> null;
        }));
  }

  private final WorldRef world = stub(WorldRef.class);
  private final Loc here = new Loc(world, 0, 64, 0);
  private final Loc there = new Loc(world, 10, 64, 0);

  @Test
  void teleportTargetCanMove() {
    EntityRef enderman = stub(EntityRef.class);
    EntityTeleportEvent event = new EntityTeleportEvent(enderman, here, there);

    event.setTo(here);

    assertSame(enderman, event.entity());
    assertEquals(here, event.from());
    assertEquals(here, event.to());
    assertThrows(NullPointerException.class, () -> event.setTo(null));
  }

  @Test
  void combustTicksNeverGoNegative() {
    EntityCombustByEntityEvent event = new EntityCombustByEntityEvent(stub(EntityRef.class), stub(EntityRef.class), 80);

    event.setTicks(-5);

    assertEquals(0, event.ticks());
  }

  @Test
  void spellCastReportsCasterAsEntity() {
    LivingRef evoker = stub(LivingRef.class);
    EntitySpellCastEvent event = new EntitySpellCastEvent(evoker, EntitySpellCastEvent.SUMMON_VEX);

    assertSame(evoker, event.entity());
    assertSame(evoker, event.caster());
    assertEquals(new Id("minecraft", "summon_vex"), event.spell());
  }

  @Test
  void resurrectHandMayBeUnknown() {
    assertNull(new EntityResurrectEvent(stub(LivingRef.class), null).hand());
    assertEquals(Hand.OFF_HAND, new EntityResurrectEvent(stub(LivingRef.class), Hand.OFF_HAND).hand());
  }

  @Test
  void crossbowProjectileStartsUnsetAndCanBeReplaced() {
    ItemRef trident = stub(ItemRef.class);
    EntityLoadCrossbowEvent event = new EntityLoadCrossbowEvent(stub(LivingRef.class), stub(ItemRef.class), Hand.MAIN_HAND);

    assertNull(event.projectile());
    event.setProjectile(trident);

    assertSame(trident, event.projectile());
  }

  @Test
  void wardenAngerIsClamped() {
    MobRef warden = stub(MobRef.class);
    WardenAngerChangeEvent event = new WardenAngerChangeEvent(warden, null, 40, 80);

    event.setNewAnger(200);
    assertEquals(150, event.newAnger());
    event.setNewAnger(-1);

    assertEquals(0, event.newAnger());
    assertEquals(40, event.oldAnger());
    assertSame(warden, event.entity());
    assertNull(event.target());
  }

  @Test
  void shieldCooldownNeverGoesNegative() {
    PlayerRef player = stub(PlayerRef.class);
    ShieldDisableEvent event = new ShieldDisableEvent(player, stub(ItemRef.class), null, 100);

    event.setTicks(-1);

    assertEquals(0, event.ticks());
    assertSame(player, event.player());
  }

  @Test
  void readOnlyPlayerEventsKeepTheirValues() {
    PlayerRiptideEvent riptide = new PlayerRiptideEvent(stub(PlayerRef.class), stub(ItemRef.class), new Vec3(0, 3, 0));
    PlayerCommandEvent command = new PlayerCommandEvent(stub(PlayerRef.class), "spawn");

    assertEquals(new Vec3(0, 3, 0), riptide.velocity());
    assertEquals("spawn", command.command());
  }

  @Test
  void bucketEventsCancel() {
    PlayerBucketFillEvent fill = new PlayerBucketFillEvent(stub(PlayerRef.class), stub(BlockRef.class), new Id("minecraft", "lava"));
    PlayerBucketEntityEvent scoop = new PlayerBucketEntityEvent(stub(PlayerRef.class), stub(EntityRef.class), stub(ItemRef.class));

    fill.setCancelled(true);
    scoop.setCancelled(true);

    assertTrue(fill.isCancelled());
    assertTrue(scoop.isCancelled());
    assertEquals(new Id("minecraft", "lava"), fill.fluid());
  }

  @Test
  void mendRepairNeverGoesNegative() {
    PlayerItemMendEvent event = new PlayerItemMendEvent(stub(PlayerRef.class), stub(ItemRef.class), 6);

    event.setRepair(-2);

    assertEquals(0, event.repair());
  }

  @Test
  void portalTargetMayStartUnknown() {
    PlayerPortalEvent event = new PlayerPortalEvent(stub(PlayerRef.class), here, null);

    assertNull(event.to());
    event.setTo(there);

    assertEquals(there, event.to());
  }

  @Test
  void igniteAndSpreadCarryTheirSources() {
    PlayerRef player = stub(PlayerRef.class);
    BlockRef source = stub(BlockRef.class);
    BlockStateRef fire = stub(BlockStateRef.class);
    BlockIgniteEvent ignite = new BlockIgniteEvent(stub(BlockRef.class), BlockIgniteEvent.Cause.FLINT, player, player);
    BlockSpreadEvent spread = new BlockSpreadEvent(stub(BlockRef.class), source, fire);

    assertSame(player, ignite.player());
    assertEquals(BlockIgniteEvent.Cause.FLINT, ignite.cause());
    assertSame(source, spread.source());
    assertSame(fire, spread.newState());
  }

  @Test
  void portalBlocksAreReadOnly() {
    List<BlockRef> blocks = new ArrayList<>(List.of(stub(BlockRef.class)));
    PortalCreateEvent event = new PortalCreateEvent(world, blocks, null);
    blocks.clear();

    assertEquals(1, event.blocks().size());
    assertThrows(UnsupportedOperationException.class, () -> event.blocks().clear());
    assertSame(world, event.world());
  }

  @Test
  void singleRowEntityEventsKeepTheirValues() {
    EntityRef vehicle = stub(EntityRef.class);
    VehicleMoveEvent move = new VehicleMoveEvent(vehicle, here, there);
    HangingPlaceEvent place = new HangingPlaceEvent(stub(EntityRef.class), null, stub(BlockRef.class));
    HangingBreakByEntityEvent hangingBreak = new HangingBreakByEntityEvent(stub(EntityRef.class), vehicle);
    EntityBreakDoorEvent door = new EntityBreakDoorEvent(stub(LivingRef.class), stub(BlockRef.class));
    FireworkExplodeEvent firework = new FireworkExplodeEvent(stub(EntityRef.class), null);

    assertSame(vehicle, move.entity());
    assertEquals(there, move.to());
    assertNull(place.player());
    assertSame(vehicle, hangingBreak.remover());
    door.setCancelled(true);
    firework.setCancelled(true);
    assertTrue(door.isCancelled());
    assertTrue(firework.isCancelled());
  }

  @Test
  void explosionRadiusNeverGoesNegative() {
    ExplosionPrimeEvent event = new ExplosionPrimeEvent(stub(EntityRef.class), 3F, true);

    event.setRadius(-1F);

    assertEquals(0F, event.radius());
    assertTrue(event.fire());
  }

  @Test
  void brewTimeIsAtLeastOneTick() {
    BrewingStartEvent event = new BrewingStartEvent(stub(BlockRef.class), 400);

    event.setBrewTicks(0);

    assertEquals(1, event.brewTicks());
  }

  @Test
  void experienceEventsNameTheOrb() {
    ExperienceOrbRef orb = stub(ExperienceOrbRef.class);
    EntityRef zombie = stub(EntityRef.class);

    assertSame(orb, new ExperienceOrbSpawnEvent(orb, zombie).entity());
    assertSame(zombie, new ExperienceOrbSpawnEvent(orb, zombie).source());
    assertSame(orb, new PlayerPickupExperienceEvent(stub(PlayerRef.class), orb).orb());
  }

  @Test
  void genericGameEventCarriesRadius() {
    GenericGameEvent event = new GenericGameEvent(new Id("minecraft", "step"), here, null, 16);

    assertEquals(16, event.radius());
    assertEquals(here, event.at());
  }

  @Test
  void knockbackAttackerFallsBackToThePusher() {
    EntityRef zombie = stub(EntityRef.class);
    EntityRef arrow = stub(EntityRef.class);
    EntityRef skeleton = stub(EntityRef.class);
    EntityKnockbackEvent pushed = new EntityPushedByEntityAttackEvent(stub(EntityRef.class), EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        Vec3.ZERO, zombie);
    EntityKnockbackEvent shot = new EntityKnockbackEvent(stub(EntityRef.class), EntityKnockbackEvent.Cause.DAMAGE, Vec3.ZERO);

    assertSame(zombie, pushed.attacker());
    assertSame(zombie, pushed.source());
    assertNull(shot.source());
    shot.setSources(arrow, skeleton);

    assertSame(arrow, shot.source());
    assertSame(skeleton, shot.attacker());
  }

  @Test
  void potionSourceIsSetByTheBridge() {
    LivingRef drinker = stub(LivingRef.class);
    EntityPotionEffectEvent event = new EntityPotionEffectEvent(drinker, new Id("minecraft", "speed"), null,
        EffectInstance.of(new Id("minecraft", "speed"), 200, 0), EntityPotionEffectEvent.Action.ADDED,
        EntityPotionEffectEvent.Cause.POTION_DRINK);

    assertNull(event.source());
    event.setSource(drinker);

    assertSame(drinker, event.source());
  }

  @Test
  void shotProjectileCanBeReplaced() {
    EntityRef arrow = stub(EntityRef.class);
    EntityRef trident = stub(EntityRef.class);
    EntityShootBowEvent event = new EntityShootBowEvent(stub(LivingRef.class), stub(ItemRef.class), null, arrow, Hand.MAIN_HAND, 1F,
        true);

    event.setProjectile(trident);

    assertSame(trident, event.projectile());
  }

  @Test
  void lootingRerollReplacesTheDrops() {
    ItemRef bone = stub(ItemRef.class);
    ItemRef arrows = stub(ItemRef.class);
    EntityDeathEvent event = new EntityDeathEvent(stub(LivingRef.class), stub(PlayerRef.class), null, null, DamageCause.ENTITY_ATTACK,
        List.of(bone), 5);
    int[] rolledWith = {-1};

    event.setLootingLevel(3);
    assertEquals(-1, event.lootingLevel());
    assertEquals(List.of(bone), event.drops());

    event.setLootRoller(level -> {
      rolledWith[0] = level;
      return List.of(bone, arrows);
    });
    event.setLootingLevel(3);

    assertEquals(3, rolledWith[0]);
    assertEquals(3, event.lootingLevel());
    assertEquals(List.of(bone, arrows), event.drops());
  }

  @Test
  void generatedLootIsEditable() {
    ItemRef gold = stub(ItemRef.class);
    PlayerLootGenerateEvent event = new PlayerLootGenerateEvent(stub(PlayerRef.class), here);

    assertNull(event.lootTable());
    assertTrue(event.loot().isEmpty());
    event.setLoot(new Id("minecraft", "chests/desert_pyramid"), List.of(gold));
    event.loot().add(gold);

    assertEquals(new Id("minecraft", "chests/desert_pyramid"), event.lootTable());
    assertEquals(2, event.loot().size());
  }

  @Test
  void removalCausesIncludeDestroyedAndVoid() {
    assertEquals(EntityRemoveEvent.Cause.DESTROYED, EntityRemoveEvent.Cause.valueOf("DESTROYED"));
    assertEquals(EntityRemoveEvent.Cause.OUT_OF_WORLD,
        new EntityRemoveEvent(stub(EntityRef.class), EntityRemoveEvent.Cause.OUT_OF_WORLD).cause());
  }
}
