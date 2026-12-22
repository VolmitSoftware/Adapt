package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.api.world.FoodPort;
import art.arcane.adapt.api.world.FoodSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.XpPaid;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NetherRuntimeTest {
  @TempDir
  Path data;

  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    world.environment(Environment.NETHER, 1L);
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    if (claims != null) {
      AdaptApi.protection().unregister(claims);
    }
    AdaptPorts.uninstall(FoodPort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("nether").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  @Test
  void lavaWalkerStridesOverOverworldLava() {
    world.environment(Environment.NORMAL, 1L);
    world.set(0, 60, 0, "lava");
    player.setGameMode(GameMode.SURVIVAL);
    player.setFoodLevel(20);
    learn(NetherLavaWalker.class, 1);
    Loc from = player.location();

    adapt.post(new PlayerMoveEvent(player, from, from.add(0.2D, 0D, 0D)));

    double horizontal = Math.hypot(player.velocity().x(), player.velocity().z());
    assertThat(horizontal).isGreaterThan(0D);
    assertThat(player.effect(FIRE_RESISTANCE)).isNotNull();
    assertThat(player.foodLevel()).isLessThan(20);
  }

  @Test
  void skillRegistersEveryNetherAdaptation() {
    assertThat(AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether").getAdaptations()).hasSize(14);
  }

  @Test
  void witherSkeletonKillCountsTowardNetherKills() {
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));

    adapt.post(new EntityDeathEvent(skeleton, player, player, player, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 5));

    assertThat(profile.getData().getStat("nether.kills")).isEqualTo(1D);
    assertThat(profile.getData().getStat("nether.skeleton.kills")).isEqualTo(1D);
  }

  @Test
  void anEggWitherSkeletonKillPaysNoNetherXp() {
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));
    MobOrigin.record(skeleton, CreatureSpawnEvent.Reason.SPAWNER_EGG);

    adapt.post(new EntityDeathEvent(skeleton, player, player, player, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 5));

    assertThat(profile.getData().getStat("nether.skeleton.kills")).isEqualTo(1D);
    assertThat(profile.getData().getXpEarnings().snapshot()).isEmpty();
  }

  @Test
  void witherHarvestAddsBonusDropsToTheDeath() {
    learn(NetherWitherHarvest.class, 4);
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));

    EntityDeathEvent death = adapt.post(new EntityDeathEvent(skeleton, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 5));

    assertThat(death.drops()).extracting(drop -> drop.type().path()).contains("bone", "coal");
    assertThat(profile.getData().getStat("nether.wither-harvest.skeletons-harvested")).isEqualTo(1D);
  }

  @Test
  void witherHarvestAddsNothingToASpawnerSkeleton() {
    learn(NetherWitherHarvest.class, 4);
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 3D, 61D, 0D)));
    MobOrigin.record(skeleton, CreatureSpawnEvent.Reason.SPAWNER);

    EntityDeathEvent death = adapt.post(new EntityDeathEvent(skeleton, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 5));

    assertThat(death.drops()).isEmpty();
  }

  @Test
  void skullTossThrowsAMarkedWitherSkull() {
    learn(NetherSkullYeet.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    skulls.setAmount(3);
    player.holding(skulls);

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        skulls, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(click.isCancelled()).isTrue();
    EntityRef skull = world.entities().stream().filter(entity -> entity.type().equals(Id.minecraft("wither_skull")))
        .findFirst().orElseThrow();
    assertThat(NetherSkullToss.isThrownSkull(skull)).isTrue();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(profile.getData().getStat("nether.skull-yeet.skulls-thrown")).isEqualTo(1D);
  }

  @Test
  void ashwalkerUsesTheDamagingBlockForSoulFire() {
    learn(NetherAshwalker.class, 3);
    world.set(9, 61, 9, "soul_fire");
    EntityDamageEvent hit = adapt.post(new EntityDamageByBlockEvent(player, world.blockAt(9, 61, 9), DamageCause.FIRE,
        Id.minecraft("in_fire"), 10D, FinalDamage.IDENTITY, BlockedDamage.NONE));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void netherrackMasonPaysNothingForABlockThePlayerPlaced() {
    NetherNetherrackMason mason = learn(NetherNetherrackMason.class, 4);
    mason.getConfig().maxBonusDropChance = 1D;
    mason.getConfig().bonusDropChanceBase = 1D;
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    AdaptPorts.install(WorldDataPort.class, new Placements());
    world.set(3, 61, 0, "blackstone");
    BlockRef placed = world.blockAt(3, 61, 0);
    XpProvenance.recordPlacement(placed, null);

    adapt.post(new BlockBreakEvent(player, placed, true, 0));
    platform.scheduler().advance(2);

    assertThat(droppedItems()).isZero();
    assertThat(XpPaid.by(profile, mason)).isZero();
  }

  @Test
  void netherrackMasonNeedsAPickaxe() {
    NetherNetherrackMason mason = learn(NetherNetherrackMason.class, 4);
    mason.getConfig().maxBonusDropChance = 1D;
    mason.getConfig().bonusDropChanceBase = 1D;
    world.set(3, 61, 0, "blackstone");

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 0), true, 0));
    platform.scheduler().advance(2);

    assertThat(droppedItems()).isZero();
    assertThat(XpPaid.by(profile, mason)).isZero();
  }

  @Test
  void netherrackMasonStillRewardsMiningNaturalBlackstone() {
    NetherNetherrackMason mason = learn(NetherNetherrackMason.class, 4);
    mason.getConfig().maxBonusDropChance = 1D;
    mason.getConfig().bonusDropChanceBase = 1D;
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    world.set(3, 61, 0, "blackstone");

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 0), true, 0));
    platform.scheduler().advance(2);

    assertThat(droppedItems()).isEqualTo(1L);
    assertThat(XpPaid.by(profile, mason)).isPositive();
  }

  @Test
  void crimsonFeastGivesNothingForAWaterBottle() {
    NetherCrimsonFeast feast = learn(NetherCrimsonFeast.class, 4);

    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of("potion"), Hand.MAIN_HAND, null));

    assertThat(player.effect(FIRE_RESISTANCE)).isNull();
    assertThat(XpPaid.by(profile, feast)).isZero();
  }

  @Test
  void crimsonFeastWardsFireAfterARealMeal() {
    platform.items().edible("bread");
    learn(NetherCrimsonFeast.class, 4);

    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of("bread"), Hand.MAIN_HAND, null));

    assertThat(player.effect(FIRE_RESISTANCE)).isNotNull();
  }

  @Test
  void crimsonFeastLetsAChestOpenAndFungusPlant() {
    learn(NetherCrimsonFeast.class, 4);
    player.setGameMode(GameMode.SURVIVAL);
    player.setFoodLevel(15);
    FakeItem fungus = FakeItem.of("crimson_fungus");
    fungus.setAmount(4);
    player.holding(fungus);
    world.set(2, 61, 0, "chest");
    world.set(3, 60, 0, "crimson_nylium");

    PlayerInteractEvent chest = adapt.post(clickBlock(fungus, world.blockAt(2, 61, 0)));
    PlayerInteractEvent nylium = adapt.post(clickBlock(fungus, world.blockAt(3, 60, 0)));

    assertThat(chest.isCancelled()).isFalse();
    assertThat(nylium.isCancelled()).isFalse();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(4);
    assertThat(player.foodLevel()).isEqualTo(15);
  }

  @Test
  void crimsonFeastEatsFromABlockClickWhileSneaking() {
    learn(NetherCrimsonFeast.class, 4);
    player.setGameMode(GameMode.SURVIVAL);
    player.setFoodLevel(15);
    player.setSneaking(true);
    FakeItem fungus = FakeItem.of("crimson_fungus");
    fungus.setAmount(4);
    player.holding(fungus);
    world.set(3, 60, 0, "crimson_nylium");

    PlayerInteractEvent nylium = adapt.post(clickBlock(fungus, world.blockAt(3, 60, 0)));

    assertThat(nylium.isCancelled()).isTrue();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(3);
  }

  @Test
  void crimsonFeastTakesBackItsFoodGrantsWhenUnlearned() {
    Foods foods = new Foods();
    AdaptPorts.install(FoodPort.class, foods);
    NetherCrimsonFeast feast = learn(NetherCrimsonFeast.class, 4);
    feast.onTick();
    platform.scheduler().advance(1);
    assertThat(FoodPort.current().of(player, Id.minecraft("crimson_roots"))).isPresent();

    profile.getData().getSkillLine("nether").setAdaptation(feast, 0);
    platform.scheduler().advance(1);
    feast.onTick();
    platform.scheduler().advance(1);

    assertThat(FoodPort.current().of(player, Id.minecraft("crimson_roots"))).isEmpty();
  }

  @Test
  void crimsonFeastPaysOnceForAModdedFloraBite() {
    Foods foods = new Foods();
    AdaptPorts.install(FoodPort.class, foods);
    NetherCrimsonFeast feast = learn(NetherCrimsonFeast.class, 4);
    feast.onTick();
    platform.scheduler().advance(1);
    FoodSpec roots = FoodPort.current().of(player, Id.minecraft("crimson_roots")).orElseThrow();

    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of("crimson_roots"), Hand.MAIN_HAND, null));
    assertThat(XpPaid.by(profile, feast)).isZero();
    assertThat(player.effect(FIRE_RESISTANCE)).isNull();

    roots.onEaten().accept(player);

    assertThat(XpPaid.by(profile, feast)).isPositive();
    assertThat(player.effect(FIRE_RESISTANCE)).isNotNull();
  }

  @Test
  void blazeLeechDoesNotFeedOnAMagmaBurnAshwalkerCancels() {
    NetherBlazeLeech leech = learn(NetherBlazeLeech.class, 5);
    leech.getConfig().triggerChanceBase = 1D;
    leech.getConfig().maxTriggerChance = 1D;
    learn(NetherAshwalker.class, 3);
    player.setFoodLevel(10);

    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.CONTACT, Id.minecraft("hot_floor"), 1D,
        FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isTrue();
    assertThat(player.foodLevel()).isEqualTo(10);
  }

  @Test
  void blazeLeechFeedsOnABurnThatLands() {
    NetherBlazeLeech leech = learn(NetherBlazeLeech.class, 5);
    leech.getConfig().triggerChanceBase = 1D;
    leech.getConfig().maxTriggerChance = 1D;
    player.setFoodLevel(10);

    adapt.post(new EntityDamageEvent(player, DamageCause.CONTACT, Id.minecraft("hot_floor"), 1D, FinalDamage.IDENTITY));

    assertThat(player.foodLevel()).isGreaterThan(10);
  }

  @Test
  void skullBlastKeepsBlocksTheThrowerMayNotBreak() {
    EntityRef skull = throwSkull();
    world.set(5, 61, 0, "glass");
    deny(ProtectionCheck.BLOCK_BREAK, 5);

    EntityExplodeEvent blast = adapt.post(new EntityExplodeEvent(skull, new Loc(world, 5D, 61D, 0D),
        List.of(world.blockAt(5, 61, 0)), 1F));

    assertThat(blast.blocks()).isEmpty();
  }

  @Test
  void skullBlastBreaksBlocksTheThrowerMayBreak() {
    EntityRef skull = throwSkull();
    world.set(5, 61, 0, "glass");

    EntityExplodeEvent blast = adapt.post(new EntityExplodeEvent(skull, new Loc(world, 5D, 61D, 0D),
        List.of(world.blockAt(5, 61, 0)), 1F));

    assertThat(blast.blocks()).hasSize(1);
  }

  @Test
  void striderRescueNeverLandsBehindAWall() {
    learn(NetherStriderBond.class, 4);
    player.setGameMode(GameMode.SURVIVAL);
    world.set(0, 60, 0, "lava");
    world.set(2, 60, 0, "stone");
    for (int y = 61; y <= 63; y++) {
      for (int z = -1; z <= 1; z++) {
        world.set(1, y, z, "stone");
      }
    }
    Loc start = player.location();

    dismountStrider();

    assertThat(player.location().blockX()).isEqualTo(start.blockX());
    assertThat(player.location().blockZ()).isEqualTo(start.blockZ());
  }

  @Test
  void striderRescueNeverLandsWhereThePlayerMayNotGo() {
    learn(NetherStriderBond.class, 4);
    player.setGameMode(GameMode.SURVIVAL);
    world.set(0, 60, 0, "lava");
    world.set(2, 60, 0, "stone");
    deny(ProtectionCheck.REGION, 2);
    Loc start = player.location();

    dismountStrider();

    assertThat(player.location().blockX()).isEqualTo(start.blockX());
  }

  @Test
  void striderRescueLandsOnOpenGround() {
    learn(NetherStriderBond.class, 4);
    player.setGameMode(GameMode.SURVIVAL);
    world.set(0, 60, 0, "lava");
    world.set(2, 60, 0, "stone");

    dismountStrider();

    assertThat(player.location().blockX()).isEqualTo(2);
    assertThat(player.location().blockY()).isEqualTo(61);
  }

  @Test
  void striderBondSpeedsARiddenStriderWithoutRiderMoveEvents() {
    NetherStriderBond bond = learn(NetherStriderBond.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeLiving strider = mountStrider();

    bond.onTick();
    platform.scheduler().advance(2);

    assertThat(strider.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void striderBondTakesTheSpeedOffOnDismountAndPutsItBackOnRemount() {
    NetherStriderBond bond = learn(NetherStriderBond.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeLiving strider = mountStrider();
    sampleRide(bond);
    assertThat(strider.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();

    strider.eject();
    adapt.post(new EntityDismountEvent(player, strider, true));
    platform.scheduler().advance(4);
    assertThat(strider.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();

    strider.addPassenger(player);
    adapt.post(new EntityMountEvent(player, strider));
    sampleRide(bond);
    assertThat(strider.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  /**
   * Ticks once after the ride sampler's 500 ms gap has passed in real time. The scheduler moves only two ticks, so a
   * timed speed modifier does not run out faster than the wall clock its refresh reads.
   */
  private void sampleRide(NetherStriderBond bond) {
    try {
      Thread.sleep(600L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError("Interrupted while waiting", interrupted);
    }
    bond.onTick();
    platform.scheduler().advance(2);
  }

  @Test
  void striderBondCountsARideWithoutRiderMoveEvents() {
    NetherStriderBond bond = learn(NetherStriderBond.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeLiving strider = mountStrider();

    rideStrider(strider, 5D);
    sampleRide(bond);

    assertThat(profile.getData().getStat("nether.strider-bond.blocks-ridden")).isCloseTo(5D, within(1.0E-9D));
    assertThat(XpPaid.by(profile, bond)).isPositive();
  }

  @Test
  void striderBondCountsARideWithRiderMoveEventsOnce() {
    NetherStriderBond bond = learn(NetherStriderBond.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeLiving strider = mountStrider();
    Loc from = player.location();

    rideStrider(strider, 5D);
    adapt.post(new PlayerMoveEvent(player, from, player.location()));
    sampleRide(bond);

    assertThat(profile.getData().getStat("nether.strider-bond.blocks-ridden")).isCloseTo(5D, within(1.0E-9D));
  }

  private void rideStrider(FakeLiving strider, double blocks) {
    strider.moveTo(strider.location().add(blocks, 0D, 0D));
    player.moveTo(player.location().add(blocks, 0D, 0D));
  }

  private FakeLiving mountStrider() {
    FakeLiving strider = world.add(new FakeLiving(Id.minecraft("strider"), new Loc(world, 0.5D, 60D, 0.5D)));
    strider.addPassenger(player);
    adapt.post(new EntityMountEvent(player, strider));
    return strider;
  }

  @Test
  void ghastWardCutsMoreBlastDamageOnceNetherIsMasterworked() {
    NetherGhastWard ward = learn(NetherGhastWard.class, 6);
    player.setGameMode(GameMode.SURVIVAL);

    double learned = blast();
    profile.getData().addMasterwork(SkillNether.ID);
    double raised = blast();

    assertThat(learned).isCloseTo(10D * (1D - ward.getExplosionReduction(6)), within(1.0E-9D));
    assertThat(raised).isCloseTo(10D * (1D - ward.getExplosionReduction(7)), within(1.0E-9D));
    assertThat(raised).isLessThan(learned);
  }

  private double blast() {
    return adapt.post(new EntityDamageEvent(player, DamageCause.BLOCK_EXPLOSION, Id.minecraft("tnt"), 10D,
        FinalDamage.IDENTITY)).damage();
  }

  private Protector claims;

  /** Registers a claim that refuses {@code refused} in the column at block x {@code x}. */
  private void deny(ProtectionCheck refused, int x) {
    claims = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef actor, Loc location, EntityRef victim, Id adaptation) {
        return check != refused || location == null || location.blockX() != x;
      }
    };
    AdaptApi.protection().register(claims);
  }

  private void dismountStrider() {
    FakeLiving strider = world.add(new FakeLiving(Id.minecraft("strider"), new Loc(world, 0.5D, 60D, 0.5D)));
    adapt.post(new EntityDismountEvent(player, strider, true));
    platform.scheduler().advance(4);
  }

  private EntityRef throwSkull() {
    learn(NetherSkullYeet.class, 1);
    player.setGameMode(GameMode.SURVIVAL);
    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    skulls.setAmount(3);
    player.holding(skulls);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, skulls, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    return world.entities().stream().filter(entity -> entity.type().equals(Id.minecraft("wither_skull"))).findFirst()
        .orElseThrow();
  }

  private PlayerInteractEvent clickBlock(FakeItem item, BlockRef block) {
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, item, block, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT);
  }

  private long droppedItems() {
    return world.entities().stream().filter(entity -> entity.type().equals(Id.minecraft("item"))).count();
  }

  private static final class Placements implements WorldDataPort {
    private final Map<BlockPos, Placement> placements = new ConcurrentHashMap<>();

    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return placements.get(block.pos());
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
      placements.put(block.pos(), placement);
    }

    @Override
    public void clearPlacement(BlockRef block) {
      placements.remove(block.pos());
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return null;
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
    }
  }

  private static final class Foods implements FoodPort {
    private final Map<UUID, Map<Id, FoodSpec>> granted = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean grant(PlayerRef player, Id item, FoodSpec spec) {
      granted.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(item, spec);
      return true;
    }

    @Override
    public void revoke(PlayerRef player, Id item) {
      Map<Id, FoodSpec> held = granted.get(player.uuid());
      if (held != null) {
        held.remove(item);
      }
    }

    @Override
    public Optional<FoodSpec> of(PlayerRef player, Id item) {
      Map<Id, FoodSpec> held = granted.get(player.uuid());
      return Optional.ofNullable(held == null ? null : held.get(item));
    }
  }
}
