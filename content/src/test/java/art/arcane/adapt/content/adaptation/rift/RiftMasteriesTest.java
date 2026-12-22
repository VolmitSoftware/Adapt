package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.content.mutation.pairs.rift.RiftCueSpy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RiftMasteriesTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> rift;

  @BeforeEach
  void start(TestInfo test) {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rift" + Math.abs(test.getDisplayName().hashCode() % 100000), 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    rift = registry.getSkill("rift");
    PlayerSkillLine line = profile.getData().getSkillLine("rift");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), rift)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void riftDeclaresBlinkstriderAndLastDoorAndACapstone() {
    assertThat(rift.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Blinkstrider.ID, LastDoor.ID);
    assertThat(rift.getMasteries()).allSatisfy((Mastery mastery) ->
        assertThat(mastery.members()).allMatch((Id member) -> rift.getAdaptations().stream()
            .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member))));
    assertThat(Masteries.perk(rift, Masteries.group(rift, Blinkstrider.ID))).contains("3s", "Resistance");
    assertThat(Masteries.perk(rift, Masteries.group(rift, LastDoor.ID))).contains("10s", "invisible");
    assertThat(Masteries.capstoneText(rift)).contains("Rift Blink");
  }

  @Test
  void blinkstriderSneakingWhileThePearlFliesLandsYouWhereItIs() {
    buy(Blinkstrider.ID);
    learn(RiftPearlRebound.class, 1);
    FakeProjectile pearl = throwPearl();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(player.location().x()).isCloseTo(12.5D, within(1.0E-9D));
    assertThat(player.location().y()).isCloseTo(70D, within(1.0E-9D));
    assertThat(pearl.isValid()).isFalse();
  }

  @Test
  void sneakingWhileThePearlFliesDoesNothingWithoutBlinkstrider() {
    learn(RiftPearlRebound.class, 1);
    FakeProjectile pearl = throwPearl();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(pearl.isValid()).isTrue();
  }

  @Test
  void blinkstriderGivesThreeSecondsOfResistanceOnEveryRiftTeleport() {
    buy(Blinkstrider.ID);
    learn(RiftResist.class, 1);

    pearlTeleport();

    EffectInstance resistance = player.effect(RESISTANCE);
    assertThat(resistance).isNotNull();
    assertThat(resistance.durationTicks()).isEqualTo(60);
  }

  @Test
  void aRiftTeleportGivesNoResistanceWithoutBlinkstrider() {
    learn(RiftResist.class, 1);

    pearlTeleport();

    assertThat(player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void lastDoorTurnsYouInvisibleForTenSecondsWhenVoidSkinSavesYou() {
    buy(LastDoor.ID);
    learn(RiftVoidSkin.class, 1);
    pearls(1);

    lethalHit();
    adapt.awaitTicks(() -> player.hasEffect(INVISIBILITY), 5000L);

    assertThat(player.effect(INVISIBILITY).durationTicks()).isEqualTo(200);
  }

  @Test
  void aVoidSkinSaveLeavesYouVisibleWithoutLastDoor() {
    learn(RiftVoidSkin.class, 1);
    pearls(1);

    lethalHit();
    adapt.awaitTicks(() -> player.hasEffect(RESISTANCE), 5000L);

    assertThat(player.hasEffect(INVISIBILITY)).isFalse();
  }

  @Test
  void aMasterworkedVoidSkinSaveSpendsAnEnderPearl() {
    learn(RiftVoidSkin.class, 1);
    pearls(2);

    lethalHit();
    adapt.awaitTicks(() -> player.hasEffect(RESISTANCE), 5000L);

    assertThat(RiftPearls.plainPearls(player)).isEqualTo(1);
  }

  @Test
  void aMasterworkedVoidSkinWithoutAPearlDoesNotSaveYou() {
    learn(RiftVoidSkin.class, 1);

    assertThat(lethalHit().isCancelled()).isFalse();
  }

  @Test
  void aMasterworkedVoidSkinSaveKeepsItsResistanceTwiceAsLong() {
    RiftVoidSkin skin = learn(RiftVoidSkin.class, 1);
    skin.getConfig().resistanceTicksBase = 60;
    skin.getConfig().resistanceTicksPerLevel = 0;
    pearls(1);

    lethalHit();
    adapt.awaitTicks(() -> player.hasEffect(RESISTANCE), 5000L);

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(120);
  }

  @Test
  void theCapstoneGivesABlinkBackForKillingACreatureYouBlinkedThrough() throws Exception {
    capstone();
    RiftBlink blink = blink();
    FakeLiving crossed = zombie();
    spendAll(blink);
    assertThat(onCooldown(blink)).isTrue();

    strike(blink);
    kill(crossed);

    assertThat(onCooldown(blink)).isFalse();
  }

  @Test
  void killingACreatureYouBlinkedThroughGivesNothingBackWithoutTheCapstone() throws Exception {
    buy(Blinkstrider.ID);
    buy(LastDoor.ID);
    RiftBlink blink = blink();
    FakeLiving crossed = zombie();
    spendAll(blink);

    strike(blink);
    kill(crossed);

    assertThat(onCooldown(blink)).isTrue();
  }

  @Test
  void theCapstoneGivesNothingBackForACreatureYouNeverBlinkedThrough() throws Exception {
    capstone();
    RiftBlink blink = blink();
    FakeLiving bystander = zombie();
    spendAll(blink);

    kill(bystander);

    assertThat(onCooldown(blink)).isTrue();
  }

  private FakeProjectile throwPearl() {
    FakeProjectile pearl = platform.world().add(new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(platform.world(), 12.5D, 70D, 0.5D)));
    pearl.setShooter(player);
    adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }

  private void pearlTeleport() {
    Loc from = player.location();
    Loc to = new Loc(platform.world(), 8.5D, 64D, 0.5D);
    adapt.post(new PlayerTeleportEvent(player, from, to, TeleportCause.ENDER_PEARL));
  }

  private void pearls(int amount) {
    player.inventory().addItem(new FakeItem(Id.minecraft("ender_pearl"), amount));
  }

  private EntityDamageEvent lethalHit() {
    return adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 100D, FinalDamage.IDENTITY));
  }

  private RiftBlink blink() {
    RiftBlink blink = learn(RiftBlink.class, 1);
    profile.getData().getSkillLine("rift").setAdaptation(blink, blink.getMaxLevel());
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
    return blink;
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 4.5D, 64D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }

  private void kill(FakeLiving victim) {
    adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
  }

  private void spendAll(RiftBlink blink) throws Exception {
    Method spend = RiftBlink.class.getDeclaredMethod("spendBlink", PlayerRef.class);
    spend.setAccessible(true);
    for (int i = 0; i < 3; i++) {
      spend.invoke(blink, player);
    }
  }

  private boolean onCooldown(RiftBlink blink) throws Exception {
    Method cooldown = RiftBlink.class.getDeclaredMethod("isOnCooldown", PlayerRef.class);
    cooldown.setAccessible(true);
    return (boolean) cooldown.invoke(blink, player);
  }

  private void strike(RiftBlink blink) throws Exception {
    Method strike = RiftBlink.class.getDeclaredMethod("strikeLine", PlayerRef.class, Loc.class, Loc.class);
    strike.setAccessible(true);
    strike.invoke(blink, player, player.location(), new Loc(platform.world(), 8.5D, 64D, 0.5D));
    platform.scheduler().advance(2);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), rift, Masteries.group(rift, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Blinkstrider.ID);
    buy(LastDoor.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), rift)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = rift.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("rift").setAdaptation(adaptation, level);
    return adaptation;
  }

  @Test
  void blinkstriderShattersThePearlAlongThePathItFlew() {
    buy(Blinkstrider.ID);
    learn(RiftPearlRebound.class, 1);
    Loc origin = player.location();
    throwPearl();

    try (RiftCueSpy cues = new RiftCueSpy()) {
      adapt.post(new PlayerToggleSneakEvent(player, true));

      assertThat(cues.named("blinkstrider")).singleElement().satisfies((RiftCueSpy.Sent sent) -> {
        assertThat(sent.at().x()).isCloseTo(origin.x(), within(1.0E-9D));
        assertThat(sent.args().number("dx", 0D)).isCloseTo(12.5D - origin.x(), within(1.0E-6D));
        assertThat(sent.args().number("dy", 0D)).isCloseTo(70D - origin.y(), within(1.0E-6D));
      });
    }
  }
}
