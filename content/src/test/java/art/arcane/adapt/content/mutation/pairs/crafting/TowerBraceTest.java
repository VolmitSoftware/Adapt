package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Blocking, second ability: Tower Brace guards the sides and back of a planted Bastion Stance. */
class TowerBraceTest {
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aRaisedStillShieldInBastionStanceBracesASideHit() {
    learn(1);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.TOWER_BRACE);

    assertThat(hitFrom(side()).isCancelled()).isTrue();
    assertThat(cues).isNotEmpty();
  }

  @Test
  void withTheDefaultSneakStanceItBracesOnlyWhileSneaking() {
    learn(1);
    craft.bench.player.setSneaking(false);

    assertThat(hitFrom(side()).isCancelled()).isFalse();
    craft.bench.player.setSneaking(true);
    assertThat(hitFrom(side()).isCancelled()).isTrue();
  }

  @Test
  void steppingAwayDropsTheBraceUntilTheFeetSetAgain() {
    learn(1);
    Loc here = craft.bench.player.location();

    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, here, here.add(0.3D, 0D, 0D)));
    assertThat(hitFrom(side()).isCancelled()).isFalse();
    craft.bench.advance(10);
    assertThat(hitFrom(side()).isCancelled()).isTrue();
  }

  @Test
  void theFirstLevelGuardsTheSideButNotTheBack() {
    learn(1);

    assertThat(hitFrom(side()).isCancelled()).isTrue();
    assertThat(hitFrom(behind()).isCancelled()).isFalse();
  }

  @Test
  void theSecondLevelGuardsTheBack() {
    learn(2);

    assertThat(hitFrom(behind()).isCancelled()).isTrue();
  }

  @Test
  void aBlockOffTheFrontWearsTheShieldDouble() {
    learn(2);

    hitFrom(behind());
    craft.bench.advance(2);

    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo((int) (HIT * 2D));
  }

  @Test
  void atTheTopLevelAShotFromBehindIsTurnedAway() {
    learn(3);
    FakeProjectile arrow = craft.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), behind()));
    arrow.setVelocity(new Vec3(0D, 0D, 1.5D));

    EntityDamageByEntityEvent hit = craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, arrow,
        arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), HIT, false, FinalDamage.IDENTITY));
    craft.bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.velocity().z()).isNegative();
  }

  @Test
  void aShieldSomeoneElseCraftedDoesNotBrace() {
    learn(3);
    ItemRef shield = FakeItem.tool("shield", 336);
    Forging.stamp(shield, craft.bench.platform.player("Smith", 5D, 61D, 5D));
    craft.bench.player.inventory().setOffHand(shield);

    assertThat(hitFrom(behind()).isCancelled()).isFalse();
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.SECOND, level, TowerBrace.class);
    craft.learn("blocking", "blocking/bastion_stance", 1, BlockingBastionStance.class);
    ItemRef shield = FakeItem.tool("shield", 336);
    Forging.stamp(shield, craft.bench.player);
    craft.bench.player.inventory().setOffHand(shield);
    craft.bench.player.setBlocking(true);
    craft.bench.player.setSneaking(true);
  }

  private Loc side() {
    return craft.bench.player.location().add(2D, 0D, -0.3D);
  }

  private Loc behind() {
    return craft.bench.player.location().add(0D, 0D, -2D);
  }

  private EntityDamageByEntityEvent hitFrom(Loc at) {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, at.x(), at.y(), at.z());
    EntityRef source = zombie;
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, source, source,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), HIT, false, FinalDamage.IDENTITY));
  }
}
