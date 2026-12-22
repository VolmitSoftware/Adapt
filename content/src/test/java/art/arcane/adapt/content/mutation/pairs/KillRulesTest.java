package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class KillRulesTest {
  private static final Id TRAP = Id.adapt("architect/test_trap");
  private static final long OWNER_WINDOW = 5_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final KillRules.Ledger ledger = new KillRules.Ledger();
  private TargetRulesTest.Mob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillHunter.class));
    zombie = TargetRulesTest.Mob.at(bench.platform, "zombie", 2D);
  }

  @AfterEach
  void stop() {
    ledger.forget(death());
    bench.close();
  }

  @Test
  void crammingThenAKillReadsEnvironmental() {
    assertThat(KillRules.environmentalRecently(zombie, KillRules.FARM_WINDOW_MILLIS)).isFalse();

    ledger.on(new EntityDamageEvent(zombie, DamageCause.CRAMMING, Id.minecraft("cramming"), 6D, FinalDamage.IDENTITY));

    assertThat(KillRules.environmentalRecently(zombie, KillRules.FARM_WINDOW_MILLIS)).isTrue();

    ledger.on(new EntityRemoveEvent(zombie, EntityRemoveEvent.Cause.UNKNOWN));

    assertThat(KillRules.environmentalRecently(zombie, KillRules.FARM_WINDOW_MILLIS)).isFalse();
  }

  @Test
  void playerDamageIsNotEnvironmental() {
    hit(bench.player, 4D);

    assertThat(KillRules.environmentalRecently(zombie, KillRules.FARM_WINDOW_MILLIS)).isFalse();
  }

  @Test
  void aBarrenKillDropsNoXpOrItems() {
    KillRules.barren(zombie, bench.player.uuid(), TRAP, OWNER_WINDOW, true);
    EntityDeathEvent death = death();

    ledger.barren(death);

    assertThat(death.droppedExp()).isZero();
    assertThat(death.drops()).isEmpty();
  }

  @Test
  void aBarrenKillCanKeepItsItems() {
    KillRules.barren(zombie, bench.player.uuid(), TRAP, OWNER_WINDOW, false);
    EntityDeathEvent death = death();

    ledger.barren(death);

    assertThat(death.droppedExp()).isZero();
    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void theOwnersOwnRecentHitKeepsTheDrops() {
    hit(bench.player, 2D);
    KillRules.barren(zombie, bench.player.uuid(), TRAP, OWNER_WINDOW, true);
    EntityDeathEvent death = death();

    ledger.barren(death);

    assertThat(death.droppedExp()).isEqualTo(5);
    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void anUnmarkedDeathKeepsItsDrops() {
    EntityDeathEvent death = death();

    ledger.barren(death);

    assertThat(death.droppedExp()).isEqualTo(5);
  }

  @Test
  void theTopDealerIsWhoeverDealtTheMost() {
    FakePlayer other = bench.platform.player("Other", 3D, SignatureBench.Y, 0D);
    hit(bench.player, 3D);
    hit(other, 4D);
    hit(bench.player, 2D);

    assertThat(KillRules.topDealer(zombie)).isEqualTo(bench.player);
    assertThat(KillRules.playerShare(zombie, bench.player.uuid())).isCloseTo(5D / 20D, within(1.0E-9D));
    assertThat(KillRules.playerShare(zombie, other.uuid())).isCloseTo(4D / 20D, within(1.0E-9D));
  }

  @Test
  void aShareNeverPassesTheWholeLifeAndEndsWithIt() {
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    hit(bench.player, 15D);
    hit(bench.player, 15D);

    assertThat(KillRules.playerShare(zombie, bench.player.uuid())).isEqualTo(1D);

    ledger.forget(death());

    assertThat(KillRules.playerShare(zombie, bench.player.uuid())).isZero();
    assertThat(KillRules.topDealer(zombie)).isNull();
  }

  private void hit(EntityRef attacker, double damage) {
    ledger.on(new EntityDamageByEntityEvent(zombie, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDeathEvent death() {
    LivingRef victim = zombie;
    return new EntityDeathEvent(victim, null, null, null, DamageCause.CUSTOM,
        List.of(bench.platform.items().create(Id.minecraft("rotten_flesh"), 1)), 5);
  }
}
