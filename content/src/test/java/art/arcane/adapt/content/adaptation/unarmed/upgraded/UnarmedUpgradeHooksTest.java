package art.arcane.adapt.content.adaptation.unarmed.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFists;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrab;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHands;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class UnarmedUpgradeHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class, SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void everyFinisherSubscriptionIsToldAndCancelledOnesAreNot() {
    mutate();
    UnbrokenCombo combo = learn(UnbrokenCombo.class, 1);
    profile.getData().getPreferences().set("adapt:unarmed/disarm", "enabled", "OFF");
    List<String> told = new ArrayList<>();
    Subscription pair = UnbrokenCombo.onFinisher("test-pair", (PlayerRef p, EntityDamageByEntityEvent hit) -> told.add("pair"));
    Subscription stacked = UnbrokenCombo.onFinisher("test-stacked",
        (PlayerRef p, EntityDamageByEntityEvent hit, int stacks) -> told.add("stacked:" + stacks));
    Subscription anonymous = UnbrokenCombo.onFinisher((PlayerRef p, EntityDamageByEntityEvent hit, int stacks) -> told.add("anon"));
    Subscription gone = UnbrokenCombo.onFinisher("test-gone", (PlayerRef p, EntityDamageByEntityEvent hit) -> told.add("gone"));
    gone.cancel();
    FakeLiving target = platform.world().add(zombie(2.5D));
    for (int i = 0; i < combo.getMaxStacks(1); i++) {
      punch(target, 1D);
    }
    player.setSneaking(true);

    punch(target, 1D);
    pair.cancel();
    stacked.cancel();
    anonymous.cancel();

    assertThat(told).containsExactlyInAnyOrder("pair", "stacked:" + combo.getMaxStacks(1), "anon");
  }

  @Test
  void aGrabPredicateDecidesWhichMainHandMayGrab() {
    mutate();
    SeismicThrow seismic = learn(SeismicThrow.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));
    player.holding(FakeItem.tool("iron_axe", 0));

    assertThat(seismic.grab.grab(player, target, (ItemRef hand) -> false)).isFalse();
    assertThat(seismic.grab.held(player)).isNull();
    assertThat(seismic.grab.grab(player, target, (ItemRef hand) -> hand.type().equals(Id.minecraft("iron_axe")))).isTrue();
    assertThat(seismic.grab.held(player)).isNotNull();
    assertThat(seismic.held(player.uuid())).isEqualTo(target);
  }

  @Test
  void seizeGrabsAtTheGivenLevelAndNeedsALevel() {
    mutate();
    SeismicThrow seismic = learn(SeismicThrow.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));

    assertThat(seismic.grab.seize(player, target, 0)).isFalse();
    assertThat(seismic.grab.seize(player, target, 1)).isTrue();
    assertThat(seismic.held(player.uuid())).isEqualTo(target);
  }

  @Test
  void seismicGrabHoldsWithoutTheTriggerAndNeedsTheUpgrade() {
    mutate();
    SeismicThrow seismic = upgrade(SeismicThrow.class);
    FakeLiving target = platform.world().add(zombie(2.5D));

    assertThat(seismic.grab(player, target, 40)).isFalse();
    learn(SeismicThrow.class, 1);
    assertThat(seismic.grab(player, target, 40)).isTrue();
    assertThat(seismic.held(player.uuid())).isEqualTo(target);
  }

  @Test
  void aHurlThrowsTheHeldCreatureWithTheGivenForceAndNeedsTheUpgrade() {
    mutate();
    SeismicThrow seismic = upgrade(SeismicThrow.class);
    FakeLiving target = platform.world().add(zombie(2.5D));
    assertThat(seismic.hurl(player, target, 2D)).isFalse();
    learn(SeismicThrow.class, 1);
    assertThat(seismic.grab(player, target, 40)).isTrue();
    List<Vec3> launches = new ArrayList<>();
    Subscription hurls = SeismicThrow.onHurl((PlayerRef p, LivingRef hurled, Vec3 velocity) -> launches.add(velocity));

    boolean thrown = seismic.hurl(player, target, 2D);
    hurls.cancel();

    assertThat(thrown).isTrue();
    assertThat(launches).hasSize(1);
    assertThat(seismic.held(player.uuid())).isNull();
  }

  @Test
  void aLandedThrowWaveReportsTheLandingPointAndWhomItPushed() {
    mutate();
    learn(SeismicThrow.class, 1);
    FakeLiving thrown = platform.world().add(zombie(2.5D));
    thrown.setOnGround(true);
    FakeLiving bystander = platform.world().add(zombie(4.5D));
    List<Integer> pushed = new ArrayList<>();
    List<Loc> landings = new ArrayList<>();
    Subscription listener = SeismicThrow.onThrow(new SeismicThrow.ThrowListener() {
      @Override
      public void landed(PlayerRef p, LivingRef landedThrown, Loc at, List<LivingRef> hit) {
        landings.add(at);
        pushed.add(hit.size());
      }
    });

    player.setSneaking(true);
    punch(thrown, 1D);
    punch(thrown, 1D);
    thrown.setOnGround(false);
    platform.scheduler().advance(2);
    thrown.moveTo(new Loc(platform.world(), 3.5D, 61D, 0.5D));
    thrown.setOnGround(true);
    platform.scheduler().advance(4);
    listener.cancel();

    assertThat(bystander.velocity().x()).isPositive();
    assertThat(pushed).containsExactly(1);
    assertThat(landings).hasSize(1);
  }

  @Test
  void titanFistsPunchDamageIsZeroUnlearnedAndTheFistDamageWhenLearned() {
    mutate();
    TitanFists titan = upgrade(TitanFists.class);
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);

    assertThat(titan.punchDamage(player)).isZero();
    assertThat(UnarmedFists.punchDamage(player)).isEqualTo(1D);

    profile.getData().getSkillLine("unarmed").setAdaptation(titan, 1);

    assertThat(titan.punchDamage(player)).isCloseTo(titan.damage(1D, 0D, 1), within(1.0E-9D));
    assertThat(UnarmedFists.punchDamage(player)).isCloseTo(titan.damage(1D, 0D, 1), within(1.0E-9D));
  }

  @Test
  void aToolAFistMayHoldKeepsTitanFistsPunching() {
    mutate();
    learn(TitanFists.class, 1);
    player.holding(FakeItem.tool("iron_sword", 0));
    FakeLiving target = platform.world().add(zombie(2.5D));
    double withTool = punch(target, 1D).damage();

    Subscription accepted = UnarmedHands.acceptFist(Id.adapt("test/titan_sword"), (p, item) -> true);
    double accepting = punch(platform.world().add(zombie(3.5D)), 1D).damage();
    accepted.cancel();

    assertThat(withTool).isEqualTo(1D);
    assertThat(accepting).isGreaterThan(1D);
  }

  @Test
  void setStacksSetsTheLiveComboAndTheBonusFollowsIt() {
    mutate();
    UnbrokenCombo combo = upgrade(UnbrokenCombo.class);
    combo.setStacks(player, 3);
    assertThat(combo.stacks(player)).isZero();
    assertThat(combo.bonus(player)).isZero();

    profile.getData().getSkillLine("unarmed").setAdaptation(combo, 1);
    combo.setStacks(player, 3);
    assertThat(combo.stacks(player)).isEqualTo(3);
    assertThat(combo.bonus(player)).isCloseTo(3 * combo.getDamagePerStack(1), within(1.0E-9D));
    combo.setStacks(player, 999);
    assertThat(combo.stacks(player)).isEqualTo(combo.getMaxStacks(1));
    combo.setStacks(player, 0);
    assertThat(combo.stacks(player)).isZero();
  }

  @Test
  void aCountedHitAddsAStackSlowsAndReturnsItsShare() {
    mutate();
    UnbrokenCombo combo = upgrade(UnbrokenCombo.class);
    FakeLiving target = platform.world().add(zombie(2.5D));
    assertThat(combo.countHit(player, target, 0.5D)).isZero();

    profile.getData().getSkillLine("unarmed").setAdaptation(combo, 1);
    double first = combo.countHit(player, target, 0.5D);
    double second = combo.countHit(player, target, 0.5D);

    assertThat(first).isCloseTo(combo.getDamagePerStack(1) * 0.5D, within(1.0E-9D));
    assertThat(second).isCloseTo(2 * combo.getDamagePerStack(1) * 0.5D, within(1.0E-9D));
    assertThat(combo.stacks(player)).isEqualTo(2);
    assertThat(target.effect(Id.minecraft("slowness"))).isNotNull();
  }

  @Test
  void anExcusedSwingKeepsTheComboThroughAMiss() {
    mutate();
    UnbrokenCombo combo = learn(UnbrokenCombo.class, 1);
    long window = combo.getComboWindowMillis(1);
    int max = combo.getMaxStacks(1);

    combo.combo.open(player, 3, max, window, System.currentTimeMillis() - 1000L);
    swing();
    assertThat(combo.stacks(player)).isEqualTo(2);

    combo.combo.open(player, 3, max, window, System.currentTimeMillis() - 1000L);
    combo.excuseSwing(player);
    swing();
    assertThat(combo.stacks(player)).isEqualTo(3);
  }

  @Test
  void finisherAtAddsTheScaledFinisherWithoutSpendingOrMarkingIt() {
    mutate();
    UnbrokenCombo combo = learn(UnbrokenCombo.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));
    combo.setStacks(player, 2);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);

    combo.finisherAt(player, target, hit, 4, 0.5D);

    assertThat(hit.damage()).isCloseTo(1D + (4 * combo.getFinisherDamagePerStack(1) * 0.5D), within(1.0E-9D));
    assertThat(target.effect(Id.minecraft("weakness"))).isNotNull();
    assertThat(combo.finished(player, hit)).isFalse();
    assertThat(combo.stacks(player)).isEqualTo(2);
    assertThat(UnbrokenCombo.finish(player, target, true)).isTrue();
  }

  @Test
  void readyFinisherClearsTheFinisherCooldown() {
    mutate();
    learn(UnbrokenCombo.class, 1);
    UnbrokenCombo combo = upgrade(UnbrokenCombo.class);
    FakeLiving target = platform.world().add(zombie(2.5D));

    assertThat(UnbrokenCombo.finish(player, target, false)).isTrue();
    assertThat(UnbrokenCombo.finish(player, target, false)).isFalse();
    combo.readyFinisher(player);
    assertThat(UnbrokenCombo.finish(player, target, false)).isTrue();
  }

  @Test
  void theHitThatReachesTheTopStackTellsTheMaxedListenersOnce() {
    mutate();
    UnbrokenCombo combo = learn(UnbrokenCombo.class, 1);
    Id key = Id.adapt("test/maxed");
    List<LivingRef> maxed = new ArrayList<>();
    UnbrokenCombo.onMaxed(key, (PlayerRef p, LivingRef victim) -> maxed.add(victim));
    FakeLiving target = platform.world().add(zombie(2.5D));
    combo.setStacks(player, combo.getMaxStacks(1) - 1);

    punch(target, 1D);
    punch(target, 1D);
    UnbrokenCombo.onMaxed(key, (PlayerRef p, LivingRef victim) -> {
    });

    assertThat(maxed).containsExactly(target);
  }

  @Test
  void seismicForceGrowsWithLevel() {
    SeismicThrow seismic = upgrade(SeismicThrow.class);

    assertThat(seismic.getForce(1)).isCloseTo(seismic.getConfig().forceBase + seismic.getConfig().forcePerLevel, within(1.0E-9D));
    assertThat(seismic.getForce(3)).isGreaterThan(seismic.getForce(1));
  }

  @Test
  void aShockwaveAtAPointSparesThePlayerAndTheSkippedAndNeedsTheUpgrade() {
    mutate();
    SeismicThrow seismic = upgrade(SeismicThrow.class);
    FakeLiving struck = platform.world().add(zombie(2.5D));
    FakeLiving skipped = platform.world().add(zombie(1.5D));
    Loc at = new Loc(platform.world(), 0.5D, 61D, 0.5D);
    seismic.shockwave(player, at, 1D, Set.of(skipped.uuid()));
    assertThat(struck.damageTaken()).isZero();

    profile.getData().getSkillLine("unarmed").setAdaptation(seismic, 1);
    seismic.shockwave(player, at, 1D, Set.of(skipped.uuid()));
    platform.scheduler().advance(2);

    assertThat(struck.damageTaken()).isCloseTo(seismic.getWaveDamage(1), within(1.0E-9D));
    assertThat(struck.velocity().x()).isPositive();
    assertThat(skipped.damageTaken()).isZero();
    assertThat(player.damageTaken()).isZero();
  }

  @Test
  void aShockwaveAtATargetSparesItAndScalesItsDamage() {
    mutate();
    SeismicThrow seismic = upgrade(SeismicThrow.class);
    FakeLiving center = platform.world().add(zombie(4.5D));
    FakeLiving near = platform.world().add(zombie(5.5D));
    seismic.shockwaveAt(player, center, 0, 1D);
    assertThat(near.damageTaken()).isZero();

    seismic.shockwaveAt(player, center, 1, 0.5D);
    platform.scheduler().advance(2);

    assertThat(near.damageTaken()).isCloseTo(seismic.getWaveDamage(1) * 0.5D, within(1.0E-9D));
    assertThat(center.damageTaken()).isZero();
  }

  @Test
  void aSneakGrabAndThrowTellTheGrabHurlAndThrowWatchers() {
    mutate();
    learn(SeismicThrow.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));
    List<String> told = new ArrayList<>();
    Subscription grabs = SeismicThrow.onGrab(new SeismicThrow.GrabListener() {
      @Override
      public void grabbed(PlayerRef p, LivingRef grabbed) {
        told.add("grabbed");
      }

      @Override
      public void released(PlayerRef p, LivingRef released, boolean thrown) {
        told.add("released:" + thrown);
      }
    });
    List<Vec3> launches = new ArrayList<>();
    Subscription hurls = SeismicThrow.onHurl((PlayerRef p, LivingRef hurled, Vec3 velocity) -> launches.add(velocity));
    List<UnarmedHolds.Release> causes = new ArrayList<>();
    UnarmedHolds.Throwing throwing = (PlayerRef holder, LivingRef thrown, UnarmedHolds.Release cause) -> causes.add(cause);
    UnarmedHolds.watch(throwing);
    List<String> grabWatch = new ArrayList<>();
    UnarmedHolds.Grabbing grabbing = (PlayerRef holder, LivingRef grabbed, boolean held) ->
        grabWatch.add(grabbed == null ? "miss" : "held:" + held);
    UnarmedHolds.watchGrab(grabbing);

    player.setSneaking(true);
    punch(target, 1D);
    punch(target, 1D);
    platform.scheduler().advance(2);
    grabs.cancel();
    hurls.cancel();
    UnarmedHolds.unwatch(throwing);
    UnarmedHolds.unwatchGrab(grabbing);

    assertThat(told).containsExactly("grabbed", "released:true");
    assertThat(launches).hasSize(1);
    assertThat(causes).containsExactly(UnarmedHolds.Release.NEXT_HIT);
    assertThat(grabWatch).containsExactly("held:true");
  }

  @Test
  void lettingGoOfSneakThrowsWithTheSneakReleaseCause() {
    mutate();
    learn(SeismicThrow.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));
    List<UnarmedHolds.Release> causes = new ArrayList<>();
    UnarmedHolds.Throwing throwing = (PlayerRef holder, LivingRef thrown, UnarmedHolds.Release cause) -> causes.add(cause);
    UnarmedHolds.watch(throwing);

    player.setSneaking(true);
    punch(target, 1D);
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    UnarmedHolds.unwatch(throwing);

    assertThat(causes).containsExactly(UnarmedHolds.Release.SNEAK_RELEASE);
  }

  @Test
  void aSneakHitThatCannotGrabTellsTheGrabWatchersAMiss() {
    mutate();
    learn(SeismicThrow.class, 1);
    FakeLiving boss = platform.world().add(zombie(2.5D));
    boss.trait(EntityTrait.BOSS);
    List<String> grabWatch = new ArrayList<>();
    UnarmedHolds.Grabbing grabbing = (PlayerRef holder, LivingRef grabbed, boolean held) ->
        grabWatch.add(grabbed == null ? "miss" : "held:" + held);
    UnarmedHolds.watchGrab(grabbing);

    player.setSneaking(true);
    punch(boss, 1D);
    UnarmedHolds.unwatchGrab(grabbing);

    assertThat(grabWatch).containsExactly("miss");
  }

  @Test
  void aThrownCreatureLandingTellsTheLandedListeners() {
    mutate();
    learn(SeismicThrow.class, 1);
    FakeLiving thrown = platform.world().add(zombie(2.5D));
    thrown.setOnGround(true);
    List<LivingRef> seismicLanded = new ArrayList<>();
    Id key = Id.adapt("test/landed");
    SeismicThrow.onLanded(key, (PlayerRef p, LivingRef landed) -> seismicLanded.add(landed));
    List<LivingRef> grabLanded = new ArrayList<>();
    Subscription grabListener = UnarmedGrab.onLanded((PlayerRef p, LivingRef landed) -> grabLanded.add(landed));

    player.setSneaking(true);
    punch(thrown, 1D);
    punch(thrown, 1D);
    thrown.setOnGround(false);
    platform.scheduler().advance(2);
    thrown.moveTo(new Loc(platform.world(), 3.5D, 61D, 0.5D));
    thrown.setOnGround(true);
    platform.scheduler().advance(4);
    SeismicThrow.onLanded(key, (PlayerRef p, LivingRef landed) -> {
    });
    grabListener.cancel();

    assertThat(seismicLanded).containsExactly(thrown);
    assertThat(grabLanded).containsExactly(thrown);
  }

  @Test
  void aHeldCreatureTakesAFrontalHitInsideTheShieldCone() {
    mutate();
    SeismicThrow seismic = learn(SeismicThrow.class, 1);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    FakeLiving held = platform.world().add(zombie(1.5D));
    FakeLiving front = platform.world().add(zombie(3.5D));
    FakeLiving behind = platform.world().add(zombie(-2.5D));
    assertThat(seismic.grab(player, held, 100)).isTrue();
    Subscription shield = UnarmedGrab.shield((PlayerRef holder, LivingRef carried) -> 0.5D);

    EntityDamageByEntityEvent frontal = adapt.post(new EntityDamageByEntityEvent(player, front, front, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    EntityDamageByEntityEvent rear = adapt.post(new EntityDamageByEntityEvent(player, behind, behind, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);
    shield.cancel();

    assertThat(frontal.isCancelled()).isTrue();
    assertThat(held.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(rear.isCancelled()).isFalse();
  }

  @Test
  void aSprintPunchShovesItsTargetUnlessAListenerTakesItOver() {
    mutate();
    TitanFists titan = upgrade(TitanFists.class);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    FakeLiving target = platform.world().add(zombie(1.5D));
    assertThat(titan.sprintPunch(player, target, true, false)).isFalse();

    profile.getData().getSkillLine("unarmed").setAdaptation(titan, 1);
    assertThat(titan.sprintPunch(player, target, true, false)).isTrue();
    assertThat(target.velocity().x()).isPositive();

    FakeLiving taken = platform.world().add(zombie(1.5D));
    List<Integer> levels = new ArrayList<>();
    Subscription listener = TitanFists.onSprintPunch((PlayerRef p, LivingRef punched, Vec3 direction, int level) -> {
      levels.add(level);
      return true;
    });
    assertThat(titan.sprintPunch(player, taken, true, false)).isTrue();
    listener.cancel();

    assertThat(levels).containsExactly(1);
    assertThat(taken.velocity().x()).isZero();
  }

  @Test
  void aSprintPunchOnItsCooldownFailsUnlessTheCooldownIsIgnored() {
    mutate();
    TitanFists titan = learn(TitanFists.class, 1);
    FakeLiving target = platform.world().add(zombie(1.5D));

    assertThat(titan.sprintPunch(player, target, false, false)).isTrue();
    assertThat(titan.sprintPunch(player, target, false, false)).isFalse();
    assertThat(titan.sprintPunch(player, target, true, false)).isTrue();
  }

  @Test
  void anExemptedArmorPieceStopsCountingForTitanFists() {
    mutate();
    TitanFists titan = upgrade(TitanFists.class);
    player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    double worn = titan.armor(player);

    Subscription exempt = TitanFists.exemptArmor((PlayerRef p, EquipmentSlot slot) -> slot == EquipmentSlot.CHEST);
    double exempted = titan.armor(player);
    exempt.cancel();

    assertThat(worn).isPositive();
    assertThat(exempted).isZero();
    assertThat(titan.armor(player)).isEqualTo(worn);
  }

  @Test
  void aTitanHitDealsTheTitanPunchAndNeedsTheUpgrade() {
    mutate();
    TitanFists titan = upgrade(TitanFists.class);
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    FakeLiving target = platform.world().add(zombie(1.5D));
    assertThat(titan.titanHit(player, target)).isFalse();

    profile.getData().getSkillLine("unarmed").setAdaptation(titan, 1);
    assertThat(titan.titanHit(player, target)).isTrue();

    assertThat(target.damageTaken()).isCloseTo(titan.damage(player.attributeValue(Attributes.ATTACK_DAMAGE), 0D, 1),
        within(1.0E-9D));
    assertThat(target.velocity().x()).isPositive();
  }

  private void swing() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("unarmed", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("unarmed"), registry.getSkill("swords"), "Brawler"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("unarmed").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("unarmed")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return zombie;
  }

  private EntityDamageByEntityEvent punch(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
