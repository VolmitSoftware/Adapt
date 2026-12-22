package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Kinetics leading Stealth: Shadow Drop, Lunge Shade and Pocket Hush. */
class StealthPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void shadowDropAddsPartOfAssassinateToAnUnseenSmash() {
    k.learn(AbilitySlot.FIRST, 1, ShadowDrop.class);
    k.bench.upgrade("stealth", DeathMark.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage()).isCloseTo(15.25D, within(1.0E-9D));
  }

  @Test
  void shadowDropUsesTheBukkitDamageEventOnceBeforeTheLateAttempt() {
    k.learn(AbilitySlot.FIRST, 1, ShadowDrop.class);
    k.bench.upgrade("stealth", DeathMark.class, 1);
    k.holdMace();
    FakeLiving target = k.zombie(1.5D, 0.5D);
    try (var platform = k.bukkit()) {
      var ordinary = k.bench.adapt.post(k.damage(target, "player_attack", 10D));
      var smash = k.bench.adapt.post(k.damage(target, "mace_smash", 10D));
      k.bench.adapt.post(smash);
      k.smash(target, 4F);

      assertThat(ordinary.damage()).isEqualTo(10D);
      assertThat(smash.damage()).isCloseTo(15.25D, within(1.0E-9D));
      assertThat(k.bench.adapt.post(k.damage(target, "player_attack", 10D)).damage()).isEqualTo(10D);
    }
  }

  @Test
  void nativeShadowDropKeepsAMismatchedTargetOutAndConsumesACancelledMatch() {
    k.learn(AbilitySlot.FIRST, 1, ShadowDrop.class);
    k.bench.upgrade("stealth", DeathMark.class, 1);
    k.holdMace();
    FakeLiving target = k.zombie(1.5D, 0.5D);
    FakeLiving other = k.zombie(2.5D, 0.5D);
    k.smash(target, 4F);
    assertThat(k.bench.adapt.post(k.damage(other, "mace_smash", 10D)).damage()).isEqualTo(10D);
    var matching = k.bench.adapt.post(k.damage(target, "mace_smash", 10D));
    k.bench.adapt.post(matching);
    assertThat(matching.damage()).isCloseTo(15.25D, within(1.0E-9D));

    k.smash(target, 4F);
    var cancelled = k.damage(target, "mace_smash", 10D);
    cancelled.setCancelled(true);
    assertThat(k.bench.adapt.post(cancelled).damage()).isEqualTo(10D);
    assertThat(k.bench.adapt.post(k.damage(target, "mace_smash", 10D)).damage()).isEqualTo(10D);
  }

  @Test
  void lungeShadeTurnsAChasingMobBackToTheStart() {
    k.learn(AbilitySlot.SECOND, 1, LungeShade.class);
    k.bench.upgrade("stealth", PhantomDecoy.class, 1);
    k.holdSpear();
    MobRef mob = mock(MobRef.class);
    Loc at = new Loc(k.bench.world, 0.5D, SignatureBench.Y, 4.5D);
    when(mob.uuid()).thenReturn(UUID.randomUUID());
    when(mob.type()).thenReturn(Id.minecraft("zombie"));
    when(mob.isValid()).thenReturn(true);
    when(mob.location()).thenReturn(at);
    when(mob.world()).thenReturn(k.bench.world);
    when(mob.boundingBox()).thenReturn(Box.around(at.position(), 0.3D, 1D, 0.3D));
    // Later aggro scans must see the target selected by the first scan.
    AtomicReference<LivingRef> target = new AtomicReference<>(k.bench.player);
    when(mob.target()).thenAnswer((InvocationOnMock invocation) -> target.get());
    doAnswer((InvocationOnMock invocation) -> {
      target.set(invocation.getArgument(0));
      return null;
    }).when(mob).setTarget(any());
    k.bench.world.add(mob);

    k.lunge();

    verify(mob).setTarget(argThat(StealthShadowDecoy::isDecoy));
    assertThat(StealthShadowDecoy.isDecoy(mob.target())).isTrue();
  }

  @Test
  void pocketHushKeepsAFarMobFromNoticingYou() {
    k.learn(AbilitySlot.THIRD, 1, PocketHush.class);
    k.bench.player.setAttributeBase(Attributes.SCALE, 0.5D);

    k.bench.platform.fx().clear();
    assertThat(notice(12D).isCancelled()).isTrue();
    assertThat(notice(12D).isCancelled()).isTrue();
    assertThat(k.bench.platform.fx().particles()).singleElement().satisfies(particle -> {
      assertThat(particle.viewer()).isEqualTo(k.bench.player);
      assertThat(particle.count()).isEqualTo(3);
    });
  }

  @Test
  void pocketHushNeedsPocketForm() {
    k.learn(AbilitySlot.THIRD, 1, PocketHush.class);

    assertThat(notice(12D).isCancelled()).isFalse();
  }

  private EntityTargetEvent notice(double distance) {
    FakeLiving zombie = k.zombie(0.5D, 0.5D + distance);
    zombie.setAttributeBase(Attributes.FOLLOW_RANGE, 16D);
    return k.bench.adapt.post(new EntityTargetEvent(zombie, k.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
