package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import io.papermc.paper.event.entity.WaterBottleSplashEvent;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class PotionSplashTranslationTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private final Server server = mock(Server.class);
  private final Plugin plugin = mock(Plugin.class);
  private final List<PotionSplashEvent> monitored = new ArrayList<>();
  private BukkitEventBridge bridge;
  private GapRefs refs;
  private MockedStatic<Bukkit> bukkit;

  @BeforeEach
  void start() {
    refs = new GapRefs();
    bukkit = mockStatic(Bukkit.class);
    bukkit.when(Bukkit::getServer).thenReturn(server);
    when(server.getMinecraftVersion()).thenReturn("26.3");
    when(plugin.isEnabled()).thenReturn(true);
    bus.register(this, PotionSplashEvent.class, EventPriority.MONITOR, monitored::add);
    bridge = new BukkitEventBridge(plugin, bus,
        List.of(EntityGapTranslations.POTION_SPLASH, EntityGapTranslations.LINGERING_SPLASH));
    bridge.start();
  }

  @AfterEach
  void stop() {
    bridge.stop();
    bukkit.close();
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void aWaterPhaseAndRegularSplashReachEveryPriorityOncePerProjectile() throws Exception {
    LivingEntity target = mock(LivingEntity.class);
    List<PotionSplashEvent> early = new ArrayList<>();
    bus.register(this, PotionSplashEvent.class, EventPriority.LOW, early::add);
    ThrownPotion first = potion();
    ThrownPotion second = potion();

    for (ThrownPotion potion : List.of(first, second)) {
      fire(waterPhase(potion, Map.of(target, 1.0)));
      fire(regularSplash(potion, Map.of(target, 0.6)));
    }

    LivingRef targetRef = refs.wrap(target, LivingRef.class);
    assertThat(early).extracting(event -> event.intensity(targetRef)).containsExactly(0.6, 0.6);
    assertThat(monitored).extracting(event -> event.intensity(targetRef)).containsExactly(0.6, 0.6);
    assertThat(monitored).extracting(PotionSplashEvent::dispatchId)
        .containsExactly(early.get(0).dispatchId(), early.get(1).dispatchId()).doesNotHaveDuplicates();
    assertThat(monitored).extracting(PotionSplashEvent::potion).doesNotHaveDuplicates();
  }

  @Test
  void cancellationAndNativeIntensityPropagateAcrossTheOrdinarySplashPriorities() throws Exception {
    LivingEntity target = mock(LivingEntity.class);
    LivingRef targetRef = refs.wrap(target, LivingRef.class);
    ThrownPotion potion = potion();
    WaterBottleSplashEvent water = waterPhase(potion, Map.of(target, 1.0));
    org.bukkit.event.entity.PotionSplashEvent splash = regularSplash(potion, Map.of(target, 0.65));
    List<Double> observed = new ArrayList<>();
    bus.register(this, PotionSplashEvent.class, EventPriority.LOW, event -> {
      observed.add(event.intensity(targetRef));
      splash.setIntensity(target, 0.25);
    });
    bus.register(this, PotionSplashEvent.class, EventPriority.HIGH, event -> {
      observed.add(event.intensity(targetRef));
      event.setCancelled(true);
    });
    List<PotionSplashEvent> cancelledAtMonitor = new ArrayList<>();
    bus.register(this, PotionSplashEvent.class, EventPriority.MONITOR, false, cancelledAtMonitor::add);

    fire(water);
    fire(splash);

    assertThat(water.isCancelled()).isFalse();
    assertThat(splash.isCancelled()).isTrue();
    assertThat(observed).containsExactly(0.65, 0.25);
    assertThat(monitored).isEmpty();
    assertThat(cancelledAtMonitor).singleElement().satisfies(event -> {
      assertThat(event.isCancelled()).isTrue();
      assertThat(event.intensity(targetRef)).isEqualTo(0.25);
    });
  }

  @ParameterizedTest
  @ValueSource(strings = {"26.1.2", "26.2"})
  void earlierPaperStillDeliversItsWaterOnlySplash(String version) throws Exception {
    when(server.getMinecraftVersion()).thenReturn(version);
    LivingEntity target = mock(LivingEntity.class);

    fire(waterPhase(potion(), Map.of(target, 1.0)));

    assertThat(monitored).singleElement().satisfies(event ->
        assertThat(event.intensity(refs.wrap(target, LivingRef.class))).isEqualTo(1.0));
  }

  @Test
  void aModernLingeringProjectileOnlyDeliversTheLingeringEvent() throws Exception {
    ThrownPotion potion = potion();
    AreaEffectCloud cloud = mock(AreaEffectCloud.class);
    List<LingeringPotionSplashEvent> lingering = new ArrayList<>();
    bus.register(this, LingeringPotionSplashEvent.class, EventPriority.MONITOR, lingering::add);

    fire(waterPhase(potion, Map.of()));
    fire(new org.bukkit.event.entity.LingeringPotionSplashEvent(potion, null, null, null, cloud));

    assertThat(monitored).isEmpty();
    assertThat(lingering).hasSize(1);
  }

  private ThrownPotion potion() {
    ThrownPotion potion = mock(ThrownPotion.class);
    when(potion.getItem()).thenReturn(mock(ItemStack.class));
    when(potion.getEffects()).thenReturn(List.of());
    return potion;
  }

  private static WaterBottleSplashEvent waterPhase(ThrownPotion potion, Map<LivingEntity, Double> affected) {
    return new WaterBottleSplashEvent(potion, null, null, null, new java.util.HashMap<>(affected), Set.of(), Set.of());
  }

  private static org.bukkit.event.entity.PotionSplashEvent regularSplash(ThrownPotion potion,
                                                                        Map<LivingEntity, Double> affected) {
    return new org.bukkit.event.entity.PotionSplashEvent(potion, null, null, null, new java.util.HashMap<>(affected));
  }

  private static void fire(Event event) throws Exception {
    for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
      listener.callEvent(event);
    }
  }
}
