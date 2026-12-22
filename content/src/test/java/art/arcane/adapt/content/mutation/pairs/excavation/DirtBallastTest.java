package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.content.DeathSave;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.damage.DamageEventDispatcher;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DirtBallastTest {
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRift.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private DirtBallast learn(int level) {
    Ground.setUp(bench, "rift", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "rift", AbilitySlot.THIRD, DirtBallast.class) : null;
  }

  @Test
  void aKillingHitSpendsInventoryDirtToBlinkYouClear() {
    learn(1);
    floor();
    bench.player.inventory().setItem(3, dirt(40));

    EntityDamageEvent hit = killingHit();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.inventory().item(3).amount()).isEqualTo(16);
    assertThat(bench.player.location().distance(new Loc(bench.world, 0.5D, 61D, 0.5D))).isGreaterThan(4D);
  }

  @Test
  void theEnderChestPaysWhatTheInventoryLacks() {
    learn(3);
    floor();
    bench.player.inventory().setItem(3, dirt(2));
    bench.player.enderChest().addItem(dirt(20));

    assertThat(killingHit().isCancelled()).isTrue();
    assertThat(bench.player.inventory().contains(DIRT, 1)).isFalse();
    assertThat(bench.player.enderChest().contains(DIRT, 14)).isTrue();
    assertThat(bench.player.enderChest().contains(DIRT, 15)).isFalse();
  }

  @Test
  void aPearlInTheInventoryNoLongerBlocksTheSave() {
    learn(3);
    floor();
    bench.player.inventory().setItem(3, dirt(64));
    bench.player.inventory().addItem(FakeItem.of("ender_pearl"));

    assertThat(killingHit().isCancelled()).isTrue();
  }

  @Test
  void whenAnotherSaveCatchesTheHitNoDirtIsSpent() {
    DirtBallast ballast = learn(3);
    floor();
    bench.player.inventory().setItem(3, dirt(64));
    DamageEventDispatcher saves = new DamageEventDispatcher();
    saves.register(ballast, EntityDamageEvent.class, ballast::on, false);
    saves.register(new StubSave(), EntityDamageEvent.class, (EntityDamageEvent e) -> e.setCancelled(true), false);

    EntityDamageEvent hit = new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        40D, FinalDamage.IDENTITY);
    saves.onDamage(hit);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.inventory().item(3).amount()).isEqualTo(64);
  }

  @Test
  void itRanksLastAmongDeathSaves() {
    DirtBallast ballast = learn(1);

    assertThat(ballast.deathSavePriority(bench.player)).isEqualTo(CommonPreferences.DeathSavePriority.LAST);
  }

  @Test
  void withTooLittleDirtTheHitKills() {
    learn(1);
    floor();
    bench.player.inventory().setItem(3, dirt(20));
    bench.player.enderChest().addItem(dirt(3));

    assertThat(killingHit().isCancelled()).isFalse();
    assertThat(bench.player.inventory().item(3).amount()).isEqualTo(20);
  }

  @Test
  void aSpotBehindAWallIsSkipped() {
    learn(3);
    floor();
    bench.player.teleport(new Loc(bench.world, 0.5D, 61D, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    for (int x = -2; x <= 2; x++) {
      for (int y = 61; y <= 64; y++) {
        bench.world.set(x, y, -2, "stone");
      }
    }
    bench.player.inventory().setItem(3, dirt(64));

    assertThat(killingHit().isCancelled()).isTrue();
    assertThat(bench.player.location().z()).isGreaterThan(-1D);
  }

  private void floor() {
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(x, 60, z, "stone");
      }
    }
  }

  private static FakeItem dirt(int amount) {
    FakeItem dirt = FakeItem.of("dirt");
    dirt.setAmount(amount);
    return dirt;
  }

  /** A death save at the normal rank, ordered after Dirt Ballast within a rank, so only the rank puts it first. */
  private static final class StubSave implements DeathSave {
    @Override
    public int defaultOrder() {
      return 100;
    }
  }

  private EntityDamageEvent killingHit() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        40D, FinalDamage.IDENTITY));
  }
}
