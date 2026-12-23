package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MaceSmashTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final MaceSmash.Watch watch = new MaceSmash.Watch();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theBonusFollowsTheVanillaTable() {
    assertThat(MaceSmash.bonus(3D, 0)).isEqualTo(12D);
    assertThat(MaceSmash.bonus(8D, 0)).isEqualTo(22D);
    assertThat(MaceSmash.bonus(12D, 0)).isEqualTo(26D);
    assertThat(MaceSmash.bonus(-2D, 0)).isZero();
  }

  @Test
  void densityAddsHalfALevelPerBlock() {
    assertThat(MaceSmash.bonus(4D, 2)).isEqualTo(14D + 4D);
    ItemRef mace = mace();
    mace.setEnchantment(Id.minecraft("density"), 3);

    assertThat(MaceSmash.damage(4D, null)).isEqualTo(6D + 14D);
    assertThat(MaceSmash.damage(4D, mace)).isEqualTo(6D + 14D + 6D);
  }

  @Test
  void breachRaisesTheDamageOnlyAgainstArmor() {
    ItemRef mace = mace();
    mace.setEnchantment(Id.minecraft("breach"), 4);
    FakeLiving bare = SafeTeleportTest.creature(bench, "zombie", 2D);
    bare.setAttributeBase(Attributes.ARMOR, 0D);
    FakeLiving armored = SafeTeleportTest.creature(bench, "zombie", 3D);
    armored.setAttributeBase(Attributes.ARMOR, 15D);
    armored.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);

    assertThat(MaceSmash.damageFor(mace, 5D, bare)).isEqualTo(MaceSmash.damage(5D, mace));
    double raised = MaceSmash.damageFor(mace, 5D, armored);
    assertThat(raised).isGreaterThan(MaceSmash.damage(5D, mace));
    assertThat(CombatMath.armorReduced(raised, 15D, 0D))
        .isCloseTo(CombatMath.armorReduced(MaceSmash.damage(5D, mace), 15D * 0.4D, 0D), within(0.01D));
  }

  @Test
  void postReachesSmashListenersOnTheEngineBus() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    List<EntityAttemptSmashAttackEvent> heard = new ArrayList<>();
    bench.adapt.bus().register(this, EntityAttemptSmashAttackEvent.class, heard::add);

    EntityAttemptSmashAttackEvent posted = MaceSmash.post(bench.player, zombie, mace());

    assertThat(heard).containsExactly(posted);
    assertThat(posted.entity()).isSameAs(bench.player);
    assertThat(posted.target()).isSameAs(zombie);
    assertThat(posted.originalResult()).isTrue();
  }

  @Test
  void aForcedHeightLastsPastTheDamageUntilVanillaHasSmashed() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    bench.player.inventory().setMainHand(mace());

    assertThat(MaceSmash.forceHeight(bench.player, 6D)).isTrue();
    watch.on(new PrePlayerAttackEntityEvent(bench.player, zombie, true));
    assertThat(bench.player.fallDistance()).isEqualTo(6F);

    EntityDamageByEntityEvent hit = hit(zombie, 6D);
    watch.on(hit);
    assertThat(hit.damage()).isEqualTo(6D);
    watch.after(hit);

    assertThat(bench.player.fallDistance()).isEqualTo(6F);
    bench.advance(1);
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aCancelledHitResetsTheForcedHeightAtOnce() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    bench.player.inventory().setMainHand(mace());
    MaceSmash.forceHeight(bench.player, 6D);
    watch.on(new PrePlayerAttackEntityEvent(bench.player, zombie, true));

    EntityDamageByEntityEvent hit = hit(zombie, 6D);
    hit.setCancelled(true);
    watch.after(hit);

    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aHitWithoutAMaceResetsTheForcedHeightAtOnce() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    MaceSmash.forceHeight(bench.player, 6D);
    watch.on(new PrePlayerAttackEntityEvent(bench.player, zombie, true));

    watch.after(hit(zombie, 6D));

    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void aHitThatNeverLandsStillResetsTheFallNextTick() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    MaceSmash.forceHeight(bench.player, 4D);
    watch.on(new PrePlayerAttackEntityEvent(bench.player, zombie, true));

    bench.advance(1);

    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void withoutAPreAttackEventTheBonusIsAddedToTheHit() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    bench.player.inventory().setMainHand(mace());
    MaceSmash.forceHeight(bench.player, 3D);

    EntityDamageByEntityEvent hit = hit(zombie, 6D);
    watch.on(hit);

    assertThat(hit.damage()).isEqualTo(6D + 12D);
    EntityDamageByEntityEvent next = hit(zombie, 6D);
    watch.on(next);
    assertThat(next.damage()).isEqualTo(6D);
  }

  @Test
  void glidingOrSwimmingRefusesAForcedHeight() {
    bench.player.setGliding(true);
    assertThat(MaceSmash.forceHeight(bench.player, 5D)).isFalse();
    bench.player.setGliding(false);
    bench.player.setInWater(true);
    assertThat(MaceSmash.forceHeight(bench.player, 5D)).isFalse();
  }

  private ItemRef mace() {
    return bench.platform.items().create(Id.minecraft("mace"), 1);
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, null);
  }
}
