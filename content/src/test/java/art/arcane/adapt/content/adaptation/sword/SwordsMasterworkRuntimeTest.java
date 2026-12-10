package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwordsMasterworkRuntimeTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MAGIC = Id.minecraft("magic");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    platform.items().durability("iron_sword", 250);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSwingJustBeforeAMeleeHitParriesIt() {
    masterwork();

    swing();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isTrue();
  }

  @Test
  void aParryArmsRiposteWindowWithoutAShield() {
    masterwork();
    SwordsRiposteWindow riposte = learn(SwordsRiposteWindow.class, 1);

    swing();
    struckBy(creeper(1.5D, 0.5D));

    assertThat(riposte.riposteUntil.get(player.uuid())).isGreaterThan(System.currentTimeMillis());
  }

  @Test
  void aSecondParryWaitsOutTheCooldown() {
    masterwork();
    swing();
    struckBy(creeper(1.5D, 0.5D));

    swing();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aSwingParriesNothingWithoutMasterwork() {
    swing();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aHitWithNoSwingBeforeItLands() {
    masterwork();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aSwingOlderThanTheParryWindowParriesNothing() throws InterruptedException {
    masterwork();
    swing();

    Thread.sleep(280L);

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aSwingWithoutASwordInHandArmsNoParry() {
    masterwork();
    player.holding(FakeItem.of("stick"));
    swing();

    player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aParryNeedsTheSwordStillInHandWhenTheHitLands() {
    masterwork();
    swing();

    player.holding(FakeItem.of("stick"));

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();
  }

  @Test
  void aSwingParriesNoExplosion() {
    masterwork();
    swing();
    FakeLiving creeper = creeper(1.5D, 0.5D);

    EntityDamageByEntityEvent blast = adapt.post(new EntityDamageByEntityEvent(player, creeper, creeper,
        DamageCause.ENTITY_EXPLOSION, Id.minecraft("explosion"), 4D, false, FinalDamage.IDENTITY));

    assertThat(blast.isCancelled()).isFalse();
  }

  @Test
  void theParryCooldownEndsAfterItsLength() throws InterruptedException {
    masterwork();
    swing();
    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isTrue();

    Thread.sleep(2050L);
    swing();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isTrue();
  }

  @Test
  void aMasterworkedPoisonedKillPassesThePoisonToNearbyHostiles() {
    masterwork();
    learn(SwordsPoisonedBlade.class, 2);
    FakeLiving victim = creeper(2.5D, 0.5D);
    FakeLiving neighbour = creeper(4.0D, 0.5D);

    hit(victim, 2D);
    kill(victim);

    assertThat(neighbour.effect(POISON)).isNotNull();
  }

  @Test
  void aMasterworkedPoisonSpreadLastsForTheBonusLevel() {
    masterwork();
    learn(SwordsPoisonedBlade.class, 2);
    FakeLiving victim = creeper(2.5D, 0.5D);
    FakeLiving neighbour = creeper(4.0D, 0.5D);

    hit(victim, 2D);
    victim.removeEffect(POISON);
    kill(victim);

    assertThat(neighbour.effect(POISON).durationTicks()).isEqualTo(SwordsPoisonedBlade.poisonTicks(3));
  }

  @Test
  void aPoisonedKillKeepsThePoisonWithoutMasterwork() {
    learn(SwordsPoisonedBlade.class, 2);
    FakeLiving victim = creeper(2.5D, 0.5D);
    FakeLiving neighbour = creeper(4.0D, 0.5D);

    hit(victim, 2D);
    kill(victim);

    assertThat(neighbour.effect(POISON)).isNull();
  }

  @Test
  void aMasterworkedBloodyBladeBleedsASecondTargetRightAway() {
    masterwork();
    learn(SwordsBloodyBlade.class, 1);
    FakeLiving first = creeper(2.5D, 0.5D);
    FakeLiving second = creeper(0.5D, 2.5D);

    hit(first, 4D);
    hit(second, 4D);
    platform.scheduler().advance(6);

    assertThat(second.lastDamageType()).isEqualTo(MAGIC);
  }

  @Test
  void bloodyBladeWaitsOutItsCooldownBeforeASecondTargetWithoutMasterwork() {
    learn(SwordsBloodyBlade.class, 1);
    FakeLiving first = creeper(2.5D, 0.5D);
    FakeLiving second = creeper(0.5D, 2.5D);

    hit(first, 4D);
    hit(second, 4D);
    platform.scheduler().advance(6);

    assertThat(second.lastDamageType()).isNotEqualTo(MAGIC);
  }

  @Test
  void aMasterworkedHeirloomBanksAFullStepOnTheFirstKillOfASpecies() {
    masterwork();
    learn(SwordsHeirloomEdge.class, 5);
    heirloomInHand();

    kill(creeper(2.5D, 0.5D));
    kill(creeper(2.5D, 0.5D));

    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isEqualTo(1D);
  }

  @Test
  void anHeirloomNeedsTheFullKillCountWithoutMasterwork() {
    learn(SwordsHeirloomEdge.class, 5);
    heirloomInHand();

    kill(creeper(2.5D, 0.5D));

    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isZero();
  }

  @Test
  void aMasterworkedDualWieldAddsTheOffHandHeirloomBonus() {
    masterwork();
    learn(SwordsDualWield.class, 1);
    player.inventory().setOffHand(FakeItem.tool("iron_sword", 250));
    double plain = hit(creeper(2.5D, 0.5D), 10D).damage();

    player.inventory().setOffHand(heirloomSword(2D));
    double heirloom = hit(creeper(2.5D, 0.5D), 10D).damage();

    assertThat(heirloom).isCloseTo(plain + 2D, within(1.0E-9D));
  }

  @Test
  void theThirdMasterworkedHamstringRootsTheTarget() {
    masterwork();
    learn(SwordsHamstring.class, 1);
    FakeLiving target = creeper(2.5D, 0.5D);

    for (int i = 0; i < 3; i++) {
      target.setVelocity(new Vec3(0.3D, 0D, 0D));
      hit(target, 1D);
    }

    assertThat(target.effect(SLOWNESS)).isNotNull();
    assertThat(target.effect(SLOWNESS).amplifier()).isEqualTo(6);
  }

  @Test
  void hamstringsNeverRootWithoutMasterwork() {
    learn(SwordsHamstring.class, 1);
    FakeLiving target = creeper(2.5D, 0.5D);

    for (int i = 0; i < 3; i++) {
      target.setVelocity(new Vec3(0.3D, 0D, 0D));
      hit(target, 1D);
    }

    assertThat(target.effect(SLOWNESS)).isNull();
  }

  @Test
  void anUnmasterworkForgetsTheParryCooldownSoARoundTripParriesAgain() {
    masterwork();
    swing();
    struckBy(creeper(1.5D, 0.5D));

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("swords"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    swing();
    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isFalse();

    masterwork();
    swing();

    assertThat(struckBy(creeper(1.5D, 0.5D)).isCancelled()).isTrue();
  }

  @Test
  void aMasterworkedWhetstoneRitualStillCostsSwordDurabilityAndLevels() {
    masterwork();
    learn(SwordsWhetstoneRitual.class, 1);
    player.setLevel(30);

    grind();

    assertThat(player.inventory().mainHand().damage()).isEqualTo(15);
    assertThat(player.level()).isEqualTo(28);
  }

  @Test
  void aMasterworkedWhetstoneRitualWithTooFewLevelsSharpensNothing() {
    masterwork();
    SwordsWhetstoneRitual ritual = learn(SwordsWhetstoneRitual.class, 1);
    player.setLevel(1);

    grind();

    assertThat(ritual.sharpened(player)).isFalse();
    assertThat(player.inventory().mainHand().damage()).isZero();
  }

  @Test
  void aMasterworkedWhetstoneRitualSharpensTwiceAsLong() {
    masterwork();
    SwordsWhetstoneRitual ritual = learn(SwordsWhetstoneRitual.class, 1);
    ritual.getConfig().durationTicksBase = 600;
    ritual.getConfig().durationTicksPerLevel = 0;
    player.setLevel(30);

    grind();

    assertThat(ritual.sharpUntil.get(player.uuid()) - System.currentTimeMillis()).isGreaterThan(45_000L);
  }

  @Test
  void aMasterworkedCrimsonCycloneStillCostsSwordDurabilityAndHunger() {
    masterwork();
    learn(SwordsCrimsonCyclone.class, 1);
    player.setFoodLevel(20);

    crit(creeper(1.5D, 0.5D));

    assertThat(player.inventory().mainHand().damage()).isPositive();
    assertThat(player.foodLevel()).isLessThan(20);
  }

  @Test
  void aMasterworkedCrimsonCycloneReachesAQuarterFarther() {
    masterwork();
    SwordsCrimsonCyclone cyclone = learn(SwordsCrimsonCyclone.class, 1);
    cyclone.getConfig().radiusBase = 4D;
    cyclone.getConfig().radiusFactor = 0D;
    player.setFoodLevel(20);
    FakeLiving primary = creeper(1.5D, 0.5D);
    FakeLiving far = creeper(6.0D, 0.5D);

    crit(primary);
    platform.scheduler().advance(6);

    assertThat(profile.getData().getStat("swords.crimson-cyclone.mobs-hit")).isEqualTo(2D);
    assertThat(far.lastDamageType()).isNotNull();
  }

  private void grind() {
    world.set(0, 61, 2, "grindstone");
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), world.blockAt(0, 61, 2), null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent crit(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, true, FinalDamage.IDENTITY));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("swords");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), registry.getSkill("swords")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("swords").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("swords").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void heirloomInHand() {
    FakeItem sword = FakeItem.tool("diamond_sword", 1561);
    PrepareAnvilEvent prepare = adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL,
        List.of(sword.copy()), sword, "Oathkeeper", 1));
    player.holding(prepare.result());
  }

  private static ItemRef heirloomSword(double bonus) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    sword.data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);
    sword.data().set(SwordsHeirloomEdge.BONUS_KEY, bonus);
    return sword;
  }

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void swing() {
    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
  }

  private EntityDamageByEntityEvent struckBy(FakeLiving attacker) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private void kill(FakeLiving victim) {
    adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(2);
  }
}
