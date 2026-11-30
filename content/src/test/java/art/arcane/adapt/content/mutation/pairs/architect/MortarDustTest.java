package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Stealth, second ability: Mortar Dust makes the mobs after you lose you when you erase a block. */
class MortarDustTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void erasingYourBlockLosesTheMobAfterYou() {
    rig.learn(AbilitySlot.SECOND, 1, MortarDust.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef wall = rig.place(0, SignatureBench.Y, 2, "cobblestone");
    RigMob hunter = hunter(3.5D);

    rig.bench.breakBlock(wall);

    assertThat(hunter.target()).isNull();
    EntityTargetEvent again = new EntityTargetEvent(hunter, rig.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    rig.bench.adapt.post(again);
    assertThat(again.isCancelled()).isTrue();
  }

  @Test
  void theDustSettlesOnceItsTimeIsUp() {
    rig.learn(AbilitySlot.SECOND, 1, MortarDust.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    MortarDust dust = rig.bench.handler("architect", "stealth", AbilitySlot.SECOND, MortarDust.class);
    dust.getConfig().lostMillisByLevel = new long[]{-1L, -1L, -1L};
    BlockRef wall = rig.place(0, SignatureBench.Y, 2, "cobblestone");
    RigMob hunter = hunter(3.5D);
    rig.bench.breakBlock(wall);

    EntityTargetEvent again = new EntityTargetEvent(hunter, rig.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    rig.bench.adapt.post(again);

    assertThat(again.isCancelled()).isFalse();
  }

  @Test
  void aBlockYouDidNotPlaceRaisesNoDust() {
    rig.learn(AbilitySlot.SECOND, 3, MortarDust.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef wall = rig.block(0, SignatureBench.Y, 2, "cobblestone");
    RigMob hunter = hunter(3.5D);

    rig.bench.breakBlock(wall);

    assertThat(hunter.target()).isEqualTo(rig.bench.player);
  }

  private RigMob hunter(double z) {
    RigMob hunter = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, z)));
    hunter.setTarget(rig.bench.player);
    return hunter;
  }
}
