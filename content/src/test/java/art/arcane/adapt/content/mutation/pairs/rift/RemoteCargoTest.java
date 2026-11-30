package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Rift leading Golemancy, third ability: Remote Cargo binds a Portkey to a golem and opens its cargo from afar. */
class RemoteCargoTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private final List<GolemHandle> golems = new ArrayList<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Foreman", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class, SkillGolemancy.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> golems.stream()
        .filter((GolemHandle handle) -> handle.entity() == invocation.getArgument(0)).findFirst());
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    runtime.close();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBoundGolemsCargoOpensFromAfarAndWhatYouTakeLeavesIt() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10), encode(DIRT, 5)));
    MobRef golem = golem(cargo, 300D);
    bind(golem);

    open();
    assertThat(menus.view).isNotNull();
    assertThat(menus.view.inventory().item(0).amount()).isEqualTo(10);
    ItemRef taken = menus.view.inventory().item(0).copy();
    menus.view.inventory().clear(0);
    player.inventory().addItem(taken);
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).containsExactly(encode(DIRT, 5));
    assertThat(player.inventory().contains(IRON, 10)).isTrue();
  }

  @Test
  void itemsPutIntoTheViewComeBackToYou() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    List<String> cargo = new ArrayList<>(List.of(encode(IRON, 10)));
    bind(golem(cargo, 300D));

    open();
    menus.view.inventory().setItem(5, new FakeItem(DIRT, 3));
    menus.close();
    platform.scheduler().advance(1);

    assertThat(cargo).containsExactly(encode(IRON, 10));
    assertThat(player.inventory().contains(DIRT, 3)).isTrue();
  }

  @Test
  void theFirstLevelKeepsOneGolemAndTheTopLevelThree() {
    kit.mutate("rift", "golemancy");
    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 1);
    MobRef first = golem(new ArrayList<>(List.of(encode(IRON, 1))), 30D);
    ItemRef firstPortkey = bind(first);
    bind(golem(new ArrayList<>(List.of(encode(DIRT, 1))), 60D));

    player.holding(firstPortkey);
    open();
    assertThat(menus.view).isNull();

    kit.learn("rift", "golemancy", AbilitySlot.THIRD, 3);
    firstPortkey = bind(first);
    player.holding(firstPortkey);
    open();
    assertThat(menus.view).isNotNull();
  }

  @Test
  void withoutTheAbilityAPortkeyDoesNotBindAGolem() {
    kit.mutate("rift", "golemancy");
    MobRef golem = golem(new ArrayList<>(List.of(encode(IRON, 10))), 30D);

    bind(golem);
    open();

    assertThat(menus.view).isNull();
  }

  private ItemRef bind(MobRef golem) {
    ItemRef portkey = BoundEnderPearl.create(new BoundEnderPearl.Data(null));
    player.holding(portkey);
    adapt.post(new PlayerInteractEntityEvent(player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
    platform.scheduler().advance(1);
    return player.inventory().mainHand();
  }

  private void open() {
    ItemRef hand = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, hand, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
  }

  private MobRef golem(List<String> cargo, double x) {
    MobRef body = mock(MobRef.class);
    when(body.isValid()).thenReturn(true);
    when(body.type()).thenReturn(Id.minecraft("iron_golem"));
    when(body.uuid()).thenReturn(UUID.randomUUID());
    when(body.location()).thenReturn(new Loc(platform.world(), x, 61D, 0.5D));
    when(body.world()).thenReturn(platform.world());
    GolemState state = mock(GolemState.class);
    when(state.carried()).thenAnswer(invocation -> List.copyOf(cargo));
    GolemHandle handle = mock(GolemHandle.class);
    UUID id = UUID.randomUUID();
    when(handle.id()).thenReturn(id);
    when(handle.owner()).thenReturn(player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(state);
    doAnswer(invocation -> {
      cargo.clear();
      cargo.addAll(invocation.getArgument(0));
      return null;
    }).when(handle).setCarriedEncoded(anyList());
    golems.add(handle);
    return body;
  }

  private static String encode(Id type, int amount) {
    return AdaptApi.platform().host().items().encode(new FakeItem(type, amount));
  }

  private static final class Menus implements HostMenus {
    private View view;

    void close() {
      View closing = view;
      view = null;
      closing.onClose.accept(closing);
    }

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      return null;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return null;
    }

    @Override
    public void closeAll() {
      view = null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      view = new View(viewer, new FakeContainer(size), onClose);
      return view;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return view;
    }
  }

  private record View(PlayerRef viewer, InventoryRef inventory, Consumer<StorageView> onClose) implements StorageView {
    @Override
    public int size() {
      return inventory.size();
    }

    @Override
    public boolean isOpen() {
      return true;
    }

    @Override
    public void close() {
    }
  }
}
