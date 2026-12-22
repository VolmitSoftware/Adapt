package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Axes, third ability: Relay Throw has your golems catch a thrown axe and throw it on. */
class RelayThrowTest extends GolemAbilityTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final double Y = SignatureBench.Y;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAxes.class;
  }

  @Override
  String partner() {
    return "axes";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  private void ready(int level) {
    learn(level);
    bench.upgrade("axes", Worldsplitter.class, 1);
  }

  private ProjectileRef throwAxe() {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef ball = flying();
    assertThat(ball).isNotNull();
    return ball;
  }

  private ProjectileRef flying() {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())) {
        return projectile;
      }
    }
    return null;
  }

  /** Lands the axe in flight on {@code mob} and lets what that sets off run. */
  private void land(ProjectileRef ball, FakeLiving mob) {
    ball.teleport(mob.location(), null);
    bench.adapt.post(new ProjectileHitEvent(ball, mob, null, null));
    bench.advance(2);
  }

  /** Follows the axe from golem to golem, landing each relay on the mob its flight points at, until it flies home. */
  private int chase(ProjectileRef first, FakeLiving firstMob, List<FakeLiving> mobs) {
    land(first, firstMob);
    int relays = 0;
    for (ProjectileRef ball = flying(); ball != null && relays < 12; ball = flying()) {
      relays++;
      Vec3 heading = ball.velocity().normalize();
      FakeLiving aimed = null;
      double best = -2D;
      for (FakeLiving mob : mobs) {
        double dot = heading.dot(mob.location().position().add(0D, 0.9D, 0D).subtract(ball.location().position()).normalize());
        if (dot > best) {
          best = dot;
          aimed = mob;
        }
      }
      land(ball, aimed);
    }
    return relays;
  }

  private int axes() {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && IRON_AXE.equals(item.type())) {
        count += item.amount();
      }
    }
    for (FakeItemEntity item : bench.world.items()) {
      if (item.isValid() && IRON_AXE.equals(item.item().type())) {
        count += item.item().amount();
      }
    }
    return count;
  }

  @Test
  void aThrowNearAGolemRelaysToASecondMob() {
    ready(1);
    assertThat(handler(RelayThrow.class)).isNotNull();
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    FakeLiving second = mob("zombie", 6.5D, 10.5D);
    ProjectileRef axe = throwAxe();

    land(axe, first);

    ProjectileRef relayed = flying();
    assertThat(relayed).isNotNull();
    assertThat(relayed.uuid()).isNotEqualTo(axe.uuid());
    assertThat(relayed.velocity().x()).isPositive();
    land(relayed, second);
    assertThat(second.damageTaken()).isGreaterThanOrEqualTo(10D);
  }

  @Test
  void noMobIsHitTwiceInOneThrow() {
    ready(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    FakeLiving second = mob("zombie", 6.5D, 10.5D);

    int relays = chase(throwAxe(), first, List.of(first, second));

    assertThat(relays).isEqualTo(1);
    assertThat(second.damageTaken()).isEqualTo(first.damageTaken() + 10D);
  }

  @Test
  void theAxeComesHomeOnceEvenWithAFullInventory() {
    ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    FakeLiving second = mob("zombie", 6.5D, 10.5D);
    ProjectileRef axe = throwAxe();
    for (int slot = 0; slot < 36; slot++) {
      if (bench.player.inventory().item(slot).isEmpty() && slot != bench.player.inventory().heldSlot()) {
        bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("stone"), 1));
      }
    }

    chase(axe, first, List.of(first, second));
    bench.advance(60);

    assertThat(axes()).isEqualTo(1);
  }

  @Test
  void levelOneRelaysThroughTwoGolems() {
    assertThat(relaysAt(1)).isEqualTo(2);
  }

  @Test
  void levelThreeRelaysThroughFiveGolems() {
    assertThat(relaysAt(3)).isEqualTo(5);
  }

  private int relaysAt(int level) {
    ready(level);
    for (int golem = 0; golem < 6; golem++) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D + golem, 6.5D);
    }
    List<FakeLiving> mobs = new ArrayList<>();
    for (int index = 0; index < 8; index++) {
      mobs.add(mob("zombie", index, 10.5D));
    }
    return chase(throwAxe(), mobs.get(0), mobs);
  }

  @Test
  void withoutAGolemNearTheAxeJustComesHome() {
    ready(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, -20.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    mob("zombie", 6.5D, 10.5D);
    ProjectileRef axe = throwAxe();

    land(axe, first);

    assertThat(flying()).isNull();
    bench.advance(60);
    assertThat(axes()).isEqualTo(1);
  }

  @Test
  void aGolemBehindAWallBreaksTheChain() {
    ready(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    mob("zombie", 6.5D, 10.5D);
    for (int x = 3; x <= 5; x++) {
      for (int z = 5; z <= 12; z++) {
        for (int y = (int) Y; y <= Y + 3; y++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }
    ProjectileRef axe = throwAxe();

    land(axe, first);

    assertThat(flying()).isNull();
  }

  @Test
  void playersAndOwnedMobsAreNeverRelayTargets() {
    ready(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    FakeLiving named = mob("zombie", 6.5D, 10.5D);
    named.setCustomName("Pet", true);
    bench.platform.player("Bystander", 5.5D, Y, 9.5D);
    ProjectileRef axe = throwAxe();

    land(axe, first);

    assertThat(flying()).isNull();
  }

  @Test
  void theThrowCooldownResetsWhenTheRelayedAxeStartsHome() {
    ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    FakeLiving second = mob("zombie", 6.5D, 10.5D);
    chase(throwAxe(), first, List.of(first, second));
    bench.advance(60);

    assertThat(bench.player.cooldownTicks(IRON_AXE)).isZero();
  }

  @Test
  void aPlainThrowKeepsItsCooldown() {
    ready(1);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    land(throwAxe(), first);
    bench.advance(60);

    assertThat(bench.player.cooldownTicks(IRON_AXE)).isPositive();
  }

  @Test
  void aRelayPlaysItsOwnCueAlongTheFlight() {
    ready(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    mob("zombie", 6.5D, 10.5D);
    List<AdaptEffectEvent> cues = watchCues();

    land(throwAxe(), first);

    assertThat(named(cues, GolemancyDeclarations.CUE_RELAY_THROW)).singleElement()
        .satisfies((AdaptEffectEvent cue) -> assertThat(cue.args().vector("to", null)).isNotNull());
  }

  @Test
  void withoutTheAbilityTheAxeIsNotCaught() {
    mutateOnly();
    bench.upgrade("axes", Worldsplitter.class, 1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 8.5D);
    FakeLiving first = mob("zombie", 0.5D, 9.5D);
    mob("zombie", 6.5D, 10.5D);

    land(throwAxe(), first);

    assertThat(flying()).isNull();
  }
}
