package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChronosMasteriesTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> chronos;
  private FakeFields fields;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    chronos = registry.getSkill("chronos");
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), chronos)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    if (fields != null) {
      fields.close();
      AdaptPorts.uninstall(TimePort.class);
    }
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void chronosDeclaresThreeMasteriesOverTenAdaptationsAndACapstone() {
    assertThat(chronos.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Backstep.ID, BorrowedHours.ID, StillPoint.ID);
    assertThat(chronos.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(chronos, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> chronos.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(chronos.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(10);
    assertThat(Masteries.perk(chronos, Masteries.group(chronos, Backstep.ID))).contains("3s");
    assertThat(Masteries.perk(chronos, Masteries.group(chronos, BorrowedHours.ID))).contains("for 10s");
    assertThat(Masteries.perk(chronos, Masteries.group(chronos, StillPoint.ID))).contains("add 2 Aberrant Touch stacks");
    assertThat(Masteries.capstoneText(chronos)).contains("10 blocks", "4s", "was 8 and 3s");
  }

  @Test
  void theCriticalHitRescuesFromHistoryWithoutConsumingBottleTime() {
    ChronosRewind rescue = learn(ChronosRewind.class, 1);
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(180));
    player.setHealth(20);
    player.setFoodLevel(20);
    rescue.onTick();
    player.moveTo(new Loc(world, 4.5, 61, 0.5));
    var hit = adapt.post(new EntityDamageEvent(player, DamageCause.MAGIC, Id.minecraft("magic"), 16, FinalDamage.IDENTITY));
    assertThat(hit.isCancelled()).isFalse();
    player.setHealth(4);
    platform.scheduler().advance(4);
    assertThat(player.health()).isEqualTo(20);
    assertThat(player.location().x()).isEqualTo(0.5);
    assertThat(player.foodLevel()).isEqualTo(14);
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(180);
  }

  @Test
  void aFieldChargesOnlyTheAffordableExtensionOnceAndARefusedCastCostsNothing() {
    ChronosTimeInABottle bottle = learn(ChronosTimeInABottle.class, 1);
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(90));
    var tier = ChronosTimeInABottle.Extension.FOUR;
    assertThat(PlayerPreferences.label(PlayerPreferences.ownerKey(bottle), ChronosTimeInABottle.EXTENSION, tier)
        .resolve()).contains("180s");
    assertThat(PlayerPreferences.set(bottle, profile, ChronosTimeInABottle.EXTENSION, tier)).isTrue();
    touchAndField();
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(6);
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(90));
    player.holding(FakeItem.of("amethyst_shard"));
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(90);
  }

  @Test
  void aCastInFrontOfAMobWhichPaperPostsAsADeniedBlockClickOpensTheFieldToo() {
    learn(ChronosStasisField.class, 1);
    player.holding(FakeItem.of("amethyst_shard"));
    player.setSneaking(true);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), world.blockAt(0, 60, 3), BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void theBombBuysFourExtraSecondsOnceOnImpact() {
    realFields();
    ChronosTimeBomb bomb = learn(ChronosTimeBomb.class, 1);
    ChronosTimeInABottle bottle = learn(ChronosTimeInABottle.class, 1);
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(360));
    assertThat(PlayerPreferences.set(bottle, profile, ChronosTimeInABottle.EXTENSION,
        ChronosTimeInABottle.Extension.FOUR)).isTrue();
    var item = ChronoTimeBombItem.withData();
    FakeProjectile potion = new FakeProjectile(Id.minecraft("lingering_potion"), player.location());
    potion.setShooter(player);
    potion.setItem(item);
    adapt.post(new ProjectileLaunchEvent(potion));
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(360);
    FakeEntity cloud = world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), player.location()));
    adapt.post(new LingeringPotionSplashEvent(potion, item, cloud));
    adapt.post(new LingeringPotionSplashEvent(potion, item, cloud));
    assertThat(fields.opened()).hasSize(1);
    int base = bomb.getConfig().baseDurationTicks + (bomb.getActiveLevel(player) - 1) * bomb.getConfig().durationPerLevelTicks;
    assertThat(fields.opened().get(0).spec().lifetimeTicks()).isEqualTo(base + 80);
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(180);
  }

  @Test
  void backstepTakesAPressRightAfterARewindBackWhereYouWere() {
    buy(Backstep.ID);
    learn(ChronosRewind.class, 1);

    press();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    press();
    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    press();

    assertThat(player.location().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aPressRightAfterARewindStaysPutWithoutBackstep() {
    learn(ChronosRewind.class, 1);

    press();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    press();
    press();

    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void backstepClosesOnceItsWindowHasPassed() throws InterruptedException {
    buy(Backstep.ID);
    ChronosRewind rewind = learn(ChronosRewind.class, 1);
    rewind.getConfig().backstepWindowMillis = 40L;

    press();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    press();
    Thread.sleep(80L);
    press();

    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void borrowedHoursMakesDejaVuAbsorbAnUnfamiliarDamageTypeAfterASave() {
    buy(BorrowedHours.ID);

    assertThat(unfamiliarHitAfterASave().damage()).isLessThan(4D);
  }

  @Test
  void dejaVuLetsAnUnfamiliarDamageTypeThroughAfterASaveWithoutBorrowedHours() {
    assertThat(unfamiliarHitAfterASave().damage()).isEqualTo(4D);
  }

  @Test
  void stillPointAddsTwoStacksToAMobInsideYourField() {
    buy(StillPoint.ID);
    touchAndField();
    FakeLiving zombie = zombie(2.5D);

    touch(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aHitInsideYourFieldAddsOneStackWithoutStillPoint() {
    touchAndField();
    FakeLiving zombie = zombie(2.5D);

    touch(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isZero();
  }

  @Test
  void stillPointAddsOneStackToAMobOutsideTheField() {
    buy(StillPoint.ID);
    touchAndField();
    player.moveTo(new Loc(world, 30.5D, 61D, 0.5D));
    FakeLiving zombie = zombie(31.5D);

    touch(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isZero();
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndStopsTheClockOverTenBlocksForFourSeconds() {
    assertThat(Masteries.buyCapstone(profile.getData(), chronos)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    realFields();
    capstone();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    assertThat(((SkillChronos) chronos).stopTheClock(player)).isTrue();

    FakeFields.Opened field = fields.opened().get(fields.opened().size() - 1);
    assertThat(field.spec().radius()).isEqualTo(10D);
    assertThat(field.spec().lifetimeTicks()).isEqualTo(80 * ChronosStasis.EXTEND_ROOM);
  }

  @Test
  void stopTheClockKeepsEightBlocksForThreeSecondsWithoutTheCapstone() {
    realFields();
    buy(Backstep.ID);
    buy(BorrowedHours.ID);
    buy(StillPoint.ID);
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    assertThat(((SkillChronos) chronos).stopTheClock(player)).isTrue();

    FakeFields.Opened field = fields.opened().get(fields.opened().size() - 1);
    assertThat(field.spec().radius()).isEqualTo(8D);
    assertThat(field.spec().lifetimeTicks()).isEqualTo(60 * ChronosStasis.EXTEND_ROOM);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), chronos, Masteries.group(chronos, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Backstep.ID);
    buy(BorrowedHours.ID);
    buy(StillPoint.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), chronos)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = chronos.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("chronos").setAdaptation(adaptation, level);
    return adaptation;
  }

  /** The Chronos Trigger as vanilla binds it: sneak and swap hands. */
  private void press() {
    player.setSneaking(true);
    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
    player.setSneaking(false);
  }

  /** Learns Borrowed Time and Hourglass Guard, then takes a plain hit so Borrowed Time holds part of it as debt. */
  /** A lethal hit Hourglass Guard turns away, then a fire hit Deja Vu has not seen before. */
  private EntityDamageEvent unfamiliarHitAfterASave() {
    learn(ChronosHourglassGuard.class, 1).getConfig().invulnerabilityMillis = 0L;
    learn(ChronosDejaVu.class, 1);
    player.setHealth(2D);
    adapt.post(new EntityDamageEvent(player, DamageCause.MAGIC, Id.minecraft("magic"), 500D, FinalDamage.IDENTITY));
    assertThat(player.health()).isPositive();
    return adapt.post(new EntityDamageEvent(player, DamageCause.FIRE, Id.minecraft("in_fire"), 4D, FinalDamage.IDENTITY));
  }

  /** Learns Aberrant Touch with no cooldown or hunger and casts a level 1 Stasis Field where the player stands. */
  private ChronosAberrantTouch touchAndField() {
    ChronosAberrantTouch touch = learn(ChronosAberrantTouch.class, 1);
    touch.getConfig().cooldownMillis = 0L;
    touch.getConfig().hungerCost = 0D;
    learn(ChronosStasisField.class, 1);
    player.holding(FakeItem.of("amethyst_shard"));
    player.setSneaking(true);
    PlayerInteractEvent cast = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    player.setSneaking(false);
    assertThat(cast.useItem()).isEqualTo(UseResult.DENY);
    player.holding(FakeItem.tool("iron_sword", 250));
    return touch;
  }

  private void touch(FakeLiving target) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    assertThat(target.effect(SLOWNESS)).isNotNull();
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  /** Stands in for a modded server, where Stop the Clock opens a real field whose spec shows its reach and time. */
  private void realFields() {
    fields = FakeFields.install();
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }
    });
  }
}
