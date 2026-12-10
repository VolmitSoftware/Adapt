package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import java.util.ArrayList;
import art.arcane.adapt.testkit.FakeProjectile;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.BannerLayer;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ShieldDesign;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BlockingRuntimeTest {
  private static final Id NETHERITE_SHIELD = Id.adapt("blocking-phalanx-netherite-shield");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillBlocking.class));
    player = platform.player("Guard", 0.5D, 61D, 0.5D);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("blocking").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }

  @Test
  void aBulwarkBashLeavesTheShieldUsableAndGatesTheNextBash() {
    learn(BlockingBulwarkBash.class, 1);
    player.holding(FakeItem.tool("iron_sword", 250));
    player.setSprinting(true);
    player.setOnGround(false);
    player.setFallDistance(1F);
    FakeLiving first = zombie();

    EntityDamageByEntityEvent bash = new EntityDamageByEntityEvent(first, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, null);
    adapt.post(bash);

    assertThat(bash.damage()).isGreaterThan(2D);
    assertThat(player.hasCooldown(Id.minecraft("shield"))).isFalse();

    EntityDamageByEntityEvent again = new EntityDamageByEntityEvent(zombie(), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, null);
    adapt.post(again);

    assertThat(again.damage()).isEqualTo(2D);
  }

  private Map<?, ?> stanceStates(BlockingBastionStance stance) throws ReflectiveOperationException {
    Field field = BlockingBastionStance.class.getDeclaredField("stanceStates");
    field.setAccessible(true);
    return (Map<?, ?>) field.get(stance);
  }

  @Test
  void shieldBlockedHitsCountTheBlockedShareOfTheDamage() {
    player.setBlocking(true);
    FakeLiving attacker = zombie();

    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, (double base) -> base));

    assertThat(profile.getData().getStat("blocked.hits")).isEqualTo(1D);
    assertThat(profile.getData().getStat("blocked.damage")).isEqualTo(6D);
    assertThat(profile.getData().getStat("blocked.melee")).isEqualTo(1D);
    assertThat(profile.getData().getStat("blocked.heavy")).isEqualTo(1D);
  }

  @Test
  void hitsTheShieldDidNotBlockEarnNothing() {
    player.setBlocking(true);
    FakeLiving attacker = zombie();

    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, BlockedDamage.NONE));

    assertThat(profile.getData().getStat("blocked.hits")).isZero();
  }

  @Test
  void blockedDamageFollowsTheCurrentBaseDamage() {
    FakeLiving attacker = zombie();
    EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 8D, false, FinalDamage.IDENTITY,
        (double base) -> base * 0.5D);

    event.setDamage(10D);

    assertThat(event.blockedDamage()).isEqualTo(5D);
  }

  /**
   * Stance refreshes requested on the player since {@code requested} entity tasks. The skill's owner pulse also
   * visits the player with immediate (zero-delay) tasks whenever its wall-clock cadence comes due, which can fall
   * on any tick these tests advance, so only the stance's delayed refreshes are counted.
   */
  private List<Long> stanceRefreshDelays(int requested) {
    List<Long> delays = platform.scheduler().entityTaskDelays(player);
    return delays.subList(requested, delays.size()).stream()
        .filter((Long delay) -> delay > 0L)
        .toList();
  }

  @Test
  void firstOwnerRefreshWaitsForTheCommittedSneakState() throws Exception {
    BlockingBastionStance stance = learn(BlockingBastionStance.class, 5);
    int requested = platform.scheduler().entityTaskDelays(player).size();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(stanceRefreshDelays(requested)).containsExactly(1L);
    assertThat(stanceStates(stance).containsKey(player.uuid())).isTrue();

    player.setSneaking(true);
    platform.scheduler().advance(1);

    List<Long> refreshes = stanceRefreshDelays(requested);
    assertThat(stanceStates(stance).containsKey(player.uuid())).isTrue();
    assertThat(refreshes).hasSize(2);
    assertThat(refreshes.getFirst()).isEqualTo(1L);
  }

  @Test
  void rejectedInitialOwnerTaskDoesNotLeaveAnUnrefreshableSession() throws Exception {
    BlockingBastionStance stance = learn(BlockingBastionStance.class, 5);
    int requested = platform.scheduler().entityTaskDelays(player).size();
    platform.scheduler().setRejectEntityTasks(true);

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(stanceRefreshDelays(requested)).containsExactly(1L);
    assertThat(stanceStates(stance)).isEmpty();
  }

  @Test
  void cancelledOrRevertedSneakDoesNotStartAMaintenanceLoop() throws Exception {
    BlockingBastionStance stance = learn(BlockingBastionStance.class, 5);
    int requested = platform.scheduler().entityTaskDelays(player).size();

    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(stanceRefreshDelays(requested)).containsExactly(1L);
    platform.scheduler().advance(1);

    assertThat(stanceStates(stance)).isEmpty();
    assertThat(stanceRefreshDelays(requested)).containsExactly(1L);
  }

  @Test
  void aStoppedSessionCannotBeResurrectedByItsQueuedInitialRefresh() throws Exception {
    BlockingBastionStance stance = learn(BlockingBastionStance.class, 5);
    int requested = platform.scheduler().entityTaskDelays(player).size();

    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, false));
    assertThat(stanceStates(stance)).isEmpty();
    player.setSneaking(true);
    platform.scheduler().advance(1);

    assertThat(stanceStates(stance)).isEmpty();
    assertThat(stanceRefreshDelays(requested)).containsExactly(1L);
  }

  @Test
  void phalanxNetheriteShieldKeepsACustomFaceAndGetsTheDefaultOtherwise() {
    learn(BlockingPhalanxCrafter.class, 2);
    FakeItem plain = FakeItem.tool("shield", 336);
    plain.setDamage(40);

    PrepareItemCraftEvent prepare = adapt.post(new PrepareItemCraftEvent(player,
        List.of(FakeItem.of("netherite_ingot"), plain, FakeItem.of("netherite_ingot")), NETHERITE_SHIELD,
        CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("shield")));
    ItemRef result = prepare.result();

    assertThat(result.maxDamage()).isEqualTo(1200);
    assertThat(result.damage()).isZero();
    assertThat(result.shieldDesign().baseColor()).isEqualTo(DyeColor.BLACK);
    assertThat(result.shieldDesign().patterns()).containsExactly(
        new BannerLayer(DyeColor.ORANGE, Id.minecraft("border")),
        new BannerLayer(DyeColor.LIGHT_GRAY, Id.minecraft("rhombus")));

    FakeItem painted = FakeItem.tool("shield", 336);
    ShieldDesign face = new ShieldDesign(DyeColor.RED, List.of());
    painted.setShieldDesign(face);
    PrepareItemCraftEvent custom = adapt.post(new PrepareItemCraftEvent(player,
        List.of(painted), NETHERITE_SHIELD, CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("shield")));

    assertThat(custom.result().shieldDesign()).isEqualTo(face);
  }

  @Test
  void phalanxNetheriteShieldNeedsTheSecondLevel() {
    learn(BlockingPhalanxCrafter.class, 1);

    CraftItemEvent craft = adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.of("shield"), FakeItem.empty(), NETHERITE_SHIELD,
        CraftItemEvent.RecipeKind.SHAPED, List.of()));

    assertThat(craft.isCancelled()).isTrue();
    assertThat(profile.getData().getStat("blocking.phalanx-crafter.items-crafted")).isZero();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs Phalanx Crafter level 2"));
  }

  @Test
  void phalanxCraftedCountSkipsClicksThatTakeNothing() {
    learn(BlockingPhalanxCrafter.class, 1);
    Id fieldShield = Id.adapt("blocking-phalanx-field-shield");

    for (InventoryAction action : List.of(InventoryAction.NOTHING, InventoryAction.CLONE_STACK)) {
      adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, action, -1,
          FakeItem.of("shield"), FakeItem.of("stick"), fieldShield, CraftItemEvent.RecipeKind.SHAPED, List.of()));
    }
    assertThat(profile.getData().getStat("blocking.phalanx-crafter.items-crafted")).isZero();

    adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        FakeItem.of("shield"), FakeItem.empty(), fieldShield, CraftItemEvent.RecipeKind.SHAPED, List.of()));
    assertThat(profile.getData().getStat("blocking.phalanx-crafter.items-crafted")).isEqualTo(1D);
  }

  @Test
  void shieldWallCoverClosesWhenTheShieldComesDownAndOpensAgainAfterItsHostWasLost() {
    FakeFields fields = FakeFields.install();
    learn(BlockingShieldWall.class, 1);

    raise();
    platform.scheduler().advance(2);
    assertThat(fields.active()).hasSize(1);

    lower();
    platform.scheduler().advance(4);
    assertThat(fields.active()).isEmpty();

    raise();
    assertThat(fields.active()).hasSize(1);
    fields.active().getFirst().loseHost();
    raise();
    assertThat(fields.active()).hasSize(1);
    assertThat(fields.opened()).hasSize(3);
  }

  @Test
  void shieldWallCoverOpensOnARaiseOnABlockWhoseUseIsDenied() {
    try (FakeFields fields = FakeFields.install()) {
      learn(BlockingShieldWall.class, 1);
      player.setHandRaised(true);
      player.setActiveItem(player.inventory().offHand());

      adapt.post(Clicks.onDeniedBlock(player, Hand.OFF_HAND, UseResult.DEFAULT));

      assertThat(fields.active()).hasSize(1);
    }
  }

  @Test
  void shieldWallCoverStaysClosedOnARaiseWhoseItemUseIsDenied() {
    try (FakeFields fields = FakeFields.install()) {
      learn(BlockingShieldWall.class, 1);
      player.setHandRaised(true);
      player.setActiveItem(player.inventory().offHand());

      adapt.post(Clicks.onDeniedBlock(player, Hand.OFF_HAND, UseResult.DENY));

      assertThat(fields.active()).isEmpty();
    }
  }

  @Test
  void aParryNeedsAShieldThatCanRise() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));

    player.setCooldown(BlockingShields.SHIELD, 100);
    raise();
    assertThat(hit(zombie).isCancelled()).isFalse();

    player.setCooldown(BlockingShields.SHIELD, 0);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.of("bow"), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    assertThat(hit(zombie).isCancelled()).isFalse();

    raise();
    assertThat(hit(zombie).isCancelled()).isTrue();
  }

  @Test
  void aMasterworkedPerfectGuardParriesBackToBackWhereAnUnmasterworkedOneWaits() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));

    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    assertThat(hit(zombie).isCancelled()).isTrue();
    raise();
    assertThat(hit(zombie).isCancelled()).isTrue();

    profile.getData().removeMasterwork(SkillBlocking.ID);
    raise();
    assertThat(hit(zombie).isCancelled()).isTrue();
    raise();
    assertThat(hit(zombie).isCancelled()).isFalse();
  }

  @Test
  void aMasterworkedPerfectGuardOpensARiposte() {
    learn(BlockingPerfectGuard.class, 5);
    SkillBlocking blocking = (SkillBlocking) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);

    raise();
    hit(zombie);

    assertThat(blocking.riposting(player)).isTrue();
    assertThat(blocking.wallRange(player, 3D)).isCloseTo(3D * Math.sqrt(2D), within(1.0E-9D));
  }

  @Test
  void aPerfectGuardOpensNoRiposteWithoutMasterwork() {
    learn(BlockingPerfectGuard.class, 5);
    SkillBlocking blocking = (SkillBlocking) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));

    raise();
    hit(zombie);

    assertThat(blocking.riposting(player)).isFalse();
    assertThat(blocking.wallRange(player, 3D)).isEqualTo(3D);
  }

  @Test
  void counterGuardAlwaysStrikesBackDuringARiposte() {
    learn(BlockingPerfectGuard.class, 5);
    BlockingCounterGuard counter = learn(BlockingCounterGuard.class, 1);
    counter.getConfig().reflectChanceBase = 0D;
    counter.getConfig().reflectChanceFactor = 0D;
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    hit(zombie);
    platform.scheduler().advance(2);
    double afterParry = zombie.damageTaken();

    player.setBlocking(true);
    hit(zombie);
    platform.scheduler().advance(2);

    assertThat(zombie.damageTaken()).isGreaterThan(afterParry);
  }

  @Test
  void aMasterworkedPerfectGuardSlowsItsAttackerWithoutWeakeningIt() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);

    raise();
    hit(zombie);
    platform.scheduler().advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }

  @Test
  void aPerfectGuardWeakensItsAttackerWithoutMasterwork() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));

    raise();
    hit(zombie);
    platform.scheduler().advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isTrue();
  }

  @Test
  void theRiposteClosesThreeSecondsAfterTheParryAndCounterGuardGoesBackToItsChance() throws InterruptedException {
    learn(BlockingPerfectGuard.class, 5);
    BlockingCounterGuard counter = learn(BlockingCounterGuard.class, 1);
    counter.getConfig().reflectChanceBase = 0D;
    counter.getConfig().reflectChanceFactor = 0D;
    SkillBlocking blocking = (SkillBlocking) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    long parriedAt = System.currentTimeMillis();
    raise();
    hit(zombie);
    platform.scheduler().advance(2);
    assertThat(blocking.riposting(player)).isTrue();

    long deadline = System.currentTimeMillis() + 6000L;
    while (blocking.riposting(player)) {
      assertThat(System.currentTimeMillis()).as("Riposte still open").isLessThan(deadline);
      Thread.sleep(10L);
    }
    assertThat(System.currentTimeMillis() - parriedAt).isGreaterThan(3000L);
    double afterRiposte = zombie.damageTaken();
    player.setBlocking(true);
    hit(zombie);
    platform.scheduler().advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(afterRiposte);
  }

  @Test
  void anUnmasterworkClosesAnOpenRiposte() {
    learn(BlockingPerfectGuard.class, 5);
    SkillBlocking blocking = (SkillBlocking) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    hit(zombie);
    assertThat(blocking.riposting(player)).isTrue();

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillBlocking.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(blocking.riposting(player)).isFalse();
  }

  @Test
  void mirrorBlockReflectsEveryShotDuringARiposte() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    hit(zombie);
    // Learned after the raise, so no timed raise of Mirror Block's own counts for these shots.
    BlockingMirrorBlock mirror = learn(BlockingMirrorBlock.class, 1);
    mirror.getConfig().reflectChanceBase = 0D;
    mirror.getConfig().reflectChanceFactor = 0D;
    Vec3 facing = player.location().direction();

    FakeProjectile first = arrowAt(player);
    assertThat(shoot(player, first).isCancelled()).isTrue();
    platform.scheduler().advance(2);
    FakeProjectile second = arrowAt(player);
    assertThat(shoot(player, second).isCancelled()).isTrue();
    platform.scheduler().advance(2);

    assertThat(BlockingMirror.reflected(first)).isTrue();
    assertThat(BlockingMirror.reflected(second)).isTrue();
    assertThat(second.velocity().dot(facing)).isPositive();
    assertThat(profile.getData().getStat("blocking.mirror-block.projectiles-reflected")).isEqualTo(2D);
  }

  @Test
  void mirrorBlockWithNoChanceReflectsNothingOutsideARiposte() {
    BlockingMirrorBlock mirror = learn(BlockingMirrorBlock.class, 1);
    mirror.getConfig().reflectChanceBase = 0D;
    mirror.getConfig().reflectChanceFactor = 0D;
    profile.getData().addMasterwork(SkillBlocking.ID);
    player.setBlocking(true);

    FakeProjectile arrow = arrowAt(player);
    assertThat(shoot(player, arrow).isCancelled()).isFalse();
    platform.scheduler().advance(2);

    assertThat(BlockingMirror.reflected(arrow)).isFalse();
  }

  @Test
  void aRiposteReflectsNothingForAPlayerWithoutMirrorBlock() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    hit(zombie);

    FakeProjectile arrow = arrowAt(player);
    assertThat(shoot(player, arrow).isCancelled()).isFalse();
    platform.scheduler().advance(2);

    assertThat(BlockingMirror.reflected(arrow)).isFalse();
  }

  @Test
  void aRiposteReflectsNothingOnceTheShieldIsPutAway() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(player.location().direction().multiply(2D)));
    profile.getData().addMasterwork(SkillBlocking.ID);
    raise();
    hit(zombie);
    BlockingMirrorBlock mirror = learn(BlockingMirrorBlock.class, 1);
    mirror.getConfig().reflectChanceBase = 0D;
    mirror.getConfig().reflectChanceFactor = 0D;
    SkillBlocking blocking = (SkillBlocking) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("blocking");
    assertThat(blocking.riposting(player)).isTrue();
    player.inventory().setOffHand(FakeItem.empty());

    FakeProjectile arrow = arrowAt(player);
    assertThat(shoot(player, arrow).isCancelled()).isFalse();
    platform.scheduler().advance(2);

    assertThat(BlockingMirror.reflected(arrow)).isFalse();
  }

  @Test
  void duringARiposteShieldWallSheltersAnAllyOnlyTheWiderAreaReaches() {
    learn(BlockingPerfectGuard.class, 5);
    BlockingShieldWall wall = learn(BlockingShieldWall.class, 1);
    profile.getData().addMasterwork(SkillBlocking.ID);
    double range = wall.getConfig().rangeBase + wall.getLevelPercent(wall.getActiveLevel(player)) * wall.getConfig().rangeFactor;
    Vec3 facing = player.location().direction();
    Loc behind = player.location().add(facing.multiply(-range * 1.2D));
    FakePlayer ally = platform.player("Ally", behind.x(), behind.y(), behind.z());
    adapt.join(ally);
    FakeLiving zombie = zombie();
    zombie.moveTo(player.location().add(facing.multiply(2D)));
    player.setBlocking(true);

    assertThat(shoot(ally, arrowAt(ally)).damage()).isEqualTo(4D);

    raise();
    hit(zombie);
    player.setBlocking(true);

    assertThat(shoot(ally, arrowAt(ally)).damage()).isLessThan(4D);
  }

  @Test
  void aMasterworkedTemperedGuardRepairsTheMostWornArmorPieceFirst() {
    BlockingTemperedGuard guard = learn(BlockingTemperedGuard.class, 5);
    guard.getConfig().repairChanceBase = 1D;
    guard.getConfig().maxRepairChance = 1D;
    profile.getData().addMasterwork(SkillBlocking.ID);
    FakeItem boots = FakeItem.tool("iron_boots", 195);
    boots.setDamage(100);
    player.inventory().setArmor(EquipmentSlot.FEET, boots);
    FakeItem helmet = FakeItem.tool("iron_helmet", 165);
    helmet.setDamage(150);
    player.inventory().setArmor(EquipmentSlot.HEAD, helmet);
    player.setBlocking(true);

    hit(zombie());
    wear();

    assertThat(player.inventory().armor(EquipmentSlot.HEAD).damage()).isLessThan(150);
    assertThat(player.inventory().armor(EquipmentSlot.FEET).damage()).isEqualTo(100);
  }

  @Test
  void temperedGuardTempersOnlyTheWearOfANaturalBlockedHit() {
    BlockingTemperedGuard guard = learn(BlockingTemperedGuard.class, 5);
    guard.getConfig().repairChanceBase = 1D;
    guard.getConfig().maxRepairChance = 1D;
    ItemRef shield = player.inventory().offHand();
    shield.setDamage(100);
    player.inventory().setOffHand(shield);
    player.setBlocking(true);

    wear();
    assertThat(player.inventory().offHand().damage()).isEqualTo(100);

    FakeProjectile dispensed = platform.world().add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(platform.world(), 2.5D, 62D, 0.5D)));
    adapt.post(new EntityDamageByEntityEvent(player, dispensed, null, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY));
    wear();
    assertThat(player.inventory().offHand().damage()).isEqualTo(100);
    assertThat(profile.getData().getStat("blocking.tempered-guard.durability-repaired")).isZero();

    hit(zombie());
    wear();
    assertThat(player.inventory().offHand().damage()).isLessThan(100);
  }

  @Test
  void temperedGuardRestoresLessThanTheHitWoreAcrossShieldAndArmor() {
    BlockingTemperedGuard guard = learn(BlockingTemperedGuard.class, 5);
    guard.getConfig().repairChanceBase = 1D;
    guard.getConfig().maxRepairChance = 1D;
    ItemRef shield = player.inventory().offHand();
    shield.setDamage(100);
    player.inventory().setOffHand(shield);
    FakeItem boots = FakeItem.tool("iron_boots", 195);
    boots.setDamage(100);
    player.inventory().setArmor(EquipmentSlot.FEET, boots);
    player.setBlocking(true);

    hit(zombie());
    wear();

    assertThat(player.inventory().offHand().damage()).isEqualTo(97);
    assertThat(player.inventory().armor(EquipmentSlot.FEET).damage()).isEqualTo(100);
    assertThat(profile.getData().getStat("blocking.tempered-guard.durability-repaired")).isEqualTo(3D);
  }

  @Test
  void aRegisteredNetheriteShieldKeepsTheEnchantmentsAndNameOfTheShieldItWasMadeFrom() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    learn(BlockingPhalanxCrafter.class, 2);
    FakeItem enchanted = FakeItem.tool("shield", 336);
    enchanted.setEnchantment(Id.minecraft("unbreaking"), 3);
    enchanted.setEnchantment(Id.minecraft("mending"), 1);
    enchanted.setDisplayName("Old Faithful");

    ItemRef result = adapt.post(new PrepareItemCraftEvent(player,
        List.of(FakeItem.of("netherite_ingot"), enchanted, FakeItem.of("netherite_ingot")), NETHERITE_SHIELD,
        CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("shield"))).result();

    assertThat(result.enchantments()).containsEntry(Id.minecraft("unbreaking"), 3).containsEntry(Id.minecraft("mending"), 1);
    assertThat(result.displayName()).isEqualTo("Old Faithful");
  }

  @Test
  void bastionStanceBracesAnUnsneakedBlockWhenSneakIsNotRequired() {
    BlockingBastionStance stance = learn(BlockingBastionStance.class, 5);
    PlayerPreferences.set(stance, profile, BlockingPreferences.SNEAK_STANCE, CommonPreferences.Toggle.OFF);
    double base = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    player.setBlocking(true);

    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.2D, 0D, 0D)));
    platform.scheduler().advance(3);

    assertThat(player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isGreaterThan(base);
  }

  @Test
  void theBashLungeIsChargedOnlyByALandedBashAndSprintingNeitherGrantsNorRevokesIt() {
    List<String> calls = new ArrayList<>();
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef who, Id kernel, MotionTuning tuning) {
        calls.add("grant " + kernel);
      }

      @Override
      public void revoke(PlayerRef who, Id kernel) {
        calls.add("revoke " + kernel);
      }

      @Override
      public void charge(PlayerRef who, Id kernel, int charges, int cooldownTicks) {
        calls.add("charge " + kernel);
      }
    });
    learn(BlockingBulwarkBash.class, 1);
    String bash = BlockingDeclarations.KERNEL_BASH.toString();

    for (int sprint = 0; sprint < 2; sprint++) {
      adapt.post(new PlayerToggleSprintEvent(player, true));
      adapt.post(new PlayerToggleSprintEvent(player, false));
    }
    assertThat(calls).noneMatch((String call) -> call.endsWith(bash));

    player.setSprinting(true);
    player.setOnGround(false);
    player.setFallDistance(1F);
    FakeLiving zombie = zombie();
    adapt.post(new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(calls).contains("charge " + bash);
    assertThat(calls).doesNotContain("revoke " + bash);
  }

  private void raise() {
    player.setHandRaised(true);
    player.setActiveItem(player.inventory().offHand());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, player.inventory().offHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void lower() {
    player.stopUsingItem();
    player.setBlocking(false);
  }

  private EntityDamageByEntityEvent hit(FakeLiving attacker) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  /** An arrow just in front of {@code target}, flying at it along the guard's line of sight. */
  private FakeProjectile arrowAt(PlayerRef target) {
    Vec3 facing = player.location().direction();
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"),
        target.location().add(facing.multiply(1.5D)).add(0D, 1D, 0D)));
    arrow.setVelocity(facing.multiply(-1.5D));
    return arrow;
  }

  private EntityDamageByEntityEvent shoot(PlayerRef target, FakeProjectile arrow) {
    return adapt.post(new EntityDamageByEntityEvent(target, arrow, null, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY));
  }

  private void wear() {
    adapt.post(new PlayerItemDamageEvent(player, player.inventory().offHand(), 4, 4));
    platform.scheduler().advance(2);
  }
}
