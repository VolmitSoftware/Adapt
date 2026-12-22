/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public class StealthSmokePellet extends SimpleAdaptation<StealthSmokePellet.Config> {
  private static final Id GUNPOWDER_ITEM = Id.minecraft("gunpowder");
  private static final List<BiConsumer<PlayerRef, StealthSmoke.Cloud>> CLOUD_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, Loc>> THROW_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, Predicate<PlayerRef>> RECIPE_UNLOCKS = new ConcurrentHashMap<>();
  public static final Id ID = Id.adapt("stealth/smoke_pellet");
  public static final PlayerPreference<Hand> HAND = PlayerPreference.of("hand", Hand.class, Hand.EITHER, List.of(
          new PlayerPreference.Choice<>(Hand.EITHER, Text.key("adapt.stealthsmokepellet.preferences.preference_hand_either"), Id.minecraft("gunpowder"), 1),
          new PlayerPreference.Choice<>(Hand.MAIN, Text.key("adapt.stealthsmokepellet.preferences.preference_hand_main"), Id.minecraft("iron_sword"), 1),
          new PlayerPreference.Choice<>(Hand.OFF, Text.key("adapt.stealthsmokepellet.preferences.preference_hand_off"), Id.minecraft("shield"), 1))).labelled(Text.key("adapt.stealthsmokepellet.preferences.preference_hand"));
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.SINGLE, List.of(
          new PlayerPreference.Choice<>(Gesture.SINGLE, Text.key("adapt.stealthsmokepellet.preferences.preference_gesture_single"), Id.minecraft("feather"), 1),
          new PlayerPreference.Choice<>(Gesture.DOUBLE, Text.key("adapt.stealthsmokepellet.preferences.preference_gesture_double"), Id.minecraft("rabbit_foot"), 1))).labelled(Text.key("adapt.stealthsmokepellet.preferences.preference_gesture"));
  public static final PlayerPreference<Reserve> RESERVE = PlayerPreference.of("reserve", Reserve.class, Reserve.NONE, List.of(
          new PlayerPreference.Choice<>(Reserve.NONE, Text.key("adapt.stealthsmokepellet.preferences.preference_reserve_none"), Id.minecraft("bowl"), 1),
          new PlayerPreference.Choice<>(Reserve.ONE, Text.key("adapt.stealthsmokepellet.preferences.preference_reserve_one"), Id.minecraft("gunpowder"), 1),
          new PlayerPreference.Choice<>(Reserve.FOUR, Text.key("adapt.stealthsmokepellet.preferences.preference_reserve_four"), Id.minecraft("tnt"), 1))).labelled(Text.key("adapt.stealthsmokepellet.preferences.preference_reserve"));

  private final Map<UUID, Long> lastPress = playerState();
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final Id AIR = Id.minecraft("air");

  private final Cooldowns cooldowns = cooldowns();
  private Subscription pelletKey = Subscription.NONE;
  private final StealthSmoke smoke = new StealthSmoke(this);

  public StealthSmokePellet() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(GUNPOWDER);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("gunpowder"))
        .key("challenge_stealth_smoke_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("tnt"))
            .key("challenge_stealth_smoke_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_stealth_smoke_100", "stealth.smoke-pellet.thrown", 100, 400);
    registerMilestone("challenge_stealth_smoke_1k", "stealth.smoke-pellet.thrown", 1000, 1500);
  }

  static double computeRadius(double base, double factor, double maxRadius, double percent) {
    return Math.min(maxRadius, base + (percent * factor));
  }

  static int computePulses(double base, double factor, double percent) {
    return Math.max(1, (int) Math.round(base + (percent * factor)));
  }

  static double computeRaycastRange(double configured) {
    return Double.isFinite(configured) ? Math.max(2D, Math.min(64D, configured)) : 24D;
  }

  static EquipmentSlot gunpowderHand(boolean enteringSneak, Id mainHand, Id offHand) {
    if (!enteringSneak) {
      return null;
    }
    if (GUNPOWDER.equals(mainHand)) {
      return EquipmentSlot.MAIN_HAND;
    }
    return GUNPOWDER.equals(offHand) ? EquipmentSlot.OFF_HAND : null;
  }

  static boolean isBlindable(EntityRef entity) {
    return entity instanceof LivingRef;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, HAND, GESTURE, RESERVE), GESTURE);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    lastPress.remove(player.player().uuid());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, Format.duration(getPulses(level) * StealthSmoke.PULSE_INTERVAL_TICKS * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), StealthDeclarations.SMOKE_PELLET)) {
      pellet(e.player(), true);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    pelletKey = BindingRoute.on(this, StealthDeclarations.SMOKE_PELLET, (PlayerRef p) -> pellet(p, false));
  }

  /**
   * Throws a pellet; {@code gesture} applies the double-sneak preference of the vanilla gesture, whose press counts as
   * sneaking because it fires before the server flips the player's sneak state.
   */
  private void pellet(PlayerRef p, boolean gesture) {
    PlayerInventoryRef inventory = p.inventory();
    EquipmentSlot hand = gunpowderHand(
        true,
        preference(p, HAND) == Hand.OFF ? AIR : inventory.mainHand().type(),
        preference(p, HAND) == Hand.MAIN ? AIR : inventory.offHand().type()
    );
    if (hand == null) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (!cooldowns.isReady(p.uuid(), getConfig().cooldownMillis)) {
      return;
    }

    if (gesture && BindingRoute.input(this, p, GESTURE) == Gesture.DOUBLE) {
      long now = AdaptApi.clock().millis();
      Long last = lastPress.put(p.uuid(), now);
      if (last == null || now - last > 350L) {
        return;
      }
      lastPress.remove(p.uuid());
    }
    if (!consumeGunpowder(p, inventory, hand)) {
      return;
    }
    cooldowns.mark(p.uuid(), getConfig().cooldownMillis);
    throwRay(p, level, gesture || p.isSneaking());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    smoke.onTarget(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    smoke.forget(e.player());
  }

  boolean isConcealed(PlayerRef player) {
    return smoke.isConcealed(player);
  }

  private boolean consumeGunpowder(PlayerRef p, PlayerInventoryRef inventory, EquipmentSlot hand) {
    boolean offHand = hand == EquipmentSlot.OFF_HAND;
    ItemRef held = offHand ? inventory.offHand() : inventory.mainHand();
    int reserve = switch (preference(p, RESERVE)) {
      case NONE -> 0;
      case ONE -> 1;
      case FOUR -> 4;
    };
    if (held.amount() <= reserve) {
      return false;
    }
    return payItemCost(p, "pellet", AdaptApi.platform().host().items().create(GUNPOWDER), 1, () -> {
      held.setAmount(held.amount() - 1);
      if (offHand) {
        inventory.setOffHand(held);
      } else {
        inventory.setMainHand(held);
      }
      return true;
    });
  }

  private void throwRay(PlayerRef p, int level, boolean sneaking) {
    Loc eye = p.eyeLocation();
    Vec3 direction = eye.direction().normalize();
    double raycastRange = computeRaycastRange(getConfig().raycastRange);
    RayHit hit = p.world().rayTrace(
        eye.position(),
        direction,
        raycastRange,
        false,
        0.35D,
        entity -> entity instanceof LivingRef && !entity.uuid().equals(p.uuid())
    );
    Vec3 hitPosition = hit == null
        ? eye.position().add(direction.multiply(raycastRange))
        : hit.position();
    if (hit != null && hit.block() != null) {
      hitPosition = hitPosition.subtract(direction.multiply(0.2D));
    }
    Loc impact = Loc.of(p.world(), hitPosition);
    double radius = getRadius(level);
    int pulses = getPulses(level);

    addStat(p, "stealth.smoke-pellet.thrown", 1);
    xp(p, getConfig().xpOnThrow);
    if (masterworked(p)) {
      StealthSmoke.shakeOff(p, radius);
    }
    for (BiConsumer<PlayerRef, Loc> listener : THROW_LISTENERS) {
      listener.accept(p, impact);
    }
    ItemRef pellet = AdaptApi.platform().host().items().create(GUNPOWDER_ITEM, 1);
    if (StealthSmoke.lob(p, pellet, direction, (Loc landed) -> {
      smoke.release(p, landed, radius, pulses);
      burst(p, landed, radius);
      smoke.land(p, landed, radius, GUNPOWDER_ITEM);
      SecondSelf.land(this, p, sneaking, landed);
      HudStatus.duration(p.uuid(), this, AdaptApi.clock().millis(), pulses * StealthSmoke.PULSE_INTERVAL_TICKS * 50L);
    })) {
      fx(eye, FxPriority.TRANSITION, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_WITCH_THROW, 0.4F, 1.4F);
      return;
    }
    fx(eye, FxPriority.TRANSITION, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_WITCH_THROW, 0.36F, 1.4F);
    smoke.release(p, impact, radius, pulses);
    burst(p, impact, radius);
    smoke.land(p, impact, radius, GUNPOWDER_ITEM);
    SecondSelf.land(this, p, sneaking, impact);
    HudStatus.duration(p.uuid(), this, AdaptApi.clock().millis(), pulses * StealthSmoke.PULSE_INTERVAL_TICKS * 50L);
  }

  @Override
  public void unregister() {
    pelletKey.cancel();
    smoke.close();
    super.unregister();
  }

  /** A pellet cloud at {@code at} with no pellet thrown, sized by the player's level; a first-level cloud unlearned. */
  public void cloud(PlayerRef p, Loc at) {
    int level = Math.max(1, getActiveLevel(p));
    double radius = getRadius(level);
    smoke.release(p, at, radius, getPulses(level));
    burst(p, at, radius);
  }

  /** Fires {@code listener} with the player and the cloud each time a Smoke Pellet cloud bursts. */
  public static Subscription onCloud(BiConsumer<PlayerRef, StealthSmoke.Cloud> listener) {
    CLOUD_LISTENERS.add(listener);
    return () -> CLOUD_LISTENERS.remove(listener);
  }

  /** Fires {@code listener} with the player and the cloud centre each time a Smoke Pellet is thrown. */
  public static Subscription onThrow(BiConsumer<PlayerRef, Loc> listener) {
    THROW_LISTENERS.add(listener);
    return () -> THROW_LISTENERS.remove(listener);
  }

  /** Lets {@code unlocked} grant the pellet recipe to players who lack the pellet upgrade; one entry per source. */
  public static Subscription unlockRecipe(Id source, Predicate<PlayerRef> unlocked) {
    RECIPE_UNLOCKS.put(source, unlocked);
    return () -> RECIPE_UNLOCKS.remove(source, unlocked);
  }

  /** Whether any {@link #unlockRecipe} entry grants the pellet recipe to {@code player}. */
  public static boolean recipeUnlocked(PlayerRef player) {
    for (Predicate<PlayerRef> unlocked : RECIPE_UNLOCKS.values()) {
      if (unlocked.test(player)) {
        return true;
      }
    }
    return false;
  }

  private static void burst(PlayerRef p, Loc center, double radius) {
    StealthSmoke.Cloud cloud = new StealthSmoke.Cloud(center, radius);
    for (BiConsumer<PlayerRef, StealthSmoke.Cloud> listener : CLOUD_LISTENERS) {
      listener.accept(p, cloud);
    }
  }

  static void clearListeners() {
    CLOUD_LISTENERS.clear();
    THROW_LISTENERS.clear();
    RECIPE_UNLOCKS.clear();
  }

  private double getRadius(int level) {
    return computeRadius(getConfig().radiusBase, getConfig().radiusFactor, getConfig().radiusMax, getLevelPercent(level));
  }

  private int getPulses(int level) {
    return computePulses(getConfig().pulsesBase, getConfig().pulsesFactor, getLevelPercent(level));
  }

  @ConfigDescription("Sneak while holding gunpowder in either hand to cast a smoke cloud that conceals players, blinds living entities, and clears mob aggression.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base cloud radius of the smoke pellet.", impact = "Higher values blind living entities across a wider area.")
    double radiusBase = 5.0;
    @ConfigDoc(value = "Extra cloud radius gained across levels.", impact = "Higher values expand the cloud more per level.")
    double radiusFactor = 5.0;
    @ConfigDoc(value = "Maximum cloud radius after scaling.", impact = "Caps how large the smoke cloud can get.")
    double radiusMax = 12.0;
    @ConfigDoc(value = "Base number of blinding pulses in the cloud.", impact = "Higher values make the cloud last longer.")
    double pulsesBase = 16;
    @ConfigDoc(value = "Extra pulses gained across levels.", impact = "Higher values extend cloud duration more per level.")
    double pulsesFactor = 20;
    @ConfigDoc(value = "Maximum smoke ray distance in blocks.", impact = "Higher values place the smoke cloud farther along the player's aim.")
    double raycastRange = 24.0;
    @ConfigDoc(value = "Cooldown between pellet throws, in milliseconds.", impact = "Higher values mean longer waits between throws.")
    long cooldownMillis = 1500;
    @ConfigDoc(value = "Experience granted per pellet thrown.", impact = "Higher values level the adaptation faster.")
    double xpOnThrow = 10;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }

  public enum Hand { EITHER, MAIN, OFF }

  public enum Gesture { SINGLE, DOUBLE }

  public enum Reserve { NONE, ONE, FOUR }
}
