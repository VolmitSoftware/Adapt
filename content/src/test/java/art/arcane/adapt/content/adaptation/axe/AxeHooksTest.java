package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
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
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks the base Axes adaptations give the pair abilities. */
class AxeHooksTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id YIELD = Id.adapt("test/yield");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final AtomicBoolean live = new AtomicBoolean(true);

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Reaver", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_axe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    live.set(false);
    AxeThrow.yieldTo(YIELD, null);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sunderStackAddsOneAndStacksReadsIt() {
    learn(AxeSunder.ID, 1);
    FakeLiving target = zombie(0.5D, 2.5D);

    assertThat(AxeSunder.stack(player, target)).isEqualTo(1);
    assertThat(AxeSunder.stack(player, target)).isEqualTo(2);
    assertThat(AxeSunder.stacks(target)).isEqualTo(2);
    assertThat(AxeSunder.of(registry.getSkill("axes"))).isNotNull();
  }

  @Test
  void disableLowersARaisedShieldOnly() {
    learn(AxeShieldSplitter.ID, 1);
    FakeLiving guard = zombie(0.5D, 2.5D);
    assertThat(AxeShieldSplitter.disable(player, guard, 60)).isFalse();

    guard.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    guard.setHandRaised(true);

    assertThat(AxeShieldSplitter.disable(player, guard, 60)).isTrue();
    assertThat(guard.isHandRaised()).isFalse();
  }

  @Test
  void chainHitsNeedTheMasterworkAndAHeavyBlowLandsOnDemand() {
    SkillAxes axes = (SkillAxes) registry.getSkill("axes");
    FakeLiving target = zombie(0.5D, 2.5D);

    assertThat(axes.countChainHit(player, target)).isFalse();
    axes.landHeavyBlow(player, target);
    platform.scheduler().advance(2);

    assertThat(axes.heavyBlow(player, target)).isTrue();
    assertThat(target.velocity().y()).isPositive();
  }

  @Test
  void contributeShareSetsEachArcTargetsShare() {
    learn(AxeCleave.ID, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);
    AxeCleave.contributeShare(Id.adapt("test/share"), (PlayerRef p, LivingRef target, double base) -> live.get() ? 1D : base);

    hit(primary, 10D);
    platform.scheduler().advance(4);

    assertThat(bystander.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void primaryIsTheSwingOfAnAxeInHand() {
    FakeLiving target = zombie(0.5D, 2.5D);
    EntityDamageByEntityEvent swing = new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 5D, false, FinalDamage.IDENTITY);

    assertThat(AxeSwings.primary(swing)).isTrue();
    player.holding(FakeItem.of("stick"));
    assertThat(AxeSwings.primary(swing)).isFalse();
  }

  @Test
  void smashSparesWhatIncludeRejects() {
    Adaptation<?> owner = registry.getAdaptation(AxeGroundSmash.ID);
    FakeLiving kept = zombie(0.5D, 2.5D);
    FakeLiving spared = zombie(-1.5D, 0.5D);
    List<LivingRef> struck = new ArrayList<>();
    AxeSmash smash = new AxeSmash(owner, (PlayerRef p, List<LivingRef> hits) -> {
    });

    smash.smash(player, player.location(), 4D, 6D, 2D, 0.5D, false, UnaryOperator.identity(),
        (LivingRef target) -> target != spared, struck::addAll);
    platform.scheduler().advance(4);

    assertThat(struck).containsExactly(kept);
    assertThat(spared.damageTaken()).isZero();
    assertThat(kept.damageTaken()).isPositive();
  }

  @Test
  void smashWithIncludeAloneDamagesOnlyThoseItAccepts() {
    Adaptation<?> owner = registry.getAdaptation(AxeGroundSmash.ID);
    FakeLiving spared = zombie(0.5D, 2.5D);
    AxeSmash smash = new AxeSmash(owner, (PlayerRef p, List<LivingRef> hits) -> {
    });

    smash.smash(player, player.location(), 4D, 6D, 2D, 0.5D, false, UnaryOperator.identity(),
        (LivingRef target) -> target != spared);
    smash.applyImpact(player, player.location(), 4D, 6D, 2D, 0.5D, false, (LivingRef target) -> false, null);
    platform.scheduler().advance(4);

    assertThat(spared.damageTaken()).isZero();
  }

  @Test
  void yieldToHoldsTheThrowGestureWhileItsRuleHolds() {
    learn(AxeThrowingAxe.ID, 1);
    AxeThrow.yieldTo(YIELD, (PlayerRef p) -> live.get());

    click();
    assertThat(thrown()).isNull();

    AxeThrow.yieldTo(YIELD, null);
    player.setSneaking(true);
    click();
    ProjectileRef axe = thrown();
    assertThat(axe).isNotNull();
    assertThat(AxeThrow.inFlight(player.uuid())).isTrue();
    assertThat(AxeThrow.thrownSneaking(player.uuid(), axe.uuid())).isTrue();
  }

  private void click() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private ProjectileRef thrown() {
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef projectile && SNOWBALL.equals(projectile.type()) && projectile.isValid()) {
        return projectile;
      }
    }
    return null;
  }

  private void learn(Id id, int level) {
    profile.getData().getSkillLine("axes").setAdaptation(registry.getAdaptation(id), level);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.ARMOR, 4D);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void turnRotatesByAtMostTheLimitAndKeepsTheSpeed() {
    Vec3 turned = AxeThrow.turn(new Vec3(2D, 0D, 0D), new Vec3(0D, 0D, 5D), 30D);

    assertThat(turned.length()).isCloseTo(2D, within(1.0E-9D));
    assertThat(Math.toDegrees(Math.acos(turned.normalize().x()))).isCloseTo(30D, within(1.0E-6D));
    assertThat(turned.z()).isPositive();
  }

  @Test
  void turnSnapsOntoATargetWithinTheLimit() {
    Vec3 turned = AxeThrow.turn(new Vec3(1D, 0D, 0D), new Vec3(1D, 0D, 0.1D), 30D);

    assertThat(turned.normalize().z()).isCloseTo(new Vec3(1D, 0D, 0.1D).normalize().z(), within(1.0E-9D));
  }

  @Test
  void shredFullyFillsSunderToItsCap() {
    learn(AxeSunder.ID, 1);
    FakeLiving target = zombie(0.5D, 2.5D);
    AxeSunder sunder = AxeSunder.of(registry.getSkill("axes"));

    AxeSunder.shredFully(registry.getSkill("axes"), player, target);

    assertThat(AxeSunder.stacks(target)).isEqualTo(sunder.getMaxStacks(1));
  }

  @Test
  void scanWoodFindsTheTrunkAndBreakAllFellsIt() {
    learn(AxeWoodVeinminer.ID, 1);
    for (int y = 61; y <= 64; y++) {
      world.set(3, y, 3, "oak_log");
    }
    Adaptation<?> owner = registry.getAdaptation(AxeWoodVeinminer.ID);
    BlockRef base = world.blockAt(3, 61, 3);

    Set<BlockRef> logs = AxeFelling.scanWood(owner, player, base, 8, 16);
    assertThat(logs).hasSize(4);
    AxeFelling.breakAll(owner, player, base, Id.minecraft("oak_log"), logs);
    platform.scheduler().advance(10);

    assertThat(world.blockAt(3, 64, 3).type()).isNotEqualTo(Id.minecraft("oak_log"));
  }

  @Test
  void cleaveArcTargetsFindsTheCreaturesBesideThePrimary() {
    learn(AxeCleave.ID, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving beside = zombie(1.0D, 3.0D);
    FakeLiving far = zombie(0.5D, 20.5D);
    AxeCleaveArc arc = new AxeCleaveArc(registry.getAdaptation(AxeCleave.ID), () -> false);

    List<LivingRef> found = arc.targets(player, primary, 3D, 90D, 8, false, false);

    assertThat(found).contains(beside).doesNotContain(primary, far);
  }
}
