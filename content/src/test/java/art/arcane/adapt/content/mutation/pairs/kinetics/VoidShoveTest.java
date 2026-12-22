package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Rift, second ability: creatures a smash throws blink away along the throw. */
class VoidShoveTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving struck;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "rift", SkillRift.class);
    k.holdMace();
    struck = k.zombie(0.5D, -3.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aThrownMobBlinksFourBlocksAlongTheThrowAndArrivesSlowed() {
    k.learn(AbilitySlot.SECOND, 1, VoidShove.class);
    FakeLiving mob = k.zombie(0.5D, 2.5D);

    smashAndThrow(mob);

    assertThat(mob.location().z()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(mob.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(mob.hasEffect(SLOWNESS)).isTrue();
    assertThat(mob.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(mob.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aLevelChangeBlinksFarther() {
    k.learn(AbilitySlot.SECOND, 3, VoidShove.class);
    FakeLiving mob = k.zombie(0.5D, 2.5D);

    smashAndThrow(mob);

    assertThat(mob.location().z()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aWallStopsTheBlinkInFrontOfIt() {
    k.learn(AbilitySlot.SECOND, 3, VoidShove.class);
    FakeLiving mob = k.zombie(0.5D, 2.5D);
    k.bench.world.set(0, Y, 5, "stone");
    k.bench.world.set(0, Y + 1, 5, "stone");

    smashAndThrow(mob);

    assertThat(mob.location().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void aClaimedArrivalLeavesTheMobWhereItStands() {
    k.learn(AbilitySlot.SECOND, 1, VoidShove.class);
    FakeLiving mob = k.zombie(0.5D, 2.5D);
    Protector deny = new DenyBeyond(5D);
    AdaptApi.protection().register(deny);
    try {
      smashAndThrow(mob);

      assertThat(mob.location().z()).isCloseTo(2.5D, within(1.0E-9D));
      assertThat(mob.hasEffect(SLOWNESS)).isFalse();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void playersVillagersAndNamedMobsAreThrownNormally() {
    k.learn(AbilitySlot.SECOND, 1, VoidShove.class);
    FakePlayer rival = k.bench.platform.player("Rival", 2.5D, Y, 2.5D);
    FakeLiving villager = tracked("villager", 4.5D);
    FakeLiving named = k.zombie(6.5D, 2.5D);
    named.setCustomName("Bob", true);

    smashAndThrow(rival, villager, named);

    assertThat(rival.location().z()).isCloseTo(2.5D, within(1.0E-9D));
    assertThat(villager.location().z()).isCloseTo(2.5D, within(1.0E-9D));
    assertThat(named.location().z()).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aThrownMobBeyondTheSmashIsNotMovedWhenNothingThrewIt() {
    k.learn(AbilitySlot.SECOND, 1, VoidShove.class);
    FakeLiving bystander = k.zombie(0.5D, 2.5D);

    smash();
    k.bench.advance(4);

    assertThat(bystander.location().z()).isCloseTo(2.5D, within(1.0E-9D));
  }

  private FakeLiving tracked(String type, double x) {
    FakeLiving living = k.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(k.bench.world, x, Y, 2.5D)));
    living.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    living.setHealth(20D);
    living.trait(EntityTrait.MONSTER);
    k.bench.platform.host().track(living);
    return living;
  }

  private void smashAndThrow(FakeLiving... mobs) {
    smash();
    for (FakeLiving mob : mobs) {
      KineticsWindburst.push(k.bench.player, mob, 1D);
    }
    k.bench.advance(4);
  }

  private void smash() {
    k.bench.player.setFallDistance(4F);
    k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player, struck, k.bench.player.inventory().mainHand(),
        true, UseResult.DEFAULT));
  }

  /** Refuses the region and interaction checks beyond a line to the south. */
  private record DenyBeyond(double z) implements Protector {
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
      return location == null || location.z() <= z;
    }
  }
}
