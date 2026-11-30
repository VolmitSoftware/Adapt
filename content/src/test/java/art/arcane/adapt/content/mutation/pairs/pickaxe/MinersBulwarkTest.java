package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Blocking, first ability: Miner's Bulwark guards your back while you bore. */
class MinersBulwarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shield;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    bench.kit.mutate("pickaxe", "blocking");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    shield = FakeItem.tool("shield", 336).withDamage(10);
    bench.player.inventory().setOffHand(shield);
    bench.player.setSneaking(true);
    bench.world.set(0, 60, 1, "stone").set(0, 61, 1, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBoredFaceMendsTheShieldAndAHitFromBehindIsPartlyCaught() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.FIRST, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(9);
    assertThat(hitFrom(-3D)).isCloseTo(6D, Offset.offset(1.0E-6D));
  }

  @Test
  void aHitFromTheFrontIsNotCaught() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.FIRST, 3);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(hitFrom(4D)).isEqualTo(10D);
  }

  private double hitFrom(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 0.5D + z);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }
}
