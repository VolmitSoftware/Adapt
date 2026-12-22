package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Chronos, second ability: Echoed Wounds replays the sword cuts of a Second Chance rewind. */
class EchoedWoundsTest {
  private static final int LANDING_TICKS = 5;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aManualRewindReplaysFortyPercentAtLevelOne() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.SECOND, EchoedWounds.class)).isNotNull();
    DuelMob foe = fight();

    cut(foe, 10D);
    rewind();

    assertThat(foe.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theReplayShareRisesWithTheLevel() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 2);
    DuelMob foe = fight();
    cut(foe, 10D);
    rewind();
    assertThat(foe.damageTaken()).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void theTopLevelReplaysEverythingUpToTheCap() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    DuelMob foe = fight();

    cut(foe, 30D);
    cut(foe, 30D);
    rewind();

    assertThat(foe.damageTaken()).isCloseTo(40D, within(1.0E-9D));
  }

  @Test
  void aDeathSaveRewindReplaysToo() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    DuelMob foe = fight();

    cut(foe, 10D);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 500D, FinalDamage.IDENTITY));
    bench.advance(LANDING_TICKS);

    assertThat(foe.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aPlayerTakesHalfOfTheReplayAtMostTenBeforeArmor() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 11.5D, SignatureBench.Y, 0.5D)));
    fight();
    cut(rival, 8D);
    rewind();
    assertThat(rival.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aPlayerReplayIsCappedAtTen() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 11.5D, SignatureBench.Y, 0.5D)));
    fight();

    cut(rival, 60D);
    rewind();

    assertThat(rival.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aProtectedPlayerTakesNoReplay() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 11.5D, SignatureBench.Y, 0.5D)));
    fight();
    cut(rival, 20D);
    Protector noPvp = new Protector() {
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
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      rewind();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void cutsOlderThanTheWindowAreNotReplayed() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 1);
    bench.handler("swords", "chronos", AbilitySlot.SECOND, EchoedWounds.class).getConfig().windowMillisByLevel = new long[]{-1L};
    DuelMob foe = fight();

    cut(foe, 10D);
    rewind();

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsReplayed() {
    bench.kit.mutate("swords", "chronos");
    DuelMob foe = fight();

    cut(foe, 10D);
    rewind();

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void theReplayLandsOnceAndIsNotRecordedAsACut() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 3);
    DuelMob foe = fight();

    cut(foe, 10D);
    rewind();
    bench.advance(20);

    assertThat(foe.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theEchoCueFollowsTheTargetAndFallsBackToAmberDust() {
    bench.ability("swords", "chronos", AbilitySlot.SECOND, 1);
    DuelMob foe = fight();
    cut(foe, 10D);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      rewind();

      List<SwordsCueSpy.Sent> sent = spy.named("echoed_wounds");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).at().x()).isEqualTo(foe.location().x());
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("dust"));
    }
  }

  private DuelMob fight() {
    bench.upgrade("chronos", SecondChance.class, 1);
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here));
    bench.player.moveTo(new Loc(bench.world, 10.5D, SignatureBench.Y, 0.5D));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    return DuelMob.monster(bench.world, 11.5D, 0.5D);
  }

  private void cut(FakeLiving target, double damage) {
    bench.kit.hit(bench.player, target, damage, false);
  }

  private void rewind() {
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
    bench.player.setSneaking(false);
    bench.advance(LANDING_TICKS);
  }
}
