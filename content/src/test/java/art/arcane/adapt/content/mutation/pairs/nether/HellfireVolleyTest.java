package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HellfireVolleyTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aPunchedFireballFliesFaster() {
    nether.learn(AbilitySlot.THIRD, 1, HellfireVolley.class);
    FakeProjectile fireball = punched();

    assertThat(fireball.velocity().z()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelSendsItBackFastest() {
    nether.learn(AbilitySlot.THIRD, 3, HellfireVolley.class);
    FakeProjectile fireball = punched();

    assertThat(fireball.velocity().z()).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aHeldItemPunchDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, HellfireVolley.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeProjectile fireball = punched();

    assertThat(fireball.velocity().z()).isEqualTo(1D);
  }

  private FakeProjectile punched() {
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));
    fireball.setVelocity(new Vec3(0D, 0D, 1D));
    nether.bench.adapt.post(new EntityDamageByEntityEvent(fireball, nether.bench.player, nether.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    nether.bench.advance(1);
    return fireball;
  }
}
