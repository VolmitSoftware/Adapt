package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ShaftFoxholeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillStealth.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "stealth", AbilitySlot.FIRST, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "stealth", AbilitySlot.FIRST, ShaftFoxhole.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void sneakingAtTheBottomMeldsAfterTheDelayAndMobsLoseYou() {
    learn(1);
    Ground.sink(bench);
    toBottom();

    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, true));
    bench.advance(10);
    boolean early = bench.player.hasEffect(Id.minecraft("invisibility"));
    bench.advance(40);
    art.arcane.adapt.platform.event.entity.EntityTargetEvent target = bench.adapt.post(
        new art.arcane.adapt.platform.event.entity.EntityTargetEvent(
            art.arcane.adapt.testkit.MutationKit.zombie(bench.world, 3.5D, 55D, 3.5D), bench.player,
            art.arcane.adapt.platform.event.entity.EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(early).isFalse();
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void theTopLevelMeldsAtOnceAndStandingUpEndsIt() {
    learn(3);
    Ground.sink(bench);
    toBottom();

    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);
    boolean melded = bench.player.hasEffect(Id.minecraft("invisibility"));
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, false));

    assertThat(melded).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
  }

  @Test
  void theTopLevelMeldsOnceTheServerHasSetTheSneakTheEventAnnounced() {
    learn(3);
    Ground.sink(bench);
    toBottom();
    bench.player.setSneaking(false);

    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, true));
    bench.player.setSneaking(true);
    bench.advance(1);

    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
  }

  @Test
  void outsideTheShaftNothingHides() {
    learn(3);
    Ground.sink(bench);

    bench.player.teleport(new Loc(bench.world, 9.5D, 61D, 9.5D), TeleportCause.PLUGIN);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);

    assertThat(bench.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
  }
}
