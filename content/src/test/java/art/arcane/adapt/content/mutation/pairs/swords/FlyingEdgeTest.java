package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Axes, second ability: Flying Edge throws the sword at a creature out of reach. */
class FlyingEdgeTest {
  private static final double ATTACK = 6D;
  private static final Id SWORD = Id.minecraft("iron_sword");

  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillAxes.class);
    swords.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSneakingClickAtAZombieTwelveBlocksOutThrowsTheSwordForTheLevelsShare() {
    learn(2);
    DuelMob zombie = zombie(12D);

    click(true);
    swords.bench.advance(30);

    assertThat(zombie.damageTaken()).isCloseTo(ATTACK * 1.3D, within(1.0E-6D));
  }

  @Test
  void theSwordNeverLeavesTheInventoryAndPaysTwoDurabilityAndTheLevelsCooldown() {
    learn(3);
    zombie(10D);

    click(true);

    assertThat(swords.bench.player.inventory().mainHand().type()).isEqualTo(SWORD);
    assertThat(swords.bench.player.inventory().mainHand().damage()).isEqualTo(2);
    assertThat(swords.bench.player.cooldownTicks(SWORD)).isEqualTo(40);
    swords.bench.advance(40);
    assertThat(swords.bench.player.inventory().mainHand().type()).isEqualTo(SWORD);
  }

  @Test
  void theCooldownIsSixtyFiftyAndFortyTicks() {
    for (int level = 1; level <= 3; level++) {
      stop();
      start();
      learn(level);
      zombie(10D);
      click(true);
      assertThat(swords.bench.player.cooldownTicks(SWORD)).isEqualTo(70 - level * 10);
    }
  }

  @Test
  void theLevelsRangeAndShareScale() {
    learn(1);
    DuelMob near = zombie(15D);
    DuelMob out = zombie(20D);
    out.moveTo(new Loc(swords.bench.world, 3.5D, 61D, 20.5D));
    click(true);
    swords.bench.advance(30);
    assertThat(near.damageTaken()).isCloseTo(ATTACK * 1.1D, within(1.0E-6D));

    stop();
    start();
    learn(3);
    DuelMob far = zombie(23D);
    click(true);
    swords.bench.advance(40);
    assertThat(far.damageTaken()).isCloseTo(ATTACK * 1.5D, within(1.0E-6D));
  }

  @Test
  void aZombieBeyondTheLevelsRangeIsNotThrownAt() {
    learn(1);
    DuelMob zombie = zombie(18D);

    click(true);
    swords.bench.advance(30);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(swords.bench.player.hasCooldown(SWORD)).isFalse();
  }

  @Test
  void aClickWithoutSneakingThrowsNothing() {
    learn(3);
    DuelMob zombie = zombie(10D);

    click(false);
    swords.bench.advance(30);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(swords.bench.player.hasCooldown(SWORD)).isFalse();
  }

  @Test
  void aZombieInsideFiveBlocksIsALeftToANormalSwing() {
    learn(3);
    DuelMob zombie = zombie(4D);

    click(true);
    swords.bench.advance(30);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(swords.bench.player.hasCooldown(SWORD)).isFalse();
  }

  @Test
  void aPlainClickStillCutsPlantsWithMachete() {
    learn(3);
    swords.machete(1);
    swords.set(swords.swingCenter(), "jungle_leaves");
    BlockPos at = swords.swingCenter();

    swords.swing();
    // At level one the foliage cut can be scheduled for the following tick.
    swords.bench.advance(2);

    assertThat(swords.block(at).type()).isNotEqualTo(Id.minecraft("jungle_leaves"));
  }

  @Test
  void theThrowCarriesTheSwordsWitherbladeBleed() {
    learn(3);
    swords.learn("swords", Witherblade.ID, Witherblade.class, 1);
    DuelMob zombie = zombie(10D);

    click(true);
    swords.bench.advance(30);

    assertThat(SwordsKit.bleeding(zombie)).isTrue();
  }

  @Test
  void aRaisedShieldFacingTheThrowStopsIt() {
    learn(3);
    FakePlayer rival = swords.bench.platform.player("Rival", 0.5D, 61D, 10.5D);
    rival.moveTo(new Loc(swords.bench.world, 0.5D, 61D, 10.5D, 180F, 0F));
    rival.setBlocking(true);

    click(true);
    swords.bench.advance(30);

    assertThat(rival.health()).isEqualTo(20D);
  }

  @Test
  void aClaimedCreatureIsNotThrownAt() {
    learn(3);
    DuelMob villager = swords.bench.world.add(new DuelMob(Id.minecraft("villager"), new Loc(swords.bench.world, 0.5D, 61D, 10.5D)));
    villager.trait(EntityTrait.VILLAGER);
    villager.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    villager.setHealth(20D);
    Protector claim = new Claim(villager.uuid());
    AdaptApi.protection().register(claim);
    try {
      click(true);
      swords.bench.advance(30);
      assertThat(swords.bench.player.hasCooldown(SWORD)).isFalse();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(villager.damageTaken()).isZero();
  }

  private void learn(int level) {
    swords.ability("axes", AbilitySlot.SECOND, level);
    assertThat(swords.bench.handler("swords", "axes", AbilitySlot.SECOND, FlyingEdge.class)).isNotNull();
  }

  private DuelMob zombie(double distance) {
    return DuelMob.monster(swords.bench.world, 0.5D, 0.5D + distance);
  }

  private PlayerInteractEvent click(boolean sneaking) {
    swords.bench.player.setSneaking(sneaking);
    return swords.swing();
  }

  /** A claim that refuses every action on one creature. */
  private record Claim(UUID creature) implements Protector {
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
