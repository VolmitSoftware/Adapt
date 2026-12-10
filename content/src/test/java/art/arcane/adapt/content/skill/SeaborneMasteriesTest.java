package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.seaborrne.Deepdiver;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneBrineSkin;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneRainFed;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidecaller;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.Stormlord;
import art.arcane.adapt.content.adaptation.seaborrne.Tideguard;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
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

class SeaborneMasteriesTest {
  private static final double HIT = 5D;
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillSeaborne seaborne;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Diver", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("trident", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    seaborne = (SkillSeaborne) registry.getSkill("seaborne");
    PlayerSkillLine line = profile.getData().getSkillLine("seaborne");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), seaborne)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void seaborneDeclaresThreeMasteriesOverElevenAdaptationsAndACapstone() {
    assertThat(seaborne.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Deepdiver.ID, Tideguard.ID, Stormlord.ID);
    assertThat(seaborne.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(seaborne, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> seaborne.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(seaborne.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(11);
    assertThat(Masteries.perk(seaborne, Masteries.group(seaborne, Deepdiver.ID))).contains("15s");
    assertThat(Masteries.perk(seaborne, Masteries.group(seaborne, Tideguard.ID))).contains("20s");
    assertThat(Masteries.perk(seaborne, Masteries.group(seaborne, Stormlord.ID))).contains("8s");
    assertThat(Masteries.capstoneText(seaborne)).contains("5s", "2m", "4m");
  }

  @Test
  void deepdiverKeepsYouWetAfterLeavingWater() {
    buy(Deepdiver.ID);
    learn(SeaborneRainFed.class, 1);

    swimOut();

    assertThat(SeaborneWet.isWet(player)).isTrue();
    assertThat(exhaust()).isZero();
  }

  @Test
  void leavingWaterDriesYouWithoutDeepdiver() {
    learn(SeaborneRainFed.class, 1);

    swimOut();

    assertThat(SeaborneWet.isWet(player)).isFalse();
    assertThat(exhaust()).isEqualTo(6F);
  }

  @Test
  void tideguardKeepsRainFedHungerFreeAfterYouDry() {
    buy(Tideguard.ID);
    learn(SeaborneRainFed.class, 1);
    player.setInWater(true);
    assertThat(exhaust()).isZero();

    player.setInWater(false);

    assertThat(exhaust()).isZero();
  }

  @Test
  void rainFedAtLevelOneStopsAtTheShoreWithoutTideguard() {
    learn(SeaborneRainFed.class, 1);
    player.setInWater(true);
    assertThat(exhaust()).isZero();

    player.setInWater(false);

    assertThat(exhaust()).isEqualTo(6F);
  }

  @Test
  void tideguardKeepsBrineSkinRegeneratingAfterYouDry() {
    buy(Tideguard.ID);
    SeaborneBrineSkin skin = learn(SeaborneBrineSkin.class, 1);
    player.setInWater(true);
    tick(skin);
    assertThat(player.effect(REGENERATION)).isNotNull();
    player.removeEffect(REGENERATION);

    player.setInWater(false);
    tick(skin);

    assertThat(player.effect(REGENERATION)).isNotNull();
  }

  @Test
  void brineSkinStopsRegeneratingOnceDryWithoutTideguard() {
    SeaborneBrineSkin skin = learn(SeaborneBrineSkin.class, 1);
    player.setInWater(true);
    tick(skin);
    assertThat(player.effect(REGENERATION)).isNotNull();
    player.removeEffect(REGENERATION);

    player.setInWater(false);
    tick(skin);

    assertThat(player.effect(REGENERATION)).isNull();
  }

  @Test
  void stormlordSurgeSoaksACreatureThatLightningThenStrikesWhileYouAreDry() {
    buy(Stormlord.ID);
    stormAndTide();
    FakeLiving near = zombie(2.5D);
    FakeLiving far = zombie(20.5D);

    surge();
    player.setInWater(false);

    assertThat(melee(far)).isEqualTo(HIT);
    assertThat(melee(near)).isGreaterThan(HIT);
  }

  @Test
  void aSurgeSoaksNothingWithoutStormlord() {
    stormAndTide();
    FakeLiving near = zombie(2.5D);

    surge();
    player.setInWater(false);

    assertThat(player.velocity().lengthSquared()).isGreaterThan(0D);
    assertThat(melee(near)).isEqualTo(HIT);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndStretchesTheSquallWithEachStrike() throws InterruptedException {
    assertThat(Masteries.buyCapstone(profile.getData(), seaborne)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    capstone();
    seaborne.getConfig().masterworkSquallMillis = 1000L;
    learn(SeaborneStormStrike.class, 1);
    raise();

    assertThat(melee(zombie(2.5D))).isGreaterThan(HIT);
    Thread.sleep(1100L);

    assertThat(SeaborneWet.squalling(player.uuid())).isTrue();
  }

  @Test
  void aStrikeLeavesTheSquallAloneWithoutTheCapstone() throws InterruptedException {
    seaborne.getConfig().masterworkSquallMillis = 1000L;
    learn(SeaborneStormStrike.class, 1);
    raise();

    assertThat(melee(zombie(2.5D))).isGreaterThan(HIT);
    Thread.sleep(1100L);

    assertThat(SeaborneWet.squalling(player.uuid())).isFalse();
  }

  @Test
  void theCapstoneNeverStretchesASquallPastItsLongest() throws InterruptedException {
    capstone();
    seaborne.getConfig().masterworkSquallMillis = 1000L;
    seaborne.getConfig().capstoneSquallMaxMillis = 1000L;
    learn(SeaborneStormStrike.class, 1);
    raise();

    assertThat(melee(zombie(2.5D))).isGreaterThan(HIT);
    Thread.sleep(1100L);

    assertThat(SeaborneWet.squalling(player.uuid())).isFalse();
  }

  @Test
  void theCapstoneCallsSquallsOnItsOwnCooldown() {
    capstone();
    seaborne.getConfig().capstoneSquallCooldownMillis = 0L;
    raise();
    SeaborneWet.forget(player.uuid());

    raise();

    assertThat(SeaborneWet.squalling(player.uuid())).isTrue();
  }

  @Test
  void theCapstoneCallsASquallFromARaiseOnABlockWhoseUseIsDenied() {
    capstone();
    seaborne.getConfig().capstoneSquallCooldownMillis = 0L;
    raise();
    SeaborneWet.forget(player.uuid());

    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, player.inventory().mainHand(),
        world.blockAt(0, 61, 2), BlockFace.NORTH, null, UseResult.DENY, UseResult.DEFAULT));
    player.setSneaking(false);

    assertThat(SeaborneWet.squalling(player.uuid())).isTrue();
  }

  @Test
  void theMasterworkSquallCooldownHoldsWithoutTheCapstone() {
    seaborne.getConfig().capstoneSquallCooldownMillis = 0L;
    raise();
    SeaborneWet.forget(player.uuid());

    raise();

    assertThat(SeaborneWet.squalling(player.uuid())).isFalse();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), seaborne, Masteries.group(seaborne, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Deepdiver.ID);
    buy(Tideguard.ID);
    buy(Stormlord.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), seaborne)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = seaborne.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void stormAndTide() {
    learn(SeaborneStormStrike.class, 1);
    learn(SeaborneTidecaller.class, 1);
  }

  private void swimOut() {
    player.setInWater(true);
    Loc from = player.location();
    adapt.post(new PlayerMoveEvent(player, from, from.add(0.5D, 0D, 0D)));
    player.setInWater(false);
  }

  private void surge() {
    player.setInWater(true);
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }

  private void raise() {
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    player.setSneaking(false);
  }

  private void tick(SeaborneBrineSkin skin) {
    skin.onTick();
    platform.scheduler().advance(2);
  }

  private float exhaust() {
    return adapt.post(new EntityExhaustionEvent(player, EntityExhaustionEvent.Reason.SPRINT, 6F)).exhaustion();
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, 0.5D)));
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private double melee(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY)).damage();
  }
}
