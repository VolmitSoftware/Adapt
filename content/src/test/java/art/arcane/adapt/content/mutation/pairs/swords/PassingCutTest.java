package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Agility, first ability: Passing Cut cuts every creature an Air Dash with a sword passes. */
class PassingCutTest {
  private static final double ATTACK = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAgility.class));
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashThroughThreeZombiesCutsEachOnceWithAFullHitAtTheSecondLevel() {
    learn(2);
    assertThat(bench.handler("swords", "agility", AbilitySlot.FIRST, PassingCut.class)).isNotNull();
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
    List<DuelMob> pack = List.of(zombie(1.3D, 0.5D), zombie(-0.3D, 0.5D), zombie(0.5D, 1.3D));
    DuelMob far = zombie(8D, 8D);

    dash();
    bench.advance(10);

    for (DuelMob zombie : pack) {
      assertThat(zombie.damageTaken()).isCloseTo(ATTACK + 1.5D, within(1.0E-6D));
    }
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theFirstLevelCutsAtEightyPercentAndTheTopLevelAtOneTwenty() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    DuelMob zombie = zombie(1.3D, 0.5D);
    dash();
    assertThat(zombie.damageTaken()).isCloseTo(0.8D * ATTACK, within(1.0E-6D));

    stop();
    start();
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    DuelMob second = zombie(1.3D, 0.5D);
    dash();
    assertThat(second.damageTaken()).isCloseTo(1.2D * ATTACK, within(1.0E-6D));
  }

  @Test
  void eachLevelCutsItsMostCreatures() {
    assertThat(cutOfSeven(1)).isEqualTo(3);
    stop();
    start();
    assertThat(cutOfSeven(2)).isEqualTo(4);
    stop();
    start();
    assertThat(cutOfSeven(3)).isEqualTo(6);
  }

  @Test
  void aDashWithoutASwordCutsNothing() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    DuelMob zombie = zombie(1.3D, 0.5D);

    dash();
    bench.advance(10);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aRaisedShieldFacingTheDashBlocksTheCut() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, -0.3D);
    rival.setBlocking(true);

    dash();
    bench.advance(10);

    assertThat(rival.health()).isEqualTo(20D);
  }

  @Test
  void aProtectedVillagerIsSkipped() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    DuelMob villager = bench.world.add(new DuelMob(Id.minecraft("villager"), new Loc(bench.world, 1.3D, 61D, 0.5D)));
    villager.trait(EntityTrait.VILLAGER);
    villager.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    villager.setHealth(20D);
    Protector claim = new Guarded(villager.uuid());
    AdaptApi.protection().register(claim);
    try {
      dash();
      bench.advance(10);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(villager.damageTaken()).isZero();
  }

  @Test
  void theFirstCuttingDashOfAnAirtimeGivesOneDashBackAndTheSecondNone() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    zombie(1.3D, 0.5D);

    dash();
    assertThat(charges()).isEqualTo(full());

    leftClickAir();
    assertThat(charges()).isEqualTo(full() - 1);
  }

  @Test
  void aDashThatCutsNothingGivesNothingBack() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    dash();
    bench.advance(10);

    assertThat(charges()).isEqualTo(full() - 1);
  }

  @Test
  void landingClearsTheRefundForTheNextJump() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    zombie(1.3D, 0.5D);
    dash();
    leftClickAir();
    assertThat(charges()).isEqualTo(full() - 1);

    bench.advance(20);
    dash();

    assertThat(charges()).isEqualTo(full());
  }

  @Test
  void eachCutAddsOneTempestFlowStack() {
    learn(2);
    bench.upgrade("swords", TempestFlow.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    zombie(1.3D, 0.5D);
    zombie(-0.3D, 0.5D);

    dash();

    assertThat(SwordsKit.flowStacks(bench.player)).isEqualTo(2);
  }

  @Test
  void aPlayerWithoutTheAbilityCutsNothing() {
    bench.kit.mutate("swords", "agility");
    skyrunner = learnAgility(Skyrunner.class);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    DuelMob zombie = zombie(1.3D, 0.5D);

    dash();
    bench.advance(10);

    assertThat(zombie.damageTaken()).isZero();
  }

  private int cutOfSeven(int level) {
    learn(level);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    List<DuelMob> pack = List.of(zombie(1.3D, 0.5D), zombie(-0.3D, 0.5D), zombie(0.5D, 1.3D), zombie(0.5D, -0.3D),
        zombie(1.2D, 1.2D), zombie(-0.2D, -0.2D), zombie(1.2D, -0.2D));
    dash();
    bench.advance(10);
    return (int) pack.stream().filter((DuelMob zombie) -> zombie.damageTaken() > 0D).count();
  }

  private void learn(int level) {
    bench.ability("swords", "agility", AbilitySlot.FIRST, level);
    skyrunner = learnAgility(Skyrunner.class);
  }

  private <A extends Adaptation<?>> A learnAgility(Class<A> type) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, 1);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName() + " in agility");
  }

  private void dash() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
    leftClickAir();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void leftClickAir() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private int full() {
    return skyrunner.getMidAirCharges(1);
  }

  private DuelMob zombie(double x, double z) {
    return DuelMob.monster(bench.world, x, z);
  }

  /** A claim that refuses every action on one creature. */
  private record Guarded(UUID creature) implements Protector {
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
      return victim == null || !victim.uuid().equals(creature);
    }
  }
}
