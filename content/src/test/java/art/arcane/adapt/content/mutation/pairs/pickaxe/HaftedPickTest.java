package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Axes, third ability: Hafted Pick cleaves on the full swing and on the mining swing. */
class HaftedPickTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving primary;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    PickaxeKit.pickaxe(bench);
    bench.upgrade("axes", SunderingCleave.class, 1);
    primary = mob(0.5D, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.THIRD, level);
  }

  private FakeLiving mob(double x, double z) {
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    return zombie;
  }

  private void swing(FakeLiving target, double damage) {
    bench.kit.hit(bench.player, target, damage, false);
    bench.advance(4);
  }

  /** A swing as the game runs it: the charge is spent after the pre-attack event and before the hit does damage. */
  private void swing(FakeLiving target, double damage, float charge) {
    bench.player.attackStrength(charge, true);
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, target, true));
    bench.player.attackStrength(0F, true);
    swing(target, damage);
  }

  /** Mines a natural block one step in front of the player, as the swing that breaks it. */
  private void mine() {
    bench.world.set(0, Y + 1, 1, "stone");
    PickaxeKit.mine(bench, bench.world.blockAt(0, Y + 1, 1));
  }

  @Test
  void aChargedHitCleavesTheArcOfEachLevel() {
    FakeLiving aside = mob(2.5D, 2.0D);
    FakeLiving wide = mob(3.0D, 1.5D);

    learn(1);
    swing(primary, 10D);
    assertThat(aside.damageTaken()).isZero();

    learn(2);
    swing(primary, 10D);
    assertThat(aside.damageTaken()).isCloseTo(7D, within(1.0E-6D));
    assertThat(wide.damageTaken()).isZero();

    learn(3);
    swing(primary, 10D);
    assertThat(wide.damageTaken()).isCloseTo(9D, within(1.0E-6D));
  }

  @Test
  void theShareOfTheHitGrowsWithTheLevel() {
    FakeLiving near = mob(1.5D, 3.0D);

    learn(1);
    swing(primary, 10D);

    assertThat(near.damageTaken()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void aWeakSwingDoesNotCleave() {
    FakeLiving near = mob(1.5D, 3.0D);
    learn(1);

    swing(primary, 10D, 0.5F);

    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aFullSwingCleavesThoughTheGameSpendsItsChargeBeforeTheHit() {
    FakeLiving near = mob(1.5D, 3.0D);
    learn(1);

    swing(primary, 10D, 1F);

    assertThat(near.damageTaken()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void aServerWithoutThePreAttackEventReadsTheChargeFromTheDamage() {
    FakeLiving near = mob(1.5D, 3.0D);
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    bench.player.attackStrength(0F, true);

    swing(primary, 5D);
    assertThat(near.damageTaken()).isZero();

    swing(primary, 10D);
    assertThat(near.damageTaken()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void everyCreatureTheArcTouchesGainsAShredStack() {
    FakeLiving near = mob(1.5D, 3.0D);
    learn(1);

    swing(primary, 10D);

    assertThat(AxesKit.sunderStacks(bench.player, primary)).isEqualTo(1);
    assertThat(AxesKit.sunderStacks(bench.player, near)).isEqualTo(1);
  }

  @Test
  void sunderStandsInWhenSunderingCleaveIsNotHeld() {
    PickaxeKit.learn(bench, "axes", AxeSunder.class, 1);
    bench.upgrade("axes", SunderingCleave.class, 0);

    PickaxeAxesKit.shred(bench.player, primary, 1);

    assertThat(AxeSunder.stacks(primary)).isEqualTo(1);
  }

  @Test
  void cleaveHitsNeverCleaveAgain() {
    FakeLiving near = mob(1.5D, 3.0D);
    FakeLiving behind = mob(1.9D, 3.9D);
    learn(1);

    swing(primary, 10D);

    assertThat(near.damageTaken()).isCloseTo(5D, within(1.0E-6D));
    assertThat(behind.damageTaken()).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void miningANaturalBlockSweepsHostilesInFront() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    FakeLiving other = mob(1.2D, 2.0D);

    mine();

    assertThat(primary.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(other.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(AxesKit.sunderStacks(bench.player, primary)).isEqualTo(1);
  }

  @Test
  void theMiningSweepNeverHitsPlayers() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    FakePlayer other = bench.platform.player("Bystander", 1.2D, Y, 2.0D);

    mine();

    assertThat(other.damageTaken()).isZero();
    assertThat(primary.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void theMiningSweepWaitsOutItsGap() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);

    mine();
    mine();

    assertThat(primary.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    HaftedPick pick = bench.handler("pickaxe", "axes", AbilitySlot.THIRD, HaftedPick.class);
    assertThat(HaftedPick.byLevel(pick.getConfig().sweepGapMillisByLevel, 1)).isEqualTo(500L);
    assertThat(HaftedPick.byLevel(pick.getConfig().sweepGapMillisByLevel, 3)).isEqualTo(300L);
    assertThat(HaftedPick.byLevel(pick.getConfig().sweepShareByLevel, 3)).isEqualTo(0.7D);
  }

  @Test
  void aPlacedBlockDoesNotSweep() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      mine();
    }

    assertThat(primary.damageTaken()).isZero();
  }

  @Test
  void aHostileBehindYouIsNotSwept() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    primary.teleport(new Loc(bench.world, 0.5D, Y, -2D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    mine();

    assertThat(primary.damageTaken()).isZero();
  }

  @Test
  void protectedCreaturesAreSkipped() {
    learn(1);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    Protector noPve = new NoPve();
    AdaptApi.protection().register(noPve);
    try {
      mine();
      swing(primary, 10D);
    } finally {
      AdaptApi.protection().unregister(noPve);
    }

    assertThat(AxesKit.sunderStacks(bench.player, primary)).isZero();
  }

  @Test
  void theThirdChargedHitOnOneTargetBreaksTheGuardAtLevelThree() {
    learn(3);
    PickaxeKit.learn(bench, "axes", AxeShieldSplitter.class, 1);
    primary.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    primary.setHandRaised(true);

    swing(primary, 5D);
    primary.setHandRaised(true);
    swing(primary, 5D);
    assertThat(primary.isHandRaised()).isTrue();
    swing(primary, 5D);

    assertThat(primary.isHandRaised()).isFalse();
  }

  @Test
  void theGuardBreakNeedsLevelThree() {
    learn(2);
    PickaxeKit.learn(bench, "axes", AxeShieldSplitter.class, 1);
    primary.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    primary.setHandRaised(true);

    swing(primary, 5D);
    swing(primary, 5D);
    swing(primary, 5D);

    assertThat(primary.isHandRaised()).isTrue();
  }

  @Test
  void withoutAnyCleaveNothingHappens() {
    learn(1);
    bench.upgrade("axes", SunderingCleave.class, 0);
    FakeLiving near = mob(1.5D, 3.0D);

    swing(primary, 10D);

    assertThat(near.damageTaken()).isZero();
  }

  /** A region where players may not hurt mobs. */
  private static final class NoPve implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE;
    }
  }
}
