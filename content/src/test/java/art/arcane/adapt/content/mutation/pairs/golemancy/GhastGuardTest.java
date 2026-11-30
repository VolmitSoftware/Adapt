package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GhastGuardTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillNether.class;
  }

  @Override
  String partner() {
    return "nether";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGuardianKnocksTheFireballBackTowardTheGhast() {
    learn(1);
    assertThat(handler(GhastGuard.class)).isNotNull();
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving ghast = mob("ghast", 20.5D, 0.5D);
    FakeProjectile fireball = fireball(ghast);

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(fireball, bench.player, null, null));
    bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(fireball.velocity().x()).isPositive();
  }

  @Test
  void eachGuardianWaitsBetweenKnocks() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving ghast = mob("ghast", 20.5D, 0.5D);
    bench.adapt.post(new ProjectileHitEvent(fireball(ghast), bench.player, null, null));

    assertThat(bench.adapt.post(new ProjectileHitEvent(fireball(ghast), bench.player, null, null)).isCancelled()).isFalse();
  }

  @Test
  void withoutAGuardianNearTheFireballLands() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeLiving ghast = mob("ghast", 20.5D, 0.5D);

    assertThat(bench.adapt.post(new ProjectileHitEvent(fireball(ghast), bench.player, null, null)).isCancelled()).isFalse();
  }

  private FakeProjectile fireball(FakeLiving ghast) {
    FakeProjectile fireball = bench.world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(bench.world, 1.5D, 62D, 0.5D)));
    fireball.trait(EntityTrait.FIREBALL);
    fireball.setShooter(ghast);
    return fireball;
  }
}
