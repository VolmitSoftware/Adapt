package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Agility, first ability: Handhold Masonry gives kicks off your own blocks. */
class HandholdMasonryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void releasingSneakBesideYourOwnBlockInTheAirKicksYouUp() {
    rig.learn(AbilitySlot.FIRST, 1, HandholdMasonry.class);
    rig.bench.upgrade("agility", Skyrunner.class, 3);
    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.player.setOnGround(false);

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, false));

    assertThat(rig.bench.player.velocity().y()).isGreaterThan(0.7D);
  }

  @Test
  void theExtraKicksRunOutForTheAirtime() {
    rig.learn(AbilitySlot.FIRST, 1, HandholdMasonry.class);
    rig.bench.upgrade("agility", Skyrunner.class, 3);
    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.player.setOnGround(false);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, false));
    rig.bench.player.setVelocity(new Vec3(0D, 0D, 0D));

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, false));

    assertThat(rig.bench.player.velocity().y()).isZero();
  }

  @Test
  void aBlockSomeoneElsePlacedIsNoHandhold() {
    rig.learn(AbilitySlot.FIRST, 3, HandholdMasonry.class);
    rig.bench.upgrade("agility", Skyrunner.class, 3);
    rig.block(1, SignatureBench.Y, 0, "stone");
    rig.bench.player.setOnGround(false);

    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, false));

    assertThat(rig.bench.player.velocity().y()).isZero();
  }
}
