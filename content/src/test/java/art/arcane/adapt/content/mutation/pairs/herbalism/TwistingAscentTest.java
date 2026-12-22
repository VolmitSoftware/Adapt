package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TwistingAscentTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private TwistingAscent ability;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
    ability = (TwistingAscent) bench.ability("herbalism", "nether", AbilitySlot.SECOND, 1).getSignature();
    bench.upgrade("nether", Hellwalker.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theColumnStopsAtTheCeilingAndExpiresLeavingTheCeilingIntact() {
    bench.world.set(0, 60, 0, "stone");
    bench.world.set(0, 65, 0, "stone");
    assertThat(swap(-78F).isCancelled()).isTrue();

    assertThat(block(61)).isEqualTo("twisting_vines_plant");
    assertThat(block(64)).isEqualTo("twisting_vines");
    assertThat(block(65)).isEqualTo("stone");
    bench.advance(202);
    assertThat(block(61)).isEqualTo("air");
    assertThat(block(64)).isEqualTo("air");
    assertThat(block(65)).isEqualTo("stone");
  }

  @Test
  void aLevelLookLeavesThePlayersSwapAlone() {
    bench.world.set(0, 60, 0, "stone");
    assertThat(swap(0F).isCancelled()).isFalse();
    assertThat(block(61)).isEqualTo("air");
  }

  @Test
  void anUpwardCastInMidairCannotBuildAFloatingColumn() {
    bench.world.set(0, 60, 0, "air");
    assertThat(swap(-80F).isCancelled()).isFalse();
    assertThat(block(61)).isEqualTo("air");
  }

  private String block(int y) {
    return bench.world.blockAt(0, y, 0).type().path();
  }

  private PlayerSwapHandItemsEvent swap(float pitch) {
    FakePlayer player = bench.player;
    player.moveTo(new Loc(bench.world, 0.5D, 61D, 0.5D, 0F, pitch));
    player.setSneaking(true);
    PlayerSwapHandItemsEvent event = new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(),
        player.inventory().offHand());
    ability.on(event);
    return event;
  }
}
