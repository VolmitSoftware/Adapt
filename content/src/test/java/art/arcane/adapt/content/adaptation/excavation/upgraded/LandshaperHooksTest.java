package art.arcane.adapt.content.adaptation.excavation.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** The hooks Landshaper, Gravekeeper and Deep Sight give pair abilities. */
class LandshaperHooksTest {
  private static final Vec3 NORTH_TO_SOUTH = new Vec3(0D, 0D, 1D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Dredger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void slamFromHitsTheLineMarksTheCooldownAndCanIgnoreIt() {
    Landshaper landshaper = learn(Landshaper.class, 0);
    assertThat(landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 1D, true)).isFalse();
    assertThat(landshaper.slamDamage(player)).isZero();
    mutate();
    learn(Landshaper.class, 1);
    FakeLiving ahead = MutationKit.zombie(world, 0.5D, 61D, 3.5D);
    FakeLiving behind = MutationKit.zombie(world, 0.5D, 61D, -3.5D);

    assertThat(landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 2D, false)).isTrue();

    assertThat(ahead.damageTaken()).isEqualTo(landshaper.getSlamDamage(1) * 2D);
    assertThat(behind.damageTaken()).isZero();
    assertThat(landshaper.slamDamage(player)).isEqualTo(landshaper.getSlamDamage(1));
    assertThat(landshaper.slamRemaining(player.uuid())).isPositive();
    assertThat(landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 1D, false)).isFalse();
    assertThat(landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 1D, true)).isTrue();
  }

  @Test
  void shortenSlamTakesTimeOffButKeepsTheFloor() {
    assertThat(Landshaper.slamCut(10_000L, 8_000L, 5_000L, 4_000L)).isEqualTo(5_000L);
    assertThat(Landshaper.slamCut(10_000L, 9_000L, 9_000L, 5_000L)).isEqualTo(5_000L);
    assertThat(Landshaper.slamCut(10_000L, 0L, 5_000L, 0L)).isZero();

    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    assertThat(landshaper.slamRemaining(player.uuid())).isZero();
    landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 1D, false);
    long before = landshaper.slamRemaining(player.uuid());

    landshaper.shortenSlam(player.uuid(), 1_000L, 0L);

    assertThat(landshaper.slamRemaining(player.uuid())).isLessThanOrEqualTo(before - 1_000L);
  }

  @Test
  void slamsReachModifiersListenersAndRoutes() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    FakeLiving ahead = MutationKit.zombie(world, 0.5D, 61D, 3.5D);
    MutationKit.zombie(world, 0.5D, 61D, -3.5D);
    List<Slams.Slam> routed = new ArrayList<>();
    List<Integer> lines = new ArrayList<>();
    subscriptions.add(Slams.modifier("test-flat", (Slams.Pending slam, LivingRef target) -> {
      slam.addDamage(1D);
      slam.cancelPush();
    }));
    subscriptions.add(Landshaper.onSlam((PlayerRef owner, List<Loc> line, double damage, List<LivingRef> hit) ->
        lines.add(line.size())));
    Slams.route("test-route", routed::add);
    try {
      assertThat(Slams.line(player, player.location(), NORTH_TO_SOUTH, 6D, 1.25D, 12)).hasSize(1);

      landshaper.slamFrom(player, player.location(), NORTH_TO_SOUTH, 6, 1D, false);
    } finally {
      Slams.route("test-route", (Slams.Slam ignored) -> {
      });
    }

    assertThat(ahead.damageTaken()).isEqualTo(landshaper.getSlamDamage(1) + 1D);
    assertThat(ahead.velocity().y()).isZero();
    assertThat(lines).containsExactly(6);
    assertThat(routed).hasSize(1);
    assertThat(routed.getFirst().hit()).hasSize(1);
    assertThat(routed.getFirst().level()).isEqualTo(1);
  }

  @Test
  void aCoolingSlamClickGoesToTheRefusedHandler() {
    mutate();
    learn(Landshaper.class, 1);
    BlockRef ground = world.set(0, 60, 1, "dirt").blockAt(0, 60, 1);
    List<BlockRef> refused = new ArrayList<>();
    subscriptions.add(Landshaper.onSlamRefused("test-refused", (PlayerRef p, BlockRef block) -> refused.add(block)));

    assertThat(slam(ground).isCancelled()).isTrue();
    assertThat(refused).isEmpty();
    PlayerInteractEvent second = slam(ground);

    assertThat(second.isCancelled()).isTrue();
    assertThat(refused).hasSize(1);
  }

  @Test
  void aWeaponSlamFiresForHoldersAndChargesTheWeapon() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    FakeItem sword = FakeItem.tool("diamond_sword", 1500);
    player.holding(sword);
    BlockRef ground = world.set(0, 60, 1, "dirt").blockAt(0, 60, 1);
    FakeLiving ahead = MutationKit.zombie(world, 0.5D, 61D, 3.5D);
    assertThat(slam(ground).isCancelled()).isFalse();
    subscriptions.add(Landshaper.weaponSlam(Landshaper.ID,
        (ItemRef item) -> item.type().equals(Id.minecraft("diamond_sword")), false));

    assertThat(slam(ground).isCancelled()).isTrue();

    assertThat(ahead.damageTaken()).isEqualTo(landshaper.getSlamDamage(1));
    assertThat(sword.damage()).isEqualTo(landshaper.getConfig().slamDurability);
    assertThat(Landshaper.axeWorks(Id.minecraft("oak_log"))).isTrue();
    assertThat(Landshaper.axeWorks(Id.minecraft("dirt"))).isFalse();
  }

  @Test
  void aRollingSlamHitsEachTargetOnceUnderItsCap() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    for (int z = -1; z <= 12; z++) {
      world.set(0, 60, z, "dirt");
    }
    FakeLiving first = MutationKit.zombie(world, 0.5D, 61D, 2.5D);
    FakeLiving second = MutationKit.zombie(world, 0.5D, 61D, 4.5D);
    AtomicReference<Loc> at = new AtomicReference<>(player.location());

    assertThat(landshaper.rollingSlam(player, () -> at.getAndUpdate((Loc loc) -> loc.add(0D, 0D, 1D)), NORTH_TO_SOUTH,
        8, 1, (LivingRef target) -> 1D)).isTrue();
    platform.scheduler().advance(10);

    assertThat(first.damageTaken()).isEqualTo(landshaper.getSlamDamage(1) + 1D);
    assertThat(second.damageTaken()).isZero();
    assertThat(landshaper.rollingSlam(player, at::get, NORTH_TO_SOUTH, 8, 1, (LivingRef target) -> 0D)).isFalse();
  }

  @Test
  void aRollingSlamStopsWhereTheCarriedPlayerMayNotGo() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    Protector deny = new DenySouthOf(2D);
    AdaptApi.protection().register(deny);
    try {
      assertThat(landshaper.carryRefused(player, player.location(), NORTH_TO_SOUTH)).isFalse();
      player.moveTo(new Loc(world, 0.5D, 61D, 1.5D));
      assertThat(landshaper.carryRefused(player, player.location(), NORTH_TO_SOUTH)).isTrue();
      assertThat(landshaper.carryRefused(player, new Loc(world, 0.5D, 61D, 8.5D), NORTH_TO_SOUTH)).isFalse();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  /** Refuses the region check south of a line. */
  private record DenySouthOf(double z) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.REGION || location == null || location.z() <= z;
    }
  }

  @Test
  void aRollingSlamStopsAtADrop() {
    assertThat(Landshaper.blocked(new Loc(world, 0.5D, 61D, 0.5D), NORTH_TO_SOUTH)).isTrue();
    world.set(0, 60, 1, "dirt");
    assertThat(Landshaper.blocked(new Loc(world, 0.5D, 61D, 0.5D), NORTH_TO_SOUTH)).isFalse();
    world.set(0, 61, 1, "stone");
    assertThat(Landshaper.blocked(new Loc(world, 0.5D, 61D, 0.5D), NORTH_TO_SOUTH)).isTrue();
  }

  @Test
  void softSourcesAndTheNaturalListAnswerIsSoft() {
    BlockRef stone = world.set(4, 60, 4, "stone").blockAt(4, 60, 4);
    assertThat(Landshaper.isSoft(Id.minecraft("dirt"))).isTrue();
    assertThat(Landshaper.isSoft(Id.minecraft("stone"))).isFalse();
    assertThat(Landshaper.isSoft(player, stone)).isFalse();
    Id key = Id.adapt("test/weathered");
    Landshaper.registerSoft(key, (PlayerRef p, BlockRef block) -> block.type().equals(Id.minecraft("stone")));
    try {
      assertThat(Landshaper.isSoft(player, stone)).isTrue();
    } finally {
      Landshaper.registerSoft(key, (PlayerRef p, BlockRef block) -> false);
    }
  }

  @Test
  void faceDigsReportTheSwingFirstThenTheBonusBlocks() {
    mutate();
    learn(Landshaper.class, 3);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 2, "dirt");
      }
    }
    List<List<BlockRef>> dug = new ArrayList<>();
    subscriptions.add(Landshaper.onFaceDug("test-face", (PlayerRef p, List<BlockRef> blocks) -> dug.add(blocks)));

    dig(world.blockAt(0, 60, 2));
    platform.scheduler().advance(2);

    assertThat(dug).hasSize(1);
    assertThat(dug.getFirst().getFirst().y()).isEqualTo(60);
    assertThat(dug.getFirst().getFirst().x()).isZero();
    assertThat(dug.getFirst().size()).isGreaterThan(1);
  }

  @Test
  void theShaftIsAnnouncedAndCanBeClaimed() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    landshaper.getConfig().durabilityCostPerBlock = 0;
    landshaper.getConfig().shaftCooldownMillis = 0;
    for (int y = 50; y <= 60; y++) {
      world.set(0, y, 2, "dirt");
    }
    player.setSneaking(true);
    List<Integer> plans = new ArrayList<>();
    subscriptions.add(Landshaper.onShaft("test-shaft", (PlayerRef p, BlockRef top, List<BlockRef> plan, int ticks) ->
        plans.add(plan.size())));
    Subscription claim = Landshaper.shaftOverride((PlayerRef p) -> true);

    dig(world.blockAt(0, 60, 2));
    platform.scheduler().advance(40);
    assertThat(world.blockAt(0, 59, 2).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(plans).isEmpty();

    claim.cancel();
    world.set(0, 60, 2, "dirt");
    dig(world.blockAt(0, 60, 2));
    platform.scheduler().advance(40);
    assertThat(world.blockAt(0, 59, 2).isAir()).isTrue();
    assertThat(plans).hasSize(1);
  }

  @Test
  void aShapeOverrideWidensTheFaceAndShaftForItsPlayer() {
    assertThat(Landshaper.faceSide(player)).isEqualTo(3);
    assertThat(Landshaper.shaftWidth(player)).isEqualTo(1);
    subscriptions.add(Landshaper.shapeOverride("test-shape", (PlayerRef p) -> 5, (PlayerRef p) -> 2));

    assertThat(Landshaper.faceSide(player)).isEqualTo(5);
    assertThat(Landshaper.shaftWidth(player)).isEqualTo(3);
  }

  @Test
  void gravekeeperRollsAFindForADugBlockButNeverAPlacedOne() {
    Gravekeeper gravekeeper = learn(Gravekeeper.class, 0);
    BlockRef sand = world.set(0, 60, 2, "sand").blockAt(0, 60, 2);
    assertThat(gravekeeper.rollFind(player, sand, sand.center())).isFalse();
    mutate();
    learn(Gravekeeper.class, 1);
    gravekeeper.getConfig().treasureChanceBase = 1D;

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      assertThat(gravekeeper.rollFind(player, sand, sand.center())).isFalse();
    }
    assertThat(world.items()).isEmpty();

    assertThat(gravekeeper.rollFind(player, sand, sand.center())).isTrue();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void bonusBreaksRollNoGravekeeperFind() {
    mutate();
    Gravekeeper gravekeeper = learn(Gravekeeper.class, 1);
    gravekeeper.getConfig().treasureChanceBase = 1D;
    BlockRef bonus = world.set(0, 60, 2, "sand").blockAt(0, 60, 2);

    assertThat(BonusBreaks.breakBlock(player, bonus, 0)).isTrue();
    assertThat(world.items()).allMatch((FakeItemEntity item) -> item.item().type().equals(Id.minecraft("sand")));

    BlockRef dug = world.set(0, 60, 3, "sand").blockAt(0, 60, 3);
    adapt.post(new BlockBreakEvent(player, dug, true, 0));
    assertThat(world.items()).anyMatch((FakeItemEntity item) -> !item.item().type().equals(Id.minecraft("sand")));
  }

  @Test
  void deepSightScansFromAnyPointForItsOwner() {
    mutate();
    DeepSight deepSight = learn(DeepSight.class, 1);
    world.set(10, 58, 10, "diamond_ore");

    deepSight.scan(player, new Loc(world, 10.5D, 60D, 10.5D), 4, 40);
    adapt.awaitTicks(() -> profile.getData().getStat("excavation.deep-sight.ores-revealed") >= 1D, 5_000L);

    assertThat(profile.getData().getStat("excavation.deep-sight.ores-revealed")).isEqualTo(1D);
  }

  private PlayerInteractEvent slam(BlockRef ground) {
    player.setSneaking(true);
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void slamAtFiresFromAPointWithoutTheCooldown() {
    mutate();
    Landshaper landshaper = learn(Landshaper.class, 1);
    Loc at = new Loc(world, 10.5D, 61D, 10.5D);
    FakeLiving near = MutationKit.zombie(world, 10.5D, 61D, 13.5D);
    FakeLiving away = MutationKit.zombie(world, 0.5D, 61D, 3.5D);
    landshaper.slamAt(player, at, 0);
    assertThat(near.damageTaken()).isZero();

    landshaper.slamAt(player, at, 2);

    assertThat(near.damageTaken()).isPositive();
    assertThat(near.velocity().y()).isPositive();
    assertThat(away.damageTaken()).isZero();
    assertThat(landshaper.slamRemaining(player.uuid())).isZero();
  }

  @Test
  void slamsShapeEachTargetThroughEveryModifierAndPublishToEveryRoute() {
    FakeLiving target = MutationKit.zombie(world, 0.5D, 61D, 2.5D);
    subscriptions.add(Slams.modifier("test-scale", (Slams.Pending slam, LivingRef hit) -> {
      slam.scaleDamage(2D);
      slam.waiveDurability();
    }));
    long first = Slams.nextId();
    assertThat(Slams.nextId()).isGreaterThan(first);
    Slams.Pending pending = Slams.shape(player, first, 2, null, 3D, target);
    assertThat(pending.damage()).isEqualTo(6D);
    assertThat(pending.durabilityWaived()).isTrue();
    assertThat(pending.pushes()).isTrue();
    assertThat(pending.level()).isEqualTo(2);
    List<Long> heard = new ArrayList<>();
    Slams.route("test-publish", (Slams.Slam slam) -> heard.add(slam.id()));
    try {
      Slams.publish(new Slams.Slam(player, first, player.location(), NORTH_TO_SOUTH, 6, 1.25D, 2, 6D, List.of(target),
          null));
    } finally {
      Slams.route("test-publish", (Slams.Slam ignored) -> {
      });
    }
    assertThat(heard).containsExactly(first);
  }

  private void dig(BlockRef block) {
    adapt.post(new BlockBreakEvent(player, block, true, 0));
    world.set(block.x(), block.y(), block.z(), "air");
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("excavation", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("excavation"), registry.getSkill("stealth"),
        "Dredger")).isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("excavation")).getUpgrades().stream().filter(type::isInstance)
        .map(type::cast).findFirst().orElseThrow();
    if (level > 0) {
      profile.getData().getSkillLine("excavation").setAdaptation(upgrade, level);
    }
    return upgrade;
  }
}
