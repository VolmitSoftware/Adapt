package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Mass Shift and Heavy Frame fire on their bindings once rebound to their own key, and on the vanilla gesture otherwise. */
class KineticsBindingRouteTest {
  @TempDir
  Path data;

  private final Keys keys = new Keys();
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    AdaptPorts.install(BindingPort.class, keys);
    AdaptPorts.install(ClientFeatures.class, keys);
    platform = TestPlatform.builder(data).build();
    player = platform.player("Shifter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aReboundBindingShiftsFormWithoutSneaking() {
    learn("kinetics/mass_shift");
    keys.keyed.add(player.uuid());
    keys.rebound.add(KineticsDeclarations.MASS_SHIFT.id());
    lookUp();
    double health = player.attributeValue(Attributes.MAX_HEALTH);

    keys.edge(player, KineticsDeclarations.MASS_SHIFT, KeyEdge.PRESS);
    platform.scheduler().advance(1);

    assertThat(player.attributeValue(Attributes.MAX_HEALTH)).isGreaterThan(health);
  }

  @Test
  void whileFollowingSwapHandsTheBindingPressLeavesItToTheSneakSwap() {
    learn("kinetics/mass_shift");
    keys.keyed.add(player.uuid());
    lookUp();
    double health = player.attributeValue(Attributes.MAX_HEALTH);

    keys.edge(player, KineticsDeclarations.MASS_SHIFT, KeyEdge.PRESS);
    platform.scheduler().advance(1);
    double pressed = player.attributeValue(Attributes.MAX_HEALTH);
    player.setSneaking(true);
    PlayerSwapHandItemsEvent swap = adapt.post(swap());
    platform.scheduler().advance(1);

    assertThat(pressed).isEqualTo(health);
    assertThat(swap.isCancelled()).isTrue();
    assertThat(player.attributeValue(Attributes.MAX_HEALTH)).isGreaterThan(health);
  }

  @Test
  void aReboundBindingLeavesTheVanillaSneakSwapAlone() {
    learn("kinetics/mass_shift");
    keys.keyed.add(player.uuid());
    keys.rebound.add(KineticsDeclarations.MASS_SHIFT.id());
    lookUp();
    double health = player.attributeValue(Attributes.MAX_HEALTH);
    player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = adapt.post(swap());
    platform.scheduler().advance(1);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(player.attributeValue(Attributes.MAX_HEALTH)).isEqualTo(health);
    assertThat(KineticsMassShift.claimsSwap(player)).isFalse();
  }

  @Test
  void aVanillaPlayerStillShiftsOnSneakAndSwap() {
    learn("kinetics/mass_shift");
    lookUp();
    double health = player.attributeValue(Attributes.MAX_HEALTH);
    player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = adapt.post(swap());
    platform.scheduler().advance(1);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(player.attributeValue(Attributes.MAX_HEALTH)).isGreaterThan(health);
  }

  @Test
  void aReboundBindingBracesWhileHeld() {
    learn("kinetics/heavy_frame");
    keys.keyed.add(player.uuid());
    keys.rebound.add(KineticsDeclarations.HEAVY_FRAME.id());
    player.inventory().setMainHand(FakeItem.of("mace"));
    double resistance = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);

    keys.edge(player, KineticsDeclarations.HEAVY_FRAME, KeyEdge.PRESS);
    platform.scheduler().advance(1);
    double braced = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    keys.edge(player, KineticsDeclarations.HEAVY_FRAME, KeyEdge.RELEASE);
    platform.scheduler().advance(1);

    assertThat(braced).isGreaterThan(resistance);
    assertThat(player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isEqualTo(resistance);
  }

  @Test
  void aReboundBindingDoesNotBraceOnVanillaSneak() {
    learn("kinetics/heavy_frame");
    keys.keyed.add(player.uuid());
    keys.rebound.add(KineticsDeclarations.HEAVY_FRAME.id());
    player.inventory().setMainHand(FakeItem.of("mace"));
    double resistance = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    player.setSneaking(true);

    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);

    assertThat(player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isEqualTo(resistance);
  }

  @Test
  void aVanillaPlayerBracesOnSneak() {
    learn("kinetics/heavy_frame");
    player.inventory().setMainHand(FakeItem.of("mace"));
    double resistance = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    player.setSneaking(true);

    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);

    assertThat(player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isGreaterThan(resistance);
  }

  private void learn(String adaptation) {
    profile.getData().getSkillLine("kinetics").setAdaptation(registry.getAdaptation(Id.adapt(adaptation)), 1);
  }

  private void lookUp() {
    Loc here = player.location();
    player.teleport(here.withRotation(0F, -45F), TeleportCause.PLUGIN);
  }

  private PlayerSwapHandItemsEvent swap() {
    return new PlayerSwapHandItemsEvent(player, player.inventory().offHand(), player.inventory().mainHand());
  }

  /** A modded server's binding port and the client features of the players marked keyed. */
  private static final class Keys implements BindingPort, ClientFeatures {
    private final Set<UUID> keyed = ConcurrentHashMap.newKeySet();
    private final Set<Id> rebound = ConcurrentHashMap.newKeySet();
    private final Map<Id, Set<UUID>> down = new ConcurrentHashMap<>();
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean down(PlayerRef player, Binding binding) {
      Set<UUID> held = down.get(binding.id());
      return held != null && held.contains(player.uuid());
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
      return !rebound.contains(binding.id());
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
      List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id added) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    @Override
    public boolean renders(PlayerRef viewer, ClientFeature feature) {
      return feature == ClientFeature.BINDINGS && keyed.contains(viewer.uuid());
    }

    void edge(PlayerRef player, Binding binding, KeyEdge edge) {
      Set<UUID> held = down.computeIfAbsent(binding.id(), (Id added) -> ConcurrentHashMap.newKeySet());
      if (edge == KeyEdge.PRESS) {
        held.add(player.uuid());
      } else {
        held.remove(player.uuid());
      }
      for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
        listener.key(player, edge);
      }
    }
  }
}
