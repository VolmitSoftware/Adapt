package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** A gate doorway that carried someone else has been used: closing it unused by the caster keeps the eye spent. */
class RiftGateDoorwaySettlementTest {
  @TempDir
  Path data;

  private final List<FieldSpec> entrances = new ArrayList<>();
  private TestPlatform platform;
  private FakePlayer caster;
  private TestAdapt adapt;
  private RiftGate gate;

  @BeforeEach
  void start() {
    AdaptPorts.install(FieldPort.class, new FieldPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Field> open(Loc center, FieldSpec spec) {
        if (spec.onEnter() != null) {
          entrances.add(spec);
        }
        return Optional.of(mock(Field.class));
      }
    });
    AdaptPorts.install(AnchorPort.class, new AnchorPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Anchor> place(Loc location, AnchorSpec spec) {
        return Optional.of(mock(Anchor.class));
      }
    });
    platform = TestPlatform.builder(data).build();
    caster = platform.player("Caster", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    AdaptPlayer profile = adapt.join(caster);
    gate = (RiftGate) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftGate.ID);
    profile.getData().getSkillLine("rift").setAdaptation(gate, 1);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(FieldPort.class);
    AdaptPorts.uninstall(AnchorPort.class);
  }

  @Test
  void aFollowerCrossingSettlesTheEyeEvenWhenTheCasterStays() throws Exception {
    Loc bound = new Loc(platform.world(), 40.5D, 64D, 0.5D);
    caster.inventory().setMainHand(BoundEyeOfEnder.withData(bound));
    Method openEye = RiftGate.class.getDeclaredMethod("openEye", PlayerRef.class);
    openEye.setAccessible(true);

    openEye.invoke(gate, caster);
    assertThat(boundEyes()).as("eye reserved").isZero();
    platform.scheduler().advance(RiftGate.CHANNEL_TICKS + 1);
    assertThat(entrances).hasSize(1);

    FakePlayer rider = platform.player("Rider", 2D, 64D, 0.5D);
    entrances.getFirst().onEnter().accept(mock(Field.class), rider);
    platform.scheduler().advance(2);
    assertThat(rider.location().x()).isGreaterThan(30D);

    platform.scheduler().advance(gate.getConfig().doorwayOpenTicks + 5);

    assertThat(boundEyes()).as("eye after the doorway closed").isZero();
  }

  @Test
  void aBoundEyeClickOnACraftingTableWithoutSneakingOpensTheTable() {
    ItemRef eye = BoundEyeOfEnder.withData(new Loc(platform.world(), 40.5D, 64D, 0.5D));
    caster.inventory().setMainHand(eye);
    platform.world().set(2, 64, 0, "crafting_table");

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(caster, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, eye, platform.world().blockAt(2, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(boundEyes()).isEqualTo(1);
  }

  private int boundEyes() {
    int total = 0;
    for (ItemRef stack : caster.inventory().contents()) {
      if (stack != null && BoundEyeOfEnder.isBound(stack)) {
        total += stack.amount();
      }
    }
    return total;
  }
}
