package art.arcane.adapt.content.adaptation.unarmed.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedCombo;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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

class UnarmedComboConnectTest {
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
  void aPunchIntoHurtImmunityBuildsAComboStack() {
    UnarmedComboChain chain = learnBase(UnarmedComboChain.class, 3);
    long window = chain.getComboWindowMillis(3);
    chain.combo.open(player, 1, chain.getMaxStacks(3), window, System.currentTimeMillis() - 300L);
    FakeLiving zombie = zombie();
    zombie.setNoDamageTicks(18);

    adapt.post(new PrePlayerAttackEntityEvent(player, zombie, true));

    assertThat(chain.stacks(player)).isEqualTo(2);
  }

  @Test
  void aPunchOutsideHurtImmunityLeavesTheStackToItsDamageEvent() {
    UnarmedComboChain chain = learnBase(UnarmedComboChain.class, 3);
    chain.combo.open(player, 1, chain.getMaxStacks(3), chain.getComboWindowMillis(3), System.currentTimeMillis() - 300L);
    FakeLiving zombie = zombie();

    adapt.post(new PrePlayerAttackEntityEvent(player, zombie, true));
    assertThat(chain.stacks(player)).isEqualTo(1);

    punch(zombie, 1D);
    assertThat(chain.stacks(player)).isEqualTo(2);
  }

  @Test
  void clickingFasterThanAFullSwingCountsNoExtraPunches() {
    UnarmedComboChain chain = learnBase(UnarmedComboChain.class, 3);
    int max = chain.getMaxStacks(3);
    long window = chain.getComboWindowMillis(3);
    FakeLiving zombie = zombie();
    long start = System.currentTimeMillis();

    assertThat(chain.combo.connect(player, zombie.uuid(), max, window, start)).isEqualTo(1);
    for (long click = 50L; click < UnarmedCombo.CONNECT_GAP_MILLIS; click += 50L) {
      assertThat(chain.combo.connect(player, zombie.uuid(), max, window, start + click)).isZero();
    }
    assertThat(chain.combo.connect(player, zombie.uuid(), max, window, start + UnarmedCombo.CONNECT_GAP_MILLIS)).isEqualTo(2);
  }

  @Test
  void aDamageEventOnTheSameSwingAsAConnectAddsNoSecondStack() {
    UnarmedComboChain chain = learnBase(UnarmedComboChain.class, 3);
    chain.combo.open(player, 1, chain.getMaxStacks(3), chain.getComboWindowMillis(3), System.currentTimeMillis() - 300L);
    FakeLiving zombie = zombie();
    zombie.setNoDamageTicks(18);

    adapt.post(new PrePlayerAttackEntityEvent(player, zombie, true));
    double bonus = chain.bonus(player);
    EntityDamageByEntityEvent hit = punch(zombie, 1D);

    assertThat(chain.stacks(player)).isEqualTo(2);
    assertThat(hit.damage()).isCloseTo(1D + bonus, within(1.0E-9D));
  }

  @Test
  void unbrokenComboCountsAPunchIntoHurtImmunityAndSlowsTheTarget() {
    mutate();
    UnbrokenCombo combo = learnUpgrade(UnbrokenCombo.class, 1);
    combo.combo.open(player, 1, combo.getMaxStacks(1), combo.getComboWindowMillis(1), System.currentTimeMillis() - 300L);
    FakeLiving zombie = zombie();
    zombie.setNoDamageTicks(18);

    adapt.post(new PrePlayerAttackEntityEvent(player, zombie, true));

    assertThat(combo.stacks(player)).isEqualTo(2);
    assertThat(zombie.effect(Id.minecraft("slowness"))).isNotNull();
  }

  @Test
  void aMissedSwingCostsUnbrokenComboOneStackAndSaysSo() {
    mutate();
    UnbrokenCombo combo = learnUpgrade(UnbrokenCombo.class, 1);
    int max = combo.getMaxStacks(1);
    combo.combo.open(player, 4, max, combo.getComboWindowMillis(1), System.currentTimeMillis() - 1000L);

    swing();
    assertThat(combo.stacks(player)).isEqualTo(3);
    swing();
    assertThat(combo.stacks(player)).isEqualTo(3);
    assertThat(String.join("\n", player.actionBars())).contains("Combo 3/" + max + ", swing missed");
  }

  @Test
  void aMissedSwingOnTheLastStackEndsUnbrokenCombo() {
    mutate();
    UnbrokenCombo combo = learnUpgrade(UnbrokenCombo.class, 1);
    combo.combo.open(player, 1, combo.getMaxStacks(1), combo.getComboWindowMillis(1), System.currentTimeMillis() - 1000L);

    swing();

    assertThat(combo.stacks(player)).isZero();
    assertThat(String.join("\n", player.actionBars())).contains("Combo 0/" + combo.getMaxStacks(1) + ", swing missed");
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

  private <A extends Adaptation<?>> A learnBase(Class<A> type, int level) {
    A adaptation = registry.getSkill("unarmed").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A learnUpgrade(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("unarmed")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("unarmed").setAdaptation(upgrade, level);
    return upgrade;
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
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
