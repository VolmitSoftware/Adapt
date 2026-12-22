package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Discovery, first ability: Weak Point opens a studied creature's armor after a parry. */
class WeakPointTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final double ARMOR = 10D;
  private static final double SWING = 10D;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryOnACappedSpeciesPiercesHalfTheArmorAndAddsAFifthAtLevelOne() {
    learn(1);
    study(ZOMBIE, 50D);
    FakeLiving zombie = armored(shield.zombie(0.5D, 2.5D));
    double plain = swing(zombie).damage();

    shield.parry(zombie);
    double dealt = swing(zombie).damage();

    assertThat(CombatMath.armorReduced(dealt, ARMOR, 0D)).isCloseTo(landed(plain * 1.2D, 0.5D), within(1.0E-3D));
  }

  @Test
  void theTopLevelIgnoresAllArmorAndAddsTwoFifths() {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving zombie = armored(shield.zombie(0.5D, 2.5D));
    double plain = swing(zombie).damage();

    shield.parry(zombie);
    double dealt = swing(zombie).damage();

    assertThat(CombatMath.armorReduced(dealt, ARMOR, 0D)).isCloseTo(plain * 1.4D, within(1.0E-3D));
  }

  @Test
  void notesBelowTheCapGiveHalfThePayoff() {
    learn(3);
    study(ZOMBIE, 0.05D);
    FakeLiving zombie = armored(shield.zombie(0.5D, 2.5D));
    double plain = swing(zombie).damage();

    shield.parry(zombie);
    double dealt = swing(zombie).damage();

    assertThat(CombatMath.armorReduced(dealt, ARMOR, 0D)).isCloseTo(landed(plain * 1.2D, 0.5D), within(1.0E-3D));
  }

  @Test
  void anUnstudiedSpeciesOpensNothing() {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving husk = armored(shield.bench.world.add(new FakeLiving(Id.minecraft("husk"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D))));

    shield.parry(husk);

    assertThat(swing(husk).damage()).isEqualTo(SWING);
  }

  @Test
  void theOpeningLastsFourSecondsAndThenCloses() throws InterruptedException {
    WeakPoint weak = learn(3);
    assertThat(weak.getConfig().windowMillis).isEqualTo(4000L);
    weak.getConfig().windowMillis = 1500L;
    study(ZOMBIE, 50D);
    FakeLiving zombie = armored(shield.zombie(0.5D, 2.5D));
    double plain = swing(zombie).damage();

    shield.parry(zombie);
    assertThat(swing(zombie).damage()).isGreaterThan(plain);
    Thread.sleep(1600L);

    assertThat(swing(zombie).damage()).isEqualTo(plain);
  }

  @Test
  void aBossTakesTheBonusButKeepsItsArmor() {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving boss = armored(shield.zombie(0.5D, 2.5D));
    boss.trait(EntityTrait.BOSS);
    double plain = swing(boss).damage();

    shield.parry(boss);

    assertThat(swing(boss).damage()).isCloseTo(plain * 1.4D, within(1.0E-6D));
  }

  @Test
  void aParriedPlayerTakesOnlyTheSmallBonusAndNoArmorIgnore() {
    learn(3);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    shield.parry(rival);

    assertThat(swing(rival).damage()).isCloseTo(SWING * 1.2D, within(1.0E-6D));
  }

  @Test
  void aHitWithoutAParryIsPlain() {
    learn(3);
    study(ZOMBIE, 50D);
    FakeLiving zombie = armored(shield.zombie(0.5D, 2.5D));
    double plain = swing(zombie).damage();

    shield.blocked(zombie, 3D);

    assertThat(swing(zombie).damage()).isEqualTo(plain);
  }

  private WeakPoint learn(int level) {
    WeakPoint weak = shield.ability(AbilitySlot.FIRST, level, WeakPoint.class);
    ExplorersLuck luck = SkillHost.of(shield.bench.registry.getSkill("discovery")).getUpgrades().stream()
        .filter(ExplorersLuck.class::isInstance).map(ExplorersLuck.class::cast).findFirst().orElseThrow();
    shield.bench.profile.getData().getSkillLine("discovery").setAdaptation(luck, 1);
    return weak;
  }

  private static double landed(double damage, double pierce) {
    return (pierce * damage) + ((1D - pierce) * CombatMath.armorReduced(damage, ARMOR, 0D));
  }

  private static FakeLiving armored(FakeLiving creature) {
    creature.setAttributeBase(Attributes.ARMOR, ARMOR);
    creature.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    return creature;
  }

  private EntityDamageByEntityEvent swing(LivingRef target) {
    FakePlayer p = shield.bench.player;
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, p, p,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), SWING, false, FinalDamage.IDENTITY));
  }

  private void study(Id species, double bank) {
    SpeciesNotes.record(profile(), species, bank, bank);
  }

  private PlayerProfile profile() {
    return shield.bench.handler("blocking", "discovery", AbilitySlot.FIRST, WeakPoint.class).getPlayer(shield.bench.player);
  }
}
