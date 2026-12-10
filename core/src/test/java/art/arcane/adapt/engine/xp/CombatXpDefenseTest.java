package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

class CombatXpDefenseTest {
  private static final FakeWorld WORLD = new FakeWorld("world");
  private static final Loc SPOT = new Loc(WORLD, 0D, 64D, 0D);

  @Test
  void arrowsWithoutAShooterPayNoDefenseXp() {
    CombatXpLedger ledger = new CombatXpLedger();
    FakePlayer player = new FakePlayer("Blocker", SPOT);
    for (int i = 0; i < 3; i++) {
      FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), SPOT);
      assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, arrow), 4D)).isZero();
    }
  }

  @Test
  void farmedAttackersPayNoDefenseXp() throws Exception {
    AdaptConfig previous = install(TomlCodec.fromToml("rewardSpawnedMobKills = false\n", AdaptConfig.class));
    try {
      CombatXpLedger ledger = new CombatXpLedger();
      FakePlayer player = new FakePlayer("Blocker", SPOT);
      FakeLiving spawnerZombie = new FakeLiving(Id.minecraft("zombie"), SPOT);
      MobOrigin.record(spawnerZombie, CreatureSpawnEvent.Reason.SPAWNER);
      assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, spawnerZombie), 4D)).isZero();

      FakeLiving naturalZombie = new FakeLiving(Id.minecraft("zombie"), SPOT);
      assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, naturalZombie), 4D)).isEqualTo(4D);
    } finally {
      install(previous);
    }
  }

  @Test
  void shotsFromANaturalMobShareTheShootersBudget() {
    CombatXpLedger ledger = new CombatXpLedger();
    FakePlayer player = new FakePlayer("Blocker", SPOT);
    FakeLiving skeleton = new FakeLiving(Id.minecraft("skeleton"), SPOT);
    FakeProjectile first = new FakeProjectile(Id.minecraft("arrow"), SPOT);
    first.setShooter(skeleton);
    FakeProjectile second = new FakeProjectile(Id.minecraft("arrow"), SPOT);
    second.setShooter(skeleton);
    double budget = player.maxHealth();
    assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, first), budget)).isEqualTo(budget);
    assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, second), budget)).isZero();
  }

  @Test
  void unownedExplosivesPayNoDefenseXp() {
    CombatXpLedger ledger = new CombatXpLedger();
    FakePlayer player = new FakePlayer("Blocker", SPOT);
    for (String type : new String[] {"tnt", "tnt", "end_crystal"}) {
      FakeEntity explosive = new FakeEntity(Id.minecraft(type), SPOT);
      assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, explosive), 4D)).isZero();
    }
  }

  @Test
  void tntLitByOneIgniterSharesTheIgnitersBudget() {
    CombatXpLedger ledger = new CombatXpLedger();
    FakePlayer player = new FakePlayer("Blocker", SPOT);
    FakePlayer igniter = new FakePlayer("Igniter", SPOT);
    FakeEntity first = new FakeEntity(Id.minecraft("tnt"), SPOT);
    first.setResponsibleEntity(igniter);
    FakeEntity second = new FakeEntity(Id.minecraft("tnt"), SPOT);
    second.setResponsibleEntity(igniter);
    double budget = player.maxHealth();
    assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, first), budget)).isEqualTo(budget);
    assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, second), budget)).isZero();
  }

  @Test
  void tntLitByTheBlockerPaysNoDefenseXp() {
    CombatXpLedger ledger = new CombatXpLedger();
    FakePlayer player = new FakePlayer("Blocker", SPOT);
    FakeEntity tnt = new FakeEntity(Id.minecraft("tnt"), SPOT);
    tnt.setResponsibleEntity(player);
    assertThat(CombatXp.creditDefense(ledger, "blocking", player, hit(player, tnt), 4D)).isZero();
  }

  private static EntityDamageByEntityEvent hit(FakePlayer player, EntityRef damager) {
    return new EntityDamageByEntityEvent(player, damager, damager, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY);
  }

  private static AdaptConfig install(AdaptConfig config) throws ReflectiveOperationException {
    Field field = AdaptConfig.class.getDeclaredField("config");
    field.setAccessible(true);
    AdaptConfig previous = (AdaptConfig) field.get(null);
    field.set(null, config);
    return previous;
  }
}
