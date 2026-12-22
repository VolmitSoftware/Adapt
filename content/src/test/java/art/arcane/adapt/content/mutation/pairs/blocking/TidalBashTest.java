package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Seaborne, third ability: Tidal Bash sweeps and soaks what a bash lands on and opens Storm Strike. */
class TidalBashTest {
  /** Speed the shield bash itself already gives the target along its line. */
  private static final double BASH_PUSH = 0.3D;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashSweepsAndSoaksTheConeAheadAndLeavesTheCreaturesOutsideIt() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving inCone = shield.zombie(1.0D, 4.5D);
    FakeLiving behind = shield.zombie(0.5D, -3D);
    FakeLiving tooFar = shield.zombie(0.5D, 9D);

    shield.bash(target, 4D);

    assertThat(target.velocity().z()).isGreaterThan(0.3D);
    assertThat(inCone.velocity().z()).isGreaterThan(0.3D);
    assertThat(SeaborneWet.soaked(target.uuid())).isTrue();
    assertThat(SeaborneWet.soaked(inCone.uuid())).isTrue();
    assertThat(behind.velocity().lengthSquared()).isZero();
    assertThat(SeaborneWet.soaked(behind.uuid())).isFalse();
    assertThat(SeaborneWet.soaked(tooFar.uuid())).isFalse();
  }

  @Test
  void theFirstLevelShovesFourBlocksWorthOfSpeed() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.velocity().z()).isCloseTo(4D / 2.2D + BASH_PUSH, within(0.01D));
  }

  @Test
  void theTopLevelShovesEightBlocksWorthOfSpeed() {
    shield.ability(AbilitySlot.THIRD, 3, TidalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.velocity().z()).isCloseTo(8D / 2.2D + BASH_PUSH, within(0.01D));
  }

  @Test
  void soakLastsSixSecondsForCreaturesAndThreeForPlayers() {
    TidalBash bash = shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);

    assertThat(bash.getConfig().soakTicks).isEqualTo(120);
    assertThat(bash.getConfig().playerSoakTicks).isEqualTo(60);
    assertThat(bash.getConfig().pushByLevel).containsExactly(4D, 6D, 8D);
  }

  @Test
  void aPlayerIsShovedHalfAsFarAndSoakedToo() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);
    FakeLiving zombie = shield.zombie(0.5D, 3D);

    shield.bash(rival, 4D);

    assertThat(rival.velocity().z()).isPositive();
    assertThat(rival.velocity().z()).isLessThan(zombie.velocity().z());
    assertThat(SeaborneWet.soaked(rival.uuid())).isTrue();
  }

  @Test
  void aSoakedCreatureDrawsStormStrikeOnADryPlayersHit() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    assertThat(SeaborneWet.isWet(shield.bench.player)).isFalse();
    EntityDamageByEntityEvent landed = shield.bench.kit.hit(shield.bench.player, target, 10D, false);
    shield.bench.advance(2);

    assertThat(landed.damage()).isGreaterThan(10D);
    assertThat(shield.bench.world.lightningStrikes()).hasSize(1);
  }

  @Test
  void anUnsoakedCreatureDrawsNoStormStrikeOnADryPlayersHit() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    shield.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving bystander = shield.zombie(0.5D, -3D);

    EntityDamageByEntityEvent landed = shield.bench.kit.hit(shield.bench.player, bystander, 10D, false);
    shield.bench.advance(2);

    assertThat(landed.damage()).isCloseTo(10D, within(1.0E-6D));
    assertThat(shield.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void impalingCountsASoakedZombieAsWet() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bench.player.inventory().setMainHand(FakeItem.tool("trident", 250).enchant("impaling", 2));
    assertThat(shield.bench.kit.hit(shield.bench.player, target, 10D, false).damage()).isCloseTo(10D, within(1.0E-6D));

    shield.bash(target, 4D);
    shield.bench.player.inventory().setMainHand(FakeItem.tool("trident", 250).enchant("impaling", 2));

    assertThat(shield.bench.kit.hit(shield.bench.player, target, 10D, false).damage()).isCloseTo(15D, within(1.0E-6D));
  }

  @Test
  void theWavePutsOutFireOnTheBasher() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    shield.bench.player.setFireTicks(100);

    shield.bash(shield.zombie(0.5D, 2D), 4D);

    assertThat(shield.bench.player.fireTicks()).isZero();
  }

  @Test
  void aCreatureTheBasherMayNotHarmIsNeitherShovedNorSoaked() {
    shield.ability(AbilitySlot.THIRD, 1, TidalBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving guarded = shield.zombie(0.5D, 4D);
    Protector claim = new Claim(3D);
    AdaptApi.protection().register(claim);
    try {
      shield.bash(target, 4D);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(SeaborneWet.soaked(target.uuid())).isTrue();
    assertThat(SeaborneWet.soaked(guarded.uuid())).isFalse();
    assertThat(guarded.velocity().lengthSquared()).isZero();
  }

  /** Land past {@code edge} along z that the basher may not hurt in. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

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
      return check != ProtectionCheck.PVE || location == null || location.z() < edge;
    }
  }
}
