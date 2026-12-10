package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

class UnarmedMasteriesTest {
  private static final Id WEAKNESS = Id.minecraft("weakness");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> unarmed;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    unarmed = registry.getSkill("unarmed");
    PlayerSkillLine line = profile.getData().getSkillLine("unarmed");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), unarmed)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void unarmedDeclaresThreeMasteriesOverTenAdaptationsAndACapstone() {
    assertThat(unarmed.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(HeavyHands.ID, Rushdown.ID, Wrestler.ID);
    assertThat(unarmed.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(unarmed, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> unarmed.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(unarmed.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(10);
    assertThat(Masteries.perk(unarmed, Masteries.group(unarmed, Rushdown.ID))).contains("3 stacks");
    assertThat(Masteries.capstoneText(unarmed)).contains("flies back at the shooter");
  }

  @Test
  void heavyHandsLetsGlassCannonHitAsIfLeatherArmorWereNotWorn() {
    learn(UnarmedGlassCannon.class, 3);
    double naked = punch(zombie()).damage();
    player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("leather_chestplate"));
    player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.of("chainmail_boots"));
    assertThat(punch(zombie()).damage()).isLessThan(naked);

    buy(HeavyHands.ID);

    assertThat(punch(zombie()).damage()).isCloseTo(naked, within(1.0E-9D));
  }

  @Test
  void heavyHandsStillCountsIronArmor() {
    learn(UnarmedGlassCannon.class, 3);
    double naked = punch(zombie()).damage();
    player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.of("leather_boots"));

    buy(HeavyHands.ID);

    assertThat(punch(zombie()).damage()).isLessThan(naked);
  }

  @Test
  void rushdownStartsASprintingFirstPunchAtThreeStacks() {
    UnarmedComboChain chain = learn(UnarmedComboChain.class, 6);
    buy(Rushdown.ID);
    player.setSprinting(true);
    FakeLiving zombie = zombie();

    punch(zombie);
    assertThat(chain.stacks(player)).isEqualTo(3);
    punch(zombie);

    assertThat(chain.stacks(player)).isEqualTo(4);
  }

  @Test
  void aSprintingFirstPunchStartsAtOneStackWithoutRushdown() {
    UnarmedComboChain chain = learn(UnarmedComboChain.class, 6);
    player.setSprinting(true);

    punch(zombie());

    assertThat(chain.stacks(player)).isEqualTo(1);
  }

  @Test
  void rushdownLeavesAStandingFirstPunchAtOneStack() {
    UnarmedComboChain chain = learn(UnarmedComboChain.class, 6);
    buy(Rushdown.ID);

    punch(zombie());

    assertThat(chain.stacks(player)).isEqualTo(1);
  }

  @Test
  void wrestlerWeakensAGrabbedPlayer() {
    learn(UnarmedGrapple.class, 3);
    buy(Wrestler.ID);
    FakePlayer rival = platform.player("Rival", 1.5D, 61D, 0.5D);
    player.setSneaking(true);

    punch(rival);

    assertThat(rival.effect(WEAKNESS)).isNotNull();
  }

  @Test
  void aGrabbedPlayerIsNotWeakenedWithoutWrestler() {
    learn(UnarmedGrapple.class, 3);
    FakePlayer rival = platform.player("Rival", 1.5D, 61D, 0.5D);
    player.setSneaking(true);

    punch(rival);

    assertThat(rival.effect(WEAKNESS)).isNull();
  }

  @Test
  void wrestlerDisarmsAGrabbedMob() {
    learn(UnarmedGrapple.class, 3);
    buy(Wrestler.ID);
    FakeLiving zombie = armedZombie();
    player.setSneaking(true);

    punch(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type().isAir()).isTrue();
  }

  @Test
  void aGrabbedMobKeepsItsWeaponWithoutWrestler() {
    learn(UnarmedGrapple.class, 3);
    FakeLiving zombie = armedZombie();
    player.setSneaking(true);

    punch(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndSendsADeflectedArrowBackAtTheShooter() {
    assertThat(Masteries.buyCapstone(profile.getData(), unarmed)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    buy(HeavyHands.ID);
    buy(Rushdown.ID);
    buy(Wrestler.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), unarmed)).isEqualTo(Masteries.Purchase.BOUGHT);
    FakeLiving skeleton = ahead(8D);
    FakeProjectile arrow = arrow(skeleton);

    assertThat(deflect(arrow, skeleton).isCancelled()).isTrue();
    platform.scheduler().advance(2);

    Vec3 toward = skeleton.location().position().subtract(arrow.location().position());
    assertThat(arrow.velocity().dot(toward)).isGreaterThan(0D);
    assertThat(arrow.shooter()).isSameAs(player);
  }

  @Test
  void aDeflectedArrowIsNotSentBackWithoutTheCapstone() {
    FakeLiving skeleton = ahead(8D);
    FakeProjectile arrow = arrow(skeleton);

    assertThat(deflect(arrow, skeleton).isCancelled()).isTrue();
    platform.scheduler().advance(2);

    assertThat(arrow.velocity().dot(skeleton.location().position().subtract(arrow.location().position()))).isLessThan(0D);
    assertThat(arrow.shooter()).isSameAs(skeleton);
  }

  private EntityDamageByEntityEvent deflect(FakeProjectile arrow, FakeLiving skeleton) {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    return adapt.post(new EntityDamageByEntityEvent(player, arrow, skeleton, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY));
  }

  private FakeProjectile arrow(FakeLiving skeleton) {
    Vec3 facing = player.location().direction().withY(0D).normalize();
    Vec3 at = player.location().position().add(facing.multiply(1D)).add(0D, 1D, 0D);
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, at.x(), at.y(), at.z())));
    arrow.setShooter(skeleton);
    arrow.setVelocity(facing.multiply(-2D));
    return arrow;
  }

  private FakeLiving ahead(double distance) {
    Vec3 facing = player.location().direction().withY(0D).normalize();
    Vec3 at = player.location().position().add(facing.multiply(distance));
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(world, at.x(), at.y(), at.z())));
    skeleton.trait(EntityTrait.MONSTER);
    return skeleton;
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), unarmed, Masteries.group(unarmed, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = unarmed.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, level);
    return adaptation;
  }

  private FakeLiving zombie() {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private FakeLiving armedZombie() {
    FakeLiving zombie = zombie();
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
    return zombie;
  }

  private EntityDamageByEntityEvent punch(LivingRef target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }
}
