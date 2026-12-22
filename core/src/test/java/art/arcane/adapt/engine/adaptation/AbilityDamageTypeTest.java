package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.HurtCooldownMob;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AbilityDamageTypeTest {
  private static final Id MAGIC = Id.minecraft("magic");

  private final FakeWorld world = new FakeWorld("world");
  private final FakePlayer player = new FakePlayer("Striker", new Loc(world, 0D, 64D, 0D));

  @TempDir
  Path data;

  @Test
  void dealAsLandsTheChosenTypeCreditedToTheSource() {
    Typed mob = world.add(new Typed(new Loc(world, 1D, 64D, 0D)));

    AbilityDamage.dealAs(mob, 5D, MAGIC, player);

    assertThat(mob.damageTaken()).isEqualTo(5D);
    assertThat(mob.lastDamageType()).isEqualTo(MAGIC);
    assertThat(mob.lastDamageSource()).isSameAs(player);
    assertThat(mob.dealingWhenHit).isTrue();
    assertThat(AbilityDamage.dealing()).isFalse();
  }

  @Test
  void dealAsLandsInFullInsideTheHurtCooldownAndLeavesItAsItWas() {
    HurtCooldownMob mob = HurtCooldownMob.zombie(world, 1D, 64D, 0D);
    mob.damage(8.1D, player);
    mob.tick(3);

    AbilityDamage.dealAs(mob, 3D, MAGIC, player);

    assertThat(mob.damageTaken()).isEqualTo(11.1D);
    assertThat(mob.noDamageTicks()).isEqualTo(17);
    assertThat(mob.lastHurtAmount()).isEqualTo(8.1D);
  }

  @Test
  void theApiDealsThroughTheRunningCore() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer striker = platform.player("Striker", 0D, 64D, 0D);
    Typed mob = platform.world().add(new Typed(new Loc(platform.world(), 1D, 64D, 0D)));
    try (TestAdapt adapt = TestAdapt.start(platform, List.of())) {
      art.arcane.adapt.api.ability.AbilityDamage.dealAs(mob, 4D, MAGIC, striker);

      assertThat(adapt.handlerFailures()).isEmpty();
    }

    assertThat(mob.damageTaken()).isEqualTo(4D);
    assertThat(mob.lastDamageType()).isEqualTo(MAGIC);
    assertThat(mob.dealingWhenHit).isTrue();
  }

  /** Records whether a typed hit landed while ability damage was being dealt. */
  private static final class Typed extends FakeLiving {
    private boolean dealingWhenHit;

    private Typed(Loc at) {
      super(Id.minecraft("zombie"), at);
    }

    @Override
    public void damage(double amount, Id damageType, EntityRef source) {
      dealingWhenHit = AbilityDamage.dealing();
      super.damage(amount, damageType, source);
    }
  }
}
