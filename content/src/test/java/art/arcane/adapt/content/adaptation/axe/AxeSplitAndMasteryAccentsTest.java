package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** What a player without the client sees when Shield Splitter splits a shield and when Armor Breaker or Hurler pays out. */
class AxeSplitAndMasteryAccentsTest {
  private static final Id OAK_PLANKS = Id.minecraft("oak_planks");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final Id STRIPPED_OAK_LOG = Id.minecraft("stripped_oak_log");
  private static final Id SCRAPE = Id.minecraft("item.axe.scrape");
  private static final Id SNOWBALL = Id.minecraft("snowball");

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
    axes = adapt.core().getAdaptServer().getSkillRegistry().getSkill("axes");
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
  void aSplitShieldFallsInTwoPlankHalvesWithAWoodenCrack() {
    learn(AxeShieldSplitter.class, 1);
    FakeLiving bearer = zombie(0.5D, 2.5D);
    bearer.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    bearer.setHandRaised(true);

    hit(bearer, 6D);

    assertThat(displays(OAK_PLANKS)).isEqualTo(2);
    assertThat(heard(Sounds.BLOCK_WOOD_BREAK)).isTrue();
    assertThat(heard(Sounds.ITEM_SHIELD_BREAK)).isFalse();
  }

  @Test
  void anUnraisedShieldShowsNoSplit() {
    learn(AxeShieldSplitter.class, 1);
    FakeLiving bearer = zombie(0.5D, 2.5D);
    bearer.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));

    hit(bearer, 6D);

    assertThat(displays(OAK_PLANKS)).isZero();
  }

  @Test
  void armorBreakersHarderHitGougesTheTarget() {
    AxeSunder sunder = learn(AxeSunder.class, 1);
    buy(ArmorBreaker.ID);
    FakeLiving target = zombie(0.5D, 2.5D);
    for (int i = 0; i < sunder.getMaxStacks(1); i++) {
      hit(target, 10D);
    }
    assertThat(heard(SCRAPE)).isFalse();
    int before = displays(IRON_BLOCK);

    hit(target, 10D);

    assertThat(heard(SCRAPE)).isTrue();
    assertThat(displays(IRON_BLOCK) - before).isEqualTo(2);
  }

  @Test
  void aFullShredWithoutArmorBreakerShowsNoGouge() {
    AxeSunder sunder = learn(AxeSunder.class, 1);
    FakeLiving target = zombie(0.5D, 2.5D);

    for (int i = 0; i <= sunder.getMaxStacks(1); i++) {
      hit(target, 10D);
    }

    assertThat(heard(SCRAPE)).isFalse();
    assertThat(displays(IRON_BLOCK)).isZero();
  }

  @Test
  void aHurlersThrowDrivesSplintersOutBehindTheShield() {
    splittingThrower();
    buy(Hurler.ID);

    AbilityHitLiving bearer = thrownAt(shieldBearer(0.5D, 8.5D));

    assertThat(displays(STRIPPED_OAK_LOG)).isEqualTo(3);
    assertThat(displays(OAK_PLANKS)).isEqualTo(2);
    assertThat(world.blockDisplays()).filteredOn((FakeWorld.DisplayRequest request) -> request.block().type().equals(STRIPPED_OAK_LOG))
        .allMatch((FakeWorld.DisplayRequest request) -> request.location().z() > bearer.location().z());
  }

  @Test
  void aThrownSplitWithoutHurlerDrivesNoSplinters() {
    splittingThrower();

    thrownAt(shieldBearer(0.5D, 8.5D));

    assertThat(displays(OAK_PLANKS)).isEqualTo(2);
    assertThat(displays(STRIPPED_OAK_LOG)).isZero();
  }

  private boolean heard(Id sound) {
    return player.heardSounds().contains(sound) || platform.fx().played(sound);
  }

  private int displays(Id block) {
    return (int) world.blockDisplays().stream().filter((FakeWorld.DisplayRequest request) -> request.block().type().equals(block))
        .count();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), axes, Masteries.group(axes, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = axes.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("axes").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void reload(ContentComponent component, String raw) {
    assertThat(ComponentHost.of(component).reloadConfigSnapshot(raw,
        data.resolve(component.getId().path().replace('/', '_') + ".toml").toFile(), false)).isTrue();
  }

  private void splittingThrower() {
    AxeThrowingAxe throwing = learn(AxeThrowingAxe.class, 1);
    reload(throwing, "cooldownMsBase = 0\n");
    learn(AxeShieldSplitter.class, 1);
  }

  private AbilityHitLiving shieldBearer(double x, double z) {
    AbilityHitLiving target = world.add(new AbilityHitLiving(adapt, learn(AxeThrowingAxe.class, 1), Id.minecraft("pillager"),
        new Loc(world, x, 61D, z)));
    target.trait(EntityTrait.MONSTER);
    target.trait(EntityTrait.ENEMY);
    target.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    target.setHandRaised(true);
    return target;
  }

  private AbilityHitLiving thrownAt(AbilityHitLiving target) {
    player.holding(FakeItem.tool("iron_axe", 250));
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef axe = thrownAxe();
    axe.teleport(target.location(), TeleportCause.PLUGIN);
    adapt.post(new ProjectileHitEvent(axe, target, null, null));
    platform.scheduler().advance(6);
    return target;
  }

  private ProjectileRef thrownAxe() {
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef projectile && SNOWBALL.equals(projectile.type()) && thrown.add(projectile.uuid())) {
        return projectile;
      }
    }
    throw new AssertionError("No axe was thrown");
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
