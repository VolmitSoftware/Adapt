package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AxesMasteriesTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> axes;
  private final Set<UUID> thrown = new HashSet<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Woodcutter", 0.5D, 61D, 0.5D);
    FakeItem axe = FakeItem.tool("iron_axe", 250);
    axe.setUnbreakable(true);
    player.holding(axe);
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    axes = registry.getSkill("axes");
    PlayerSkillLine line = profile.getData().getSkillLine("axes");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), axes)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void axesDeclaresFourMasteriesOverTwelveAdaptationsAndACapstone() {
    assertThat(axes.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Woodsman.ID, ArmorBreaker.ID, Hurler.ID, Ironbark.ID);
    assertThat(axes.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(axes, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> member.equals(AxeIrisFeller.ID) || axes.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(axes.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum()).isEqualTo(12);
    assertThat(Masteries.perk(axes, Masteries.group(axes, Woodsman.ID))).contains("+4 blocks");
    assertThat(Masteries.perk(axes, Masteries.group(axes, ArmorBreaker.ID))).contains("+15%", "4s");
    assertThat(Masteries.perk(axes, Masteries.group(axes, Hurler.ID))).contains("bonus damage");
    assertThat(Masteries.perk(axes, Masteries.group(axes, Ironbark.ID))).contains("+20%");
    assertThat(Masteries.capstoneText(axes)).contains("3 hits", "6s");
    assertThat(SkillHost.of(axes).masterworkPerk()).contains("3 axe hits", "4s");
  }

  @Test
  void woodsmanBringsTheLeavesDownWithASneakingFell() {
    buy(Woodsman.ID);
    learn(AxeWoodVeinminer.class, 1);
    plantTree();
    player.setSneaking(true);

    fellFrom(world.blockAt(3, 61, 3));
    platform.scheduler().advance(20);

    assertThat(world.blockAt(3, 64, 3).isAir()).isTrue();
    assertThat(world.blockAt(3, 67, 3).isAir()).isTrue();
    assertThat(world.blockAt(2, 66, 2).isAir()).isTrue();
  }

  @Test
  void aSneakingFellLeavesTheLeavesWithoutWoodsman() {
    learn(AxeWoodVeinminer.class, 1);
    plantTree();
    player.setSneaking(true);

    fellFrom(world.blockAt(3, 61, 3));
    platform.scheduler().advance(20);

    assertThat(world.blockAt(3, 64, 3).isAir()).isTrue();
    assertThat(world.blockAt(3, 67, 3).type()).isEqualTo(OAK_LEAVES);
  }

  @Test
  void woodsmanLetsTheLeafMinerReachFourBlocksFarther() {
    learn(AxeLeafVeinminer.class, 1);
    player.setSneaking(true);
    leafRow(0);
    fellFrom(world.blockAt(0, 70, 0));
    platform.scheduler().advance(20);
    assertThat(world.blockAt(12, 70, 0).isAir()).isTrue();
    assertThat(world.blockAt(14, 70, 0).type()).isEqualTo(OAK_LEAVES);

    buy(Woodsman.ID);
    leafRow(10);
    fellFrom(world.blockAt(0, 70, 10));
    platform.scheduler().advance(20);

    assertThat(world.blockAt(16, 70, 10).isAir()).isTrue();
    assertThat(world.blockAt(17, 70, 10).type()).isEqualTo(OAK_LEAVES);
  }

  @Test
  void armorBreakerMakesTheNextHitAfterAFullShredHarder() {
    AxeSunder sunder = learn(AxeSunder.class, 1);
    int full = sunder.getMaxStacks(1);
    double plain = afterFullShred(zombie(0.5D, 2.5D), full);

    buy(ArmorBreaker.ID);

    assertThat(afterFullShred(zombie(1.5D, 2.5D), full)).isCloseTo(plain * 1.15D, within(1.0E-9D));
  }

  @Test
  void armorBreakerAddsNothingBeforeTheShredIsFull() {
    AxeSunder sunder = learn(AxeSunder.class, 1);
    buy(ArmorBreaker.ID);
    FakeLiving target = zombie(0.5D, 2.5D);

    for (int i = 0; i < sunder.getMaxStacks(1) - 1; i++) {
      hit(target, 10D);
    }

    assertThat(hit(target, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void hurlerAddsShieldSplittersBonusDamageToAThrownAxeThatSplitsAShield() throws InterruptedException {
    AxeThrowingAxe throwing = splittingThrower();
    double plain = thrownAt(shieldBearer(throwing, 0.5D, 8.5D));
    Thread.sleep(300L);

    buy(Hurler.ID);

    assertThat(thrownAt(shieldBearer(throwing, 0.5D, 8.5D))).isGreaterThan(plain);
  }

  @Test
  void aThrownAxeSplitsAShieldForPlainDamageWithoutHurler() throws InterruptedException {
    AxeThrowingAxe throwing = splittingThrower();
    double first = thrownAt(shieldBearer(throwing, 0.5D, 8.5D));
    Thread.sleep(300L);

    assertThat(thrownAt(shieldBearer(throwing, 0.5D, 8.5D))).isEqualTo(first);
    assertThat(profile.getData().getStat("axe.shield-splitter.shields-broken")).isEqualTo(2D);
  }

  @Test
  void ironbarkSpendsTheBarkHeartsToWidenTheSmash() {
    AxeGroundSmash smash = learn(AxeGroundSmash.class, 1);
    AxeBarkHide bark = learn(AxeBarkHide.class, 1);
    buy(Ironbark.ID);
    double radius = smash.getRadius(smash.getLevelPercent(smash.getActiveLevel(player)));
    FakeLiving outside = zombie(0.5D, 0.5D + radius * 1.1D);
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(1, System.currentTimeMillis(), false));
    player.setAbsorption(4D);

    smash();

    assertThat(outside.damageTaken()).isGreaterThan(0D);
    assertThat(player.absorption()).isZero();
  }

  @Test
  void aSmashKeepsItsRadiusAndTheBarkWithoutIronbark() {
    AxeGroundSmash smash = learn(AxeGroundSmash.class, 1);
    AxeBarkHide bark = learn(AxeBarkHide.class, 1);
    double radius = smash.getRadius(smash.getLevelPercent(smash.getActiveLevel(player)));
    FakeLiving outside = zombie(0.5D, 0.5D + radius * 1.1D);
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(1, System.currentTimeMillis(), false));
    player.setAbsorption(4D);

    smash();

    assertThat(outside.damageTaken()).isZero();
    assertThat(player.absorption()).isEqualTo(4D);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndKeepsTheChainAcrossALongerGap() throws InterruptedException {
    reload(axes, "masterworkChainMillis = 100\ncapstoneChainMillis = 5000\n");
    assertThat(Masteries.buyCapstone(profile.getData(), axes)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    assertThat(heavyBlowAfterGaps(zombie(0.5D, 2.5D))).isFalse();

    capstone();

    assertThat(heavyBlowAfterGaps(zombie(1.5D, 2.5D))).isTrue();
  }

  @Test
  void theCapstoneLaunchLeavesArmorFullyShredded() {
    AxeSunder sunder = find(AxeSunder.class);
    FakeLiving plain = zombie(0.5D, 2.5D);
    chain(plain);
    assertThat(plain.attributeValue(Attributes.ARMOR)).isEqualTo(4D);

    capstone();
    FakeLiving launched = zombie(1.5D, 2.5D);
    chain(launched);

    assertThat(launched.attributeValue(Attributes.ARMOR))
        .isCloseTo(4D - sunder.getMaxStacks(1) * sunder.getShredPerStack(1), within(1.0E-9D));
  }

  @Test
  void anUnmasterworkTakesTheMasteriesAndTheCapstoneBackAndReturnsTheirKnowledge() {
    PlayerSkillLine line = profile.getData().getSkillLine("axes");
    long before = line.getKnowledge();
    capstone();
    assertThat(line.getKnowledge()).isEqualTo(before - 110L);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("axes"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(line.getKnowledge()).isEqualTo(before);
    assertThat(profile.getData().hasMastery(Hurler.ID)).isFalse();
    assertThat(profile.getData().hasCapstone(Id.adapt("axes"))).isFalse();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), axes, Masteries.group(axes, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Woodsman.ID);
    buy(ArmorBreaker.ID);
    buy(Hurler.ID);
    buy(Ironbark.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), axes)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A find(Class<A> type) {
    return axes.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = find(type);
    profile.getData().getSkillLine("axes").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void reload(ContentComponent component, String raw) {
    assertThat(ComponentHost.of(component).reloadConfigSnapshot(raw,
        data.resolve(component.getId().path().replace('/', '_') + ".toml").toFile(), false)).isTrue();
  }

  private double afterFullShred(FakeLiving target, int full) {
    for (int i = 0; i < full; i++) {
      hit(target, 10D);
    }
    return hit(target, 10D).damage();
  }

  private boolean heavyBlowAfterGaps(FakeLiving target) throws InterruptedException {
    hit(target, 2D);
    Thread.sleep(150L);
    hit(target, 2D);
    Thread.sleep(150L);
    hit(target, 2D);
    platform.scheduler().advance(2);
    return target.velocity().y() > 0D;
  }

  private void chain(FakeLiving target) {
    hit(target, 2D);
    hit(target, 2D);
    hit(target, 2D);
    platform.scheduler().advance(2);
  }

  private void throwAxe() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    assertThat(player.inventory().mainHand().isEmpty()).isTrue();
  }

  private double thrownAt(AbilityHitLiving target) {
    player.holding(FakeItem.tool("iron_axe", 250));
    throwAxe();
    ProjectileRef axe = thrownAxe();
    axe.teleport(target.location(), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(axe, target, null, null));
    platform.scheduler().advance(6);
    return target.damageTaken();
  }

  private ProjectileRef thrownAxe() {
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef projectile && SNOWBALL.equals(projectile.type()) && thrown.add(projectile.uuid())) {
        return projectile;
      }
    }
    throw new AssertionError("No axe was thrown");
  }

  /** Learns Throwing Axe with no cooldown and Shield Splitter. */
  private AxeThrowingAxe splittingThrower() {
    AxeThrowingAxe throwing = learn(AxeThrowingAxe.class, 1);
    reload(throwing, "cooldownMsBase = 0\n");
    learn(AxeShieldSplitter.class, 1);
    return throwing;
  }

  private AbilityHitLiving shieldBearer(Adaptation<?> probe, double x, double z) {
    AbilityHitLiving target = world.add(new AbilityHitLiving(adapt, probe, Id.minecraft("pillager"), new Loc(world, x, 61D, z)));
    target.trait(EntityTrait.MONSTER);
    target.trait(EntityTrait.ENEMY);
    target.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    target.setHandRaised(true);
    return target;
  }

  private void smash() {
    player.setOnGround(false);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setOnGround(true);
    adapt.post(new PlayerMoveEvent(player, player.location().add(0D, 1D, 0D), player.location()));
    platform.scheduler().advance(10);
  }

  private void plantTree() {
    for (int y = 61; y <= 66; y++) {
      world.set(3, y, 3, "oak_log");
    }
    for (int x = 2; x <= 4; x++) {
      for (int z = 2; z <= 4; z++) {
        world.set(x, 67, z, "oak_leaves");
        if (x != 3 || z != 3) {
          world.set(x, 66, z, "oak_leaves");
        }
      }
    }
  }

  private void leafRow(int z) {
    for (int x = 0; x <= 20; x++) {
      world.set(x, 70, z, "oak_leaves");
    }
  }

  private void fellFrom(BlockRef base) {
    adapt.post(new BlockBreakEvent(player, base, true, 0));
    world.set(base.x(), base.y(), base.z(), "air");
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.ARMOR, 4D);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
