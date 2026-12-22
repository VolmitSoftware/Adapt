package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockSpreadEvent;
import art.arcane.adapt.platform.event.block.BrewingStartEvent;
import art.arcane.adapt.platform.event.block.GenericGameEvent;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityLoadCrossbowEvent;
import art.arcane.adapt.platform.event.entity.EntityResurrectEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.entity.ExperienceOrbSpawnEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.FireworkExplodeEvent;
import art.arcane.adapt.platform.event.entity.HangingBreakByEntityEvent;
import art.arcane.adapt.platform.event.entity.HangingPlaceEvent;
import art.arcane.adapt.platform.event.entity.WardenAngerChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketFillEvent;
import art.arcane.adapt.platform.event.player.PlayerCommandEvent;
import art.arcane.adapt.platform.event.player.PlayerItemMendEvent;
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
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Evoker;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Firework;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Spellcaster;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Zombie;
import org.bukkit.event.block.BlockIgniteEvent.IgniteCause;
import org.bukkit.event.world.PortalCreateEvent.CreateReason;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GapTranslationsNewEventsTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private final Map<Object, Object> wrapped = new IdentityHashMap<>();
  private final Map<Object, Object> unwrapped = new IdentityHashMap<>();
  private MockedStatic<BukkitRefs> refs;
  private World world;

  @BeforeEach
  void setUp() {
    world = mock(World.class);
    refs = Mockito.mockStatic(BukkitRefs.class);
    refs.when(() -> BukkitRefs.player(any(Player.class))).thenAnswer(call -> wrap(call.getArgument(0)));
    refs.when(() -> BukkitRefs.entity(any(Entity.class))).thenAnswer(call -> wrap(call.getArgument(0)));
    refs.when(() -> BukkitRefs.living(any(LivingEntity.class))).thenAnswer(call -> wrap(call.getArgument(0)));
    refs.when(() -> BukkitRefs.block(any(Block.class))).thenAnswer(call -> wrapAs(call.getArgument(0), BlockRef.class));
    refs.when(() -> BukkitRefs.blockState(any(BlockData.class))).thenAnswer(call -> wrapAs(call.getArgument(0), BlockStateRef.class));
    refs.when(() -> BukkitRefs.item(any(ItemStack.class))).thenAnswer(call -> wrapAs(call.getArgument(0), ItemRef.class));
    refs.when(() -> BukkitRefs.world(any(World.class))).thenAnswer(call -> wrapAs(call.getArgument(0), WorldRef.class));
    refs.when(() -> BukkitRefs.id(any(NamespacedKey.class))).thenAnswer(call -> Id.parse(call.getArgument(0).toString()));
    refs.when(() -> BukkitRefs.id(any(Material.class))).thenAnswer(call -> Id.parse(((Material) call.getArgument(0)).getKey().toString()));
    refs.when(() -> BukkitRefs.loc(any(Location.class))).thenAnswer(call -> {
      Location location = call.getArgument(0);
      return new Loc(wrapAs(location.getWorld(), WorldRef.class), location.getX(), location.getY(), location.getZ(),
          location.getYaw(), location.getPitch());
    });
    refs.when(() -> BukkitRefs.location(any(Loc.class))).thenAnswer(call -> {
      Loc loc = call.getArgument(0);
      return new Location((World) unwrapped.get(loc.world()), loc.x(), loc.y(), loc.z(), loc.yaw(), loc.pitch());
    });
    refs.when(() -> BukkitRefs.entity(any(EntityRef.class))).thenAnswer(call -> unwrapped.get(call.getArgument(0)));
    refs.when(() -> BukkitRefs.item(any(ItemRef.class))).thenAnswer(call -> unwrapped.get(call.getArgument(0)));
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  private Object wrap(Object handle) {
    if (handle instanceof Player) {
      return wrapAs(handle, PlayerRef.class);
    }
    if (handle instanceof ExperienceOrb) {
      return wrapAs(handle, ExperienceOrbRef.class);
    }
    if (handle instanceof Mob) {
      return wrapAs(handle, MobRef.class);
    }
    if (handle instanceof LivingEntity) {
      return wrapAs(handle, LivingRef.class);
    }
    return wrapAs(handle, EntityRef.class);
  }

  @SuppressWarnings("unchecked")
  private <T> T wrapAs(Object handle, Class<T> type) {
    if (handle == null) {
      return null;
    }
    Object existing = wrapped.get(handle);
    if (existing != null) {
      return (T) existing;
    }
    T ref = mock(type);
    wrapped.put(handle, ref);
    unwrapped.put(ref, handle);
    return ref;
  }

  private <E extends AdaptEvent> AtomicReference<E> capture(Class<E> type) {
    AtomicReference<E> seen = new AtomicReference<>();
    bus.register(this, type, EventPriority.NORMAL, seen::set);
    return seen;
  }

  private Translation.Poster poster() {
    return core -> bus.post(core, EventPriority.NORMAL);
  }

  private Location at(double x) {
    return new Location(world, x, 64, 0);
  }

  @Test
  void entityTeleportPostsAndWritesBackTarget() {
    Enderman enderman = mock(Enderman.class);
    org.bukkit.event.entity.EntityTeleportEvent event = new org.bukkit.event.entity.EntityTeleportEvent(enderman, at(1), at(5));
    bus.register(this, EntityTeleportEvent.class, EventPriority.NORMAL,
        core -> core.setTo(new Loc(core.to().world(), 9, 64, 0, 0F, 0F)));

    assertThat(EntityGapTranslations.TELEPORT.target(event)).isEqualTo(EntityTeleportEvent.class);
    EntityGapTranslations.TELEPORT.bridge(event, poster());

    assertThat(event.getTo().getX()).isEqualTo(9D);
  }

  @Test
  void entityTeleportCancelIsWrittenBackAndPlayersAreSkipped() {
    org.bukkit.event.entity.EntityTeleportEvent event = new org.bukkit.event.entity.EntityTeleportEvent(mock(Enderman.class), at(1), at(5));
    bus.register(this, EntityTeleportEvent.class, EventPriority.NORMAL, core -> core.setCancelled(true));

    EntityGapTranslations.TELEPORT.bridge(event, poster());

    assertThat(event.isCancelled()).isTrue();
    assertThat(EntityGapTranslations.TELEPORT.target(
        new org.bukkit.event.entity.EntityTeleportEvent(mock(Player.class), at(1), at(2)))).isNull();
  }

  @Test
  void combustByEntityCarriesTicksAndWritesThemBack() {
    Zombie target = mock(Zombie.class);
    Arrow arrow = mock(Arrow.class);
    org.bukkit.event.entity.EntityCombustByEntityEvent event = new org.bukkit.event.entity.EntityCombustByEntityEvent(arrow, target, 5F);
    AtomicReference<EntityCombustByEntityEvent> seen = capture(EntityCombustByEntityEvent.class);
    bus.register(this, EntityCombustByEntityEvent.class, EventPriority.HIGH, core -> core.setTicks(40));

    EntityGapTranslations.COMBUST_BY_ENTITY.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().ticks()).isEqualTo(40);
    assertThat(seen.get().combuster()).isSameAs(wrapped.get(arrow));
    assertThat(seen.get().entity()).isSameAs(wrapped.get(target));
    assertThat(event.getDuration()).isEqualTo(2F);
    assertThat(EntityGapTranslations.COMBUST_BY_ENTITY.target(new org.bukkit.event.entity.EntityCombustEvent(target, 3F))).isNull();
  }

  @Test
  void spellCastUsesMinecraftSpellIds() {
    Evoker evoker = mock(Evoker.class);
    org.bukkit.event.entity.EntitySpellCastEvent event = new org.bukkit.event.entity.EntitySpellCastEvent(evoker, Spellcaster.Spell.FANGS);
    AtomicReference<EntitySpellCastEvent> seen = capture(EntitySpellCastEvent.class);
    bus.register(this, EntitySpellCastEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    EntityGapTranslations.SPELL_CAST.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().spell()).isEqualTo(EntitySpellCastEvent.FANGS);
    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void resurrectNamesTheTotemHand() {
    Zombie zombie = mock(Zombie.class);
    AtomicReference<EntityResurrectEvent> seen = capture(EntityResurrectEvent.class);

    EntityGapTranslations.RESURRECT.bridge(new org.bukkit.event.entity.EntityResurrectEvent(zombie, EquipmentSlot.OFF_HAND), poster());

    assertThat(seen.get().hand()).isEqualTo(Hand.OFF_HAND);
  }

  @Test
  void explosionPrimeRadiusIsWrittenBack() {
    org.bukkit.event.entity.ExplosionPrimeEvent event = new org.bukkit.event.entity.ExplosionPrimeEvent(mock(Entity.class), 3F, false);
    bus.register(this, ExplosionPrimeEvent.class, EventPriority.NORMAL, core -> core.setRadius(1.5F));

    EntityGapTranslations.EXPLOSION_PRIME.bridge(event, poster());

    assertThat(event.getRadius()).isEqualTo(1.5F);
  }

  @Test
  void fireworkBurstCarriesItsShooter() {
    Firework firework = mock(Firework.class);
    Player shooter = mock(Player.class);
    when(firework.getShooter()).thenReturn(shooter);
    AtomicReference<FireworkExplodeEvent> seen = capture(FireworkExplodeEvent.class);

    EntityGapTranslations.FIREWORK_EXPLODE.bridge(new org.bukkit.event.entity.FireworkExplodeEvent(firework), poster());

    assertThat(seen.get().shooter()).isSameAs(wrapped.get(shooter));
  }

  @Test
  void hangingPlaceAndBreakByEntityPost() {
    ItemFrame frame = mock(ItemFrame.class);
    Player placer = mock(Player.class);
    AtomicReference<HangingPlaceEvent> placed = capture(HangingPlaceEvent.class);
    AtomicReference<HangingBreakByEntityEvent> broken = capture(HangingBreakByEntityEvent.class);
    org.bukkit.event.hanging.HangingBreakByEntityEvent breaking = mock(org.bukkit.event.hanging.HangingBreakByEntityEvent.class);
    when(breaking.getEntity()).thenReturn(frame);
    when(breaking.getRemover()).thenReturn(placer);

    EntityGapTranslations.HANGING_PLACE.bridge(new org.bukkit.event.hanging.HangingPlaceEvent(frame, placer, mock(Block.class),
        BlockFace.NORTH, EquipmentSlot.HAND), poster());
    EntityGapTranslations.HANGING_BREAK_BY_ENTITY.bridge(breaking, poster());

    assertThat(placed.get().player()).isSameAs(wrapped.get(placer));
    assertThat(broken.get().remover()).isSameAs(wrapped.get(placer));
  }

  @Test
  void experienceOrbSpawnsPostThroughTheSpawnTranslation() {
    ExperienceOrb orb = mock(ExperienceOrb.class);
    org.bukkit.event.entity.EntitySpawnEvent event = new org.bukkit.event.entity.EntitySpawnEvent(orb);
    AtomicReference<ExperienceOrbSpawnEvent> seen = capture(ExperienceOrbSpawnEvent.class);

    assertThat(EntityGapTranslations.SPAWN.target(event)).isEqualTo(ExperienceOrbSpawnEvent.class);
    EntityGapTranslations.SPAWN.bridge(event, poster());

    assertThat(seen.get().orb()).isSameAs(wrapped.get(orb));
  }

  @Test
  void riptideAndCommandsPostReadOnly() {
    Player player = mock(Player.class);
    AtomicReference<PlayerRiptideEvent> riptide = capture(PlayerRiptideEvent.class);
    AtomicReference<PlayerCommandEvent> command = capture(PlayerCommandEvent.class);

    PlayerGapTranslations.RIPTIDE.bridge(new org.bukkit.event.player.PlayerRiptideEvent(player, mock(ItemStack.class),
        new Vector(0, 2, 0)), poster());
    org.bukkit.event.player.PlayerCommandPreprocessEvent typed = mock(org.bukkit.event.player.PlayerCommandPreprocessEvent.class);
    when(typed.getPlayer()).thenReturn(player);
    when(typed.getMessage()).thenReturn("/home bed");
    PlayerGapTranslations.COMMAND.bridge(typed, poster());

    assertThat(riptide.get().velocity()).isEqualTo(new Vec3(0, 2, 0));
    assertThat(command.get().command()).isEqualTo("home bed");
  }

  @Test
  void bucketFillNamesTheFluidAndCancels() {
    Player player = mock(Player.class);
    Block source = mock(Block.class);
    when(source.getType()).thenReturn(Material.LAVA);
    ItemStack filled = mock(ItemStack.class);
    when(filled.getType()).thenReturn(Material.LAVA_BUCKET);
    org.bukkit.event.player.PlayerBucketFillEvent event = new org.bukkit.event.player.PlayerBucketFillEvent(player, source, source,
        BlockFace.UP, Material.BUCKET, filled, EquipmentSlot.HAND);
    AtomicReference<PlayerBucketFillEvent> seen = capture(PlayerBucketFillEvent.class);
    bus.register(this, PlayerBucketFillEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    PlayerGapTranslations.BUCKET_FILL.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().fluid()).isEqualTo(new Id("minecraft", "lava"));
    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void mendRepairIsWrittenBack() {
    org.bukkit.event.player.PlayerItemMendEvent event = new org.bukkit.event.player.PlayerItemMendEvent(mock(Player.class),
        mock(ItemStack.class), EquipmentSlot.HAND, mock(ExperienceOrb.class), 6);
    bus.register(this, PlayerItemMendEvent.class, EventPriority.NORMAL, core -> core.setRepair(0));

    PlayerGapTranslations.ITEM_MEND.bridge(event, poster());

    assertThat(event.getRepairAmount()).isZero();
  }

  @Test
  void portalTargetIsWrittenBack() {
    org.bukkit.event.player.PlayerPortalEvent event = new org.bukkit.event.player.PlayerPortalEvent(mock(Player.class), at(1), at(8));
    bus.register(this, PlayerPortalEvent.class, EventPriority.NORMAL,
        core -> core.setTo(new Loc(core.from().world(), 30, 70, 0, 0F, 0F)));

    PlayerGapTranslations.PORTAL.bridge(event, poster());

    assertThat(event.getTo().getX()).isEqualTo(30D);
  }

  @Test
  void bucketEntityCancels() {
    org.bukkit.event.player.PlayerBucketEntityEvent event = new org.bukkit.event.player.PlayerBucketEntityEvent(mock(Player.class),
        mock(Entity.class), mock(ItemStack.class), mock(ItemStack.class), EquipmentSlot.HAND);
    bus.register(this, PlayerBucketEntityEvent.class, EventPriority.NORMAL, core -> core.setCancelled(true));

    PlayerGapTranslations.BUCKET_ENTITY.bridge(event, poster());

    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void igniteMapsCauseAndPlayer() {
    Player player = mock(Player.class);
    org.bukkit.event.block.BlockIgniteEvent event = new org.bukkit.event.block.BlockIgniteEvent(mock(Block.class),
        IgniteCause.FLINT_AND_STEEL, player);
    AtomicReference<BlockIgniteEvent> seen = capture(BlockIgniteEvent.class);

    BlockGapTranslations.IGNITE.bridge(event, poster());

    assertThat(seen.get().cause()).isEqualTo(BlockIgniteEvent.Cause.FLINT);
    assertThat(seen.get().player()).isSameAs(wrapped.get(player));
    assertThat(BlockGapTranslations.igniteCause(IgniteCause.ENDER_CRYSTAL)).isEqualTo(BlockIgniteEvent.Cause.OTHER);
  }

  @Test
  void spreadCancelsAndCarriesTheSource() {
    Block source = mock(Block.class);
    BlockState state = mock(BlockState.class);
    when(state.getBlockData()).thenReturn(mock(BlockData.class));
    org.bukkit.event.block.BlockSpreadEvent event = new org.bukkit.event.block.BlockSpreadEvent(mock(Block.class), source, state);
    AtomicReference<BlockSpreadEvent> seen = capture(BlockSpreadEvent.class);
    bus.register(this, BlockSpreadEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    BlockGapTranslations.SPREAD.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().source()).isSameAs(wrapped.get(source));
    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  @SuppressWarnings("removal")
  void brewingStartTimeIsWrittenBack() {
    org.bukkit.event.block.BrewingStartEvent event = new org.bukkit.event.block.BrewingStartEvent(mock(Block.class),
        mock(ItemStack.class), 400);
    bus.register(this, BrewingStartEvent.class, EventPriority.NORMAL, core -> core.setBrewTicks(200));

    assertThat(BlockGapTranslations.BREWING_START.target(event)).isEqualTo(BrewingStartEvent.class);
    BlockGapTranslations.BREWING_START.bridge(event, poster());

    assertThat(event.getTotalBrewTime()).isEqualTo(200);
  }

  @Test
  void portalCreateListsItsBlocks() {
    BlockState frame = mock(BlockState.class);
    Block frameBlock = mock(Block.class);
    when(frame.getBlock()).thenReturn(frameBlock);
    org.bukkit.event.world.PortalCreateEvent event = new org.bukkit.event.world.PortalCreateEvent(List.of(frame), world,
        mock(Player.class), CreateReason.FIRE);
    AtomicReference<PortalCreateEvent> seen = capture(PortalCreateEvent.class);
    bus.register(this, PortalCreateEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    BlockGapTranslations.PORTAL_CREATE.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().blocks()).containsExactly((BlockRef) wrapped.get(frameBlock));
    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void genericGameEventCarriesItsId() {
    org.bukkit.event.world.GenericGameEvent event = mock(org.bukkit.event.world.GenericGameEvent.class);
    when(event.getLocation()).thenReturn(at(3));
    when(event.getRadius()).thenReturn(16);
    AtomicReference<GenericGameEvent> seen = capture(GenericGameEvent.class);
    bus.register(this, GenericGameEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    try (MockedStatic<GapEventMaps> maps = Mockito.mockStatic(GapEventMaps.class, Mockito.CALLS_REAL_METHODS)) {
      maps.when(() -> GapEventMaps.key(any())).thenReturn(new Id("minecraft", "step"));
      BlockGapTranslations.GENERIC_GAME.bridge(event, core -> {
        bus.post(core, EventPriority.NORMAL);
        bus.post(core, EventPriority.HIGH);
      });
    }

    assertThat(seen.get().gameEvent()).isEqualTo(new Id("minecraft", "step"));
    assertThat(seen.get().radius()).isEqualTo(16);
    verify(event).setCancelled(true);
  }

  @Test
  void paperShieldDisableWritesTicksBack() {
    Player player = mock(Player.class);
    ItemStack shield = mock(ItemStack.class);
    when(player.getActiveItem()).thenReturn(shield);
    Zombie attacker = mock(Zombie.class);
    io.papermc.paper.event.player.PlayerShieldDisableEvent event = new io.papermc.paper.event.player.PlayerShieldDisableEvent(player,
        attacker, 100);
    AtomicReference<ShieldDisableEvent> seen = capture(ShieldDisableEvent.class);
    bus.register(this, ShieldDisableEvent.class, EventPriority.HIGH, core -> core.setTicks(20));

    PaperTranslations.SHIELD_DISABLE.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().shield()).isSameAs(wrapped.get(shield));
    assertThat(seen.get().attacker()).isSameAs(wrapped.get(attacker));
    assertThat(event.getCooldown()).isEqualTo(20);
  }

  @Test
  void spigotShieldFallbackClearsTheCooldownNextTickWhenCancelled() {
    Player victim = mock(Player.class);
    when(victim.isBlocking()).thenReturn(true);
    PlayerInventory inventory = mock(PlayerInventory.class);
    ItemStack shield = mock(ItemStack.class);
    when(shield.getType()).thenReturn(Material.SHIELD);
    when(inventory.getItemInOffHand()).thenReturn(shield);
    when(victim.getInventory()).thenReturn(inventory);
    Zombie attacker = mock(Zombie.class);
    EntityEquipment equipment = mock(EntityEquipment.class);
    ItemStack axe = mock(ItemStack.class);
    when(axe.getType()).thenReturn(Material.IRON_AXE);
    when(equipment.getItemInMainHand()).thenReturn(axe);
    when(attacker.getEquipment()).thenReturn(equipment);
    org.bukkit.event.entity.EntityDamageByEntityEvent event = mock(org.bukkit.event.entity.EntityDamageByEntityEvent.class);
    when(event.getEntity()).thenReturn(victim);
    when(event.getDamager()).thenReturn(attacker);
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    List<Runnable> tasks = new ArrayList<>();
    when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong())).thenAnswer(call -> {
      tasks.add(call.getArgument(1));
      return true;
    });
    Translation<org.bukkit.event.entity.EntityDamageByEntityEvent> translation = SpigotFallbackTranslations.shieldDisable(() -> scheduler);
    bus.register(this, ShieldDisableEvent.class, EventPriority.NORMAL, core -> core.setCancelled(true));

    translation.bridge(event, poster());
    tasks.forEach(Runnable::run);

    verify(victim).setCooldown(Material.SHIELD, 0);
  }

  @Test
  void pickupExperienceCancels() {
    com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent event =
        new com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent(mock(Player.class), mock(ExperienceOrb.class));
    bus.register(this, PlayerPickupExperienceEvent.class, EventPriority.NORMAL, core -> core.setCancelled(true));

    PaperTranslations.PICKUP_EXPERIENCE.bridge(event, poster());

    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void crossbowLoadCancelIsWrittenBack() {
    Skeleton skeleton = mock(Skeleton.class);
    io.papermc.paper.event.entity.EntityLoadCrossbowEvent event = new io.papermc.paper.event.entity.EntityLoadCrossbowEvent(skeleton,
        mock(ItemStack.class), EquipmentSlot.OFF_HAND);
    AtomicReference<EntityLoadCrossbowEvent> seen = capture(EntityLoadCrossbowEvent.class);
    bus.register(this, EntityLoadCrossbowEvent.class, EventPriority.HIGH, core -> core.setCancelled(true));

    PaperTranslations.LOAD_CROSSBOW.bridge(event, core -> {
      bus.post(core, EventPriority.NORMAL);
      bus.post(core, EventPriority.HIGH);
    });

    assertThat(seen.get().hand()).isEqualTo(Hand.OFF_HAND);
    assertThat(seen.get().projectile()).isNull();
    assertThat(event.isCancelled()).isTrue();
  }

  @Test
  void wardenAngerIsClampedAndWrittenBack() {
    Warden warden = mock(Warden.class);
    io.papermc.paper.event.entity.WardenAngerChangeEvent event = new io.papermc.paper.event.entity.WardenAngerChangeEvent(warden,
        mock(Player.class), 10, 50);
    bus.register(this, WardenAngerChangeEvent.class, EventPriority.NORMAL, core -> core.setNewAnger(500));

    PaperTranslations.WARDEN_ANGER.bridge(event, poster());

    assertThat(event.getNewAnger()).isEqualTo(150);
  }

  @Test
  void shotProjectileCanBeReplaced() {
    Skeleton skeleton = mock(Skeleton.class);
    Arrow original = mock(Arrow.class);
    when(original.getVelocity()).thenReturn(new Vector(1, 0, 0));
    Arrow replacement = mock(Arrow.class);
    EntityRef replacementRef = (EntityRef) wrap(replacement);
    ItemStack bow = mock(ItemStack.class);
    org.bukkit.event.entity.EntityShootBowEvent event = mock(org.bukkit.event.entity.EntityShootBowEvent.class);
    when(event.getEntity()).thenReturn(skeleton);
    when(event.getBow()).thenReturn(bow);
    when(event.getProjectile()).thenReturn(original);
    when(event.getHand()).thenReturn(EquipmentSlot.HAND);
    bus.register(this, EntityShootBowEvent.class, EventPriority.NORMAL, core -> core.setProjectile(replacementRef));

    EntityTranslations.SHOOT_BOW.bridge(event, poster());

    verify(replacement).setVelocity(new Vector(1, 0, 0));
    verify(event).setProjectile(replacement);
  }

  @Test
  void spigotDisableNeedsAnAxe() {
    Zombie attacker = mock(Zombie.class);
    EntityEquipment equipment = mock(EntityEquipment.class);
    ItemStack sword = mock(ItemStack.class);
    when(sword.getType()).thenReturn(Material.IRON_SWORD);
    when(equipment.getItemInMainHand()).thenReturn(sword);
    when(attacker.getEquipment()).thenReturn(equipment);

    assertThat(SpigotFallbackTranslations.disables(attacker)).isFalse();
    assertThat(SpigotFallbackTranslations.disables(mock(Arrow.class))).isFalse();
  }
}
