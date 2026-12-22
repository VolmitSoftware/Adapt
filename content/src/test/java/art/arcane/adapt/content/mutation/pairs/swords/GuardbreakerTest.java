package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Axes, first ability: Guardbreaker breaks the guard of whatever a sprinting Lunge Strike hits. */
class GuardbreakerTest {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillAxes.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
    swords.learn("swords", SwordsRiposteWindow.ID, SwordsRiposteWindow.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aLungeAtAnOpenGuardStillShredsFullStacksAndStaggersAndArmsTheRiposte() {
    learn(1);
    cleave = swords.bench.upgrade("axes", SunderingCleave.class, 1);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(cleave.stacks(swords.bench.player, zombie)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
  }

  @Test
  void aBlockingPlayerLosesTheShieldForTheLevelsTime() {
    FakePlayer blocker = blocker();
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 1);
    swords.bench.kit.hit(swords.bench.player, blocker, 4D, false);
    swords.bench.advance(1);
    assertThat(blocker.cooldownTicks(SHIELD)).isEqualTo(80);

    stop();
    start();
    FakePlayer second = blocker();
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 3);
    swords.bench.kit.hit(swords.bench.player, second, 4D, false);
    swords.bench.advance(1);
    assertThat(second.cooldownTicks(SHIELD)).isEqualTo(120);
    assertThat(second.isBlocking()).isFalse();
  }

  @Test
  void aPlayerIsNeverStaggered() {
    learn(3);
    FakePlayer blocker = blocker();

    swords.bench.kit.hit(swords.bench.player, blocker, 4D, false);

    assertThat(blocker.hasEffect(SLOWNESS)).isFalse();
    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
  }

  @Test
  void theCooldownIsTenEightAndSixSecondsAndHoldsASecondLungeBack() {
    Guardbreaker ability = learn(1);
    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
    FakeLiving other = MutationKit.zombie(swords.bench.world, 1.5D, 61D, 2.5D);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.kit.hit(swords.bench.player, other, 4D, false);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(other.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aWalkingHitBreaksNothing() {
    learn(3);
    swords.bench.player.setSprinting(false);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isFalse();
  }

  @Test
  void aClaimedPlayerKeepsItsShieldUp() {
    learn(3);
    FakePlayer blocker = blocker();
    Protector claim = new Claim(blocker.uuid());
    AdaptApi.protection().register(claim);
    try {
      swords.bench.kit.hit(swords.bench.player, blocker, 4D, false);
      swords.bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(blocker.cooldownTicks(SHIELD)).isZero();
  }

  private Guardbreaker learn(int level) {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, level);
    Guardbreaker ability = swords.bench.handler("swords", "axes", AbilitySlot.FIRST, Guardbreaker.class);
    assertThat(ability).isNotNull();
    return ability;
  }

  private FakePlayer blocker() {
    FakePlayer blocker = swords.bench.platform.player("Blocker", 0.5D, 61D, 2.5D);
    swords.bench.adapt.join(blocker);
    blocker.holding(FakeItem.of("shield"));
    blocker.setBlocking(true);
    return blocker;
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
