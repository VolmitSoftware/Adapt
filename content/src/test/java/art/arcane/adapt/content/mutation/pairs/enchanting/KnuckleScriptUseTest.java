package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Knuckle Script on the client mod: sneak + right-click with a weapon book inks the fists; no key involved. */
class KnuckleScriptUseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    AdaptPorts.install(BindingPort.class, new Keys());
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS;
      }
    });
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
  }

  @Test
  void aSneakingRightClickWithTheBookInksTheFists() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 1);
    FakeItem book = Moves.book("sharpness", 3);
    bench.player.holding(book);
    bench.player.setSneaking(true);

    use(book);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aPlainRightClickKeepsTheBook() {
    bench.ability("enchanting", "unarmed", AbilitySlot.FIRST, 1);
    FakeItem book = Moves.book("sharpness", 3);
    bench.player.holding(book);
    bench.player.setSneaking(false);

    use(book);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  private void use(FakeItem book) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, book, null,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(2);
  }

  private static final class Keys implements BindingPort {
    @Override
    public boolean available() {
      return true;
    }
  }
}
