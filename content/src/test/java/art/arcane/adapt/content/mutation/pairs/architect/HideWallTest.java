package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Stealth, first ability: Hide Wall breaks a hunting mob's sight. */
class HideWallTest {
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
  void aBlockBetweenYouAndTheHunterMakesItLoseYou() {
    rig.learn(AbilitySlot.FIRST, 1, HideWall.class);
    RigMob hunter = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, 6.5D)));
    hunter.setTarget(rig.bench.player);
    rig.bench.player.setSneaking(true);

    rig.place(0, SignatureBench.Y + 1, 3, "stone");

    assertThat(hunter.target()).isNull();
  }

  @Test
  void aHunterSilentStepHoldsOffStillLosesYouBehindTheWall() {
    rig.learn(AbilitySlot.FIRST, 3, HideWall.class);
    RigMob hunter = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, 6.5D)));
    rig.bench.player.setSneaking(true);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));
    EntityTargetEvent hunt = rig.bench.adapt.post(new EntityTargetEvent(hunter, rig.bench.player,
        EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));
    assertThat(hunt.isCancelled()).isTrue();

    rig.place(0, SignatureBench.Y + 1, 3, "stone");
    rig.bench.player.setSneaking(false);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, false));

    assertThat(rig.bench.adapt.post(new EntityTargetEvent(hunter, rig.bench.player,
        EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
  }

  @Test
  void aBlockOffToTheSideDoesNothing() {
    rig.learn(AbilitySlot.FIRST, 3, HideWall.class);
    RigMob hunter = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, 6.5D)));
    hunter.setTarget(rig.bench.player);
    rig.bench.player.setSneaking(true);

    rig.place(5, SignatureBench.Y + 1, 3, "stone");

    assertThat(hunter.target()).isNotNull();
  }
}
